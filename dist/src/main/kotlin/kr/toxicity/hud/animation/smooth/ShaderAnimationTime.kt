package kr.toxicity.hud.animation.smooth

/**
 * The shader exposes the world age modulo 24000, with a fractional tick.
 * A protocol period must divide 24000 so the shader and server agree at rollover.
 * The terminal stamp is distinct from every cyclic start tick.
 */
internal class ShaderAnimationTime(
    val period: Int,
    private val maximumDuration: Int,
    private val futureTolerance: Int = 5
) {
    companion object {
        const val WORLD_PERIOD = 24000
    }

    init {
        require(period in 2..WORLD_PERIOD && WORLD_PERIOD % period == 0)
        require(futureTolerance in 0 until period)
        require(maximumDuration in 1 until period - futureTolerance)
    }

    val settled: Int get() = period

    fun stamp(start: Long, now: Long, duration: Int): Int {
        require(start >= 0 && now >= 0 && duration in 1..maximumDuration)
        val elapsed = now - start
        require(elapsed >= -futureTolerance.toLong()) { "Animation start is too far in the future." }
        return if (elapsed >= duration) settled else Math.floorMod(start, period.toLong()).toInt()
    }

    /** CPU equivalent of the planned GLSL decoder; useful for deterministic tests. */
    fun progress(gameTime: Double, stamp: Int, duration: Int): Double {
        require(gameTime.isFinite() && stamp in 0..settled && duration in 1..maximumDuration)
        if (stamp == settled) return 1.0
        val difference = gameTime - stamp
        val age = difference - kotlin.math.floor(difference / period) * period
        val elapsed = if (age >= period - futureTolerance) 0.0 else age
        return (elapsed / duration).coerceIn(0.0, 1.0)
    }
}
