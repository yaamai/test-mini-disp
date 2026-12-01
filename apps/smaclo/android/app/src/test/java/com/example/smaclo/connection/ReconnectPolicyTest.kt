package com.example.smaclo.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RED tests for the pure reconnect decision logic (008 FR-038).
 *
 * Schedule: first attempt immediate, then D, 2D, 4D… capped 30 s;
 * exhaustion → Defer; flap guard (3 unstable connects) → Defer; triggers in
 * deferred state allow exactly one attempt; suspension blocks every
 * automatic event; manual connect resets deferral.
 */
class ReconnectPolicyTest {
    private var attempts = 5
    private var baseDelayMs = 1_000L
    private var suspended = false

    private fun policy(
        stableWindowMs: Long = 60_000,
        flapLimit: Int = 3,
    ): ReconnectPolicy =
        ReconnectPolicy(
            attemptsProvider = { attempts },
            baseDelayMsProvider = { baseDelayMs },
            suspendedProvider = { suspended },
            stableWindowMs = stableWindowMs,
            flapLimit = flapLimit,
        )

    private fun ReconnectPolicy.expectSchedule(): Long {
        val next = onAutoTrigger()
        assertTrue("expected Schedule, got $next", next is ReconnectPolicy.Next.ScheduleAttempt)
        return (next as ReconnectPolicy.Next.ScheduleAttempt).delayMs
    }

    // --- Burst schedule -----------------------------------------------------

    @Test
    fun coldStartTriggerSchedulesImmediateFirstAttempt() {
        val p = policy()
        assertEquals(0L, p.expectSchedule())
        assertEquals(ReconnectPolicy.Phase.BURST, p.phase)
    }

