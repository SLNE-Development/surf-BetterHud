package kr.toxicity.hud.component

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.util.CENTER_SPACE_CODEPOINT
import kr.toxicity.hud.util.parseChar
import net.kyori.adventure.text.Component

/** Builds the same component tree as WidthComponent.plus without a record per append. */
internal class WidthComponentAccumulator(initial: WidthComponent) {
    private val builder = initial.component
    private var width = initial.width

    fun append(other: WidthComponent) {
        if (other.component.content().isEmpty() && other.component.children().isEmpty()) return
        builder.append(other.component)
        width += other.width
    }

    fun appendSpace(space: Int) {
        builder.append(Component.text((CENTER_SPACE_CODEPOINT + space).parseChar()))
        width += space
    }

    fun build() = WidthComponent(builder, width)
}
