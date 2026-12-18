package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.animation.AnimationType
import kr.toxicity.hud.api.manager.ShaderManager.ShaderType
import kr.toxicity.hud.api.popup.Popup
import kr.toxicity.hud.api.yaml.YamlObject
import kr.toxicity.hud.layout.LayoutGroup
import kr.toxicity.hud.animation.AnimationLocation.Sample
import kr.toxicity.hud.pack.PackOverlay
import kr.toxicity.hud.popup.PopupImpl
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.util.createAdventureKey
import kr.toxicity.hud.util.info
import kr.toxicity.hud.util.warn
import java.util.TreeMap
import kotlin.math.abs

/** Exclusions match whole IDs. Only an asterisk has wildcard semantics. */
internal class SmoothExclusions(yaml: YamlObject? = null) {
    private fun patterns(yaml: YamlObject?, key: String) = yaml?.get(key)?.asArray()?.map {
        Regex(it.asString().split('*').joinToString(".*") { part -> Regex.escape(part) })
    }.orEmpty()

    private val popups = patterns(yaml, "excluded-popups")
    private val images = patterns(yaml, "excluded-progress-images")

    fun popup(name: String) = popups.any { it.matches(name) }
    fun progress(name: String) = images.any { it.matches(name) }
}

/** Reload-local shader profiles for eligible layouts. Discrete frames remain available for fallback. */
internal object SmoothEntryRendering {
    internal data class Profile(val id: Int, val name: String, val points: List<Sample>,
                                val delay: Int, val diagnostics: Boolean, val markers: SmoothEntryMarkers,
                                val stack: SmoothStack?, val pixelAlignedX: Boolean = false) {
        val duration get() = points.lastIndex
    }

    var enabled = false
        private set
    private var stackTicks = 0
    private var delay = 1
    private var diagnostics = false
    private var exclusions = SmoothExclusions()
    private val profiles = TreeMap<Int, Profile>()
    private var markers: SmoothEntryMarkers? = null
    var progressTicks = 5
        private set
    val presentationDelay get() = delay

    fun animatesProgress(name: String) = enabled && !exclusions.progress(name)

    @Synchronized
    fun reset() {
        enabled = false
        exclusions = SmoothExclusions()
        profiles.clear()
        markers = null
    }

    @Synchronized
    fun configure(yaml: YamlObject) {
        if (!yaml.getAsBoolean("enabled", true)) return
        if (yaml["popups"] != null || yaml["progress-images"] != null) {
            warn("Smooth animations: ignoring old allowlists 'popups' and 'progress-images'. " +
                "Use 'excluded-popups' and 'excluded-progress-images' to opt out and rebuild the pack.")
        }
        exclusions = SmoothExclusions(yaml)
        progressTicks = yaml.getAsInt("progress-duration-ticks", 5).coerceIn(1, 20)
        val validation = runCatching {
            PackOverlay.entries.forEach {
                SmoothEntryShader.validateVertex(ShaderType.TEXT_VERTEX.lines(it.overlayName))
            }
        }
        if (validation.isFailure) {
            warn("Smooth entry disabled: ${validation.exceptionOrNull()?.message}")
            return
        }
        stackTicks = yaml.getAsInt("stack-duration-ticks", 5).coerceIn(0, 20)
        delay = yaml.getAsInt("presentation-delay-ticks", 1).coerceIn(0, 5)
        diagnostics = yaml.getAsBoolean("entry-diagnostics", false)
        enabled = true
    }

    @Synchronized
    fun register(parent: PopupImpl, layout: LayoutGroup, index: Int): Profile? {
        if (!enabled || exclusions.popup(parent.name)) return null
        val name = "${parent.name}/${layout.id}#$index"
        fun skip(reason: String): Profile? {
            info("Smooth entry: skipping $name ($reason).")
            return null
        }

        val locations = layout.animation.location
        if (parent.frameType() != Popup.FrameType.LOCAL || layout.animation.type != AnimationType.PLAY_ONCE ||
            locations.size !in 2..201) return skip("requires a local PLAY_ONCE animation with 2..201 samples")
        if (layout.head.isNotEmpty()) return skip("player heads")
        if (parent.tick() !in 1..20 || parent.move.locations.size !in 1..256)
            return skip("unsupported update interval or stack size")
        val points = layout.animation.samples()
        if (points.any { !it.x.isFinite() || !it.y.isFinite() || abs(it.x) > 1024 || abs(it.y) > 1024 || !it.opacity.isFinite() ||
                it.opacity !in 0.0..1.0 }) return skip("animation curve out of bounds")
        if (layout.image.isEmpty() && layout.text.isEmpty()) return skip("empty layout")
        val elements = layout.image + layout.text
        if (elements.any {
                val scale = it.renderScale.scale
                it.property != 0 || scale.x != 1.0 || scale.y != 1.0 || scale.staticScale
            }) return skip("shader properties or render scaling")
        if (layout.image.any { it.stack != null || it.maxStack != null } ||
            layout.text.any { it.space < 0 }) return skip("stacked images or negative text spacing")

        val id = (name.hashCode() and Int.MAX_VALUE).coerceAtLeast(1)
        if (id in profiles) return skip("profile ID collision")
        val table = markers ?: SmoothEntryMarkers(createAdventureKey("surf_smooth_entry")).also { markers = it }
        val colors = (listOf(0xffffff) + layout.image.map { it.color.value() } + layout.text.map { it.color.value() }).distinct()
        // Shadow vertices have their own tint and cannot carry the stack RGB payload.
        val stack = if (elements.any { it.outline != 0 }) null
            else SmoothStack.create(parent.move.locations, stackTicks, colors)
        val pixelAlignedX = layout.text.any { it.background.source != null }
        return Profile(id, name, points, delay, diagnostics, table, stack, pixelAlignedX).also {
            profiles[id] = it
            info("Smooth entry: registered $name (${it.duration} ticks, stack=${stack != null}).")
        }
    }

    @Synchronized
    fun compile(resource: GlobalResource) {
        if (!enabled) return
        if (profiles.isNotEmpty()) checkNotNull(markers).compile(resource)
        info("Smooth entry: ${profiles.size} profiles compiled.")
    }

    @Synchronized
    fun shaderTables() =
        SmoothEntryShader.Tables(profiles.mapValues { it.value.points },
            profiles.values.mapNotNull { profile -> profile.stack?.let { profile.id to it } }.toMap(),
            profiles.values.filter { it.pixelAlignedX }.mapTo(mutableSetOf()) { it.id })
}
