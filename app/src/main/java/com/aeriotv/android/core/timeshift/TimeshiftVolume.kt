package com.aeriotv.android.core.timeshift

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Where Live Rewind keeps its buffer: the device's own storage
 * ([LocalTimeshiftVolume]) or a folder on an SMB share
 * ([SmbTimeshiftVolume]). The store, the writer and the reader only see
 * this, so the ring, sweeps and gap logic are the same on both.
 *
 * Paths are relative to the volume's root and '/'-separated:
 * `sess_<start>` for a session directory, `sess_<start>/seg_<wall>.ts`
 * for a segment. The root is this device's own folder, so nothing here can
 * reach another device's buffers on a shared share.
 *
 * Errors surface as [IOException] (or, from the SMB client, a runtime
 * exception the writer already treats as "close the buffer").
 */
interface TimeshiftVolume {
    /** For logs and Settings: "This device" or "\\host\share\…". */
    val description: String

    /** Entries of [dir] ("" = root); empty when the directory is missing. */
    fun list(dir: String): List<VolumeEntry>
    fun mkdirs(dir: String)
    fun writeText(path: String, text: String)
    /** Creates (or truncates) [path] for sequential appends. */
    fun openAppend(path: String): VolumeSink
    /** Opens [path] for reading from [offset]; throws if it is gone. A read
     *  at the end returns -1 and may succeed later as the writer appends. */
    fun openRead(path: String, offset: Long): VolumeSource
    fun delete(path: String): Boolean
    fun deleteRecursively(dir: String): Boolean
    /** Free bytes on the volume. */
    fun usableSpace(): Long
}

data class VolumeEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
)

interface VolumeSink : Closeable {
    /** Appends. A volume may batch these: readers see the bytes after
     *  [flush] or [close] (the share batches; local storage doesn't). */
    fun write(buf: ByteArray, off: Int, len: Int)

    /** Makes everything written so far readable. */
    fun flush() {}
}

interface VolumeSource : Closeable {
    /** Byte position the next [read] starts at. */
    val position: Long
    fun read(buf: ByteArray, off: Int, len: Int): Int
}

/** `<externalFilesDir>/LiveRewind`, the original (and fallback) location. */
class LocalTimeshiftVolume(private val root: File) : TimeshiftVolume {
    override val description = "This device"

    private fun f(path: String) = if (path.isEmpty()) root else File(root, path)

    override fun list(dir: String): List<VolumeEntry> =
        f(dir).listFiles()?.map { VolumeEntry(it.name, it.isDirectory, it.length(), it.lastModified()) }.orEmpty()

    override fun mkdirs(dir: String) { f(dir).mkdirs() }

    override fun writeText(path: String, text: String) = f(path).writeText(text)

    override fun openAppend(path: String): VolumeSink {
        val raf = RandomAccessFile(f(path), "rw").apply { setLength(0) }
        return object : VolumeSink {
            override fun write(buf: ByteArray, off: Int, len: Int) = raf.write(buf, off, len)
            override fun close() = raf.close()
        }
    }

    override fun openRead(path: String, offset: Long): VolumeSource {
        val file = f(path)
        if (!file.exists()) throw IOException("timeshift segment evicted")
        val raf = RandomAccessFile(file, "r")
        raf.seek(offset.coerceAtMost(raf.length()))
        return object : VolumeSource {
            override val position: Long get() = raf.filePointer
            override fun read(buf: ByteArray, off: Int, len: Int) = raf.read(buf, off, len)
            override fun close() = raf.close()
        }
    }

    override fun delete(path: String) = f(path).delete()

    override fun deleteRecursively(dir: String) = f(dir).deleteRecursively()

    override fun usableSpace(): Long = root.apply { mkdirs() }.usableSpace
}
