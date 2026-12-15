package kr.toxicity.hud.animation.smooth

import kotlin.test.*

class ShaderAnimationTimeTest {
    @Test
    fun shaderAndServerAgreeAcrossTheWorldClockRollover() {
        val codec = ShaderAnimationTime(240, 200)
        val stamp = codec.stamp(23998, 23998, 4)
        assertEquals(238, stamp)
        assertEquals(0.25, codec.progress(23999.0, stamp, 4))
        assertEquals(0.5, codec.progress(0.0, stamp, 4))
        assertEquals(0.625, codec.progress(0.5, stamp, 4))
        assertEquals(1.0, codec.progress(2.0, stamp, 4))
    }

    @Test
    fun futureStartAndSettledFramesHaveStableMeaning() {
        val codec = ShaderAnimationTime(400, 200)
        val stamp = codec.stamp(400, 398, 10)
        assertEquals(0.0, codec.progress(398.5, stamp, 10))
        assertEquals(0.25, codec.progress(402.5, stamp, 10))
        val settled = codec.stamp(400, 410, 10)
        assertEquals(400, settled)
        for (tick in listOf(0.0, 399.5, 800.0, 23999.75))
            assertEquals(1.0, codec.progress(tick, settled, 10))
    }

    @Test
    fun unsupportedPeriodsAndDurationsFailExplicitly() {
        assertFailsWith<IllegalArgumentException> { ShaderAnimationTime(256, 200) }
        val codec = ShaderAnimationTime(240, 200)
        assertFailsWith<IllegalArgumentException> { codec.stamp(100, 90, 10) }
        assertFailsWith<IllegalArgumentException> { codec.stamp(100, 100, 201) }
    }
}
