package kr.toxicity.hud.component

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.layout.enums.LayoutAlign
import kr.toxicity.hud.layout.enums.LayoutOffset
import kr.toxicity.hud.util.EMPTY_WIDTH_COMPONENT
import kr.toxicity.hud.util.toSpaceComponent

class LayoutComponentContainer(
    private val offset: LayoutOffset,
    private val align: LayoutAlign,
    private val max: Int
) {
    private var comp = EMPTY_WIDTH_COMPONENT

    private val origin = when (offset) {
        LayoutOffset.LEFT -> 0
        LayoutOffset.CENTER -> -max / 2
        LayoutOffset.RIGHT -> -max
    }

    private fun alignment(width: Int) = when (align) {
        LayoutAlign.LEFT -> 0
        LayoutAlign.CENTER -> (max - width) / 2
        LayoutAlign.RIGHT -> max - width
    }

    private fun append(other: PixelComponent, move: Int = alignment(other.component.width)) {
        comp += (other.pixel + move).toSpaceComponent() + other.component + (-other.pixel - other.component.width - move).toSpaceComponent()
    }

    fun append(others: List<PixelComponent>): LayoutComponentContainer {
        others.forEach {
            append(it)
        }
        return this
    }

    internal fun appendRendered(renderers: List<(Long) -> PixelComponent>, frame: Long): LayoutComponentContainer {
        for (renderer in renderers) {
            append(renderer(frame))
        }
        return this
    }

    /** Validate smooth-only geometry/fonts before publishing an addressed layout. */
    internal fun appendRenderedChecked(renderers: List<(Long) -> PixelComponent>, frame: Long,
                                       check: (PixelComponent, Long) -> Boolean): Boolean {
        for (renderer in renderers) {
            val component = renderer(frame)
            val move = alignment(component.component.width)
            if (!check(component, component.pixel.toLong() + origin + move)) return false
            append(component, move)
        }
        return true
    }

    fun build(): WidthComponent = origin.toSpaceComponent() + comp
}
