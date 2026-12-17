package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.BitSet

/** Post-process only tracked generated bitmap providers. */
internal object FontSubsetter {
    data class Stats(val fonts: Int, val removedProviders: Int, val maskedGlyphs: Long)

    fun optimize(
        files: MutableMap<String, ByteArray>,
        pages: Set<String>,
        definitions: Set<String>,
        usage: Map<String, BitSet?>,
        compactPages: Boolean = false
    ): Stats {
        val candidates = usage.mapNotNull { (path, allowed) ->
            if (allowed == null || path !in definitions || path !in files ||
                !path.startsWith("assets/") || "/font/" !in path) null else path to allowed
        }.toMap()
        if (candidates.isEmpty() || pages.isEmpty()) return Stats(0, 0, 0)

        // Preserve externally referenced fonts and overlay overrides. Unknown/malformed
        // external JSON aborts the optional pass, retaining the original pack.
        val protected = HashSet<String>()
        val overridden = HashSet<String>()
        val ids = HashMap<String, String>()
        candidates.keys.forEach { path ->
            val namespace = path.removePrefix("assets/").substringBefore('/')
            val name = path.substringAfter("/font/").removeSuffix(".json")
            ids["$namespace:$name"] = path
            ids[path] = path
            if (namespace == "minecraft") ids[name] = path
        }
        fun collect(element: JsonElement) {
            when {
                element.isJsonPrimitive -> {
                    if (element.asJsonPrimitive.isString) ids[element.asString]?.let(protected::add)
                }
                element.isJsonArray -> element.asJsonArray.forEach(::collect)
                element.isJsonObject -> element.asJsonObject.entrySet().forEach { (key, value) ->
                    ids[key]?.let(protected::add)
                    collect(value)
                }
            }
        }
        for ((path, bytes) in files) {
            if (!path.startsWith("assets/") && "/assets/" in path) {
                val base = "assets/" + path.substringAfter("/assets/")
                overridden += base
                if (base in candidates) protected += base
            }
            // Our generated fonts contain only bitmap/space providers before deduplication.
            if (path in definitions) continue
            if (path.endsWith(".json") || path.endsWith(".mcmeta"))
                collect(JsonParser.parseString(bytes.decodeToString()))
        }

        val changedFonts = mutableMapOf<String, JsonObject>()
        val subsets = if (compactPages) SubsetPages() else null
        var removed = 0
        var masked = 0L
        for ((path, allowed) in candidates) {
            if (path in protected) continue
            val font = JsonParser.parseString(files.getValue(path).decodeToString()).asJsonObject
            val providers = font.getAsJsonArray("providers") ?: continue
            val result = JsonArray()
            var changed = false
            for (element in providers) {
                if (!element.isJsonObject) {
                    result.add(element)
                    continue
                }
                val provider = element.asJsonObject
                val texture = texturePath(provider)
                if (texture == null || texture !in pages || texture in overridden ||
                    "$texture.mcmeta" in files || "$texture.mcmeta" in overridden || !provider.has("chars")) {
                    result.add(element)
                    continue
                }
                val rows = JsonArray()
                var present = false
                var providerChanged = false
                for (row in provider.getAsJsonArray("chars")) {
                    val text = StringBuilder()
                    row.asString.codePoints().forEach { codepoint ->
                        if (codepoint == 0 || !allowed[codepoint]) {
                            text.append(0.toChar())
                            if (codepoint != 0) {
                                providerChanged = true
                                masked++
                            }
                        } else {
                            present = true
                            text.appendCodePoint(codepoint)
                        }
                    }
                    rows.add(text.toString())
                }
                if (!present) {
                    removed++
                    changed = true
                } else if (providerChanged) {
                    provider.add("chars", rows)
                    subsets?.track(texture, provider)
                    result.add(provider)
                    changed = true
                } else result.add(provider)
            }
            if (changed) {
                font.add("providers", result)
                changedFonts[path] = font
            }
        }
        subsets?.compact(files, overridden)
        changedFonts.forEach { (path, font) -> files[path] = font.toString().encodeToByteArray() }
        return Stats(changedFonts.size, removed, masked)
    }

    private fun texturePath(provider: JsonObject): String? {
        if (provider.get("type")?.asString !in setOf("bitmap", "minecraft:bitmap")) return null
        val file = provider.get("file")?.asString ?: return null
        val namespace = if (':' in file) file.substringBefore(':') else "minecraft"
        return "assets/$namespace/textures/${file.substringAfter(':')}"
    }
}
