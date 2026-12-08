package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.util.CENTER_SPACE_CODEPOINT
import kr.toxicity.hud.util.parseChar
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import kotlin.test.*

class SmoothEntryShaderTest {
    private val template = listOf("void main() {", "pos.x -= 0.5 * ui.x;", "float opacity = 1;",
        "switch (id) {", "#CreateLayout", "vertexColor *= vec4(1, 1, 1, opacity);")

    @Test
    fun decoderIsOnlyInjectedForRegisteredProfilesAndPreservesOriginalShader() {
        assertSame(template, SmoothEntryShader.patchVertex(template, emptyMap()))
        val points = listOf(PixelLocation(20, -8, 0.0), PixelLocation.zero)
        val patched = SmoothEntryShader.patchVertex(template, mapOf(7 to points))
        assertTrue(patched.indexOf("void surfSmoothEntry(int profile, inout vec3 pos, inout float opacity) {") <
            patched.indexOf("void main() {"))
        assertTrue("case 7: {" in patched)
        assertTrue(patched.any { "vec3(20.0,-8.0,0.0)" in it })
        assertTrue(template.all { it in patched })
        assertFailsWith<IllegalArgumentException> { SmoothEntryShader.patchVertex(listOf("custom"), mapOf(7 to points)) }
    }

    @Test
    fun geometryGuardAcceptsOwnedTextAndRejectsForeignFontsOrVisibleDecorations() {
        val own = Key.key("hud", "smooth")
        val other = Key.key("foreign", "font")
        val space = Key.key("hud", "space")
        fun safe(component: net.kyori.adventure.text.TextComponent.Builder, width: Int = 20, x: Int = 0) =
            SmoothEntrySafety.isSafe(PixelComponent(WidthComponent(component, width), x), setOf(own), space)
        assertTrue(safe(Component.text().font(own).content("Hello").color(NamedTextColor.RED)))
        assertFalse(safe(Component.text().font(other).content("Hello")))
        assertFalse(safe(Component.text().font(own).content("Hello").decorate(TextDecoration.UNDERLINED)))
        assertFalse(safe(Component.text().font(own).content("Hello"), 800))
        assertFalse(safe(Component.text().font(own).content("Hello"), 20, -800))
        assertFalse(safe(Component.text().font(own).append(
            Component.text((CENTER_SPACE_CODEPOINT + 1000).parseChar()).font(space))))
        assertTrue(safe(Component.text().font(own).append(
            Component.text((CENTER_SPACE_CODEPOINT - 1).parseChar()).font(space)).append(Component.text("Hi"))))
    }
}
