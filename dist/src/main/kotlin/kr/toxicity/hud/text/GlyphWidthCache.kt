package kr.toxicity.hud.text

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import it.unimi.dsi.fastutil.ints.Int2IntMaps
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps
import kr.toxicity.hud.util.IntEntryMap
import kr.toxicity.hud.util.IntKeyMap
import java.util.concurrent.ConcurrentHashMap

/** Shares immutable width tables for compatible layouts of one loaded font. */
internal class GlyphWidthCache(private val glyphs: IntKeyMap<TextScale>) {
    private data class Key(val scale: Double, val imageWidths: IntEntryMap)

    private val tables = ConcurrentHashMap<Key, IntEntryMap>()

    fun widths(scale: Double, images: Map<Int, ImageTextScale>): IntEntryMap {
        val imageWidths = Int2IntOpenHashMap(images.size)
        images.forEach { (codepoint, image) ->
            imageWidths.put(codepoint, image.normalizedWidth)
        }
        // Only final integer widths are relevant. The private key map is never mutated.
        val key = Key(scale, Int2IntMaps.unmodifiable(imageWidths))
        return tables.computeIfAbsent(key) {
            val result = Int2IntOpenHashMap(glyphs.size + imageWidths.size)
            val iterator = Int2ObjectMaps.fastIterator(glyphs)
            while (iterator.hasNext()) {
                val entry = iterator.next()
                result.put(entry.intKey, (entry.value * scale).normalizedWidth)
            }
            // Preserve upstream's image-over-text precedence for overlapping codepoints.
            result.putAll(imageWidths)
            Int2IntMaps.unmodifiable(result)
        }
    }
}
