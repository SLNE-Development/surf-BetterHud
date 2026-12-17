package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.animation.smooth.SmoothProgressShader
import java.io.File
import kotlin.test.*

class HudShaderPassTest {
    private val directory = File("../common-resources/shaders/betterhud_26_3")

    @Test
    fun hudDefinitionsAndLayoutAreScopedButWorldLightingAndMainStayOutside() {
        val source = SmoothProgressShader.vertex(directory.resolve("text.vsh").readLines(), 5)
        val vertex = HudShaderPass.vertex(source).map(String::trim)
        val functions = vertex.indexOf("#ifdef SURF_HUD_PASS")
        val main = vertex.indexOf("void main() {")
        val body = vertex.lastIndexOf("#ifdef SURF_HUD_PASS")
        val world = vertex.lastIndexOf("#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)")
        assertTrue(functions >= 0 && functions < main && main < body && body < world)
        assertTrue(vertex.subList(functions, main).any { it.startsWith("void surfProgress(") })
        assertEquals("#endif", vertex[main - 1])
        assertContains(vertex.subList(main, body), "applyColor = 0;")
        assertContains(vertex.subList(main, body), "vertexColor = Color;")
        assertContains(vertex.subList(body, world), "#CreateLayout")
        assertEquals("#endif", vertex[world - 1])
        assertEquals("vertexColor *= sample_lightmap(Sampler2, UV2);", vertex[world + 1])
    }

    @Test
    fun onlyProgressDiscardIsScopedInFragment() {
        val source = SmoothProgressShader.fragment(directory.resolve("text.fsh").readLines())
        val fragment = HudShaderPass.fragment(source)
        val discard = fragment.indexOf("if (applyColor > 0.0) discard;")
        assertEquals("#ifdef SURF_HUD_PASS", fragment[discard - 1])
        assertEquals("#endif", fragment[discard + 1])
        assertTrue(fragment.indexOfFirst { "executeAlphaOnlyPhase" in it } > discard + 1)
    }

    @Test
    fun unknownVertexTemplateKeepsItsOriginalScope() {
        val custom = listOf("void main() {", "}")
        assertSame(custom, HudShaderPass.vertex(custom))
    }
}
