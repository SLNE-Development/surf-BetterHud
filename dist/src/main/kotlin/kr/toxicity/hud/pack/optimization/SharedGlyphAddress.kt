package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.util.HUD_ADD_HEIGHT
import kr.toxicity.hud.util.HUD_DEFAULT_BIT
import kr.toxicity.hud.util.HUD_MAX_BIT

/** A zero-net-advance horizontal address for glyphs whose shader band is reserved ID zero. */
internal object SharedGlyphAddress {
    const val STRIDE = 8192
    // 128 keeps the nominal float coordinate step at 1/8 pixel. Higher budgets
    // are opt-in: at 512 the step is 1/2 pixel near the highest address.
    const val DEFAULT_LIMIT = 128
    const val MAX_LIMIT = 512
    const val BASE = (1 shl (HUD_MAX_BIT + HUD_DEFAULT_BIT)) + HUD_ADD_HEIGHT
    private const val DECODE = "int id = bit - (1 << MAX_BIT);"
    private const val MARKER = "if (((bit >> MAX_BIT) & 1) == 1) {"
    private const val CENTER = "pos.x -= 0.5 * ui.x;"
    private const val BASELINE = "pos.y -= (bit << HEIGHT_BIT) + ADD_OFFSET + DEFAULT_OFFSET;"

    data class Placement(val index: Int, val shaderId: Int, val y: Int)

    fun marker(index: Int, end: Boolean): Int {
        require(index in 1..MAX_LIMIT)
        return 0xE000 + index * 2 + if (end) 1 else 0
    }

    fun advance(index: Int): Int {
        require(index in 1..MAX_LIMIT)
        return index * STRIDE
    }

    fun validateVertex(lines: List<String>) {
        val trimmed = lines.map(String::trim)
        val sequence = listOf(MARKER, DECODE, CENTER, BASELINE)
        require(sequence.all { line -> trimmed.count { it == line } == 1 } &&
            sequence.zipWithNext().all { (first, second) -> trimmed.indexOf(first) < trimmed.indexOf(second) }) {
            "Incompatible BetterHud text vertex shader. Disable share-unicode-glyphs or restore the original shader template."
        }
    }

    fun patchVertex(lines: List<String>, placements: List<Placement>): List<String> {
        if (placements.isEmpty()) return lines
        validateVertex(lines)
        val addresses = arrayOfNulls<Placement>(MAX_LIMIT)
        for (placement in placements) {
            require(placement.shaderId in 1 until (1 shl HUD_MAX_BIT))
            require(placement.index in 1..MAX_LIMIT)
            require(addresses[placement.index - 1] == null)
            addresses[placement.index - 1] = placement
        }
        val size = placements.maxOf { it.index }
        return buildList {
            for (line in lines) {
                add(line)
                if (line.trim() != DECODE) continue
                add("if (id == 0) {")
                add("int surfSharedOffset = int(floor((pos.x - 0.5 * ui.x + 4096.0) / 8192.0));")
                add("pos.x -= float(surfSharedOffset) * $STRIDE.0;")
                add("const ivec2 surfGlyphs[$size] = ivec2[](")
                for (i in 0 until size) {
                    val placement = addresses[i]
                    val value = if (placement == null) "ivec2(0)" else "ivec2(${placement.shaderId},${placement.y})"
                    add(value + if (i == size - 1) ");" else ",")
                }
                add("if (surfSharedOffset >= 1 && surfSharedOffset <= $size) {")
                add("ivec2 surfGlyph = surfGlyphs[surfSharedOffset - 1];")
                add("id = surfGlyph.x;")
                add("pos.y += float(surfGlyph.y);")
                add("}")
                add("if (id == 0) vertexColor.a = 0.0;")
                add("}")
            }
        }
    }
}
