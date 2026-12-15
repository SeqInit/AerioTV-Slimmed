package com.aeriotv.android.feature.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aeriotv.android.core.data.db.dao.ReminderDao
import com.aeriotv.android.core.data.db.entity.ReminderEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * UI face of programme reminders: the Room rows of the current profile and
 * the set / cancel / repeat actions. Scheduling lives in [ReminderScheduler]
 * (the alarm owner); this only launches its calls. Mirrors iOS ReminderManager.
 */
// Task #190: @Stable so the hundreds of guide cells taking this as a
// parameter can SKIP (the same shared instance is passed everywhere; without
// the annotation the unstable ViewModel type defeated skipping on every
// recomposition). Honest: no compose-read mutable fields; UI state flows out
// through [all] and is collected once in GuideScreen.
@androidx.compose.runtime.Stable
@HiltViewModel
class RemindersViewModel @Inject constructor(
    private val dao: ReminderDao,
    private val scheduler: ReminderScheduler,
) : ViewModel() {

    val all: StateFlow<List<ReminderEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Guide / list lookup over [all]: exact slots plus weekly repeats. */
    val index: StateFlow<ReminderIndex> = all.map(::ReminderIndex)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReminderIndex.Empty)

    fun setReminder(
        channelName: String,
        programTitle: String,
        startMillis: Long,
        endMillis: Long,
        channelId: String = "",
        weekly: Boolean = false,
    ) {
        viewModelScope.launch {
            scheduler.set(channelName, channelId, programTitle, startMillis, endMillis, weekly)
        }
    }

    fun cancelReminder(reminderKey: String) {
        viewModelScope.launch { scheduler.cancel(reminderKey) }
    }

    fun setWeekly(reminderKey: String, weekly: Boolean) {
        viewModelScope.launch { scheduler.setRecurring(reminderKey, weekly) }
    }
}
