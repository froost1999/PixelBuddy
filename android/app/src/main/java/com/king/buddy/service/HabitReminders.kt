package com.king.buddy.service

import android.Manifest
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
import androidx.core.content.ContextCompat
import com.king.buddy.BuddyApplication
import com.king.buddy.MainActivity
import com.king.buddy.R
import com.king.buddy.core.habits.Habit

/**
 * Habit reminders while the app is closed: one gentle notification at a time, with
 * "Done" and "In 15 min" buttons that work without opening the app. (While the app is on
 * screen the bunny reminds you itself instead.)
 */
object HabitNotifier {
    const val CHANNEL = "buddy_habits"
    private const val ID = 4242
    const val ACTION_DONE = "com.king.buddy.HABIT_DONE"
    const val ACTION_SNOOZE = "com.king.buddy.HABIT_SNOOZE"
    const val EXTRA_HABIT = "habit"

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Habit reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Water, stretch and walk reminders from your bunny"
            },
        )
    }

    /** Whether reminders can show while the app is closed (Android 13+ asks first). */
    fun allowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun action(context: Context, action: String, habit: Habit, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code,
        Intent(context, HabitReceiver::class.java).setAction(action).putExtra(EXTRA_HABIT, habit.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun show(context: Context, habit: Habit, title: String, text: String) {
        if (!allowed(context)) return
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_paw)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "✓ Done", action(context, ACTION_DONE, habit, 10 + habit.ordinal))
            .addAction(0, "In 15 min", action(context, ACTION_SNOOZE, habit, 20 + habit.ordinal))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, n)
        } catch (e: SecurityException) {
            // permission taken away in the meantime: the in-app reminder still works
        }
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(ID)
}

/** The notification's buttons. */
class HabitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HabitNotifier.cancel(context)
        val graph = (context.applicationContext as BuddyApplication).graphOrNull ?: return
        val habit = Habit.of(intent.getStringExtra(HabitNotifier.EXTRA_HABIT)) ?: return
        when (intent.action) {
            HabitNotifier.ACTION_DONE -> graph.engine.habitDone(habit)
            HabitNotifier.ACTION_SNOOZE -> graph.engine.habitSnooze(habit)
        }
    }
}
