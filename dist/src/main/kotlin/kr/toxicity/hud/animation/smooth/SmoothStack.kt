package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.location.LocationGroup
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import kotlin.math.roundToInt

/** A one-axis stack with a common GUI anchor. Coordinates are pixels relative to the target slot. */
internal class SmoothStack private constructor(
    private val slots: List<Int>,
    val horizontal: Boolean,
    val ticks: Int,
    val colors: List<Int>
) {
    companion object {
        fun create(locations: List<LocationGroup>, ticks: Int, colors: List<Int>): SmoothStack? {
            if (locations.size < 2 || ticks !in 1..20 || colors.size !in 1..256) return null
            val base = locations.first()
            if (locations.any { it.gui != base.gui || it.pixel.opacity != base.pixel.opacity }) return null
            val horizontal = locations.all { it.pixel.y == base.pixel.y }
            if (!horizontal && locations.any { it.pixel.x != base.pixel.x }) return null
            val slots = locations.map { if (horizontal) it.pixel.x else it.pixel.y }
            if (slots.max().toLong() - slots.min() !in 1L..127L) return null
            return SmoothStack(slots, horizontal, ticks, colors)
        }
    }

    /** Owned by the popup instance and retained across slot mapper replacements. */
    inner class Motion {
        private var slot = -1
        private var start = 0L
        private var delta = 0
        private var entryAge = 0
        val stamp get() = (start % SmoothEntryEncoding.PERIOD).toInt()
        val payload get() = (entryAge shl 16) or ((delta + 128) shl 8)

        fun update(target: Int, now: Long, delay: Int, entryStart: Long, duration: Int): Boolean {
            if (slot < 0) slot = target
            if (slot != target) {
                val next = now + delay
                val remaining = 1.0 - ((next - start).toDouble() / ticks).coerceIn(0.0, 1.0)
                delta = (slots[slot] - slots[target] + delta * remaining).roundToInt()
                slot = target
                start = next
                entryAge = (start - entryStart).coerceIn(0, duration.toLong()).toInt()
            }
            return delta != 0 && now - start < ticks + SmoothEntryState.SETTLE_GRACE
        }
    }

    /** Only explicit colors need rewriting. Unknown colors keep the normal entry and skip motion. */
    fun encode(component: Component, payload: Int): Component? {
        fun visit(node: Component, root: Boolean): Component? {
            val color = node.color()?.value() ?: if (root) 0xffffff else null
            val result = if (color == null) node else {
                val index = colors.indexOf(color)
                if (index < 0) return null
                node.color(TextColor.color(payload or index))
            }
            if (node.children().isEmpty()) return result
            return result.children(node.children().map { visit(it, false) ?: return null })
        }
        return visit(component, true)
    }
}
