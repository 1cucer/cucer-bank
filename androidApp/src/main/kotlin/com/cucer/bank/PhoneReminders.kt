package com.cucer.bank

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred

/** Notifications through the alarms of Android. They need not be exact, so the app asks for no permission to be. */
internal class PhoneReminders(private val activity: ComponentActivity) : Reminders {
    private var waiting: CompletableDeferred<Boolean>? = null
    private val question = activity.registerForActivityResult(RequestPermission()) { waiting?.complete(it) }

    override suspend fun allow(): Boolean {
        // Before Android 13 no question was needed. The person could only turn them off in the settings.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        val answer = CompletableDeferred<Boolean>().also { waiting = it }
        question.launch(Manifest.permission.POST_NOTIFICATIONS)
        return answer.await()
    }

    override fun plan(notes: List<Note>) {
        // Kept in plain text for the restart of the phone. A note never contains an amount.
        Alarms.kept(activity).edit().clear().apply { notes.forEachIndexed { index, note -> putString("$index", "${note.on}\n${note.title}\n${note.text}") } }.apply()
        Alarms.set(activity)
    }
}

/** Shows a note when its alarm goes off, and sets the alarms again after a restart, which deletes them. */
class Alarms : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) { set(context); return }
        val (_, title, text) = kept(context).getString(intent.action, null)?.split("\n", limit = 3) ?: return
        kept(context).edit().remove(intent.action).apply()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            // Each has its own number, so that two on one morning do not replace each other.
            intent.action?.toIntOrNull() ?: 0, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build(),
        )
    }

    internal companion object {
        private const val CHANNEL = "reminders"
        /** The morning is early enough to act and late enough not to wake anybody. */
        private const val HOUR = 10
        /** More than are ever planned at once, so that no old alarm is left behind. */
        private const val MOST = 32

        fun kept(context: Context): SharedPreferences = context.getSharedPreferences("notes", Context.MODE_PRIVATE)

        /** Sets one alarm for every kept note and removes all others. A day that has passed goes off at once. */
        fun set(context: Context) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            for (index in 0 until MOST) {
                // The name of the note is the action of the intent, which is what tells alarms apart.
                val alarm = PendingIntent.getBroadcast(context, 0, Intent(context, Alarms::class.java).setAction("$index"), PendingIntent.FLAG_IMMUTABLE)
                val day = kept(context).getString("$index", null)?.substringBefore("\n")
                if (day == null) alarms.cancel(alarm)
                else alarms.setWindow(
                    AlarmManager.RTC_WAKEUP, LocalDate.parse(day).atTime(HOUR, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    // Without a limit Android may put an alarm off by many hours.
                    AlarmManager.INTERVAL_HOUR, alarm,
                )
            }
        }
    }
}
