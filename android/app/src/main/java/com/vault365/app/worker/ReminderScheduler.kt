package com.vault365.app.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.vault365.app.domain.model.ReminderStatus
import com.vault365.app.domain.repository.ReminderRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reminderRepository: ReminderRepository,
    private val notificationHelper: NotificationHelper,
) {
    suspend fun syncScheduleWithSettings() {
        val settings = reminderRepository.getReminderSettingsOnce()
        if (!settings.enabled) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
            reminderRepository.updateNextScheduledTime(null)
            return
        }

        val now = ZonedDateTime.now(ZoneId.systemDefault())
        val computed = ReminderDelayCalculator.computeNextTrigger(
            now = now,
            hour = settings.hour,
            minute = settings.minute,
        )

        val request = PeriodicWorkRequestBuilder<DailyReminderWorker>(
            repeatInterval = 24L,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        )
            .setInitialDelay(computed.initialDelayMillis, TimeUnit.MILLISECONDS)
            .addTag(UNIQUE_WORK_NAME)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )

        reminderRepository.updateNextScheduledTime(computed.nextTriggerEpochMs)
    }

    suspend fun evaluateStatus(enabled: Boolean, hour: Int, minute: Int): ReminderStatus {
        if (!enabled) return ReminderStatus.Paused
        if (!notificationHelper.hasNotificationPermission()) return ReminderStatus.PermissionDenied
        if (!notificationHelper.areSystemNotificationsEnabled()) return ReminderStatus.SystemNotificationsDisabled
        val computed = ReminderDelayCalculator.computeNextTrigger(
            now = ZonedDateTime.now(ZoneId.systemDefault()),
            hour = hour,
            minute = minute,
        )
        return ReminderStatus.Active(computed.nextTriggerEpochMs)
    }

    fun sendTestNotification(missingDaysCount: Int = 0): Boolean {
        return notificationHelper.showDailyReminderNotification(
            missingDaysCount = missingDaysCount,
            isTest = true,
        )
    }

    companion object {
        const val UNIQUE_WORK_NAME = "365_vault_daily_reminder"
    }
}
