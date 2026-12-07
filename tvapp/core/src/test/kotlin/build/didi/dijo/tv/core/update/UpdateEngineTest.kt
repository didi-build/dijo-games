package build.didi.dijo.tv.core.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class UpdateEngineTest {
    private val dir: File = Files.createTempDirectory("updates").toFile()
    private val files = UpdateFiles(dir)
    private val fetcher = ScriptedFetcher()
    private val downloader = FakeDownloader()
    private val installer = RecordingInstaller()
    private var now = Instant.parse("2026-12-24T18:00:00Z")

    private fun engine(installed: Long = 2) = UpdateEngine(
        installedVersionCode = installed, manifestUrl = "https://example.com/update.json",
        fetcher = fetcher, downloader = downloader, files = files, installer = installer,
        clock = { now }, io = Dispatchers.Unconfined,
    )

    @AfterTest fun cleanup() { dir.deleteRecursively() }

    @Test fun `up to date, same version, nothing downloaded`() = runBlocking {
        fetcher.answer = manifest(versionCode = 2)
        val e = engine(installed = 2)
        assertTrue(e.check())
        assertEquals(UpdateStatus.UpToDate(now), e.status.value)
        assertEquals(0, downloader.calls)
    }

    @Test fun `no release yet (404) counts as up to date`() = runBlocking {
        fetcher.answer = FetchResult.Failed("HTTP 404", 404)
        val e = engine()
        assertTrue(e.check())
        assertEquals(UpdateStatus.UpToDate(now), e.status.value)
        assertEquals(now, e.lastChecked)
    }

    @Test fun `server errors and network failures are failures`() = runBlocking {
        val e = engine()
        fetcher.answer = FetchResult.Failed("HTTP 500", 500)
        assertFalse(e.check())
        fetcher.answer = FetchResult.Failed("UnknownHostException: github.com")
        assertFalse(e.check())
        fetcher.answer = FetchResult.Ok("<html>oops</html>")
        assertFalse(e.check())
        assertEquals(UpdateStatus.UpToDate(null), e.status.value)
    }

    @Test fun `newer version downloads quietly, verifies, and stays ready across restarts`() = runBlocking {
        fetcher.answer = manifest(versionCode = 3)
        val e = engine()
        assertTrue(e.check())
        assertEquals(UpdateStatus.ReadyToInstall("v3"), e.status.value)
        assertContentEquals(ApkBytes, files.apk.readBytes())
        assertFalse(files.partial.exists())
        assertEquals(listOf(0.5f, 1f), downloader.progress)
        assertTrue(installer.installed.isEmpty(), "never installs on its own")

        // App restarted: still ready, and the next check doesn't download again.
        val after = engine()
        assertEquals(UpdateStatus.ReadyToInstall("v3"), after.status.value)
        assertTrue(after.check())
        assertEquals(1, downloader.calls)
    }

    @Test fun `bad checksum, nothing kept, nothing offered`() = runBlocking {
        fetcher.answer = manifest(sha = "0".repeat(64))
        val e = engine()
        assertFalse(e.check())
        assertEquals(UpdateStatus.UpToDate(null), e.status.value)
        assertFalse(files.apk.exists()); assertFalse(files.partial.exists())
        assertEquals(InstallResult.NOTHING_READY, e.install())
    }

    @Test fun `failed download reports failure, and the retry succeeds`() = runBlocking {
        fetcher.answer = manifest()
        downloader.error = "SocketTimeoutException"
        val e = engine()
        assertFalse(e.check())
        assertFalse(files.partial.exists())
        assertEquals(UpdateStatus.UpToDate(null), e.status.value)

        downloader.error = null
        assertTrue(e.check())
        assertEquals(UpdateStatus.ReadyToInstall("v3"), e.status.value)
        assertEquals(2, downloader.calls)
    }

    @Test fun `install hands over exactly the verified bytes and marks it started by us`() = runBlocking {
        fetcher.answer = manifest()
        val e = engine()
        e.check()
        assertEquals(InstallResult.STARTED, e.install())
        assertContentEquals(ApkBytes, installer.installed.single())
        assertTrue(files.takeInstalling(now.plusSeconds(60)), "new version knows to reopen")
        assertFalse(files.takeInstalling(now.plusSeconds(60)), "the mark is used once")
    }

    @Test fun `file changed before install, not installed, deleted, check again`() = runBlocking {
        fetcher.answer = manifest()
        val e = engine()
        e.check()
        files.apk.writeBytes("tampered".toByteArray())
        assertEquals(InstallResult.FILE_CHANGED, e.install())
        assertTrue(installer.installed.isEmpty())
        assertFalse(files.apk.exists())
        assertEquals(UpdateStatus.UpToDate(now), e.status.value)
        assertTrue(e.check())  // and the next check downloads it again
        assertEquals(UpdateStatus.ReadyToInstall("v3"), e.status.value)
    }

    @Test fun `file gone before install, not installed`() = runBlocking {
        fetcher.answer = manifest()
        val e = engine()
        e.check()
        files.apk.delete()
        assertEquals(InstallResult.FILE_CHANGED, e.install())
        assertTrue(installer.installed.isEmpty())
    }

    @Test fun `after the update installs, the new version cleans up`() = runBlocking {
        fetcher.answer = manifest(versionCode = 3)
        engine(installed = 2).apply { check(); install() }
        assertTrue(files.apk.exists())

        val updated = engine(installed = 3)   // the new version starts
        assertFalse(files.apk.exists())
        assertEquals(UpdateStatus.UpToDate(now), updated.status.value)
        assertTrue(updated.check())
        assertEquals(1, downloader.calls)
    }

    @Test fun `a newer release replaces a ready older one`() = runBlocking {
        fetcher.answer = manifest(versionCode = 3)
        val e = engine()
        e.check()
        val v4 = "dijo games v4".toByteArray()
        downloader.bytes = v4
        fetcher.answer = manifest(versionCode = 4, versionName = "v4", sha = sha256(v4))
        assertTrue(e.check())
        assertEquals(UpdateStatus.ReadyToInstall("v4"), e.status.value)
        assertContentEquals(v4, files.apk.readBytes())
    }

    @Test fun `leftovers are dropped on start`() {
        dir.mkdirs()
        files.partial.writeBytes(byteArrayOf(1, 2))
        files.apk.writeBytes(byteArrayOf(3))   // not vouched for by state.json
        val e = engine()
        assertFalse(files.partial.exists()); assertFalse(files.apk.exists())
        assertNotNull(e.status.value as? UpdateStatus.UpToDate)
    }

    @Test fun `reopen mark expires`() {
        files.markInstalling(now)
        assertFalse(files.takeInstalling(now.plus(UpdateFiles.INSTALL_WINDOW).plusSeconds(1)))
    }
}
