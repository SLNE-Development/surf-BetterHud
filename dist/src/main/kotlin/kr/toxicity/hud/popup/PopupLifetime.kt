package kr.toxicity.hud.popup

/** Expiration is terminal even while the renderer is still unlinking the iterator. */
internal class PopupLifetime(private val duration: Int) {
    private var elapsed = 0

    @Synchronized
    fun advance(): Boolean = duration <= 0 || (elapsed < duration && ++elapsed < duration)

    @Synchronized
    fun refresh(): Boolean {
        if (duration > 0 && elapsed >= duration) return false
        elapsed = 0
        return true
    }
}
