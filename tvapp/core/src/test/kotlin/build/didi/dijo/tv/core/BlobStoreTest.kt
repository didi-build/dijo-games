package build.didi.dijo.tv.core

import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BlobStoreTest {
    private val dir = kotlin.io.path.createTempDirectory("blobs").toFile()
    private var clock = 1_000_000_000_000L
    private val store = BlobStore(dir, maxBytes = 10, maxAgeMillis = 1000, now = { clock })

    private fun put(bytes: ByteArray, type: String = "image/png") = runBlocking {
        var sent = false
        store.put("ROOM", type) { buf -> if (sent) -1 else { sent = true; bytes.copyInto(buf); bytes.size } }
    }

    @Test fun `stops reading at the cap`() = runBlocking {
        var reads = 0
        val r = store.put("ROOM", "image/png") { buf -> reads++; buf.fill(1, 0, 4); 4 }  // endless stream
        assertIs<BlobStore.PutResult.Rejected>(r); assertEquals(413, r.status.value)
        assertEquals(3, reads)   // 4 + 4 + 4 > 10: rejected on the third chunk, nothing more read
    }

    @Test fun `old blobs are cleaned up`() {
        val r = put(byteArrayOf(1, 2, 3)); assertIs<BlobStore.PutResult.Stored>(r)
        val file = dir.walk().first { it.isFile }
        file.setLastModified(clock - 5000)
        store.cleanup()
        assertFalse(file.exists()); assertFalse(File(dir, "ROOM").exists())
    }

    @Test fun `get returns the stored type`() {
        val r = put(byteArrayOf(9), "image/webp") as BlobStore.PutResult.Stored
        val (f, type) = store.get("ROOM", r.url.substringAfterLast('/'))!!
        assertEquals("image/webp", type); assertTrue(f.readBytes().contentEquals(byteArrayOf(9)))
    }
}
