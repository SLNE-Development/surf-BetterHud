package kr.toxicity.hud.player

import kr.toxicity.hud.api.scheduler.HudTask
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class HudPlayerTaskTest {
    private class Task : HudTask {
        private var cancelled = false
        override fun isCancelled() = cancelled
        override fun cancel() { cancelled = true }
    }

    @Test
    fun ordinaryCancellationIsRestartableButCloseIsPermanent() {
        val created = mutableListOf<Task>()
        val task = HudPlayerTask { Task().also(created::add) }
        task.cancel()
        assertTrue(task.isCancelled)
        task.restart()
        assertFalse(task.isCancelled)
        assertEquals(2, created.size)
        task.close()
        task.restart()
        assertTrue(task.isCancelled)
        assertEquals(2, created.size)
        assertTrue(created.all { it.isCancelled })
    }

    @Test
    fun closingDuringRestartCancelsTheNewTaskToo() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val created = mutableListOf<Task>()
        val task = HudPlayerTask {
            if (created.isNotEmpty()) {
                entered.countDown()
                check(resume.await(5, TimeUnit.SECONDS))
            }
            Task().also(created::add)
        }
        Executors.newFixedThreadPool(2).use { pool ->
            val restart = pool.submit { task.restart() }
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                val close = pool.submit { task.close() }
                resume.countDown()
                close.get(5, TimeUnit.SECONDS)
                restart.get(5, TimeUnit.SECONDS)
            } finally {
                resume.countDown()
            }
        }
        task.restart()
        assertEquals(2, created.size)
        assertTrue(created.all { it.isCancelled })
        assertTrue(task.isCancelled)
    }
}
