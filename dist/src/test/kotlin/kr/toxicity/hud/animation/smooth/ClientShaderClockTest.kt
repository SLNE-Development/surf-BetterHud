package kr.toxicity.hud.animation.smooth

import kotlin.test.*

class ClientShaderClockTest {
    private val second = 1_000_000_000L

    @Test
    fun requiresTwoConsistentSamplesAndInterpolatesBetweenExistingPackets() {
        val clock = ClientShaderClock()
        assertEquals(ClientShaderClock.Change.NONE, clock.observeTime(1, 1000, 0))
        assertNull(clock.read(1, 100_000_000))
        assertEquals(ClientShaderClock.Change.READY, clock.observeTime(1, 1020, second))
        assertEquals(1025L, assertNotNull(clock.read(1, second + 250_000_000)).gameTime)
        assertNull(clock.read(1, 3 * second))
    }

    @Test
    fun largeCorrectionAndWorldChangeInvalidateTheEpoch() {
        val clock = ClientShaderClock()
        clock.observeTime(1, 1000, 0)
        clock.observeTime(1, 1020, second)
        val old = assertNotNull(clock.read(1, second))
        assertEquals(ClientShaderClock.Change.INVALIDATED, clock.observeTime(1, 1100, 2 * second))
        assertNull(clock.read(1, 2 * second))
        clock.observeTime(1, 1120, 3 * second)
        val next = assertNotNull(clock.read(1, 3 * second))
        assertTrue(next.epoch > old.epoch)
        assertEquals(ClientShaderClock.Change.INVALIDATED, clock.invalidate(1))
        assertNull(clock.read(1, 3 * second))
        clock.observeTime(1, 50, 4 * second)
        assertNull(clock.read(1, 4 * second))
        clock.observeTime(1, 70, 5 * second)
        assertTrue(assertNotNull(clock.read(1, 5 * second)).epoch > next.epoch)
    }

    @Test
    fun nonstandardRateOrFreezeBlocksInterpolationUntilReconfirmed() {
        val clock = ClientShaderClock()
        clock.observeTime(1, 100, 0)
        clock.observeTime(1, 120, second)
        assertEquals(ClientShaderClock.Change.INVALIDATED, clock.observeTickRate(1, 40f, false))
        clock.observeTime(1, 160, 2 * second)
        clock.observeTime(1, 200, 3 * second)
        assertNull(clock.read(1, 3 * second))
        clock.observeTickRate(1, 20f, true)
        clock.observeTime(1, 200, 4 * second)
        assertNull(clock.read(1, 4 * second))
        clock.observeTickRate(1, 20f, false)
        clock.observeTime(1, 220, 5 * second)
        assertNull(clock.read(1, 5 * second))
        assertEquals(ClientShaderClock.Change.READY, clock.observeTime(1, 240, 6 * second))
    }

    @Test
    fun outdatedConfigAndDuplicatePacketsCannotRevalidateAClock() {
        val clock = ClientShaderClock()
        clock.observeTime(1, 100, 0)
        clock.observeTime(1, 100, 10_000_000)
        assertNull(clock.read(1, 10_000_000))
        clock.observeTime(1, 120, second)
        assertNotNull(clock.read(1, second))
        clock.observeTime(2, 140, 2 * second)
        clock.observeTime(1, 160, 3 * second)
        assertNull(clock.read(1, 3 * second))
        assertNull(clock.read(2, 3 * second))
        clock.observeTime(2, 160, 3 * second)
        assertEquals(160L, assertNotNull(clock.read(2, 3 * second)).gameTime)
    }
}
