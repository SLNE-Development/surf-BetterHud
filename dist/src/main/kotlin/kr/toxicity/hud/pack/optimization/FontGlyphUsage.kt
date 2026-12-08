package kr.toxicity.hud.pack.optimization

import java.util.BitSet

/** Merge every consumer of an actual emitted font ID, including shared Unicode fonts. */
internal class FontGlyphUsage {
    private var unrestricted = false
    private val glyphs = BitSet()

    fun include(characters: BitSet?) {
        if (characters == null) unrestricted = true
        else if (!unrestricted) glyphs.or(characters)
    }

    fun allowed(): BitSet? = if (unrestricted) null else glyphs.clone() as BitSet
}
