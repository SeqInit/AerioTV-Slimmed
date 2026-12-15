package com.aeriotv.android.feature.reminders

import androidx.compose.runtime.Immutable
import com.aeriotv.android.core.data.db.entity.ReminderEntity
import java.time.Instant
import java.time.ZoneId

/**
 * Which guide programmes carry a reminder: the programme's own slot, or for a
 * weekly reminder any slot on the same channel with the same title, weekday
 * and local start time (so next week's episode shows its R before the row
 * rolls onto it). Built once per reminder-list change; the guide asks
 * [forChannel] once per row and [find] per drawn cell, which costs nothing
 * on the usual row with no reminders.
 */
@Immutable
class ReminderIndex(reminders: List<ReminderEntity>) {
    private val byChannel: Map<String, List<ReminderEntity>> = reminders.groupBy { it.channelName }

    fun forChannel(channelName: String): List<ReminderEntity> = byChannel[channelName].orEmpty()

    /** The reminder covering [title] at [startMillis] on [channelName], or null. */
    fun find(channelName: String, title: String, startMillis: Long): ReminderEntity? =
        find(forChannel(channelName), title, startMillis)

    companion object {
        val Empty = ReminderIndex(emptyList())

        fun find(
            channelReminders: List<ReminderEntity>,
            title: String,
            startMillis: Long,
            zone: ZoneId = ZoneId.systemDefault(),
        ): ReminderEntity? {
            if (channelReminders.isEmpty()) return null
            channelReminders.firstOrNull { it.startMillis == startMillis && it.programTitle == title }?.let { return it }
            return channelReminders.firstOrNull { r ->
                r.recurring && r.programTitle == title && sameWeeklySlot(r.startMillis, startMillis, zone)
            }
        }

        private fun sameWeeklySlot(a: Long, b: Long, zone: ZoneId): Boolean {
            val za = Instant.ofEpochMilli(a).atZone(zone)
            val zb = Instant.ofEpochMilli(b).atZone(zone)
            return za.dayOfWeek == zb.dayOfWeek && za.toLocalTime() == zb.toLocalTime()
        }
    }
}
