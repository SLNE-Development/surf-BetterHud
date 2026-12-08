package kr.toxicity.hud.player

import java.util.concurrent.atomic.AtomicLong

/**
 * Single-writer cache of successfully sent HUD state. External bossbar changes and
 * reloads can invalidate it from other threads without locking the render path.
 */
internal class BossBarUpdateCache<T : Any, C : Any> {
    private val revision = AtomicLong()
    private var sentRevision = -1L
    private var sentComponent: T? = null
    private var sentColor: C? = null

    fun revision(): Long = revision.get()

    fun invalidate() {
        revision.incrementAndGet()
    }

    fun isUnchanged(observedRevision: Long, component: T, color: C): Boolean =
        sentRevision == observedRevision && revision.get() == observedRevision &&
            sentColor == color && sentComponent == component

    /** Call only after sending successfully. Do not absorb a concurrent invalidation. */
    fun recordSent(observedRevision: Long, component: T, color: C) {
        sentRevision = observedRevision
        sentComponent = component
        sentColor = color
    }
}
