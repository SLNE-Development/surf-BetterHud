package kr.toxicity.hud.player

import kr.toxicity.hud.api.scheduler.HudTask

class HudPlayerTask(
    private val creator: () -> HudTask?
) : HudTask {
    private var closed = false
    @Volatile
    private var initialTask = creator()
        set(value) {
            field?.cancel()
            field = value
        }

    @Synchronized
    fun restart() {
        if (!closed) initialTask = creator()
    }

    /** Permanent cancellation; a concurrent reload must not restart this player's task. */
    @Synchronized
    internal fun close() {
        closed = true
        initialTask = null
    }

    @Synchronized
    override fun cancel() {
        initialTask = null
    }

    override fun isCancelled(): Boolean = initialTask?.isCancelled != false
}