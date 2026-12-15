package com.aeriotv.android.feature.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aeriotv.android.MainActivity
import com.aeriotv.android.R
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Fires when an AlarmManager-scheduled reminder hits its trigger time.
 *
 * Foreground intercept (iOS ReminderManager parity): if the app is in the
 * foreground we route the reminder to [ReminderBannerBus] for an in-app
 * banner overlay instead of a system notification. When backgrounded we post
 * the notification as before; tapping it opens the app.
 */
class ReminderBroadcastReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReminderReceiverEntryPoint {
        fun reminderBannerBus(): ReminderBannerBus
        fun reminderScheduler(): ReminderScheduler
    }

    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_REMINDER_KEY) ?: return
        val entryPoint = EntryPointAccessors
            .fromApplication(context.applicationContext, ReminderReceiverEntryPoint::class.java)
        val scope = intent.getStringExtra(EXTRA_PROFILE_SCOPE)
        if (scope == null) {
            // Debug Test Reminder (and alarms armed by builds before the
            // scheduler, which re-arms over them on start): extras only.
            val title = intent.getStringExtra(EXTRA_TITLE) ?: return
            show(
                context, entryPoint.reminderBannerBus(),
                ReminderBannerData(
                    channelId = intent.getStringExtra(EXTRA_CHANNEL_ID).orEmpty(),
                    channelName = intent.getStringExtra(EXTRA_CHANNEL_NAME).orEmpty(),
                    programTitle = title,
                    reminderKey = key,
                    startMillis = intent.getLongExtra(EXTRA_START_MILLIS, 0L).takeIf { it > 0L },
                    endMillis = intent.getLongExtra(EXTRA_END_MILLIS, 0L).takeIf { it > 0L },
                ),
            )
            return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val row = entryPoint.reminderScheduler().onFired(key, scope) ?: return@launch
                show(
                    context, entryPoint.reminderBannerBus(),
                    ReminderBannerData(
                        channelId = row.channelId,
                        channelName = row.channelName,
                        programTitle = row.programTitle,
                        reminderKey = row.reminderKey,
                        // Always carried: a weekly row has already moved on to
                        // next week, so the banner's Record can't read it back.
                        startMillis = row.startMillis,
                        endMillis = row.endMillis,
                    ),
                )
            } catch (t: Throwable) {
                android.util.Log.w("ReminderReceiver", "reminder $key failed", t)
            } finally {
                pending.finish()
            }
        }
    }

    /** Foreground -> in-app banner; background -> system notification. */
    private fun show(context: Context, bus: ReminderBannerBus, data: ReminderBannerData) {
        if (bus.isForeground) {
            bus.post(data)
            return
        }
        val title = data.programTitle
        val channelName = data.channelName
        val key = data.reminderKey

        ensureChannel(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingTap = PendingIntent.getActivity(
            context, 0, tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText("Starting soon on $channelName")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pendingTap)
            .build()

        val mgr = context.getSystemService(NotificationManager::class.java)
        mgr.notify(key.hashCode(), notification)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java)
        // The first channel was IMPORTANCE_DEFAULT, which on Google TV only
        // files the reminder in the notification panel without popping up.
        // A channel's importance can't be raised after creation, so the
        // reminders moved to a new HIGH channel and the old one goes.
        mgr.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        if (mgr.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Programme reminders",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Heads-up when a programme you set a reminder on is about to start."
            setShowBadge(true)
        }
        mgr.createNotificationChannel(channel)
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CHANNEL_NAME = "extra_channel"
        const val EXTRA_CHANNEL_ID = "extra_channel_id"
        const val EXTRA_REMINDER_KEY = "extra_key"
        /** The reminder row's profile scope; present on every scheduler alarm. */
        const val EXTRA_PROFILE_SCOPE = "extra_profile_scope"
        // Programme window. The banner uses it in preference to the Room row.
        const val EXTRA_START_MILLIS = "extra_start_millis"
        const val EXTRA_END_MILLIS = "extra_end_millis"
        private const val CHANNEL_ID = "aeriotv_reminders_high"
        private const val LEGACY_CHANNEL_ID = "aeriotv_reminders"
    }
}
