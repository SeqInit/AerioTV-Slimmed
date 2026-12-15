package com.aeriotv.android.core.timeshift

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What the user typed into Settings > Live Rewind > Rewind Storage. */
data class SmbSettings(
    val enabled: Boolean = false,
    /** Server name or IP, optionally `host:port`. */
    val host: String = "",
    /** Share name, without slashes. */
    val share: String = "",
    /** Optional folder inside the share ("" = share root). */
    val folder: String = "",
    /** Blank = guest. `DOMAIN\user` sets the domain. */
    val username: String = "",
    val password: String = "",
) {
    val configured: Boolean get() = enabled && host.isNotBlank() && share.isNotBlank()
}

/**
 * Live Rewind on an SMB2/3 share (smbj). The root is
 * `<folder>/AerioTV/LiveRewind/<deviceFolder>`: every device writes and
 * sweeps only its own folder, so several devices can share one share.
 *
 * Every file is opened with full share access (read, write, delete), so the
 * reader can follow a segment the writer is still appending to and the ring
 * can delete a segment a reader still holds, as on the local filesystem.
 *
 * smbj's connection multiplexes requests, so the writer thread, the player's
 * reader and the sweeps can use this concurrently. A dropped connection
 * fails the calls; the session's writer closes (its existing write-failure
 * path) and the next session reconnects through [TimeshiftStorage].
 *
 * smbj reports failures as unchecked exceptions (SMBApiException and other
 * SMBRuntimeExceptions). Every call here rethrows them as IOException, the
 * failure the writer, the reader and Media3 already handle: one leaking
 * out of the writer's executor thread was uncaught and killed the app
 * (0.6.6 field report: crash after switching Live Rewind to the share).
 */
