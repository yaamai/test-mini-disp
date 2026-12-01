package com.example.smaclo.workbench

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.smaclo.R
import com.example.smaclo.ble.NotificationCommandEncoder
import com.example.smaclo.data.NotificationSummary
import com.example.smaclo.notification.MatchRule
import com.example.smaclo.notification.NotificationHistoryEntry
import com.example.smaclo.notification.NotificationHistoryStore
import com.example.smaclo.notification.NotificationRuleStore
import com.example.smaclo.notification.RuleCondition
import com.example.smaclo.service.NotificationTransferService
import com.example.smaclo.service.TransferBus
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.Matchers.allOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Instrumented resend integration test (T020, contracts C3, constitution IV).
 *
 * Uses an in-process fake transport published on [TransferBus] and drives the real
 * [WorkbenchActivity]: a matched entry resend writes exactly the standard transfer bytes
 * once, outcome reported within 10 s (SC-003); no transport / write failure produce a
 * visible failure with NOTHING queued (no-queue guarantee), the row stays retryable, and
 * unmatched rows expose no resend action.
 *
 * Requires notification access granted for smaclo (same prerequisite as quickstart
 * Test 3), otherwise the workbench shows the guidance state instead of the list.
 */
@RunWith(AndroidJUnit4::class)
class WorkbenchResendIntegrationTest {
    private var published: NotificationTransferService.BleTransport? = null
    private lateinit var matchedEntry: NotificationHistoryEntry

    @Before
    fun setUp() {
        NotificationHistoryStore.clear()
        NotificationRuleStore.clear()
        TransferBus.transfer.clearQueue()
        published?.let { TransferBus.clear(it) }
        published = null

        matchedEntry =
            NotificationHistoryEntry.create(
                title = "SMACLO alert",
                body = "battery low",
                sourcePackage = "com.example.messaging",
                capturedAt = Instant.ofEpochMilli(1_700_000_000_000),
            )
        NotificationHistoryStore.capture(matchedEntry)
        NotificationRuleStore.create(
            conditions =
                listOf(
                    RuleCondition(
                        target = MatchRule.Target.CONTENT,
                        matcher = MatchRule.Matcher.SUBSTRING,
                        pattern = "SMACLO",
                        expectation = MatchRule.Expectation.MUST_MATCH,
                    ),
                ),
            combinator = MatchRule.Combinator.ALL,
        )
    }

    @After
    fun tearDown() {
        published?.let { TransferBus.clear(it) }
        published = null
        NotificationHistoryStore.clear()
        NotificationRuleStore.clear()
        TransferBus.transfer.clearQueue()
    }

    private fun publish(transport: RecordingTransport): RecordingTransport {
        TransferBus.publish(transport)
        published = transport
        return transport
    }

    private fun standardPayload(entry: NotificationHistoryEntry): ByteArray =
        NotificationCommandEncoder()
            .encode(
                NotificationSummary.create(
                    title = entry.title,
                    body = entry.body,
                    timestamp = entry.capturedAt,
                    priority = NotificationSummary.Priority.MEDIUM,
                    sourcePackage = entry.sourcePackage,
                ),
            )

    private fun displayedResend() = allOf(withId(R.id.btn_resend), isDisplayed())

    private fun waitForText(
        viewId: Int,
        expected: String,
        timeoutMs: Long = 10_000,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var lastError: AssertionError? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withId(viewId)).check(matches(withText(expected)))
                return
            } catch (assertion: AssertionError) {
                lastError = assertion
                Thread.sleep(150)
            }
        }
        fail("Timed out after ${timeoutMs}ms waiting for '$expected' (last: ${lastError?.message})")
    }

    private fun waitForTextMatching(
        viewId: Int,
        textPrefix: String,
        timeoutMs: Long = 10_000,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var lastError: AssertionError? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withId(viewId)).check(matches(withText(containsString(textPrefix))))
                return
            } catch (assertion: AssertionError) {
                lastError = assertion
                Thread.sleep(150)
            }
        }
        fail("Timed out after ${timeoutMs}ms waiting for '$textPrefix' (last: ${lastError?.message})")
    }

    @Test
    fun resendOfMatchedEntryWritesStandardPayloadOnceWithinTenSeconds() {
        val transport = publish(RecordingTransport(connected = true))

        ActivityScenario.launch(WorkbenchActivity::class.java).use {
            onView(displayedResend()).perform(click())
            waitForText(R.id.tv_resend_outcome, "Sent")

            assertEquals("Exactly one write must be issued", 1, transport.payloads.size)
            assertTrue(
                "Payload bytes must equal the standard transfer encoding",
                standardPayload(matchedEntry).contentEquals(transport.payloads[0]),
            )
            assertEquals("Resend must never queue", 0, TransferBus.transfer.getQueueSize())
        }
    }

    @Test
    fun resendWithoutTransportShowsImmediateFailureAndNothingQueued() {
        ActivityScenario.launch(WorkbenchActivity::class.java).use {
            onView(displayedResend()).perform(click())
            waitForText(R.id.tv_resend_outcome, "Display not connected")
            assertEquals("Nothing may be queued", 0, TransferBus.transfer.getQueueSize())
        }
    }

    @Test
    fun writeFailureIsVisibleKeepsQueueEmptyAndRowIsRetryable() {
        publish(RecordingTransport(connected = true, failWrites = true))

        ActivityScenario.launch(WorkbenchActivity::class.java).use {
            onView(displayedResend()).perform(click())
            waitForTextMatching(R.id.tv_resend_outcome, "Failed")
            assertEquals("Failed resend must not queue", 0, TransferBus.transfer.getQueueSize())

            TransferBus.clear(published!!)
            val healthy = publish(RecordingTransport(connected = true))
            onView(displayedResend()).perform(click())
            waitForText(R.id.tv_resend_outcome, "Sent")
            assertEquals("Retry must write exactly once", 1, healthy.payloads.size)
        }
    }

    @Test
    fun unmatchedRowExposesNoResendAction() {
        NotificationHistoryStore.capture(
            NotificationHistoryEntry.create(
                title = "Weather update",
                body = "sunny",
                sourcePackage = "com.example.weather",
                capturedAt = Instant.ofEpochMilli(1_700_000_010_000),
            ),
        )
        val transport = publish(RecordingTransport(connected = true))

        ActivityScenario.launch(WorkbenchActivity::class.java).use {
            // Two rows are visible; clicking the single displayed resend proves the
            // unmatched row exposes no action (a second visible button would make this
            // matcher ambiguous and fail the test).
            onView(displayedResend()).perform(click())
            waitForText(R.id.tv_resend_outcome, "Sent")
            assertEquals(1, transport.payloads.size)
        }
    }

    @Test
    fun zeroRulesShowNoMatchStatusAndNoResend() {
        NotificationRuleStore.clear()

        ActivityScenario.launch(WorkbenchActivity::class.java).use {
            Thread.sleep(300)
            onView(withText("matched")).check(doesNotExist())
            onView(displayedResend()).check(doesNotExist())
        }
    }

    /** In-process fake transport that records every payload (constitution IV). */
    private class RecordingTransport(
        connected: Boolean,
        private val failWrites: Boolean = false,
    ) : NotificationTransferService.BleTransport {
        override val isConnected: Boolean = connected
        val payloads = mutableListOf<ByteArray>()

        override suspend fun writeData(payload: ByteArray) {
            if (failWrites) {
                throw IllegalStateException("write failed")
            }
            check(isConnected) { "Not connected" }
            payloads.add(payload.copyOf())
        }
    }
}
