package kr.toxicity.hud.player

import java.util.concurrent.atomic.AtomicInteger

/** Per-player single-flight update gate. Contending callers never wait for the renderer. */
internal class UpdateCoalescer(private val update: () -> Unit) {
    private val state = AtomicInteger(IDLE)

    val isClosed: Boolean get() = state.get() == CLOSED

    fun request() {
        if (!acquire()) return
        do {
            if (isClosed) return
            try {
                update()
            } catch (failure: Throwable) {
                // A failed render must not strand the gate. The next request can retry.
                // Discard pending work on failure, but never reopen a closed player.
                state.getAndUpdate { if (it == CLOSED) CLOSED else IDLE }
                throw failure
            }
        } while (complete())
    }

    private fun acquire(): Boolean {
        while (true) {
            when (state.get()) {
                IDLE -> if (state.compareAndSet(IDLE, RUNNING)) return true
                RUNNING -> if (state.compareAndSet(RUNNING, PENDING)) return false
                PENDING, CLOSED -> return false
            }
        }
    }

    private fun complete(): Boolean {
        while (true) {
            when (state.get()) {
                RUNNING -> if (state.compareAndSet(RUNNING, IDLE)) return false
                PENDING -> if (state.compareAndSet(PENDING, RUNNING)) return true
                CLOSED -> return false
            }
        }
    }

    /** Prevent further renders and discard pending requests. A running render may finish. */
    fun close() {
        state.set(CLOSED)
    }

    private companion object {
        const val IDLE = 0
        const val RUNNING = 1
        const val PENDING = 2
        const val CLOSED = 3
    }
}
