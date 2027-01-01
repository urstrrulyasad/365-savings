package com.vault365.app.worker

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.vault365.app.MainActivity
import com.vault365.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun ensureChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notification_channel_description)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun areSystemNotificationsEnabled(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    @SuppressLint("MissingPermission")
    fun showDailyReminderNotification(
        missingDaysCount: Int = 0,
        isTest: Boolean = false,
    ): Boolean {
        ensureChannel()
        if (!hasNotificationPermission() || !areSystemNotificationsEnabled()) {
            return false
        }

        val openBoardIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DESTINATION, DEST_NUMBER_BOARD)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_BOARD,
            openBoardIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val bodyText = if (missingDaysCount > 0) {
            "Daily reminder: Your 365 Days Money Saving Challenge is waiting! You have $missingDaysCount missed day(s) — pick any unpaid number today to keep growing your savings."
        } else {
            "Daily reminder: Your 365 Days Money Saving Challenge is waiting! Take a moment today to pick any unpaid number and keep your savings streak alive."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (isTest) "365 Days Money Saving Challenge · Test" else "365 Days Money Saving Challenge")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                R.drawable.ic_launcher_foreground,
                "Open Number Board",
                pendingIntent,
            )
            .build()

        NotificationManagerCompat.from(context).notify(
            if (isTest) TEST_NOTIFICATION_ID else DAILY_NOTIFICATION_ID,
            notification,
        )
        return true
    }

    companion object {
        const val CHANNEL_ID = "vault365_daily_reminders"
        const val DAILY_NOTIFICATION_ID = 36501
        const val TEST_NOTIFICATION_ID = 36502
        const val REQUEST_OPEN_BOARD = 36503
        const val EXTRA_DESTINATION = "vault_destination"
        const val DEST_NUMBER_BOARD = "number_board"
    }
}
