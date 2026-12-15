package com.aeriotv.android.core.timeshift

import java.io.IOException
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The behaviour the Live Rewind writer and reader rely on, checked on both
 * volumes. The local volume always runs. The SMB volume runs only when
 * AERIO_SMB_TEST is set, as `host[:port]/share[;user;password]`, e.g.
 * `127.0.0.1:4445/rewind` for a throwaway test server; it writes under
 * `AerioTV/LiveRewind/<test folder>` and removes what it wrote.
 */
class TimeshiftVolumeContractTest {
    private val opened = ArrayList<AutoCloseable>()

    @After fun tearDown() { opened.forEach { runCatching { it.close() } } }

    private fun local(): TimeshiftVolume =
        LocalTimeshiftVolume(Files.createTempDirectory("rewind").toFile())

    private fun smbSettings(): SmbSettings? {
        val spec = System.getenv("AERIO_SMB_TEST")?.takeIf { it.isNotBlank() } ?: return null
        val parts = spec.split(';')
        val (host, share) = parts[0].split('/', limit = 2)
        return SmbSettings(true, host, share, "", parts.getOrElse(1) { "" }, parts.getOrElse(2) { "" })
    }

    private fun smb(deviceFolder: String): TimeshiftVolume {
        val settings = smbSettings()
        assumeTrue("AERIO_SMB_TEST not set", settings != null)
        return SmbTimeshiftVolume.connect(settings!!, deviceFolder).also { opened += it }
    }

    private fun bytes(n: Int, seed: Int) = ByteArray(n) { (it * 31 + seed).toByte() }

    private fun readAll(src: VolumeSource, want: Int): ByteArray {
        val out = ByteArray(want)
        var got = 0
        while (got < want) {
            val n = src.read(out, got, minOf(37, want - got)) // small reads, like the extractor
            if (n <= 0) break
            got += n
        }
        assertEquals(want, got)
        return out
    }

    private fun contract(v: TimeshiftVolume) {
        v.deleteRecursively("sess_1")
        v.mkdirs("sess_1")
        assertTrue(v.list("").any { it.name == "sess_1" && it.isDirectory })
        v.writeText("sess_1/meta.json", "{}")

        // Append while a reader follows the growing segment (visible after flush).
        val first = bytes(1000, 1)
        val more = bytes(500, 2)
        v.openAppend("sess_1/seg_1.ts").use { sink ->
            sink.write(first, 0, first.size)
            sink.flush()
            v.openRead("sess_1/seg_1.ts", 0).use { src ->
                assertArrayEquals(first, readAll(src, 1000))
                assertEquals(-1, src.read(ByteArray(10), 0, 10)) // at the head: no data yet
                sink.write(more, 0, more.size)
                sink.flush()
                assertArrayEquals(more, readAll(src, 500)) // growth is visible to the same reader
                assertEquals(1500L, src.position)
            }
        }
        assertEquals(1500L, v.list("sess_1").first { it.name == "seg_1.ts" }.size)

        // Offset open (the reader's wall-time seek).
        v.openRead("sess_1/seg_1.ts", 200).use { src ->
            assertEquals(200L, src.position)
            assertArrayEquals(first.copyOfRange(200, 1000), readAll(src, 800))
        }

        // Ring eviction of a segment a reader still holds. Android (Linux)
        // and SMB with full share access allow it; a Windows test host's
        // own filesystem does not, so there the local volume closes first.
        val held = v.openRead("sess_1/seg_1.ts", 0)
        opened += held
        val windowsLocal = v is LocalTimeshiftVolume && System.getProperty("os.name").startsWith("Windows")
        if (windowsLocal) held.close()
        assertTrue(v.delete("sess_1/seg_1.ts"))
        held.close()
        try {
            v.openRead("sess_1/seg_1.ts", 0).close()
            throw AssertionError("evicted segment still opens")
        } catch (expected: IOException) {
        }

        assertTrue(v.usableSpace() > 0)
        assertTrue(v.deleteRecursively("sess_1"))
        assertTrue(v.list("").none { it.name == "sess_1" })
    }

    @Test fun localVolume() = contract(local())

    @Test fun smbVolume() = contract(smb("contract-test"))

    @Test fun smbDevicesGetSeparateFolders() {
        val a = smb("device-a")
        val b = smb("device-b")
        a.mkdirs("sess_9")
        try {
            assertTrue(b.list("").none { it.name == "sess_9" })
        } finally {
            a.deleteRecursively("sess_9")
        }
    }
}
