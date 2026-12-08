package kr.toxicity.hud.animation.smooth

import kotlin.math.abs

/**
 * Estimates the clock exposed as GameTime in the remote client's text shader,
 * using already-sent time packets. It never reads Bukkit world state.
 *
 * One instance belongs to one HudPlayer. Netty publishes immutable snapshots;
 * the existing coalesced HUD worker can read them without locking.
 */
internal class ClientShaderClock {
    companion object {
        const val TICK_NANOS = 50_000_000L
        const val MAX_SAMPLE_AGE_NANOS = 1_500_000_000L
        private const val MIN_CONFIRMATION_NANOS = 250_000_000L
        private const val MAX_DRIFT_TICKS = 2.0
    }

    internal enum class Change { NONE, READY, INVALIDATED }

    internal data class Reading(val gameTime: Long, val epoch: Long, val revision: Long)

    private data class Anchor(val gameTime: Long, val capturedAt: Long)
    private data class State(
        val revision: Long,
        val epoch: Long,
        val normalTickRate: Boolean = true,
        val anchor: Anchor? = null,
        val confirmed: Boolean = false
    )

    @Volatile private var state = State(-1, 0)

    /** Old callbacks racing a config reload must never restore the old clock. */
    private fun forRevision(revision: Long): State? {
        val current = state
        if (revision < current.revision) return null
        if (revision == current.revision) return current
        return State(revision, current.epoch + 1, normalTickRate = current.normalTickRate).also { state = it }
    }

    @Synchronized
    fun observeTime(revision: Long, gameTime: Long, capturedAt: Long = System.nanoTime()): Change {
        val current = forRevision(revision) ?: return Change.NONE
        if (!current.normalTickRate) return Change.NONE
        if (gameTime < 0 || gameTime > Long.MAX_VALUE - 100) return invalidate(revision)
        val next = Anchor(gameTime, capturedAt)
        val anchor = current.anchor
        if (anchor == null) {
            state = current.copy(anchor = next)
            return Change.NONE
        }

        val elapsed = capturedAt - anchor.capturedAt
        val delta = gameTime - anchor.gameTime
        val continuous = elapsed in 0..MAX_SAMPLE_AGE_NANOS &&
            delta >= 0 && abs(delta - elapsed.toDouble() / TICK_NANOS) <= MAX_DRIFT_TICKS
        if (!continuous) {
            state = current.copy(epoch = current.epoch + 1, anchor = next, confirmed = false)
            return if (current.confirmed) Change.INVALIDATED else Change.NONE
        }

        // Confirm a normal rate over a meaningful interval. Short bursts/duplicate
        // packets cannot establish a valid clock or indefinitely refresh an old one.
        if (elapsed < MIN_CONFIRMATION_NANOS) return Change.NONE
        if (delta == 0L) {
            state = current.copy(epoch = current.epoch + 1, anchor = next, confirmed = false)
            return if (current.confirmed) Change.INVALIDATED else Change.NONE
        }

        state = current.copy(anchor = next, confirmed = true)
        return if (!current.confirmed) Change.READY else Change.NONE
    }

    @Synchronized
    fun observeTickRate(revision: Long, ticksPerSecond: Float, frozen: Boolean): Change {
        val current = forRevision(revision) ?: return Change.NONE
        val normal = ticksPerSecond == 20.0f && !frozen
        if (normal == current.normalTickRate) return Change.NONE
        state = current.copy(epoch = current.epoch + 1, normalTickRate = normal, anchor = null, confirmed = false)
        return if (current.confirmed) Change.INVALIDATED else Change.NONE
    }

    @Synchronized
    fun invalidate(revision: Long): Change {
        val current = forRevision(revision) ?: return Change.NONE
        state = current.copy(epoch = current.epoch + 1, anchor = null, confirmed = false)
        return if (current.confirmed) Change.INVALIDATED else Change.NONE
    }

    fun read(revision: Long, now: Long = System.nanoTime()): Reading? {
        val current = state
        if (revision != current.revision || !current.normalTickRate || !current.confirmed) return null
        val anchor = current.anchor ?: return null
        val elapsed = now - anchor.capturedAt
        if (elapsed !in 0..MAX_SAMPLE_AGE_NANOS) return null
        return Reading(anchor.gameTime + elapsed / TICK_NANOS, current.epoch, current.revision)
    }
}
