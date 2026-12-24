package com.revivelink

import com.revivelink.tailscale.AssistLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TailscaleAssistLogicTest {

    @Test
    fun remainingWait_neverNegative() {
        assertEquals(0L, AssistLogic.remainingWait(startedAtMs = 0, nowMs = AssistLogic.MAX_WAIT_MS + 5_000))
        assertEquals(AssistLogic.MAX_WAIT_MS, AssistLogic.remainingWait(startedAtMs = 0, nowMs = 0))
        assertEquals(25_000L, AssistLogic.remainingWait(startedAtMs = 20_000, nowMs = 40_000))
    }

    @Test
    fun shouldKeepWaiting_falseWhenReachable() {
        assertFalse(
            AssistLogic.shouldKeepWaiting(startedAtMs = 0, nowMs = 1_000, reachable = true)
        )
    }

    @Test
    fun shouldKeepWaiting_trueWhileInsideWindow() {
        assertTrue(
            AssistLogic.shouldKeepWaiting(startedAtMs = 0, nowMs = 10_000, reachable = false)
        )
    }

    @Test
    fun shouldKeepWaiting_falseAfterTimeout() {
        assertFalse(
            AssistLogic.shouldKeepWaiting(
                startedAtMs = 0,
                nowMs = AssistLogic.MAX_WAIT_MS + 1,
                reachable = false
            )
        )
    }

    @Test
    fun probeWindowIsSane() {
        // O assist deve esperar bastante (túnel pode demorar) mas não infinito
        assertTrue(AssistLogic.MAX_WAIT_MS in 30_000L..120_000L)
        assertTrue(AssistLogic.PROBE_INTERVAL_MS in 1_000L..5_000L)
        assertTrue(AssistLogic.PROBE_TIMEOUT_MS in 1_000L..3_000L)
    }
}