class SmbTimeshiftVolume private constructor(
    private val client: SMBClient,
    private val connection: Connection,
    private val session: Session,
    private val diskShare: DiskShare,
    /** Backslash path of the device folder inside the share. */
    private val rootPath: String,
    override val description: String,
) : TimeshiftVolume, Closeable {

    companion object {
        const val APP_FOLDER = "AerioTV\\LiveRewind"
        private const val READ_AHEAD = 256 * 1024

        /**
         * Segment writes are batched up to this many bytes or [FLUSH_MS],
         * whichever comes first. The live tee hands over a few KB at a time;
         * sent as-is that was dozens of synchronous network round trips a
         * second (each also signed by smbj in software), which starved the
         * box and backed up the tee's admission queue into playback stalls
         * (0.6.6 field report). The reader only lags the head by up to one
         * batch, and it is never AT the head: rewind and pause read the past.
         */
        private const val FLUSH_BYTES = 1024 * 1024
        private const val FLUSH_MS = 1_000L

        /** Connects, authenticates and creates this device's folder. Throws on any failure. */
        fun connect(settings: SmbSettings, deviceFolder: String): SmbTimeshiftVolume {
            val client = SMBClient(
                SmbConfig.builder()
                    .withTimeout(15, TimeUnit.SECONDS)
                    .withSoTimeout(15, TimeUnit.SECONDS)
                    .build(),
            )
            try {
                val host = settings.host.trim().removePrefix("\\\\").removePrefix("smb://").trimEnd('/', '\\')
                val port = host.substringAfterLast(':', "").toIntOrNull()
                val hostName = if (port != null) host.substringBeforeLast(':') else host
                val connection = if (port != null) client.connect(hostName, port) else client.connect(hostName)
                val user = settings.username.trim()
                val auth = when {
                    user.isEmpty() -> AuthenticationContext.guest()
                    '\\' in user -> AuthenticationContext(
                        user.substringAfter('\\'), settings.password.toCharArray(), user.substringBefore('\\'),
                    )
                    else -> AuthenticationContext(user, settings.password.toCharArray(), null)
                }
                val session = connection.authenticate(auth)
                val shareName = settings.share.trim().trim('/', '\\')
                val share = session.connectShare(shareName) as? DiskShare
                    ?: throw IOException("\"$shareName\" is not a disk share")
                val folder = settings.folder.trim().replace('/', '\\').trim('\\')
                val root = listOf(folder, APP_FOLDER, deviceFolder).filter { it.isNotEmpty() }.joinToString("\\")
                val volume = SmbTimeshiftVolume(
                    client, connection, session, share, root,
                    description = "\\\\$hostName\\$shareName\\$root",
                )
                volume.mkdirs("")
                return volume
            } catch (t: Throwable) {
                runCatching { client.close() }
                throw t
            }
        }
    }

    val isConnected: Boolean get() = runCatching { connection.isConnected && diskShare.isConnected }.getOrDefault(false)

    private fun p(path: String): String =
        if (path.isEmpty()) rootPath else rootPath + "\\" + path.replace('/', '\\')

    /** Runs [block], rethrowing smbj's unchecked failures as IOException. */
    private inline fun <T> io(what: String, block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw e
    } catch (e: RuntimeException) {
        throw IOException("$what failed: ${(e as? SMBApiException)?.status ?: e.message}", e)
    }

    private fun notFound(e: SMBApiException) = e.status == NtStatus.STATUS_OBJECT_NAME_NOT_FOUND ||
        e.status == NtStatus.STATUS_OBJECT_PATH_NOT_FOUND || e.status == NtStatus.STATUS_NO_SUCH_FILE

    override fun list(dir: String): List<VolumeEntry> = io("list $dir") { listOrEmpty(dir) }

    private fun listOrEmpty(dir: String): List<VolumeEntry> = try {
        diskShare.list(p(dir))
            .filter { it.fileName != "." && it.fileName != ".." }
            .map {
                VolumeEntry(
                    name = it.fileName,
                    isDirectory = it.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L,
                    size = it.endOfFile,
                    lastModified = it.lastWriteTime.toEpochMillis(),
                )
            }
    } catch (e: SMBApiException) {
        if (notFound(e)) emptyList() else throw e
    }

    override fun mkdirs(dir: String) = io("mkdir $dir") {
        var path = ""
        for (part in p(dir).split('\\').filter { it.isNotEmpty() }) {
            path = if (path.isEmpty()) part else "$path\\$part"
            if (!diskShare.folderExists(path)) {
                try {
                    diskShare.mkdir(path)
                } catch (e: SMBApiException) {
                    // Another device creating the shared parents at the same moment.
                    if (e.status != NtStatus.STATUS_OBJECT_NAME_COLLISION) throw e
                }
            }
        }
    }

    private fun open(path: String, access: AccessMask, disposition: SMB2CreateDisposition) =
        diskShare.openFile(p(path), setOf(access), null, SMB2ShareAccess.ALL, disposition, null)

    override fun writeText(path: String, text: String) = io("write $path") {
        open(path, AccessMask.GENERIC_WRITE, SMB2CreateDisposition.FILE_OVERWRITE_IF).use {
            it.write(text.toByteArray(Charsets.UTF_8), 0L)
        }
        Unit
    }

    override fun openAppend(path: String): VolumeSink {
        val file = io("create $path") {
            open(path, AccessMask.GENERIC_WRITE, SMB2CreateDisposition.FILE_OVERWRITE_IF)
        }
        return object : VolumeSink {
            private val pending = ByteArray(FLUSH_BYTES)
            private var pendingLen = 0
            private var offset = 0L
            private var lastFlushMs = System.currentTimeMillis()

            override fun write(buf: ByteArray, off: Int, len: Int) {
                var p = off
                var left = len
                while (left > 0) {
                    val n = minOf(left, pending.size - pendingLen)
                    System.arraycopy(buf, p, pending, pendingLen, n)
                    pendingLen += n
                    p += n
                    left -= n
                    if (pendingLen == pending.size) flush()
                }
                if (pendingLen > 0 && System.currentTimeMillis() - lastFlushMs >= FLUSH_MS) flush()
            }

            override fun flush() {
                if (pendingLen > 0) {
                    io("write $path") { offset += file.write(pending, offset, 0, pendingLen) }
                    pendingLen = 0
                }
                lastFlushMs = System.currentTimeMillis()
            }

            /** Flushes the tail, and closes the handle even when that fails. */
            override fun close() {
                try {
                    flush()
                } finally {
                    runCatching { file.close() }
                }
            }
        }
    }

    override fun openRead(path: String, offset: Long): VolumeSource {
        val file = try {
            open(path, AccessMask.GENERIC_READ, SMB2CreateDisposition.FILE_OPEN)
        } catch (e: SMBApiException) {
            throw IOException(if (notFound(e)) "timeshift segment evicted" else "timeshift read failed: ${e.status}", e)
        } catch (e: RuntimeException) {
            throw IOException("timeshift read failed", e)
        }
        // Read-ahead: ExoPlayer asks for small reads and every SMB read is a
        // network round trip. An end-of-file is never cached, so bytes the
        // writer appends later are picked up on the next read.
        return object : VolumeSource {
            private val ahead = ByteArray(READ_AHEAD)
            private var aheadLen = 0
            private var aheadPos = 0
            private var filePos = offset
            override val position: Long get() = filePos - (aheadLen - aheadPos)

            override fun read(buf: ByteArray, off: Int, len: Int): Int {
                if (aheadPos == aheadLen) {
                    val n = try {
                        file.read(ahead, filePos, 0, ahead.size)
                    } catch (e: RuntimeException) {
                        throw IOException("timeshift read failed", e)
                    }
                    if (n <= 0) return -1
                    filePos += n
                    aheadLen = n
                    aheadPos = 0
                }
                val n = minOf(len, aheadLen - aheadPos)
                System.arraycopy(ahead, aheadPos, buf, off, n)
                aheadPos += n
                return n
            }

            override fun close() {
                runCatching { file.close() }
            }
        }
    }

    override fun delete(path: String): Boolean = try {
        diskShare.rm(p(path)); true
    } catch (e: RuntimeException) {
        false
    }

    override fun deleteRecursively(dir: String): Boolean = try {
        diskShare.rmdir(p(dir), true); true
    } catch (e: SMBApiException) {
        notFound(e)
    } catch (e: RuntimeException) {
        false
    }

    override fun usableSpace(): Long = io("free space") { diskShare.shareInformation.callerFreeSpace }

    override fun close() {
        runCatching { diskShare.close() }
        runCatching { session.close() }
        runCatching { connection.close() }
        runCatching { client.close() }
    }
}
