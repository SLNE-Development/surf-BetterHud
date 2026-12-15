package kr.toxicity.hud.animation.smooth

/**
 * One state per popup instance and layout, shared across its stack positions.
 * Only the existing HUD render worker accesses it. No task, timer or player map.
 */
internal class SmoothEntryState(private val duration: Int, private val delay: Int, stack: SmoothStack? = null) {
    companion object {
        const val LEGACY = -1
        const val FINISHED = -2
        const val SETTLE_GRACE = 5
    }

    private val motion = stack?.Motion()
    var moving: SmoothStack.Motion? = null
        private set
    private val time = ShaderAnimationTime(SmoothEntryEncoding.PERIOD, 205)
    private var mode = 0 // 0: not started, 1: smooth, LEGACY/FINISHED: terminal
    private var start = 0L
    private var epoch = 0L
    private var revision = 0L
    private var lastTime = 0L
    private var reportedSmooth = false
    private var reportedFallback = false

    fun reportSmoothOnce(): Boolean {
        if (reportedSmooth) return false
        reportedSmooth = true
        return true
    }

    fun reportFallbackOnce(): Boolean {
        if (reportedFallback) return false
        reportedFallback = true
        return true
    }

    init {
        require(duration in 1..200 && delay in 0..5)
    }

    fun select(frame: Long, slot: Int = 0, clock: () -> ClientShaderClock.Reading?): Int {
        if (mode == LEGACY || mode == FINISHED && motion == null) return mode
        if (mode == 0 && frame >= duration && motion == null) {
            mode = FINISHED
            return mode
        }
        val reading = clock()
        if (reading == null || frame < 0) return fallback()
        val now = reading.gameTime
        if (mode == 0) {
            start = (now - frame + delay).coerceAtLeast(0)
            epoch = reading.epoch
            revision = reading.revision
            mode = 1
        } else if (epoch != reading.epoch || revision != reading.revision || now < lastTime) {
            // Do not restart an entry when time becomes unreliable or the world changes.
            return fallback()
        }
        lastTime = now
        moving = motion?.takeIf { it.update(slot, now, delay, start, duration) }
        val stamp = time.stamp(start, now, duration + SETTLE_GRACE)
        if (stamp == time.settled && moving == null) {
            // Use the ordinary final frame, not a cyclic timestamp that can replay.
            mode = FINISHED
            return mode
        }
        return if (stamp == time.settled) FINISHED else stamp
    }

    fun fallback(): Int {
        mode = LEGACY
        return mode
    }
}
