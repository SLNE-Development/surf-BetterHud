package kr.toxicity.hud.animation.smooth

/**
 * The additional smooth-only shader IDs decode a horizontal address after
 * vanilla bossbar centering. This is separate from the shared Unicode ID-zero
 * decoder. The timestamp fits in a space font without modifying glyph colors.
 */
internal object SmoothEntryEncoding {
    const val PERIOD = 1200
    const val STRIDE = 2048
    const val SAFE_X = 768
    const val FIRST_MARKER = 0xE000

    fun marker(stamp: Int, end: Boolean): Int {
        require(stamp in 0 until PERIOD)
        return FIRST_MARKER + stamp * 2 + if (end) 1 else 0
    }

    fun advance(stamp: Int): Int {
        require(stamp in 0 until PERIOD)
        return (stamp + 1) * STRIDE
    }

    /** Float32 coordinate decoder equivalent to the GLSL implementation. */
    fun decode(encoded: Float): Int = kotlin.math.floor((encoded + STRIDE / 2f) / STRIDE).toInt() - 1
}
