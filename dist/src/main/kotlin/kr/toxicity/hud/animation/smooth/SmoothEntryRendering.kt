package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.animation.AnimationType
import kr.toxicity.hud.api.manager.ShaderManager.ShaderType
import kr.toxicity.hud.api.popup.Popup
import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.layout.LayoutGroup
import kr.toxicity.hud.layout.enums.LayoutAlign
import kr.toxicity.hud.layout.enums.LayoutOffset
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.pack.PackOverlay
import kr.toxicity.hud.popup.PopupImpl
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.util.createAdventureKey
import kr.toxicity.hud.util.info
import kr.toxicity.hud.util.warn
import java.util.TreeMap
import kotlin.math.abs

/**
 * Reload-local profile registry. The normal renderer and its discrete frames
 * are always generated. Only an explicit, bounded allowlist gets extra shaders.
 */
internal object SmoothEntryRendering {
    private const val MAX_PROFILES = 16
    internal data class Profile(val id: Int, val name: String, val points: List<PixelLocation>,
                                val delay: Int, val markers: SmoothEntryMarkers) {
        val duration get() = points.lastIndex
    }

    var enabled = false
        private set
    private var delay = 1
    private var updateInterval = 1L
    private var allowlist = emptyList<Regex>()
    private val profiles = TreeMap<Int, Profile>()
    private var markers: SmoothEntryMarkers? = null
    val hasProfiles: Boolean @Synchronized get() = profiles.isNotEmpty()

    @Synchronized
    fun reset() {
        enabled = false
        allowlist = emptyList()
        profiles.clear()
        markers = null
    }

    @Synchronized
    fun configure(yaml: YamlObject, tickSpeed: Long) {
        if (!yaml.getAsBoolean("enabled", false)) return
        allowlist = yaml["popups"]?.asArray()?.map {
            Regex(it.asString().split('*').joinToString(".*") { part -> Regex.escape(part) })
        } ?: emptyList()
        if (allowlist.isEmpty()) {
            info("Smooth entry: enabled, but the popup allowlist is empty.")
            return
        }
        if (tickSpeed !in 1..20) {
            warn("Smooth entry disabled: tick-speed must be 1..20.")
            return
        }
        val validation = runCatching {
            PackOverlay.entries.forEach {
                SmoothEntryShader.validateVertex(ShaderType.TEXT_VERTEX.lines(it.overlayName))
            }
        }
        if (validation.isFailure) {
            warn("Smooth entry disabled: ${validation.exceptionOrNull()?.message}")
            return
        }
        delay = yaml.getAsInt("presentation-delay-ticks", 1).coerceIn(0, 5)
        updateInterval = tickSpeed
        enabled = true
    }

    @Synchronized
    fun register(parent: PopupImpl, layout: LayoutGroup, index: Int): Profile? {
        if (!enabled || allowlist.none { it.matches(parent.name) }) return null
        val name = "${parent.name}/${layout.id}#$index"
        fun skip(reason: String): Profile? {
            info("Smooth entry: skipping $name ($reason).")
            return null
        }

        val points = layout.animation.location
        if (parent.frameType() != Popup.FrameType.LOCAL || layout.animation.type != AnimationType.PLAY_ONCE ||
            points.size !in 2..201) return skip("requires a local PLAY_ONCE animation with 2..201 samples")
        if (layout.align != LayoutAlign.LEFT || layout.offset != LayoutOffset.LEFT || layout.head.isNotEmpty())
            return skip("requires left/left alignment and no heads")
        if (parent.tick() !in 1..(20L / updateInterval) || parent.move.locations.size !in 1..256)
            return skip("unsupported update interval or stack size")
        if (points.any { abs(it.x.toLong()) > 1024 || abs(it.y.toLong()) > 1024 || !it.opacity.isFinite() ||
                it.opacity !in 0.0..1.0 }) return skip("animation curve out of bounds")
        if (layout.image.isEmpty() && layout.text.isEmpty()) return skip("empty layout")
        val elements = layout.image + layout.text
        if (elements.any {
                val scale = it.renderScale.scale
                it.outline != 0 || it.property != 0 || scale.x != 1.0 || scale.y != 1.0 || scale.staticScale
            }) return skip("outline, shader properties or render scaling")
        if (layout.image.any { it.stack != null || it.maxStack != null } ||
            layout.text.any { it.space < 0 }) return skip("stacked images or negative text spacing")
        if (profiles.size >= MAX_PROFILES) return skip("profile budget $MAX_PROFILES exhausted")

        val id = (name.hashCode() and Int.MAX_VALUE).coerceAtLeast(1)
        if (id in profiles) return skip("profile ID collision")
        val table = markers ?: SmoothEntryMarkers(createAdventureKey("surf_smooth_entry")).also { markers = it }
        return Profile(id, name, points.toList(), delay, table).also {
            profiles[id] = it
            info("Smooth entry: registered $name (${it.duration} ticks).")
        }
    }

    @Synchronized
    fun compile(resource: GlobalResource) {
        if (!enabled) return
        if (profiles.isNotEmpty()) checkNotNull(markers).compile(resource)
        info("Smooth entry: ${profiles.size} profiles compiled.")
    }

    @Synchronized
    fun patchVertex(lines: List<String>): List<String> =
        SmoothEntryShader.patchVertex(lines, profiles.mapValues { it.value.points })
}
