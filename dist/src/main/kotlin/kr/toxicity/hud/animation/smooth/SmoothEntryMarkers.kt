package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.util.*
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component

/** Immutable per-reload marker table, shared by every eligible popup instance. */
internal class SmoothEntryMarkers(private val key: Key) {
    private data class Pair(val start: Component, val end: Component)
    private fun marker(stamp: Int, end: Boolean): Component =
        Component.text(SmoothEntryEncoding.marker(stamp, end).parseChar()).font(key)
            .decorations(DEFAULT_TEXT_DECORATION)

    private val markers = Array(SmoothEntryEncoding.PERIOD) { stamp ->
        Pair(marker(stamp, false), marker(stamp, true))
    }

    fun wrap(component: WidthComponent, stamp: Int, moving: Component? = null): WidthComponent {
        val pair = markers[stamp]
        if (moving != null) return WidthComponent(
            Component.text().append(pair.end).append(moving).append(pair.start), component.width
        )
        return WidthComponent(Component.text().append(pair.start).append(component.component).append(pair.end),
            component.width)
    }

    fun compile(resource: GlobalResource) {
        val advances = buildJsonObject {
            for (stamp in 0 until SmoothEntryEncoding.PERIOD) {
                val advance = SmoothEntryEncoding.advance(stamp)
                addProperty(SmoothEntryEncoding.marker(stamp, false).parseChar(), advance)
                addProperty(SmoothEntryEncoding.marker(stamp, true).parseChar(), -advance)
            }
        }
        PackGenerator.addFontDefinition(resource.font + "${key.value()}.json") {
            jsonObjectOf("providers" to jsonArrayOf(jsonObjectOf("type" to "space", "advances" to advances))).toByteArray()
        }
    }
}
