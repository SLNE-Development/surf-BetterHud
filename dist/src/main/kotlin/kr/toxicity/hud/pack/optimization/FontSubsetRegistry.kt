package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.layout.TextLayout
import kr.toxicity.hud.text.BackgroundKey
import java.util.BitSet

internal object FontSubsetRegistry {
    private var rules: GlyphSubsetRules? = null
    private val usage = HashMap<String, FontGlyphUsage>()

    val enabled: Boolean
        @Synchronized get() = rules != null

    @Synchronized
    fun reset() {
        rules = null
        usage.clear()
    }

    @Synchronized
    fun clearUsage() = usage.clear()

    @Synchronized
    fun configure(yaml: YamlObject) {
        reset()
        if (!yaml.getAsBoolean("subset-static-text", false)) return
        val characterSets = HashMap<String, BitSet>()
        yaml["character-sets"]?.asObject()?.forEach { (name, value) ->
            val section = value.asObject()
            val characters = BitSet()
            section["characters"]?.asString()?.codePoints()?.forEach { characters.set(it) }
            section["ranges"]?.asArray()?.forEach { entry ->
                val range = entry.asString().split('-')
                require(range.size in 1..2) { "Invalid Unicode range: ${entry.asString()}" }
                fun parse(value: String) = value.trim().uppercase(java.util.Locale.ROOT).removePrefix("U+").toInt(16)
                val first = parse(range.first())
                val last = parse(range.last())
                require(first in 0..0x10FFFF && last in first..0x10FFFF) { "Invalid Unicode range: ${entry.asString()}" }
                characters.set(first, last + 1)
            }
            characterSets[name] = characters
        }
        val configured = yaml["placeholder-character-sets"]?.asObject()?.map { (expression, value) ->
            val alphabet = BitSet()
            value.asArray().forEach { name ->
                alphabet.or(requireNotNull(characterSets[name.asString()]) { "Unknown character set: ${name.asString()}" })
            }
            require(!alphabet.isEmpty) { "Empty placeholder alphabet: $expression" }
            GlyphSubsetRules.wildcard(expression) to alphabet
        } ?: emptyList()
        rules = GlyphSubsetRules(configured)
    }

    @Synchronized
    fun track(directory: List<String>, keys: List<BackgroundKey>, layout: TextLayout) {
        val current = rules ?: return
        val allowed = if (layout.source.textScale == null ||
            (layout as? TextLayout.Impl)?.subsetStaticText == false ||
            layout.useLegacyFormat || !layout.disableNumberFormat) null
        else current.characters(layout.pattern)
        // The layout cache can return the same key to other consumers. Track after
        // that lookup rather than only when a definition is initially generated.
        for (key in keys) {
            val path = (directory + "${key.textKey.value()}.json").joinToString("/")
            usage.getOrPut(path) { FontGlyphUsage() }.include(allowed)
        }
    }

    @Synchronized
    fun optimize(files: MutableMap<String, ByteArray>, pages: Set<String>, definitions: Set<String>, compactPages: Boolean): FontSubsetter.Stats =
        FontSubsetter.optimize(files, pages, definitions, usage.mapValues { it.value.allowed() }, compactPages)
}
