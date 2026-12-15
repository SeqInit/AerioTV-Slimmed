package com.aeriotv.android.core.timeshift

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.aeriotv.android.core.preferences.AppPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Chooses where Live Rewind writes: the SMB share from Settings when it is
 * set up and reachable, else this device's storage. A session keeps the
 * volume it started on (its writer holds it), so a change in Settings takes
 * effect from the next channel.
 *
 * An unreachable share falls back to local storage, so rewind keeps
 * working; the share is not retried for [RETRY_AFTER_FAILURE_MS], so a dead
 * server doesn't add a connect timeout to every channel change.
 */
@Singleton
class TimeshiftStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferences,
) {
    companion object {
        private const val TAG = "TimeshiftStorage"
        private const val RETRY_AFTER_FAILURE_MS = 60_000L
    }

    val local: TimeshiftVolume =
        LocalTimeshiftVolume(File(context.getExternalFilesDir(null) ?: context.filesDir, "LiveRewind"))

    /**
     * This device's folder on the share: `<model>_<ANDROID_ID>`. The model
     * makes it recognisable when browsing the share; ANDROID_ID (unique per
     * device and signing key, and stable across reinstalls) keeps two boxes
     * of the same model apart and lets a reinstall find its old folder.
     */
    @SuppressLint("HardwareIds")
    val deviceFolder: String = run {
        val model = (Build.MODEL ?: "device").replace(Regex("[^A-Za-z0-9_-]+"), "-").trim('-').ifEmpty { "device" }
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() } ?: "unknown"
        "${model}_$id"
    }

    private val lock = Any()
    private var smb: SmbTimeshiftVolume? = null
    private var smbSettings: SmbSettings? = null
    private var failedAtMs = 0L
    private var failedFor: SmbSettings? = null

    /** The volume a new session should write to. Blocks on the network. */
    suspend fun activeVolume(): TimeshiftVolume {
        val settings = prefs.liveRewindSmb.first()
        if (!settings.configured) {
            synchronized(lock) { dropSmbLocked() }
            return local
        }
        synchronized(lock) {
            smb?.let { if (settings == smbSettings && it.isConnected) return it }
            dropSmbLocked()
            if (settings == failedFor && System.currentTimeMillis() - failedAtMs < RETRY_AFTER_FAILURE_MS) return local
            return try {
                SmbTimeshiftVolume.connect(settings, deviceFolder).also {
                    smb = it
                    smbSettings = settings
                    failedFor = null
                    Log.i(TAG, "Live Rewind on ${it.description}")
                }
            } catch (t: Throwable) {
                failedFor = settings
                failedAtMs = System.currentTimeMillis()
                Log.w(TAG, "SMB share unavailable, buffering on this device: $t")
                local
            }
        }
    }

    /** Volumes the retention / budget sweeps cover: always local (crash
     *  leftovers from before a switch to the share), plus the share while
     *  connected. */
    fun sweepVolumes(): List<TimeshiftVolume> = synchronized(lock) {
        listOfNotNull(local, smb?.takeIf { it.isConnected })
    }

    /** Settings > Test Connection: connect with [settings], write and delete a
     *  probe file in this device's folder. Returns the folder path. */
    fun test(settings: SmbSettings): Result<String> = runCatching {
        SmbTimeshiftVolume.connect(settings, deviceFolder).use { v ->
            v.writeText(".aeriotv-probe", "ok")
            v.delete(".aeriotv-probe")
            v.description
        }
    }

    private fun dropSmbLocked() {
        smb?.close()
        smb = null
        smbSettings = null
    }
}
