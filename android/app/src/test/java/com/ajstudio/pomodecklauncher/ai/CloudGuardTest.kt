package com.ajstudio.pomodecklauncher.ai

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudGuardTest {
    @Test fun answerPassesThrough() = runTest {
        assertEquals("ok", CloudGuard.run(1_000, { "warm" }) { "ok" })
    }

    @Test fun stalledCallGivesWarmLineAtTheLimit() = runTest {
        val r = async { CloudGuard.run(25_000, { "warm" }) { awaitCancellation() } }
        runCurrent()
        advanceTimeBy(24_999); runCurrent()
        assertTrue(r.isActive)
        advanceTimeBy(2); runCurrent()
        assertEquals("warm", r.await())
    }

    @Test fun slowButInTimeStillAnswers() = runTest {
        assertEquals("late", CloudGuard.run(25_000, { "warm" }) { delay(20_000); "late" })
    }

    @Test fun attestationErrorGivesWarmLine() = runTest {
        assertEquals("warm", CloudGuard.run(1_000, { "warm" }) { error("App attestation failed. 403") })
    }

    @Test fun failureCarriesItsReason() = runTest {
        assertEquals(CloudFail.DENIED, CloudGuard.runOr(1_000, { it }) { error("App attestation failed. 403"); CloudFail.OTHER })
        assertEquals(CloudFail.OFFLINE, CloudGuard.runOr(1_000, { it }) { throw java.net.UnknownHostException("x") })
    }

    @Test fun timeoutCarriesItsReason() = runTest {
        val r = async { CloudGuard.runOr(5_000, { it }) { awaitCancellation() } }
        runCurrent(); advanceTimeBy(5_001); runCurrent()
        assertEquals(CloudFail.TIMEOUT, r.await())
    }

    @Test fun callerCancelIsNotSwallowed() = runTest {
        val r = async { CloudGuard.run(25_000, { "warm" }) { awaitCancellation() } }
        runCurrent()
        r.cancel()
        runCurrent()
        assertTrue(r.isCancelled)
    }
}
