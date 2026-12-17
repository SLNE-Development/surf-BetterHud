package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Optimizes generated resources after key and shader allocation, preserving glyph priority.
 */
internal object FontResourcePool {
    fun optimize(
        files: MutableMap<String, ByteArray>,
        pages: Set<String>,
        definitions: Set<String>,
        textures: Boolean,
        providers: Boolean,
        mergePages: Boolean = false,
        backgrounds: Set<String> = emptySet()
    ) {
        val overrides = files.keys.asSequence()
            .filter { !it.startsWith("assets/") && "/assets/" in it }
            .map { "assets/" + it.substringAfter("/assets/") }
            .toHashSet()
        val fonts = definitions.sorted().mapNotNull { path ->
            if (!path.startsWith("assets/") || path in overrides) return@mapNotNull null
            val bytes = files[path] ?: return@mapNotNull null
            val font = JsonParser.parseString(bytes.decodeToString()).asJsonObject
            // Restrict sharing to simple, generated font definitions.
            if (font.keySet() != setOf("providers")) return@mapNotNull null
            val entries = font.getAsJsonArray("providers") ?: return@mapNotNull null
            if (entries.any { !it.isJsonObject || it.asJsonObject.get("type")?.asString !in
                    setOf("bitmap", "minecraft:bitmap", "space", "minecraft:space") ||
                    it.asJsonObject.has("filter") }) return@mapNotNull null
            path to font
        }.toMap()
        val dirty = HashSet<String>()

        if (textures) {
            val referenced = fonts.values.flatMap { font ->
                font.getAsJsonArray("providers").mapNotNull { texturePath(it.asJsonObject) }
            }.toSet()
            val canonical = HashMap<String, String>()
            val aliases = HashMap<String, String>()
            val digest = MessageDigest.getInstance("SHA-256")
            for (path in pages.sorted()) {
                if (path !in referenced || path in overrides || "$path.mcmeta" in overrides ||
                    files.containsKey("$path.mcmeta")) continue
                val bytes = files[path] ?: continue
                val hash = HexFormat.of().formatHex(digest.digest(bytes))
                val original = canonical.putIfAbsent(hash, path) ?: continue
                if (files.getValue(original).contentEquals(bytes)) aliases[path] = original
            }
            if (aliases.isNotEmpty()) {
                // Check all non-candidate JSON resources (including other fonts and overlays)
                // before deleting a path. Unknown/malformed JSON keeps all aliases on disk.
                val references = HashSet<String>()
                var safeToDelete = true
                for ((path, bytes) in files) {
                    if (path in fonts || !(path.endsWith(".json") || path.endsWith(".mcmeta"))) continue
                    try {
                        collectStrings(JsonParser.parseString(bytes.decodeToString()), references)
                    } catch (_: RuntimeException) {
                        safeToDelete = false
                    }
                }
                for ((path, font) in fonts) {
                    for (entry in font.getAsJsonArray("providers")) {
                        val provider = entry.asJsonObject
                        val alias = texturePath(provider) ?: continue
                        val original = aliases[alias] ?: continue
                        provider.addProperty("file", resource(original, "textures"))
                        dirty.add(path)
                    }
                }
                if (safeToDelete) for (alias in aliases.keys) {
                    val id = resource(alias, "textures")
                    val local = id.substringAfter(':')
                    if (id !in references && id.removeSuffix(".png") !in references &&
                        local !in references && local.removeSuffix(".png") !in references &&
                        alias !in references) files.remove(alias)
                }
            }
        }

        if (mergePages) {
            val atlas = BitmapAtlas(files, pages + backgrounds, overrides)
            for ((path, font) in fonts) {
                val entries = font.getAsJsonArray("providers")
                val merged = atlas.merge(entries)
                if (merged.size() < entries.size()) {
                    font.add("providers", merged)
                    dirty.add(path)
                }
            }
        }

        if (providers) {
            val canonical = HashMap<JsonArray, String>()
            for ((path, font) in fonts) {
                val entries = font.getAsJsonArray("providers")
                // Identical arrays only; no chains or references in the original candidates.
                val original = canonical.putIfAbsent(entries, path) ?: continue
                val reference = JsonObject().apply {
                    addProperty("type", "reference")
                    addProperty("id", resource(original, "font").removeSuffix(".json"))
                }
                font.add("providers", JsonArray().apply { add(reference) })
                dirty.add(path)
            }
        }

        for (path in dirty) files[path] = fonts.getValue(path).toString().encodeToByteArray()
    }

    private fun collectStrings(element: JsonElement, strings: MutableSet<String>) {
        when {
            element.isJsonPrimitive -> if (element.asJsonPrimitive.isString) strings.add(element.asString)
            element.isJsonArray -> element.asJsonArray.forEach { collectStrings(it, strings) }
            element.isJsonObject -> element.asJsonObject.entrySet().forEach {
                strings.add(it.key)
                collectStrings(it.value, strings)
            }
        }
    }

    internal fun texturePath(provider: JsonObject): String? {
        if (provider.get("type")?.asString !in setOf("bitmap", "minecraft:bitmap")) return null
        val id = provider.get("file")?.asString ?: return null
        val namespace = if (':' in id) id.substringBefore(':') else "minecraft"
        return "assets/$namespace/textures/${id.substringAfter(':')}"
    }

    private fun resource(path: String, kind: String): String =
        path.removePrefix("assets/").substringBefore('/') + ":" + path.substringAfter("/$kind/")
}
