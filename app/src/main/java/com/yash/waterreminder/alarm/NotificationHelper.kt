package com.yash.waterreminder.alarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.yash.waterreminder.MainActivity
import com.yash.waterreminder.R
import com.yash.waterreminder.data.WaterReminderDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object NotificationHelper {

    const val CHANNEL_ID = "water_reminder_channel"
    const val CHANNEL_NAME = "Water Reminder"
    const val NOTIFICATION_ID = 1001

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for scheduled water consumption reminders"
                enableVibration(true)
            }
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showReminderNotification(context: Context, timeText: String = "") {
        if (!hasNotificationPermission(context)) return

        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val messageText = if (timeText.isNotBlank()) {
            "It's $timeText! Time to drink a glass of water and stay hydrated. 💧"
        } else {
            "Stay hydrated! Please drink a glass of water now. 💧"
        }

        val pauseIntent = Intent(context, NotificationActionReceiver::class.java).putExtra(NotificationActionReceiver.EXTRA_ENABLED, false)
        val pausePending = PendingIntent.getBroadcast(context, 202, pauseIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Water Reminder 💧")
            .setContentText(messageText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(messageText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(0, "Pause", pausePending)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    fun showUpcomingNotification(context: Context, scheduledAt: Long, minutesBefore: Int) {
        if (!hasNotificationPermission(context)) return
        createNotificationChannel(context)
        val open = PendingIntent.getActivity(context, scheduledAt.toInt(), Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pause = PendingIntent.getBroadcast(context, scheduledAt.toInt() xor 0x51, Intent(context, NotificationActionReceiver::class.java).putExtra(NotificationActionReceiver.EXTRA_ENABLED, false), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Water reminder")
            .setContentText(if (minutesBefore == 5) "Reminder in five minutes" else "It’s time to drink water")
            .setContentIntent(open).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "Pause", pause).build()
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(scheduledAt.toInt(), notification)
    }

    fun showEvent(context: Context, title: String, message: String, notificationId: Int) {
        if (!hasNotificationPermission(context)) return
        createNotificationChannel(context)
        CoroutineScope(Dispatchers.IO).launch {
            val dao = WaterReminderDatabase.getDatabase(context.applicationContext).reminderDao()
            val settings = dao.getSettingsOnce()
            val hasSchedules = dao.getSchedulesOnce().any { it.enabled }
            val active = settings?.enabled == true && hasSchedules
            val enabledAction = when {
                active -> false
                settings?.enabled == false && hasSchedules -> true
                else -> null
            }
            val open = PendingIntent.getActivity(context, notificationId, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val builder = NotificationCompat.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title).setContentText(message).setContentIntent(open).setAutoCancel(true)
            if (enabledAction != null) {
                val action = PendingIntent.getBroadcast(context, notificationId xor 0x72, Intent(context, NotificationActionReceiver::class.java).putExtra(NotificationActionReceiver.EXTRA_ENABLED, enabledAction), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                builder.addAction(0, if (enabledAction) "Resume" else "Pause", action)
            }
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(notificationId, builder.build())
        }
    }
}
