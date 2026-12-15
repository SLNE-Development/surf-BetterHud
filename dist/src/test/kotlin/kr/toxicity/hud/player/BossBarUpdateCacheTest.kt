package kr.toxicity.hud.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BossBarUpdateCacheTest {
    @Test
    fun compactionCanBeReusedIndependentlyOfSuccessfulPacketDelivery() {
        val cache = BossBarUpdateCache<String, Int>()
        var calls = 0
        fun render(raw: String) = cache.compact(raw) { calls++; it.trim() }
        val component = render(" hud ")
        assertFalse(cache.isUnchanged(cache.revision(), render(" hud "), 1))
        cache.recordSent(cache.revision(), component, 1)
        assertTrue(cache.isUnchanged(cache.revision(), render(" hud "), 1))
        cache.invalidate()
        assertFalse(cache.isUnchanged(cache.revision(), render(" hud "), 1))
        assertTrue(calls == 1)
        assertTrue(render(" new ") == "new")
        assertTrue(calls == 2)
    }

    @Test
    fun firstSendIsRequiredAndIdenticalStateIsSuppressed() {
        val cache = BossBarUpdateCache<String, Int>()
        val revision = cache.revision()
        assertFalse(cache.isUnchanged(revision, "", 1))
        cache.recordSent(revision, "", 1)
        assertTrue(cache.isUnchanged(revision, "", 1))
        assertFalse(cache.isUnchanged(revision, "changed", 1))
        assertFalse(cache.isUnchanged(revision, "", 2))
    }

    @Test
    fun externalBossbarChangesAndReloadForceResend() {
        val cache = BossBarUpdateCache<String, Int>()
        val revision = cache.revision()
        cache.recordSent(revision, "hud", 1)
        cache.invalidate()
        assertFalse(cache.isUnchanged(revision, "hud", 1))
        val next = cache.revision()
        assertFalse(cache.isUnchanged(next, "hud", 1))
        cache.recordSent(next, "hud", 1)
        assertTrue(cache.isUnchanged(next, "hud", 1))
    }

    @Test
    fun invalidationDuringSendIsNotLost() {
        val cache = BossBarUpdateCache<String, Int>()
        val revision = cache.revision()
        cache.invalidate()
        cache.recordSent(revision, "hud", 1)
        assertFalse(cache.isUnchanged(cache.revision(), "hud", 1))
    }
}
