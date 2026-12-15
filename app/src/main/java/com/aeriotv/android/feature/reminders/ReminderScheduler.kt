package com.aeriotv.android.feature.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.aeriotv.android.core.data.db.dao.EpgProgrammeDao
import com.aeriotv.android.core.data.db.dao.PlaylistDao
import com.aeriotv.android.core.data.db.dao.ReminderDao
import com.aeriotv.android.core.data.db.entity.ReminderEntity
import com.aeriotv.android.core.data.db.entity.reminderKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The ONE owner of programme-reminder alarms. Before this, four places built
 * their own PendingIntent (RemindersViewModel, PackageReplacedReceiver,
 * DispatcharrSyncManager, ProfileManager) and all of them scheduled with
 * `setAndAllowWhileIdle`, an INEXACT alarm.
 *
 * WHY REMINDERS DID NOT FIRE. An inexact alarm may be delivered any time in
 * a window after its trigger: on Android 12+ up to an hour late, and before
 * that up to 75% of the lead time late (a reminder set 8 h ahead could land
 * 6 h late). A "5 minutes before" heads-up that arrives after the show
 * started, or after it ended, reads as "the reminder never fired". On top of
 * that, AlarmManager forgets every alarm on reboot and on force-stop, and
 * only a package update re-armed them. Fixes, all here:
 *  - exact `setExactAndAllowWhileIdle` (USE_EXACT_ALARM on 33+,
 *    SCHEDULE_EXACT_ALARM on 31-32, no permission below), with a 1 minute
 *    `setWindow` fallback if the exact permission was revoked;
 *  - [rearmAll] on app start, on BOOT_COMPLETED and on MY_PACKAGE_REPLACED.
 *
 * WEEKLY REMINDERS ([ReminderEntity.recurring]). When a weekly reminder
 * fires, its row rolls forward 7 days ([onFired]) and the next alarm is
 * armed. At that next firing the reminder only shows if the show is still
 * airing: see [stillAiring].
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ReminderDao,
    private val playlistDao: PlaylistDao,
    private val epgDao: EpgProgrammeDao,
) {

    /** Saves a reminder in the current profile and arms its alarm. */
    suspend fun set(
        channelName: String,
        channelId: String,
        programTitle: String,
        startMillis: Long,
        endMillis: Long,
        recurring: Boolean,
    ) {
        val key = reminderKey(channelName, programTitle, startMillis)
        val entity = ReminderEntity(
            reminderKey = key,
            channelName = channelName,
            programTitle = programTitle,
            startMillis = startMillis,
            endMillis = endMillis,
            alarmRequestCode = key.hashCode(),
            playlistId = playlistDao.firstActive()?.id,
            channelId = channelId,
            recurring = recurring,
        )
        dao.upsert(entity)
        schedule(entity)
    }

    /** Deletes a reminder of the current profile and its alarm. */
    suspend fun cancel(reminderKey: String) {
        dao.getOnce(reminderKey)?.let { cancelAlarm(it.alarmRequestCode) }
        dao.delete(reminderKey)
    }

    /** Turns weekly repeat on or off for an existing reminder (same alarm). */
    suspend fun setRecurring(reminderKey: String, recurring: Boolean) {
        val existing = dao.getOnce(reminderKey) ?: return
        dao.upsert(existing.copy(recurring = recurring))
    }

    /**
     * Arms (or re-arms: same request code replaces) the alarm for [entity].
     * A reminder whose start has passed is left alone.
     */
    fun schedule(entity: ReminderEntity) {
        val now = System.currentTimeMillis()
        if (entity.startMillis <= now) return
        val mgr = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_KEY, entity.reminderKey)
            putExtra(ReminderBroadcastReceiver.EXTRA_TITLE, entity.programTitle)
            putExtra(ReminderBroadcastReceiver.EXTRA_CHANNEL_NAME, entity.channelName)
            putExtra(ReminderBroadcastReceiver.EXTRA_CHANNEL_ID, entity.channelId)
            putExtra(ReminderBroadcastReceiver.EXTRA_PROFILE_SCOPE, entity.profileScope)
            putExtra(ReminderBroadcastReceiver.EXTRA_START_MILLIS, entity.startMillis)
            putExtra(ReminderBroadcastReceiver.EXTRA_END_MILLIS, entity.endMillis)
        }
        val pi = PendingIntent.getBroadcast(
            context, entity.alarmRequestCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val triggerAt = triggerAtFor(entity.startMillis, now)
        runCatching {
            val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || mgr.canScheduleExactAlarms()
            if (exactAllowed) {
                mgr.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                // Exact access revoked by the user: a bounded window still
                // beats the open-ended inexact delay that caused the bug.
                mgr.setWindow(AlarmManager.RTC_WAKEUP, triggerAt, FALLBACK_WINDOW_MS, pi)
            }
        }.onFailure { Log.w(TAG, "schedule ${entity.reminderKey} failed", it) }
    }

    /** Cancels the alarm with [requestCode]. Extras don't take part in PendingIntent matching. */
    fun cancelAlarm(requestCode: Int) {
        val mgr = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, requestCode, Intent(context, ReminderBroadcastReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mgr.cancel(pi)
    }

    /**
     * Re-arms every profile's reminders. Weekly reminders whose slot passed
     * while the device was off (or the app force-stopped) roll forward to
     * their next future slot first. Idempotent.
     */
    suspend fun rearmAll() {
        val now = System.currentTimeMillis()
        var armed = 0
        for (r in dao.allScopesOnce()) {
            val live = if (r.recurring && r.startMillis <= now) rollTo(r, nextWeeklyStart(r.startMillis, now)) else r
            if (live.startMillis > now) { schedule(live); armed++ }
        }
        if (armed > 0) Log.i(TAG, "armed $armed reminder alarm(s)")
    }

    /**
     * The alarm for [key] in [scope] went off. Returns the reminder to show,
     * or null when nothing should show: the row is gone (cancelled, or its
     * playlist removed), or it is a weekly reminder whose show is no longer
     * in that slot. A weekly reminder is rolled forward and re-armed either way.
     */
    suspend fun onFired(key: String, scope: String): ReminderEntity? {
        val row = dao.getOnceIn(key, scope) ?: return null
        if (!row.recurring) return row
        val show = stillAiring(row)
        rollTo(row, nextWeeklyStart(row.startMillis, System.currentTimeMillis()))
            .also(::schedule)
        return row.takeIf { show }
    }

    /**
     * "Assuming the show is still airing": the cached guide either has a
     * programme with this title within [SLOT_TOLERANCE_MS] of the slot, or
     * holds no data that far out (nothing to contradict it, so remind). The
     * cache is keyed by tvg-id rather than channel name, so the match is on
     * title and time across the playlist.
     */
    private suspend fun stillAiring(row: ReminderEntity): Boolean {
        val playlistId = row.playlistId ?: playlistDao.firstActive()?.id ?: return true
        val latestEnd = epgDao.latestEnd(playlistId) ?: return true
        if (latestEnd < row.startMillis) return true
        return epgDao.forPlaylistInWindow(
            playlistId, row.startMillis - SLOT_TOLERANCE_MS, row.startMillis + SLOT_TOLERANCE_MS,
        ).any {
            kotlin.math.abs(it.startMillis - row.startMillis) <= SLOT_TOLERANCE_MS &&
                it.title.equals(row.programTitle, ignoreCase = true)
        }
    }

    /** Replaces [row] with the same reminder at [newStart] (the key carries the start). */
    private suspend fun rollTo(row: ReminderEntity, newStart: Long): ReminderEntity {
        val shift = newStart - row.startMillis // keeps the duration
        val key = reminderKey(row.channelName, row.programTitle, newStart)
        val next = row.copy(
            reminderKey = key,
            startMillis = newStart,
            endMillis = row.endMillis + shift,
            alarmRequestCode = key.hashCode(),
        )
        dao.deleteIn(row.reminderKey, row.profileScope)
        dao.upsert(next)
        return next
    }

    companion object {
        private const val TAG = "ReminderScheduler"
        const val LEAD_MS = 5 * 60 * 1000L
        private const val FALLBACK_WINDOW_MS = 60 * 1000L
        private const val SLOT_TOLERANCE_MS = 30 * 60 * 1000L

        /** Five minutes before the start, or a second from now when that has passed. */
        fun triggerAtFor(startMillis: Long, now: Long): Long =
            (startMillis - LEAD_MS).coerceAtLeast(now + 1_000L)

        /**
         * The first weekly slot after [startMillis] that is still in the
         * future. Calendar weeks in [zone], not 168 h, so an 8 PM show stays
         * at 8 PM across a daylight-saving change.
         */
        fun nextWeeklyStart(
            startMillis: Long,
            now: Long,
            zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        ): Long {
            val start = java.time.Instant.ofEpochMilli(startMillis).atZone(zone)
            var weeks = 1L
            while (true) {
                val next = start.plusWeeks(weeks).toInstant().toEpochMilli()
                if (next > now) return next
                weeks++
            }
        }
    }
}
