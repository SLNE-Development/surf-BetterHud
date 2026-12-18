package kr.toxicity.hud.pack

import com.google.gson.JsonArray
import kr.toxicity.hud.util.TEXT_IMAGE_START_CODEPOINT
import kr.toxicity.hud.util.jsonObjectOf
import kr.toxicity.hud.util.toByteArray

/** One reload's background-only fonts. Each line reserves three glyphs before shader IDs are known. */
internal class BackgroundFonts {
    internal class Slot(val name: String, val base: Int, val providers: JsonArray)

    private class Batch(val index: Int) {
        val name = "surf_background_$index"
        val lines = mutableListOf<JsonArray>()

        fun encode(): ByteArray {
            val providers = JsonArray()
            lines.forEach(providers::addAll)
            return jsonObjectOf("providers" to providers).toByteArray()
        }
    }

    private val current = mutableMapOf<List<String>, Batch>()

    fun allocate(directory: List<String>, register: (List<String>, () -> ByteArray) -> Unit): Slot {
        val previous = current[directory]
        val batch = if (previous != null && previous.lines.size < 32) previous else {
            Batch((previous?.index ?: -1) + 1).also {
                register(directory + "${it.name}.json", it::encode)
                current[directory.toList()] = it
            }
        }
        val slot = Slot(batch.name, TEXT_IMAGE_START_CODEPOINT + batch.lines.size * 3, JsonArray())
        batch.lines.add(slot.providers)
        return slot
    }

    fun clear() = current.clear()
}
