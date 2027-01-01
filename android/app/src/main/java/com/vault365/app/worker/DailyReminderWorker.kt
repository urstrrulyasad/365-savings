package com.vault365.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.vault365.app.data.local.VaultDatabase
import com.vault365.app.domain.repository.ReminderRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@HiltWorker
class DailyReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val db: VaultDatabase,
    private val reminderRepository: ReminderRepository,
    private val reminderScheduler: ReminderScheduler,
    private val notificationHelper: NotificationHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = reminderRepository.getReminderSettingsOnce()
        if (!settings.enabled) {
            return Result.success()
        }

        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val today = LocalDate.now(zone)
        val todayEpochDay = today.toEpochDay()

        // Prevent duplicate notifications on the same local calendar day (e.g., fall-back DST or manual clock rollback)
        if (settings.lastNotifiedEpochDay != todayEpochDay) {
            val prefs = db.settingsDao().getUserPreferencesOnce()
            val challenges = db.challengeDao().getAllChallengesOnce()
            val active = challenges.firstOrNull { it.id == prefs?.activeChallengeId }
                ?: challenges.firstOrNull { it.status == "ACTIVE" }

            if (active != null && db.numberDao().countPaidNumbers(active.id) < 365) {
                val paidNumbers = db.numberDao().getNumbersForChallengeOnce(active.id).filter { it.isPaid }
                val activeDates = paidNumbers.mapNotNull { entry ->
                    entry.paidAtEpochMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                }.toSet()
                val startDate = Instant.ofEpochMilli(active.createdAtEpochMs).atZone(zone).toLocalDate()
                var missingDaysCount = 0
                var cursor = if (startDate.isAfter(today)) today else startDate
                while (cursor.isBefore(today)) {
                    if (cursor !in activeDates) missingDaysCount++
                    cursor = cursor.plusDays(1)
                }

                val shown = notificationHelper.showDailyReminderNotification(
                    missingDaysCount = missingDaysCount,
                    isTest = false,
                )
                if (shown) {
                    val nextComputation = ReminderDelayCalculator.computeNextTrigger(
                        now = now,
                        hour = settings.hour,
                        minute = settings.minute,
                    )
                    reminderRepository.markNotifiedToday(
                        epochDay = todayEpochDay,
                        nextScheduledEpochMs = nextComputation.nextTriggerEpochMs,
                    )
                }
            }
        }

        // Re-align periodic anchor if DST boundary shifts tomorrow's wall-clock offset
        if (ReminderDelayCalculator.needsDstWallClockRealignment(now, settings.hour, settings.minute)) {
            reminderScheduler.syncScheduleWithSettings()
        }

        return Result.success()
    }
}
