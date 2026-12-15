package com.aeriotv.android.feature.reminders

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeriotv.android.core.data.M3UChannel
import com.aeriotv.android.core.data.db.entity.ReminderEntity
import com.aeriotv.android.core.data.guideMatchKey
import com.aeriotv.android.core.tv.TvActionMenuDialog
import com.aeriotv.android.core.tv.TvMenuAction
import com.aeriotv.android.core.tv.rememberTvMenuGuard
import com.aeriotv.android.feature.movies.tv.TvMediaPage
import com.aeriotv.android.feature.movies.tv.TvRecordingBadge
import com.aeriotv.android.feature.movies.tv.TvRecordingCard
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Reminders tab (side menu, beside DVR): every reminder of the current
 * profile as a DVR-style card grid, soonest first. A card opens its actions:
 * Watch Channel, Show in Guide, Repeat Weekly / Stop Repeating, Delete.
 * One-off reminders whose programme has ended drop off the page (their rows
 * stay for Dispatcharr Sync, which ages them out by end time).
 */
@Composable
fun RemindersTabContent(
    channels: List<M3UChannel>,
    onWatchChannel: (M3UChannel) -> Unit,
    onShowInGuide: (channelGuideKey: String, startMillis: Long) -> Unit,
    viewModel: RemindersViewModel = hiltViewModel(),
) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(30_000L) }
    }
    val upcoming = remember(all, now) {
        all.filter { it.recurring || it.endMillis > now }.sortedBy { it.startMillis }
    }
    // Reminders store the channel's name (the cross-device key) and, from DB
    // v39, its id: resolve by id first, then by name.
    val byId = remember(channels) { channels.associateBy { it.id } }
    val byName = remember(channels) { channels.associateBy { it.name } }
    fun channelOf(r: ReminderEntity): M3UChannel? =
        byId[r.channelId]?.takeIf { r.channelId.isNotBlank() } ?: byName[r.channelName]

    val accent = MaterialTheme.colorScheme.primary
    val timeFmt = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    val dayFmt = remember { SimpleDateFormat("EEE MMM d", Locale.getDefault()) }
    val weekdayFmt = remember { SimpleDateFormat("EEEE", Locale.getDefault()) }
    var menuFor by remember { mutableStateOf<ReminderEntity?>(null) }
    val guard = rememberTvMenuGuard()

    fun actions(r: ReminderEntity): List<TvMenuAction> = buildList {
        val channel = channelOf(r)
        if (channel != null && channel.url.isNotBlank()) {
            add(TvMenuAction("Watch Channel", Icons.Filled.PlayArrow) { onWatchChannel(channel) })
            add(TvMenuAction("Show in Guide", Icons.Outlined.LiveTv) { onShowInGuide(channel.guideMatchKey, r.startMillis) })
        }
        add(
            TvMenuAction(if (r.recurring) "Stop Repeating Weekly" else "Repeat Weekly", Icons.Outlined.Repeat) {
                viewModel.setWeekly(r.reminderKey, !r.recurring)
            },
        )
        add(TvMenuAction("Delete Reminder", Icons.Outlined.Delete, destructive = true) { viewModel.cancelReminder(r.reminderKey) })
    }

    TvMediaPage(
        gridState = com.aeriotv.android.ui.tv.rememberTvMediaGridState(),
        heroPages = emptyList(),
        shelves = emptyList(),
        headerTitle = "Reminders",
        headerCount = upcoming.size,
        columns = 5,
        gridRowSpacing = 22.dp,
        sortActions = emptyList(),
        gridItems = upcoming,
        gridKey = { it.reminderKey },
        gridLabel = { it.programTitle },
        cell = { r, cellScope ->
            val channel = channelOf(r)
            val start = Date(r.startMillis)
            val window = timeFmt.format(start) + " to " + timeFmt.format(Date(r.endMillis))
            TvRecordingCard(
                title = r.programTitle.ifBlank { r.channelName },
                meta = if (r.recurring) "Every ${weekdayFmt.format(start)} · $window"
                else "${dayFmt.format(start)} · $window",
                artUrl = null,
                logoUrl = channel?.tvgLogo?.takeIf { it.isNotBlank() },
                channelName = r.channelName,
                trailing = timeFmt.format(start),
                progress = 0f,
                badge = if (r.recurring) TvRecordingBadge("Weekly", accent, icon = Icons.Outlined.Repeat)
                else TvRecordingBadge(dayFmt.format(start), Color.Black.copy(alpha = 0.6f), icon = Icons.Outlined.Schedule),
                onClick = { menuFor = r; guard.arm() },
                modifier = cellScope.modifier,
                longPressActions = actions(r),
            )
        },
        emptyContent = {
            Text(
                "No Reminders. Set one from a program in the guide.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        pageId = "reminders",
    )

    menuFor?.let { r ->
        TvActionMenuDialog(
            title = r.programTitle.ifBlank { r.channelName },
            actions = actions(r),
            guard = guard,
            onDismiss = { menuFor = null },
        )
    }
}
