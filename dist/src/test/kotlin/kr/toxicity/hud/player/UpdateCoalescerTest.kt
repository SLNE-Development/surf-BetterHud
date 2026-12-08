package kr.toxicity.hud.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UpdateCoalescerTest {
    @Test
    fun concurrentRequestsReturnWithoutWaitingAndCoalesceEachBurst() {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val releaseSecond = CountDownLatch(1)
        val renders = AtomicInteger()
        val active = AtomicInteger()
        val coalescer = UpdateCoalescer {
            assertEquals(1, active.incrementAndGet())
            try {
                when (renders.incrementAndGet()) {
                    1 -> {
                        firstStarted.countDown()
                        assertTrue(releaseFirst.await(5, TimeUnit.SECONDS))
                    }
                    2 -> {
                        secondStarted.countDown()
                        assertTrue(releaseSecond.await(5, TimeUnit.SECONDS))
                    }
                }
            } finally {
                active.decrementAndGet()
            }
        }
        val executor = Executors.newFixedThreadPool(8)
        try {
            val first = executor.submit { coalescer.request() }
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS))
            List(100) { executor.submit { coalescer.request() } }
                .forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals(1, renders.get())
            releaseFirst.countDown()
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS))
            List(100) { executor.submit { coalescer.request() } }
                .forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals(2, renders.get())
            releaseSecond.countDown()
            first.get(5, TimeUnit.SECONDS)
            assertEquals(3, renders.get())
            assertEquals(0, active.get())
        } finally {
            releaseFirst.countDown()
            releaseSecond.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun reentrantRequestIsDeferredRatherThanRecursing() {
        var renders = 0
        lateinit var coalescer: UpdateCoalescer
        coalescer = UpdateCoalescer {
            if (++renders == 1) {
                coalescer.request()
                assertEquals(1, renders)
            }
        }
        coalescer.request()
        assertEquals(2, renders)
    }

    @Test
    fun exceptionReleasesGateAndNextRequestCanRetry() {
        var renders = 0
        lateinit var coalescer: UpdateCoalescer
        coalescer = UpdateCoalescer {
            if (++renders == 1) {
                coalescer.request()
                error("render failed")
            }
        }
        assertFailsWith<IllegalStateException> { coalescer.request() }
        coalescer.request()
        assertEquals(2, renders)
    }

    @Test
    fun closingDiscardsPendingAndFutureRequests() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val renders = AtomicInteger()
        val coalescer = UpdateCoalescer {
            renders.incrementAndGet()
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
        }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val first = executor.submit { coalescer.request() }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            coalescer.request()
            coalescer.close()
            release.countDown()
            first.get(5, TimeUnit.SECONDS)
            coalescer.request()
            assertTrue(coalescer.isClosed)
            assertEquals(1, renders.get())
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun failureAfterCloseDoesNotReopenGate() {
        lateinit var coalescer: UpdateCoalescer
        var renders = 0
        coalescer = UpdateCoalescer {
            renders++
            coalescer.close()
            error("render failed after close")
        }
        assertFailsWith<IllegalStateException> { coalescer.request() }
        coalescer.request()
        assertTrue(coalescer.isClosed)
        assertEquals(1, renders)
    }

    @Test
    fun contendingRequestsNeverOverlapOrLoseLatestState() {
        val executor = Executors.newFixedThreadPool(8)
        try {
            repeat(10) {
                val latest = AtomicInteger()
                val rendered = AtomicInteger()
                val active = AtomicInteger()
                val coalescer = UpdateCoalescer {
                    assertEquals(1, active.incrementAndGet())
                    try {
                        rendered.set(latest.get())
                        Thread.yield()
                    } finally {
                        active.decrementAndGet()
                    }
                }
                List(8) {
                    executor.submit {
                        repeat(1000) {
                            latest.incrementAndGet()
                            coalescer.request()
                        }
                    }
                }.forEach { it.get(10, TimeUnit.SECONDS) }
                assertEquals(latest.get(), rendered.get())
                assertEquals(0, active.get())
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
