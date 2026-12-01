package com.example.smaclo.connection

/**
 * Pure reconnect decision logic (008 FR-038).
 *
 * The [ConnectionManager] feeds lifecycle events in and obeys the returned
 * [Next] action; this class owns no Android types, no timers and no radio —
 * it is a phase machine so every schedule/defer/flap rule is unit-testable
 * (ReconnectPolicyTest).
 *
 * Schedule: attempt 0 immediately, then delays `D, 2D, 4D…` capped at
 * [delayCapMs] (D from `reconnect_base_delay_ms`, N attempts from
 * `reconnect_attempts` where 0 = Off). Exhaustion or 3 connects that die
 * before the stable window (60 s) → DEFERRED: no radio until an automatic
 * trigger (alarm tick / service start) allows exactly one attempt, or a
 * manual connect resets everything. While `autoConnectSuspended` is set
 * (003 FR-011) every automatic event is ignored.
 *
 * @param attemptsProvider burst size N, read live from AppSettings
 * @param baseDelayMsProvider base delay D in ms, read live from AppSettings
 * @param suspendedProvider manual-disconnect suspension flag (003 FR-011)
 * @param stableWindowMs a connection lasting at least this long resets the
 *   flap counter (008 constant)
 * @param flapLimit unstable (drop-before-stable) connections before deferring
 * @param delayCapMs upper bound for a single retry delay
 */
class ReconnectPolicy(
    private val attemptsProvider: () -> Int,
    private val baseDelayMsProvider: () -> Long,
    private val suspendedProvider: () -> Boolean,
    val stableWindowMs: Long = STABLE_WINDOW_MS,
    private val flapLimit: Int = FLAP_LIMIT,
    private val delayCapMs: Long = DELAY_CAP_MS,
) {
    enum class Phase {
        /** Nothing in flight, not connected (cold start / after manual disconnect). */
        DISCONNECTED,

        /** A burst attempt is scheduled or running. */
        BURST,

        /** The single attempt a trigger may perform while deferred. */
        TRIGGER_ATTEMPT,

        /** Connected; the stable-window timer is running. */
        CONNECTED_AWAITING_STABLE,

        /** Connected for at least [stableWindowMs]; flap counter cleared. */
        CONNECTED_STABLE,

        /** Radio idle; only a trigger (one attempt) or manual connect re-arms. */
        DEFERRED,
    }

    /** What the manager should do next. */
    sealed class Next {
        /** Run a connect attempt after [delayMs] (0 = immediately). */
        data class ScheduleAttempt(val delayMs: Long) : Next()

        /** Stay quiet: burst exhausted / flap limit hit — wait for a trigger. */
        object Defer : Next()

        /** Nothing to do (suspended, already handled, or event not applicable). */
        object Ignore : Next()
    }

    var phase: Phase = Phase.DISCONNECTED
        private set

    /** Connections that dropped before the stable window (008 flap guard). */
    var unstableCycleCount: Int = 0
        private set

    private var attemptIndex = 0

    /** An unexpected link loss (not requested by the manager). */
    fun onUnexpectedDrop(): Next {
        if (suspendedProvider()) return Next.Ignore
        return when (phase) {
            Phase.CONNECTED_AWAITING_STABLE -> {
                unstableCycleCount++
                if (unstableCycleCount >= flapLimit) {
                    phase = Phase.DEFERRED
                    Next.Defer
                } else {
                    startBurst()
                }
            }
            Phase.CONNECTED_STABLE -> startBurst()
            // Defensive: a drop while nothing was in flight changes nothing.
            Phase.DISCONNECTED -> Next.Ignore
            // Attempts report their own failures via onAttemptFailed.
            Phase.BURST,
            Phase.TRIGGER_ATTEMPT,
            Phase.DEFERRED,
            -> Next.Ignore
        }
    }

    /** A scheduled attempt failed (timeout / connect exception). */
    fun onAttemptFailed(): Next =
        when (phase) {
            Phase.BURST -> {
                attemptIndex++
                val n = normalizedAttempts()
                if (attemptIndex < n) {
                    Next.ScheduleAttempt(delayFor(attemptIndex))
                } else {
                    phase = Phase.DEFERRED
                    Next.Defer
                }
            }
            Phase.TRIGGER_ATTEMPT -> {
                phase = Phase.DEFERRED
                Next.Defer
            }
            else -> Next.Ignore
        }

    /** The manager observed CONNECTED; the stable-window timer starts. */
    fun onConnected(): Next {
        phase = Phase.CONNECTED_AWAITING_STABLE
        attemptIndex = 0
        return Next.Ignore
    }

    /** The connection survived [stableWindowMs] — flap counter cleared. */
    fun onStable(): Next {
        if (phase == Phase.CONNECTED_AWAITING_STABLE) {
            phase = Phase.CONNECTED_STABLE
            unstableCycleCount = 0
        }
        return Next.Ignore
    }

    /**
     * An automatic connect opportunity: alarm tick, service start, app
     * start. One attempt while deferred, a fresh burst from cold start.
     */
    fun onAutoTrigger(): Next {
        if (suspendedProvider()) return Next.Ignore
        return when (phase) {
            Phase.DEFERRED -> {
                phase = Phase.TRIGGER_ATTEMPT
                Next.ScheduleAttempt(0L)
            }
            Phase.DISCONNECTED -> startBurst()
            else -> Next.Ignore
        }
    }

    /**
     * Explicit user connect (Sync now / device selection). The manager
     * clears `autoConnectSuspended` before calling; the attempt itself is
     * not gated by the Off setting (Off only disables automatic bursts).
     */
    fun onManualConnect(): Next {
        unstableCycleCount = 0
        attemptIndex = 0
        phase = Phase.BURST
        return Next.ScheduleAttempt(0L)
    }

    /** Manual disconnect (003 FR-011): back to cold state. */
    fun resetForManualDisconnect() {
        phase = Phase.DISCONNECTED
        unstableCycleCount = 0
        attemptIndex = 0
    }

    private fun startBurst(): Next {
        if (normalizedAttempts() <= 0) {
            phase = Phase.DEFERRED
            return Next.Defer
        }
        phase = Phase.BURST
        attemptIndex = 0
        return Next.ScheduleAttempt(0L)
    }

    /** Attempt 0 is immediate; attempt k waits `D·2^(k−1)` capped. */
    private fun delayFor(attempt: Int): Long {
        if (attempt <= 0) return 0L
        val base = baseDelayMsProvider().coerceIn(1L, delayCapMs)
        val factor = 1L shl (attempt - 1).coerceAtMost(SHIFT_MAX)
        return (base * factor).coerceAtMost(delayCapMs)
    }

    private fun normalizedAttempts(): Int = attemptsProvider().coerceIn(0, MAX_ATTEMPTS)

    companion object {
        const val STABLE_WINDOW_MS = 60_000L
        const val FLAP_LIMIT = 3
        const val DELAY_CAP_MS = 30_000L
        const val MAX_ATTEMPTS = 10
        private const val SHIFT_MAX = 20
    }
}
