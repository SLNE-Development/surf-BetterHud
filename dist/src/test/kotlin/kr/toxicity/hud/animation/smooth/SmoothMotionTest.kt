package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.animation.AnimationLocation
import kr.toxicity.hud.animation.AnimationType
import kr.toxicity.hud.equation.EquationTriple
import kr.toxicity.hud.equation.TEquation
import kr.toxicity.hud.location.GuiLocation
import kr.toxicity.hud.location.LocationGroup
import kr.toxicity.hud.location.PixelLocation
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import kotlin.test.*

class SmoothMotionTest {
    private val slots = (0..2).map { LocationGroup(GuiLocation(0.0, 0.0), PixelLocation(0, -34 * it, 1.0)) }
    private val stack = checkNotNull(SmoothStack.create(slots, 5, listOf(0xffffff, 0x86efac)))
    private fun reading(tick: Long, epoch: Long = 1) = ClientShaderClock.Reading(tick, epoch, 1)

    @Test
    fun retargetsFromDisplayedPositionAndKeepsEntryAgeAcrossWrap() {
        val state = SmoothEntryState(59, 1, stack)
        assertEquals(1198, state.select(0, 0) { reading(23997) })
        assertNull(state.moving)
        assertEquals(1198, state.select(1, 1) { reading(23999) })
        assertEquals(0, state.moving!!.stamp)
        assertEquals((2 shl 16) or (162 shl 8), state.moving!!.payload)
        state.select(2, 2) { reading(24001) }
        assertEquals((4 shl 16) or (182 shl 8), state.moving!!.payload)
        assertEquals(1198, state.select(3, 2) { reading(24012) })
        assertNull(state.moving)
        assertEquals(SmoothEntryState.FINISHED, state.select(4, 2) { reading(24070) })
        state.select(5, 0) { reading(24072) }
        assertEquals(59, state.moving!!.payload ushr 16)
        assertEquals(SmoothEntryState.LEGACY, state.select(6, 1) { reading(24073, 2) })
    }

    @Test
    fun stackEncodingIsLosslessForKnownTintsAndRejectsUnsupportedGeometry() {
        val color = TextColor.color(0x86efac)
        val node = Component.text("test", color)
        assertEquals(0x032201, stack.encode(node, 0x032200)?.color()?.value())
        assertEquals(color, node.color())
        assertNull(stack.encode(Component.text("custom", TextColor.color(123)), 0))
        assertNull(SmoothStack.create(slots, 0, listOf(0xffffff)))
        assertNull(SmoothStack.create(slots + slots[0].copy(pixel = PixelLocation(2, 10, 1.0)), 4, listOf(0xffffff)))
    }

    @Test
    fun progressIsPerPlayerBoundedRetargetableAndSettlesWithoutReplay() {
        val first = SmoothProgress(5, 1)
        val second = SmoothProgress(5, 1)
        assertEquals(0x0000f0, first.sample(-1.0, reading(23998)))
        assertEquals(0xfffff0, second.sample(2.0, reading(23998)))
        assertEquals(0x00ff00, first.sample(1.0, reading(23999)))
        assertEquals(0x00ff00, first.sample(1.0, reading(24000)))
        assertEquals(0x660002, first.sample(0.0, reading(24001)))
        assertEquals(0x0000f0, first.sample(0.0, reading(24012)))
        assertEquals(0x0000f0, first.sample(0.0, reading(24242)))
        assertEquals(0x8080f0, second.sample(0.5, reading(24002, 2)))
        first.reset()
        assertEquals(0xfffff0, first.sample(1.0, reading(24243)))
    }

    @Test
    fun slowEntryUsesFractionalSamplesBeforeRoundingForLegacy() {
        val animation = AnimationLocation(AnimationType.PLAY_ONCE, 13,
            EquationTriple(TEquation.zero, TEquation("6-t/2"), TEquation.one))
        assertEquals(5.5, animation.samples()[1].y)
        assertEquals(6, animation.location[1].y)
        assertEquals(0.0, animation.samples().last().y)
    }

    @Test
    fun allBundledOverlaysSupportSharedEntriesStacksAndProgress() {
        val root = java.io.File("../common-resources/shaders")
        val overlays = root.listFiles()!!.filter { it.isDirectory }
        assertEquals(5, overlays.size)
        val curve = listOf(AnimationLocation.Sample(0.0, 5.5, 0.0), AnimationLocation.Sample(0.0, 0.0, 1.0))
        for (dir in overlays) {
            val shared = kr.toxicity.hud.pack.optimization.SharedGlyphAddress
            val lines = shared.patchVertex(dir.resolve("text.vsh").readLines(),
                listOf(kr.toxicity.hud.pack.optimization.SharedGlyphAddress.Placement(1, 1, 0)))
            val entry = SmoothEntryShader.patchVertex(lines, mapOf(2 to curve, 3 to curve), mapOf(2 to stack))
            val vertex = SmoothProgressShader.vertex(entry, 5)
            val fragment = SmoothProgressShader.fragment(dir.resolve("text.fsh").readLines())
            assertEquals(1, vertex.count { "vec3(0.0,5.5,0.0)" in it })
            assertTrue(vertex.any { "surfSharedOffset" in it })
            assertTrue(vertex.any { "if (address < 0.0)" in it })
            assertTrue(fragment.any { "if (applyColor > 0.0) discard;" in it })
        }
    }
}
