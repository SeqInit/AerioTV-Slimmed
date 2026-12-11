package com.aeriotv.android.core.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The catch-up badge rule shared by the guide grid, Watch and the channel list. */
class CanReplayTest {
    private val day = 86_400_000L
    private val now = 100 * day
    private val channel = M3UChannel(
        id = "disp:x", name = "X", url = "u", catchupDays = 2, catchupStreamId = "1",
    )

    private fun prog(start: Long, end: Long) =
        EPGProgramme(channelId = "x", title = "t", description = "", startMillis = start, endMillis = end, category = "")

    @Test fun endedInsideWindowIsReplayable() {
        assertTrue(channel.canReplay(prog(now - day, now - day + 3_600_000), now))
    }

    @Test fun airingProgrammeIsNot() {
        assertFalse(channel.canReplay(prog(now - 600_000, now + 600_000), now))
    }

    @Test fun startBeforeWindowEdgeIsNotEvenIfEndIsInside() {
        assertFalse(channel.canReplay(prog(now - 2 * day - 600_000, now - 2 * day + 600_000), now))
    }

    @Test fun startExactlyAtWindowEdgeIsReplayable() {
        assertTrue(channel.canReplay(prog(now - 2 * day, now - 2 * day + 600_000), now))
    }

    @Test fun noArchiveIsNeverReplayable() {
        val plain = channel.copy(catchupDays = 0)
        assertFalse(plain.canReplay(prog(now - day, now - day + 600_000), now))
    }
}
