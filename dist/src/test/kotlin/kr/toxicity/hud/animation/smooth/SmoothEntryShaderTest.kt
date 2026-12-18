package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.component.LayoutComponentContainer
import kr.toxicity.hud.layout.enums.LayoutAlign
import kr.toxicity.hud.layout.enums.LayoutOffset
import kr.toxicity.hud.animation.AnimationLocation.Sample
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
        assertSame(template, SmoothEntryShader.Tables(emptyMap()).patchVertex(template))
        val points = listOf(Sample(20.0, -8.0, 0.0), Sample(0.0, 0.0, 1.0))
        val patched = SmoothEntryShader.Tables(mapOf(7 to points)).patchVertex(template)
        assertTrue(patched.indexOf("void surfSmoothEntry(int profile, inout vec3 pos, inout float opacity) {") <
            patched.indexOf("void main() {"))
        assertTrue(patched.none { "switch (profile)" in it })
        assertTrue(patched.none { "snapX" in it })
        assertTrue(patched.any { "vec4(20.0,-8.0,0.0,0.0)" in it })
        assertTrue(template.all { it in patched })
        assertFailsWith<IllegalArgumentException> { SmoothEntryShader.Tables(mapOf(7 to points)).patchVertex(listOf("custom")) }
    }

    @Test
    fun tiledBackgroundsShareKnotsButKeepTheirOwnPixelAlignment() {
        val points = listOf(Sample(0.255, 0.125, 0.5), Sample(0.0, 0.0, 1.0))
        val tables = SmoothEntryShader.Tables(mapOf(7 to points, 8 to points, 9 to points),
            pixelAlignedX = setOf(7, 9))
        assertNotEquals(tables.index(7), tables.index(8))
        assertEquals(tables.index(7), tables.index(9))
        val shader = tables.patchVertex(template).joinToString("\n")
        assertContains(shader, "const vec4 knots[2]")
        assertContains(shader, "ivec4(-1,1,0,0),ivec4(0,1,0,0)")
        assertContains(shader, "if (snapX) entry.x = ~entry.x;")
        assertContains(shader, "curve.x = floor(curve.x * pixelsPerUnit + 0.5) / pixelsPerUnit;")
    }

    @Test
    fun markersPreserveTheOriginalComponentAndLogicalWidth() {
        val key = Key.key("hud", "offsets")
        val own = Key.key("hud", "smooth")
        val text = Component.text("Hello", NamedTextColor.GOLD).font(own)
        val component = WidthComponent(Component.text().append(text), 20)
        val original = component.component.build()
        val markers = SmoothEntryMarkers(key)
        val first = markers.wrap(component, 7)
        val second = markers.wrap(component, 7)
        assertEquals(20, first.width)
        assertEquals(original, component.component.build())
        assertEquals(first.component.build(), second.component.build())
        val parts = first.component.build().children()
        assertEquals(3, parts.size)
        assertEquals(key, parts.first().font())
        assertEquals(key, parts.last().font())
        assertEquals(original, parts[1])
        for (marker in listOf(parts.first(), parts.last())) {
            TextDecoration.entries.forEach {
                assertEquals(TextDecoration.State.FALSE, marker.decoration(it))
            }
        }
    }

    @Test
    fun safetyCheckUsesTheSameAlignedPositionAsTheDiscreteLayout() {
        val own = Key.key("hud", "smooth")
        val space = Key.key("hud", "space")
        val component = PixelComponent(WidthComponent(Component.text().font(own).content("Hi"), 20), 0)
        val renderers = listOf<(Long) -> PixelComponent>({ component })
        fun checked(offset: LayoutOffset, align: LayoutAlign) =
            LayoutComponentContainer(offset, align, 1600).appendRenderedChecked(renderers, 0) { value, x ->
                SmoothEntrySafety.isSafe(value, setOf(own), space, x)
            }
        assertTrue(checked(LayoutOffset.CENTER, LayoutAlign.CENTER))
        assertTrue(checked(LayoutOffset.RIGHT, LayoutAlign.RIGHT))
        assertFalse(checked(LayoutOffset.LEFT, LayoutAlign.RIGHT))
        assertFalse(checked(LayoutOffset.CENTER, LayoutAlign.LEFT))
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
