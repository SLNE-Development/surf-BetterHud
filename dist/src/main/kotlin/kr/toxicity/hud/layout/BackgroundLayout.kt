package kr.toxicity.hud.layout

import kr.toxicity.hud.api.component.WidthComponent

//TODO replace it to proper background in the future.
class BackgroundLayout(
    val x: Int,

    val left: WidthComponent,
    val right: WidthComponent,
    val body: WidthComponent
) {
    init {
        require(body.width > 0) { "Background body must be at least one pixel wide after scaling." }
    }

    internal val leftGlyph = left.component.build()
    internal val bodyGlyph = body.component.build()
    internal val rightGlyph = right.component.build()
}
