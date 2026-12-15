package com.aeriotv.android.feature.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Re-arms reminder alarms when AlarmManager has lost them or they need
 * re-issuing: after a reboot (alarms don't survive one; a TV that is
 * unplugged or power-cycled overnight lost every reminder) and when the user
 * grants exact-alarm access (API 31+), so alarms armed with the inexact
 * fallback become exact. Package updates are handled by PackageReplacedReceiver.
 */
@AndroidEntryPoint
class ReminderRearmReceiver : BroadcastReceiver() {

    @Inject lateinit var scheduler: ReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> Unit
            else -> return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                scheduler.rearmAll()
            } catch (t: Throwable) {
                Log.w("ReminderRearm", "re-arm after ${intent.action} failed", t)
            } finally {
                pending.finish()
            }
        }
    }
}
