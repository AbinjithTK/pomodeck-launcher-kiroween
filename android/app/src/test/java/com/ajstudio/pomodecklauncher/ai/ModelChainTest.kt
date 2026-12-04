package com.ajstudio.pomodecklauncher.ai

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ModelChainTest {
    private var now = 1_000_000L

    @Before fun setUp() { ModelChain.reset(); ModelChain.clock = { now } }
    @After fun tearDown() { ModelChain.reset(); ModelChain.clock = { System.currentTimeMillis() } }

    private val list = listOf("b", "c")

    @Test fun mainFirstThenFallbacksWithoutRepeats() {
        assertEquals(listOf("a", "b", "c"), ModelChain.all(" a ", listOf("b", "a", "", "c")))
        assertEquals(listOf("x", "y"), ModelChain.parse("x, y;;"))
    }

    @Test fun quotaMovesToTheNextModelAtOnce() = runBlocking {
        val tried = ArrayList<String>()
        val r = ModelChain.run(1_000, ModelChain.order("a", list), { "fail:$it" }) { m ->
            tried += m
            if (m == "a") throw RuntimeException("429 RESOURCE_EXHAUSTED quota exceeded") else "ok:$m"
        }
        assertEquals("ok:b", r)
        assertEquals(listOf("a", "b"), tried)
        assertTrue(ModelChain.resting("a"))
        assertEquals(listOf("b", "c"), ModelChain.order("a", list))
    }

    @Test fun aRestedModelComesBackAfterItsRest() {
        ModelChain.rest("a", CloudFail.QUOTA)
        now += 66_000L
        assertEquals("a", ModelChain.order("a", list).first())
    }

    @Test fun repeatedQuotaHitsRestLonger() {
        ModelChain.rest("a", CloudFail.QUOTA); now += 66_000L
        ModelChain.rest("a", CloudFail.QUOTA); now += 66_000L
        assertTrue("second hit rests for half an hour", ModelChain.resting("a"))
        now += 30 * 60_000L
        assertFalse(ModelChain.resting("a"))
    }

    @Test fun otherFailuresDoNotTryOtherModels() = runBlocking {
        val tried = ArrayList<String>()
        val r = ModelChain.run(1_000, ModelChain.order("a", list), { "fail:$it" }) { m ->
            tried += m; throw RuntimeException("UnknownHostException unable to resolve host")
        }
        assertEquals("fail:OFFLINE", r)
        assertEquals(listOf("a"), tried)
        assertFalse(ModelChain.resting("a"))
    }

    @Test fun unknownModelIsSkipped() = runBlocking {
        val r = ModelChain.run(1_000, ModelChain.order("a", list), { "fail:$it" }) { m ->
            if (m != "c") throw RuntimeException("404 model not found") else "ok:c"
        }
        assertEquals("ok:c", r)
    }

    @Test fun whenEveryModelIsTiredTheReasonIsQuotaAndNothingIsRefusedOutright() = runBlocking {
        val r = ModelChain.run(1_000, ModelChain.order("a", list), { "fail:$it" }) { m ->
            if (m == "b") throw RuntimeException("404 not found") else throw RuntimeException("quota exceeded")
        }
        assertEquals("fail:QUOTA", r)
        // All rest now, but a call still tries them, the soonest awake first.
        assertEquals(3, ModelChain.order("a", list).size)
    }
}
