package kr.toxicity.hud.layout

import kr.toxicity.hud.api.component.WidthComponent

//TODO replace it to proper background in the future.
class BackgroundLayout(
    val x: Int,

    val left: WidthComponent,
    val right: WidthComponent,
    val body: WidthComponent
) {
    // Background glyphs are immutable after layout construction. Reuse these
    // components instead of building each segment again for each player/update.
    internal val leftGlyph = left.component.build()
    internal val bodyGlyph = body.component.build()
    internal val rightGlyph = right.component.build()
}