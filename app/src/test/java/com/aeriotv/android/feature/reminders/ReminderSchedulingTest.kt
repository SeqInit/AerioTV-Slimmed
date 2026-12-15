package com.aeriotv.android.feature.reminders

import com.aeriotv.android.core.data.db.entity.ReminderEntity
import com.aeriotv.android.core.data.db.entity.reminderKey
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReminderSchedulingTest {
    private val ny = ZoneId.of("America/New_York")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, ny).toInstant().toEpochMilli()

    private fun reminder(channel: String, title: String, start: Long, recurring: Boolean) = ReminderEntity(
        reminderKey = reminderKey(channel, title, start), channelName = channel, programTitle = title,
        startMillis = start, endMillis = start + 3_600_000L, alarmRequestCode = 0,
        profileScope = "", recurring = recurring,
    )

    @Test fun triggerIsFiveMinutesBeforeStart() {
        val start = at(2026, 12, 14, 20)
        assertEquals(start - 5 * 60_000L, ReminderScheduler.triggerAtFor(start, start - 3_600_000L))
    }

    @Test fun triggerInsideLeadFiresAlmostImmediately() {
        val start = at(2026, 12, 14, 20)
        val now = start - 60_000L
        assertEquals(now + 1_000L, ReminderScheduler.triggerAtFor(start, now))
    }

    @Test fun weeklyRollsOneWeekWhenFiredBeforeStart() {
        val start = at(2026, 12, 14, 20)
        assertEquals(at(2026, 12, 21, 20), ReminderScheduler.nextWeeklyStart(start, start - 5 * 60_000L, ny))
    }

    @Test fun weeklySkipsMissedWeeks() {
        val start = at(2026, 12, 14, 20)
        val now = at(2027, 1, 1, 12) // device off for 2.5 weeks
        assertEquals(at(2027, 1, 4, 20), ReminderScheduler.nextWeeklyStart(start, now, ny))
    }

    @Test fun weeklyKeepsLocalTimeAcrossDst() {
        val start = at(2027, 3, 8, 20) // Monday before DST starts (Mar 14, 2027)
        assertEquals(at(2027, 3, 15, 20), ReminderScheduler.nextWeeklyStart(start, start, ny))
    }

    @Test fun indexMatchesExactSlot() {
        val r = reminder("ESPN", "Game", at(2026, 12, 14, 20), recurring = false)
        assertSame(r, ReminderIndex.find(listOf(r), "Game", r.startMillis, ny))
        assertNull(ReminderIndex.find(listOf(r), "Game", at(2026, 12, 21, 20), ny))
    }

    @Test fun indexMatchesWeeklySlotsOnlyOnSameWeekdayAndTime() {
        val r = reminder("ESPN", "Game", at(2026, 12, 14, 20), recurring = true)
        assertSame(r, ReminderIndex.find(listOf(r), "Game", at(2026, 12, 21, 20), ny))
        assertNull(ReminderIndex.find(listOf(r), "Game", at(2026, 12, 22, 20), ny))
        assertNull(ReminderIndex.find(listOf(r), "Game", at(2026, 12, 21, 21), ny))
        assertNull(ReminderIndex.find(listOf(r), "Other", at(2026, 12, 21, 20), ny))
    }
}
