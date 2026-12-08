package kr.toxicity.hud.popup

import kr.toxicity.hud.api.popup.PopupUpdater
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class PopupKeyRegistryTest {
    private class Updater : PopupUpdater {
        val active = AtomicBoolean(true)
        val updates = AtomicInteger()
        override fun update(): Boolean {
            if (!active.get()) return false
            updates.incrementAndGet()
            return active.get()
        }
        override fun remove() { active.set(false) }
        override fun getIndex() = -1
        override fun setIndex(index: Int) {}
    }

    @Test
    fun onlyOneConcurrentShowCanClaimTheKeyBeforeAttaching() {
        val keys = ConcurrentHashMap<Any, PopupUpdater>()
        val start = CountDownLatch(1)
        val attachments = AtomicInteger()
        Executors.newFixedThreadPool(8).use { pool ->
            val tasks = List(64) {
                pool.submit {
                    assertTrue(start.await(5, TimeUnit.SECONDS))
                    if (PopupKeyRegistry.claim(keys, "same", Updater())) attachments.incrementAndGet()
                }
            }
            start.countDown()
            tasks.forEach { it.get(5, TimeUnit.SECONDS) }
        }
        assertEquals(1, attachments.get())
        assertEquals(1, keys.size)
        assertEquals(63, (keys.getValue("same") as Updater).updates.get())
    }

    @Test
    fun expiredOwnerCannotPreventReplacement() {
        val keys = ConcurrentHashMap<Any, PopupUpdater>()
        val previous = Updater()
        val replacement = Updater()
        assertTrue(PopupKeyRegistry.claim(keys, "same", previous))
        previous.remove()
        assertTrue(PopupKeyRegistry.claim(keys, "same", replacement))
        assertSame(replacement, keys["same"])
        assertFalse(keys.remove("same", previous))
        assertTrue(PopupKeyRegistry.refresh(keys, "same"))
        assertEquals(1, replacement.updates.get())
    }
}
