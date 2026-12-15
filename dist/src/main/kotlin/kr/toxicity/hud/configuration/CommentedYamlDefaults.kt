package kr.toxicity.hud.configuration

import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.comments.CommentLine
import org.yaml.snakeyaml.comments.CommentType
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.nodes.MappingNode
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.NodeTuple
import org.yaml.snakeyaml.nodes.ScalarNode
import org.yaml.snakeyaml.nodes.Tag
import org.yaml.snakeyaml.representer.Representer
import java.io.StringReader
import java.io.StringWriter

/**
 * Merge bundled configuration defaults as YAML nodes, not maps, so comment metadata
 * survives. Keep the existing shallow default-value merge semantics: user-defined
 * nested mappings are not repopulated with deleted entries.
 */
internal object CommentedYamlDefaults {
    private fun parser(): Yaml {
        val loader = LoaderOptions().setProcessComments(true)
        val dumper = DumperOptions().apply {
            setProcessComments(true)
            defaultFlowStyle = DumperOptions.FlowStyle.BLOCK
            setSplitLines(false)
        }
        return Yaml(SafeConstructor(loader), Representer(dumper), dumper, loader)
    }

    /** Moves only explicit legacy Surf keys. Reject a split that changes either document's values. */
    fun splitSurf(original: String, defaults: String): Pair<String, String?> {
        val keys = values(defaults).keys.filterIsInstance<String>().toSet() - "pack-optimizations"
        val before = values(original)
        if (before.keys.none { it in keys }) return original to null
        val yaml = parser()
        val root = yaml.compose(StringReader(original)) as MappingNode
        val (surf, standard) = root.value.partition {
            val key = it.keyNode
            key is ScalarNode && key.tag == Tag.STR && key.value in keys
        }
        fun serialize(nodes: List<NodeTuple>, expected: Map<*, *>): String {
            root.value = nodes
            val writer = StringWriter()
            yaml.serialize(root, writer)
            val text = writer.toString()
            check(values(text) == expected) { "Cannot migrate Surf settings without changing YAML values." }
            return text
        }
        return serialize(standard, before.filterKeys { it !in keys }) to
            serialize(surf, before.filterKeys { it in keys })
    }

    private fun values(text: String): Map<*, *> {
        val loaded = Yaml(SafeConstructor(LoaderOptions())).load<Any?>(text)
        return when (loaded) {
            null -> emptyMap<Any?, Any?>()
            is Map<*, *> -> loaded
            else -> throw IllegalArgumentException("Expected a YAML configuration mapping.")
        }
    }

    fun merge(original: String?, defaults: String): String {
        val defaultValues = values(defaults)
        // Exact bundled bytes/formatting for a new file.
        if (original == null) return defaults
        val originalValues = values(original)
        if (original.lineSequence().all { it.isBlank() || it.trimStart().startsWith("#") }) {
            if (original.isBlank()) return defaults
            // Preserve a comment-only user's file as the header.
            return original.trimEnd() + "\n\n" + defaults
        }
        val yaml = parser()
        val template = yaml.compose(StringReader(defaults)) as? MappingNode
            ?: throw IllegalArgumentException("Expected a bundled YAML configuration mapping.")
        val current = yaml.compose(StringReader(original))
        val expected = LinkedHashMap<Any?, Any?>().apply {
            putAll(originalValues)
            defaultValues.forEach { (key, value) ->
                if (this[key] == null) put(key, value)
            }
        }

        val root: MappingNode
        val changed: Boolean
        if (current == null || current.tag == Tag.NULL) {
            root = template
            if (current != null) preferExistingComments(root, current)
            changed = true
        } else {
            root = current as? MappingNode
                ?: throw IllegalArgumentException("Expected a YAML configuration mapping.")
            changed = mergeMapping(root, template, originalValues, true)
        }
        if (!changed) return original
        val writer = StringWriter()
        yaml.serialize(root, writer)
        val merged = writer.toString()
        // Protect aliases, YAML merge keys, multiline scalars and custom user values.
        // If a round-trip is not semantically equivalent, do not overwrite the file.
        check(values(merged) == expected) { "YAML default merge would change existing values." }
        return merged
    }

    private fun mergeMapping(
        target: MappingNode,
        template: MappingNode,
        originalValues: Map<*, *>,
        addDefaults: Boolean
    ): Boolean {
        var changed = addMissingComments(target, template)
        val tuples = target.value.toMutableList()
        for (incoming in template.value) {
            val key = incoming.keyNode as? ScalarNode ?: continue
            if (key.tag != Tag.STR) continue
            val index = tuples.indexOfLast {
                val existingKey = it.keyNode as? ScalarNode
                existingKey != null && existingKey.tag == Tag.STR && existingKey.value == key.value
            }
            if (index < 0) {
                // Inherited values through a YAML merge key also count as existing.
                if (addDefaults && originalValues[key.value] == null) {
                    tuples.add(incoming)
                    changed = true
                }
                continue
            }
            val existing = tuples[index]
            if (addMissingComments(existing.keyNode, incoming.keyNode)) changed = true
            val existingValue = existing.valueNode
            val incomingValue = incoming.valueNode
            if (addDefaults && existingValue.tag == Tag.NULL && originalValues[key.value] == null &&
                incomingValue.tag != Tag.NULL) {
                preferExistingComments(incomingValue, existingValue)
                tuples[index] = NodeTuple(existing.keyNode, incomingValue)
                changed = true
            } else {
                if (addMissingComments(existingValue, incomingValue)) changed = true
                if (existingValue is MappingNode && incomingValue is MappingNode &&
                    mergeMapping(existingValue, incomingValue, emptyMap<Any?, Any?>(), false)) {
                    changed = true
                }
            }
        }
        if (changed) {
            target.value = tuples
            // Block mappings allow newly added comment lines to be emitted cleanly.
            target.flowStyle = DumperOptions.FlowStyle.BLOCK
        }
        return changed
    }

    private fun addMissingComments(target: Node, template: Node): Boolean {
        var changed = false
        fun copy(current: List<CommentLine>?, defaults: List<CommentLine>?, setter: (List<CommentLine>) -> Unit) {
            if (current.orEmpty().any { it.commentType != CommentType.BLANK_LINE }) return
            if (defaults.orEmpty().none { it.commentType != CommentType.BLANK_LINE }) return
            setter(defaults.orEmpty())
            changed = true
        }
        copy(target.blockComments, template.blockComments, target::setBlockComments)
        copy(target.inLineComments, template.inLineComments, target::setInLineComments)
        copy(target.endComments, template.endComments, target::setEndComments)
        return changed
    }

    private fun preferExistingComments(target: Node, original: Node) {
        original.blockComments?.takeIf { it.isNotEmpty() }?.let(target::setBlockComments)
        original.inLineComments?.takeIf { it.isNotEmpty() }?.let(target::setInLineComments)
        original.endComments?.takeIf { it.isNotEmpty() }?.let(target::setEndComments)
    }
}
