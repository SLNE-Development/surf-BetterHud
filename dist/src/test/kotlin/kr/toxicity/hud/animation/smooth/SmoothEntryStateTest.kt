package kr.toxicity.hud.animation.smooth

import kotlin.test.*

class SmoothEntryStateTest {
    private fun reading(tick: Long, epoch: Long = 1, revision: Long = 1) =
        ClientShaderClock.Reading(tick, epoch, revision)

    @Test
    fun timestampRemainsStableAcrossUpdatesAndFinishesByClockNotRenderCount() {
        val state = SmoothEntryState(10, 1)
        assertEquals(1199, state.select(0) { reading(1198) })
        assertEquals(1199, state.select(500) { reading(1200) })
        assertEquals(1199, state.select(501) { reading(1213) })
        assertEquals(SmoothEntryState.FINISHED, state.select(502) { reading(1214) })
        assertEquals(SmoothEntryState.FINISHED, state.select(503) { error("settled state must not read clock") })
    }

    @Test
    fun staleClockOrEpochChangePermanentlyFallsBackWithoutRestartingEntry() {
        val missing = SmoothEntryState(20, 1)
        assertEquals(SmoothEntryState.LEGACY, missing.select(0) { null })
        assertEquals(SmoothEntryState.LEGACY, missing.select(1) { error("legacy must not read clock") })
        val changed = SmoothEntryState(20, 1)
        changed.select(0) { reading(100) }
        assertEquals(SmoothEntryState.LEGACY, changed.select(1) { reading(101, epoch = 2) })
        val reversed = SmoothEntryState(20, 1)
        reversed.select(0) { reading(100) }
        assertEquals(SmoothEntryState.LEGACY, reversed.select(1) { reading(99) })
    }

    @Test
    fun lateFirstRenderAndUnsafeComponentsDoNotReplayAnimations() {
        val late = SmoothEntryState(10, 1)
        assertEquals(SmoothEntryState.FINISHED, late.select(10) { error("already finished") })
        val unsafe = SmoothEntryState(10, 1)
        unsafe.select(0) { reading(100) }
        assertEquals(SmoothEntryState.LEGACY, unsafe.fallback())
        assertEquals(SmoothEntryState.LEGACY, unsafe.select(2) { error("fallback is terminal") })
    }

    @Test
    fun timestampEncodingStaysDistinctAndRecoversQuarterPixelPositions() {
        val seen = HashSet<Int>()
        for (stamp in 0 until SmoothEntryEncoding.PERIOD) {
            val advance = SmoothEntryEncoding.advance(stamp).toFloat()
            assertTrue(seen.add(SmoothEntryEncoding.marker(stamp, false)))
            assertTrue(seen.add(SmoothEntryEncoding.marker(stamp, true)))
            for (position in listOf(-768f, -300.25f, -0.25f, 0f, 0.25f, 300.25f, 768f)) {
                val encoded = advance + position
                assertEquals(stamp, SmoothEntryEncoding.decode(encoded))
                assertEquals(position, encoded - advance)
            }
        }
        assertEquals(2400, seen.size)
        assertFailsWith<IllegalArgumentException> { SmoothEntryEncoding.advance(1200) }
    }
}