    @Test
    fun burstDelaysDoubleFromBaseAndExhaustToDefer() {
        val p = policy()
        p.onAutoTrigger() // schedules attempt 0 at 0 ms
        // failures schedule attempts 1..4 at D, 2D, 4D, 8D, then exhaust N=5
        assertEquals(1_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(2_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(4_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(8_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(ReconnectPolicy.Next.Defer, p.onAttemptFailed())
        assertEquals(ReconnectPolicy.Phase.DEFERRED, p.phase)
    }

    @Test
    fun burstDelaysCapAtThirtySeconds() {
        baseDelayMs = 5_000L
        val p = policy()
        p.onAutoTrigger()
        assertEquals(5_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(10_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(20_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(30_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(ReconnectPolicy.Next.Defer, p.onAttemptFailed())
    }

    @Test
    fun settingsDrivenBaseDelayChangesSchedule() {
        baseDelayMs = 2_000L
        val p = policy()
        p.onAutoTrigger()
        assertEquals(2_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(4_000L, (p.onAttemptFailed() as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
    }

    @Test
    fun attemptsOffDefersImmediatelyOnDrop() {
        attempts = 0
        val p = policy()
        p.onAutoTrigger()
        p.onConnected()
        assertEquals(ReconnectPolicy.Next.Defer, p.onUnexpectedDrop())
        assertEquals(ReconnectPolicy.Phase.DEFERRED, p.phase)
    }

    // --- Stable window / flap guard ----------------------------------------

    @Test
    fun dropAfterStableWindowStartsFreshBurst() {
        val p = policy()
        p.onAutoTrigger()
        p.onConnected()
        assertEquals(ReconnectPolicy.Phase.CONNECTED_AWAITING_STABLE, p.phase)
        p.onStable()
        assertEquals(ReconnectPolicy.Phase.CONNECTED_STABLE, p.phase)
        val next = p.onUnexpectedDrop()
        assertTrue("expected Schedule, got $next", next is ReconnectPolicy.Next.ScheduleAttempt)
        assertEquals(0L, (next as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
    }

    @Test
    fun dropBeforeStableCountsUnstableAndRetries() {
        val p = policy()
        p.onAutoTrigger()
        p.onConnected()
        val next = p.onUnexpectedDrop()
        assertTrue(next is ReconnectPolicy.Next.ScheduleAttempt)
        assertEquals(1, p.unstableCycleCount)
    }

    @Test
    fun threeUnstableCyclesDeferUntilTrigger() {
        val p = policy()
        repeat(3) {
            if (p.phase != ReconnectPolicy.Phase.DEFERRED) {
                if (p.phase != ReconnectPolicy.Phase.CONNECTED_AWAITING_STABLE) {
                    p.onAutoTrigger()
                }
                p.onConnected()
                p.onUnexpectedDrop()
            }
        }
        assertEquals(ReconnectPolicy.Phase.DEFERRED, p.phase)
        // deferred: further drops are ignored
        assertEquals(ReconnectPolicy.Next.Ignore, p.onUnexpectedDrop())
        // a trigger is allowed exactly one attempt
        val next = p.onAutoTrigger()
        assertTrue(next is ReconnectPolicy.Next.ScheduleAttempt)
        assertEquals(ReconnectPolicy.Phase.TRIGGER_ATTEMPT, p.phase)
        assertEquals(ReconnectPolicy.Next.Defer, p.onAttemptFailed())
        assertEquals(ReconnectPolicy.Phase.DEFERRED, p.phase)
    }

    // --- Trigger semantics --------------------------------------------------

    @Test
    fun triggerWhileBurstRunningIsIgnored() {
        val p = policy()
        p.onAutoTrigger()
        assertEquals(ReconnectPolicy.Next.Ignore, p.onAutoTrigger())
        assertEquals(ReconnectPolicy.Phase.BURST, p.phase)
    }

    @Test
    fun dropWhileBurstRunningIsIgnored() {
        val p = policy()
        p.onAutoTrigger()
        assertEquals(ReconnectPolicy.Next.Ignore, p.onUnexpectedDrop())
    }

    @Test
    fun triggerWhileConnectedIsIgnored() {
        val p = policy()
        p.onAutoTrigger()
        p.onConnected()
        p.onStable()
        assertEquals(ReconnectPolicy.Next.Ignore, p.onAutoTrigger())
    }

    // --- Suspension ---------------------------------------------------------

    @Test
    fun suspensionBlocksDropAndTrigger() {
        val p = policy()
        p.onAutoTrigger()
        p.onConnected()
        p.onStable()
        suspended = true
        assertEquals(ReconnectPolicy.Next.Ignore, p.onUnexpectedDrop())
        assertEquals(ReconnectPolicy.Next.Ignore, p.onAutoTrigger())
    }

    @Test
    fun manualConnectResetsDeferralAndSuspensionGate() {
        val p = policy()
        p.onAutoTrigger()
        p.onConnected()
        p.onUnexpectedDrop()
        p.onConnected()
        p.onUnexpectedDrop()
        p.onConnected()
        p.onUnexpectedDrop() // 3rd unstable → DEFERRED
        assertEquals(ReconnectPolicy.Phase.DEFERRED, p.phase)
        suspended = true // manual connect clears the flag in the manager first
        val next = p.onManualConnect()
        assertTrue(next is ReconnectPolicy.Next.ScheduleAttempt)
        assertEquals(0L, (next as ReconnectPolicy.Next.ScheduleAttempt).delayMs)
        assertEquals(ReconnectPolicy.Phase.BURST, p.phase)
        assertEquals(0, p.unstableCycleCount)
    }

    @Test
    fun manualDisconnectResetsPolicy() {
        val p = policy()
        p.onAutoTrigger()
        p.onConnected()
        p.onUnexpectedDrop()
        p.resetForManualDisconnect()
        assertEquals(ReconnectPolicy.Phase.DISCONNECTED, p.phase)
        assertEquals(0, p.unstableCycleCount)
    }

    // --- Failure paths ------------------------------------------------------

    @Test
    fun attemptFailureDuringTriggerAttemptReturnsToDefer() {
        val p = policy()
        attempts = 0
        // Off → deferred via drop path
        p.onAutoTrigger()
        p.onConnected()
        p.onUnexpectedDrop()
        assertEquals(ReconnectPolicy.Phase.DEFERRED, p.phase)
        p.onAutoTrigger()
        assertEquals(ReconnectPolicy.Phase.TRIGGER_ATTEMPT, p.phase)
        assertEquals(ReconnectPolicy.Next.Defer, p.onAttemptFailed())
    }

    @Test
    fun connectedEventFromAnyPhaseStartsStableWindow() {
        val p = policy()
        p.onAutoTrigger()
        assertEquals(ReconnectPolicy.Phase.BURST, p.phase)
        p.onConnected()
        assertEquals(ReconnectPolicy.Phase.CONNECTED_AWAITING_STABLE, p.phase)
    }
}
