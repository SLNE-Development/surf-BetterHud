package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.location.GuiLocation
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.shader.RenderScale
import kotlin.test.*

class ShaderLayoutTableTest {
    private val template = listOf("switch (id) {", "#CreateLayout", "}")
    private val scale = RenderScale(PixelLocation(2, 3, 1.0), RenderScale.Scale(1.0, 1.0, false))
    private val layout = HudShader(GuiLocation(50.0, 25.0), scale, -1, 0, 0.5, 2)

    @Test
    fun repeatedStylesKeepDistinctAnimationAndProgressIds() {
        val layouts = listOf(layout.copy(smoothEntry = 42), layout.copy(smoothEntry = 7, progressCenter = 0))
        val source = ShaderLayoutTable.patch(template, layouts).joinToString("\n")
        assertContains(source, "surfStyles[1] = vec4[](vec4(50.0,25.0,-1.0,0.5))")
        assertContains(source, "ivec4(0,2,42,(-2147483647-1)),ivec4(0,2,7,0)")
        assertEquals(1, source.split("surfSmoothEntry(").size - 1)
        assertContains(source, "surfProgress(pos.x, float(surfLayout.w))")
        assertFalse("switch" in source)
    }

    @Test
    fun staticScaleAndOptionalFunctionsRemainConditional() {
        val scaled = layout.copy(renderScale = RenderScale(scale.relativeOffset, RenderScale.Scale(2.0, 1.0, true)))
        val lines = ShaderLayoutTable.patch(template, listOf(layout, scaled))
        assertTrue("if (id == 2) {" in lines)
        assertTrue(lines.any { "2.0 * uiScreen.x" in it })
        assertTrue(lines.none { "surfSmoothEntry" in it || "surfProgress" in it })
        assertSame(template, ShaderLayoutTable.patch(template, emptyList()))
        val custom = listOf("#CreateLayout")
        assertSame(custom, ShaderLayoutTable.patch(custom, listOf(layout)))
    }
}
