package com.aeriotv.android.core.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.aeriotv.android.BuildConfig
import com.aeriotv.android.core.preferences.AppPreferences
import com.aeriotv.android.feature.reminders.ReminderScheduler
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Fires once on the first process start after this app is updated in place
 * (system-delivered MY_PACKAGE_REPLACED; any update channel: adb, Play, or
 * the in-app updater).
 *
 * Two jobs:
 *  1. Re-register programme-reminder alarms. AlarmManager drops every alarm
 *     a package had scheduled when that package is replaced, so without this
 *     reminders silently die on each update. Reminders persist in Room;
 *     [ReminderScheduler.rearmAll] re-schedules them (it also runs on app
 *     start and BOOT_COMPLETED, see ReminderRearmReceiver).
 *  2. In-app-updater bookkeeping: delete the staged APK and clear the pending
 *     marker now that the update landed, and stamp the completed version.
 */
@AndroidEntryPoint
class PackageReplacedReceiver : BroadcastReceiver() {

    @Inject lateinit var reminderScheduler: ReminderScheduler
    @Inject lateinit var appPreferences: AppPreferences

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                reminderScheduler.rearmAll()
                cleanUpAfterSelfUpdate(context.applicationContext)
            } catch (t: Throwable) {
                Log.w(TAG, "post-update housekeeping failed", t)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun cleanUpAfterSelfUpdate(context: Context) {
        val pendingJson = appPreferences.updatePendingJsonOnce()
        if (pendingJson.isNotBlank()) {
            appPreferences.setUpdatePendingJson("")
            appPreferences.setUpdateCompletedVersion(BuildConfig.VERSION_NAME)
        }
        // Staged APKs are spent the moment any update lands; reclaim the space.
        File(context.filesDir, "updates").listFiles()?.forEach { it.delete() }
    }

    private companion object { const val TAG = "PackageReplaced" }
}
