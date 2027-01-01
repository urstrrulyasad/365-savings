package com.vault365.app.worker

import java.time.Duration
import java.time.ZonedDateTime
import kotlin.math.abs

data class ReminderScheduleComputation(
    val nextTriggerZoned: ZonedDateTime,
    val nextTriggerEpochMs: Long,
    val initialDelayMillis: Long,
)

object ReminderDelayCalculator {

    fun computeNextTrigger(
        now: ZonedDateTime,
        hour: Int,
        minute: Int,
    ): ReminderScheduleComputation {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)

        var target = now
            .withHour(safeHour)
            .withMinute(safeMinute)
            .withSecond(0)
            .withNano(0)

        if (!target.isAfter(now)) {
            target = target.plusDays(1)
        }

        val delayMs = Duration.between(now.toInstant(), target.toInstant())
            .toMillis()
            .coerceAtLeast(1_000L)

        return ReminderScheduleComputation(
            nextTriggerZoned = target,
            nextTriggerEpochMs = target.toInstant().toEpochMilli(),
            initialDelayMillis = delayMs,
        )
    }

    /**
     * Detects whether a DST transition or timezone offset change has shifted the
     * 24h periodic interval away from the user's intended local wall-clock hour/minute.
     */
    fun needsDstWallClockRealignment(
        nowAfterExecution: ZonedDateTime,
        targetHour: Int,
        targetMinute: Int,
        toleranceSeconds: Long = 90L,
    ): Boolean {
        val elapsed24hTarget = nowAfterExecution.plusHours(24)
        val desiredTomorrow = nowAfterExecution
            .plusDays(1)
            .withHour(targetHour.coerceIn(0, 23))
            .withMinute(targetMinute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)

        val driftSeconds = abs(
            Duration.between(elapsed24hTarget.toInstant(), desiredTomorrow.toInstant()).seconds
        )
        return driftSeconds > toleranceSeconds
    }
}
