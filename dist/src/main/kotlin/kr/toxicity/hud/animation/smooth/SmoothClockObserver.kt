package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.player.HudPlayerImpl
import kr.toxicity.hud.util.info
import kr.toxicity.hud.util.warn
import org.jetbrains.annotations.ApiStatus

/**
 * Internal bridge for the separately compiled Bukkit NMS adapters.
 * No global player map; the clock is owned by the exact HudPlayer session.
 */
@ApiStatus.Internal
object SmoothClockObserver {
    private data class Settings(val enabled: Boolean, val diagnostics: Boolean, val revision: Long)
    @Volatile private var settings = Settings(false, false, 0)
    val enabled: Boolean get() = settings.enabled

    @Synchronized
    internal fun disable() {
        settings = Settings(false, false, settings.revision + 1)
    }

    @Synchronized
    internal fun configure(yaml: YamlObject) {
        settings = Settings(
            yaml.getAsBoolean("observe-client-clock", false) || SmoothEntryRendering.enabled,
            yaml.getAsBoolean("clock-diagnostics", false),
            settings.revision + 1
        )
    }

    /** A clock observer must never prevent an unrelated packet from being sent. */
    @Synchronized
    fun observerFailed(failure: Throwable) {
        if (!settings.enabled) return
        disable()
        runCatching {
            warn("Smooth clock observer disabled after ${failure.javaClass.simpleName}: ${failure.message}")
        }
    }

    fun observeTime(player: HudPlayer, gameTime: Long) {
        val current = settings
        if (!current.enabled) return
        val clock = (player as? HudPlayerImpl)?.shaderClock ?: return
        val change = clock.observeTime(current.revision, gameTime)
        if (current.diagnostics && change != ClientShaderClock.Change.NONE)
            report(current, player, change, "time packet gameTime=$gameTime")
    }

    fun observeTickRate(player: HudPlayer, tickRate: Float, frozen: Boolean) {
        val current = settings
        if (!current.enabled) return
        val clock = (player as? HudPlayerImpl)?.shaderClock ?: return
        val change = clock.observeTickRate(current.revision, tickRate, frozen)
        if (current.diagnostics && change != ClientShaderClock.Change.NONE)
            report(current, player, change, "tick rate=$tickRate frozen=$frozen")
    }

    fun invalidate(player: HudPlayer) {
        val current = settings
        if (!current.enabled) return
        val clock = (player as? HudPlayerImpl)?.shaderClock ?: return
        report(current, player, clock.invalidate(current.revision), "client world/configuration changed")
    }

    internal fun read(player: HudPlayer): ClientShaderClock.Reading? {
        val current = settings
        if (!current.enabled) return null
        return (player as? HudPlayerImpl)?.shaderClock?.read(current.revision)
    }

    private fun report(current: Settings, player: HudPlayer, change: ClientShaderClock.Change, reason: String) {
        if (!current.diagnostics || change == ClientShaderClock.Change.NONE || settings !== current) return
        // Never call a Bukkit entity API from the packet thread. This local ID
        // identifies the connection/session in diagnostics without a global map.
        val session = Integer.toHexString(System.identityHashCode(player))
        info("Smooth clock: session $session ${change.name.lowercase(java.util.Locale.ROOT)} ($reason).")
    }
}
