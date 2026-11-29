package com.example.chessanalysis.engine

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class EngineLifecycleTest {
    @Test fun aCancelledCallerCannotStartAfterItsShutdownWasAlreadyQueued() {
        var initialized = false
        val lifecycle = EngineLifecycle({}, {})
        lifecycle.shutdown()
        assertFalse(lifecycle.start(isCancelled = { true }) { initialized = true; true })
        assertFalse(initialized)
        assertFalse(lifecycle.ready)
    }

    @Test fun cancellationDuringInitializationReleasesTheNativeSession() {
        var cancelled = false
        var stopped = false
        val lifecycle = EngineLifecycle({}, { stopped = true })
        assertFalse(lifecycle.start(isCancelled = { cancelled }) { cancelled = true; true })
        assertTrue(stopped)
        assertFalse(lifecycle.ready)
    }
    @Test fun shutdownReturnsDuringBlockedInitializationAndCannotPublishReady() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val lifecycle = EngineLifecycle({}, { stopped.countDown() })
        val caller = Executors.newSingleThreadExecutor()
        try {
            val startup = caller.submit<Boolean> { lifecycle.start {
                entered.countDown()
                check(release.await(3, TimeUnit.SECONDS))
                true
            } }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            val before = System.nanoTime()
            lifecycle.shutdown()
            assertTrue("Activity teardown waited for native startup", System.nanoTime() - before < 200_000_000)
            assertFalse(lifecycle.ready)
            release.countDown()
            assertFalse("Cancelled startup must not announce ready", startup.get(2, TimeUnit.SECONDS))
            assertTrue(stopped.await(2, TimeUnit.SECONDS))
        } finally { release.countDown(); caller.shutdownNow() }
    }

    @Test fun aNewStartWaitsForTheOldStopAndThenBecomesReady() {
        val enteredStop = CountDownLatch(1)
        val releaseStop = CountDownLatch(1)
        val lifecycle = EngineLifecycle({}, {
            enteredStop.countDown()
            check(releaseStop.await(3, TimeUnit.SECONDS))
        })
        val caller = Executors.newSingleThreadExecutor()
        try {
            assertTrue(lifecycle.start { true })
            lifecycle.shutdown()
            assertTrue(enteredStop.await(2, TimeUnit.SECONDS))
            val started = CountDownLatch(1)
            val next = caller.submit<Boolean> { lifecycle.start { started.countDown(); true } }
            assertFalse(started.await(100, TimeUnit.MILLISECONDS))
            assertFalse(lifecycle.ready)
            releaseStop.countDown()
            assertTrue(next.get(2, TimeUnit.SECONDS))
            assertTrue(lifecycle.ready)
        } finally { releaseStop.countDown(); caller.shutdownNow() }
    }
}
