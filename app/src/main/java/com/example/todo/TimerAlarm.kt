package com.example.todo

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Schedules the "phase finished" notification so it fires even if the app is in the background. */
object TimerAlarm {
    const val CHANNEL_ID = "pomodoro"
    private const val REQUEST_CODE = 1

    private fun pending(context: Context, title: String, text: String): PendingIntent {
        val intent = Intent(context, TimerReceiver::class.java)
            .putExtra("title", title)
            .putExtra("text", text)
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun schedule(context: Context, triggerElapsedMs: Long, phase: Phase) {
        val (title, text) = when (phase) {
            Phase.Focus -> "Focus session complete" to "Nice work. Time for a break."
            else -> "Break's over" to "Ready for the next focus session?"
        }
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            triggerElapsedMs,
            pending(context, title, text),
        )
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, "", ""))
    }
}

class TimerReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission") // checked below
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                TimerAlarm.CHANNEL_ID, "Pomodoro timer", NotificationManager.IMPORTANCE_HIGH,
            ),
        )

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, TimerAlarm.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(intent.getStringExtra("title"))
            .setContentText(intent.getStringExtra("text"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()
        NotificationManagerCompat.from(context).notify(1, notification)
    }
}
