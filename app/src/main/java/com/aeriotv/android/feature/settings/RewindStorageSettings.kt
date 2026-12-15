package com.aeriotv.android.feature.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aeriotv.android.core.timeshift.SmbSettings
import com.aeriotv.android.core.timeshift.SmbTimeshiftVolume
import com.aeriotv.android.ui.settings.SettingsActionRow
import com.aeriotv.android.ui.settings.SettingsSectionFooter
import com.aeriotv.android.ui.settings.SettingsSubGroup
import com.aeriotv.android.ui.settings.SettingsTextField
import com.aeriotv.android.ui.settings.SettingsToggleRow
import kotlinx.coroutines.launch

/**
 * Settings > Player > Live Rewind > Rewind Storage: keep the Live Rewind
 * buffer on an SMB share instead of this device. The fields edit a draft;
 * Save stores it (the next channel uses it) and Test Connection tries the
 * draft without saving. The toggle saves on its own.
 */
@Composable
fun ColumnScope.RewindStorageGroup(viewModel: SettingsViewModel) {
    val saved by viewModel.liveRewindSmb.collectAsStateWithLifecycle(initialValue = null)
    val current = saved ?: return
    var draft by remember(current) { mutableStateOf(current) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val folderHint = "${SmbTimeshiftVolume.APP_FOLDER.replace('\\', '/')}/${viewModel.liveRewindDeviceFolder}"

    SettingsSubGroup(
        title = "Rewind Storage",
        summary = if (current.configured) "\\\\${current.host}\\${current.share}" else "This Device",
        leadingIcon = Icons.Filled.Lan,
        footer = "Buffered video goes to a folder for this device only ($folderHint), so several devices can share one share. " +
            "If the share can't be reached, Live Rewind buffers on this device. Changes apply from the next channel.",
    ) {
        SettingsToggleRow(
            title = "Store on Network Share (SMB)",
            subtitle = "Keep the rewind buffer on a NAS or PC instead of this device",
            leadingIcon = Icons.Filled.Lan,
            checked = current.enabled,
            onCheckedChange = { on -> viewModel.setLiveRewindSmb(current.copy(enabled = on)) },
        )
        if (current.enabled) {
            SettingsTextField(
                label = "Server",
                value = draft.host,
                onValueChange = { draft = draft.copy(host = it) },
                placeholder = "192.168.1.10 or nas.local",
            )
            SettingsTextField(
                label = "Share",
                value = draft.share,
                onValueChange = { draft = draft.copy(share = it) },
                placeholder = "media",
            )
            SettingsTextField(
                label = "Folder (optional)",
                value = draft.folder,
                onValueChange = { draft = draft.copy(folder = it) },
                placeholder = "Path inside the share",
            )
            SettingsTextField(
                label = "Username",
                value = draft.username,
                onValueChange = { draft = draft.copy(username = it) },
                helper = "Blank for guest access. Use DOMAIN\\user for a domain account.",
            )
            SettingsTextField(
                label = "Password",
                value = draft.password,
                onValueChange = { draft = draft.copy(password = it) },
                secure = true,
                secureLabel = "password",
            )
            val complete = draft.host.isNotBlank() && draft.share.isNotBlank()
            SettingsActionRow(
                label = "Test Connection",
                leadingIcon = Icons.Filled.NetworkCheck,
                enabled = complete && !testing,
                running = testing,
                statusLine = status,
                statusIsError = statusIsError,
                onClick = {
                    testing = true
                    status = null
                    scope.launch {
                        val result = viewModel.testLiveRewindSmb(draft.copy(enabled = true))
                        testing = false
                        statusIsError = result.isFailure
                        status = result.fold(
                            onSuccess = { "Connected. Writing to $it" },
                            onFailure = { "Couldn't connect: ${it.message ?: it::class.simpleName}" },
                        )
                    }
                },
            )
            SettingsActionRow(
                label = "Save",
                leadingIcon = Icons.Filled.Save,
                enabled = complete && draft != current,
                onClick = { viewModel.setLiveRewindSmb(draft.copy(enabled = true)) },
            )
            if (!complete) SettingsSectionFooter("Enter a server and a share to use network storage.")
        }
    }
}
