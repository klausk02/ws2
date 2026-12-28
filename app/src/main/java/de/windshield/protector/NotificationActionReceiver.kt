package de.windshield.protector

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        NotificationManagerCompat.from(context).cancel(FrostCheckWorker.NOTIFICATION_ID)

        when (intent.action) {
            ACTION_COVERED -> {
                val nightKey = intent.getStringExtra(EXTRA_NIGHT_KEY)
                if (nightKey != null) {
                    prefs.edit()
                        .putString(MainActivity.KEY_NATIVE_COVERED_NIGHT, nightKey)
                        .remove(MainActivity.KEY_NATIVE_SNOOZE_UNTIL)
                        .apply()
                }
            }
            ACTION_SNOOZE -> {
                val snoozeUntil = System.currentTimeMillis() + 30 * 60 * 1000L
                prefs.edit().putLong(MainActivity.KEY_NATIVE_SNOOZE_UNTIL, snoozeUntil).apply()
                FrostCheckWorker.scheduleSnooze30Min(context)
            }
        }
    }

    companion object {
        const val ACTION_COVERED = "de.windshield.protector.ACTION_COVERED"
        const val ACTION_SNOOZE = "de.windshield.protector.ACTION_SNOOZE"
        const val EXTRA_NIGHT_KEY = "night_key"
    }
}
