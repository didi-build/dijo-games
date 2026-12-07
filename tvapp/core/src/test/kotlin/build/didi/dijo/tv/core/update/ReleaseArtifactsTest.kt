package build.didi.dijo.tv.core.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * A real release's update.json and APK, through the app's own parser and engine: proves what the
 * build writes is what the app accepts. Runs when RELEASE_MANIFEST and RELEASE_APK are set (the
 * release workflow and the local dry run set them); skipped otherwise.
 */
class ReleaseArtifactsTest {
    @Test fun `the built update json and apk pass the app's checks`() = runBlocking {
        val manifestFile = System.getenv("RELEASE_MANIFEST")?.let(::File)
        val apkFile = System.getenv("RELEASE_APK")?.let(::File)
        assumeTrue(manifestFile?.isFile == true && apkFile?.isFile == true, "RELEASE_MANIFEST / RELEASE_APK not set")
        val body = manifestFile!!.readText()
        val m = assertNotNull(UpdateManifest.parse(body), "the app rejects this update.json")

        val dir = Files.createTempDirectory("release-check").toFile()
        try {
            val installed = mutableListOf<ByteArray>()
            val engine = UpdateEngine(
                installedVersionCode = m.versionCode - 1,
                manifestUrl = "https://example.invalid/update.json",
                fetcher = { FetchResult.Ok(body) },
                // Serves the real APK for exactly the URL the manifest names.
                downloader = { url, into, progress ->
                    if (url != m.apkUrl) "unexpected URL $url" else { apkFile!!.copyTo(into, overwrite = true); progress(1f); null }
                },
                files = UpdateFiles(dir),
                installer = { installed += it.readBytes() },
                io = Dispatchers.Unconfined,
            )
            assertEquals(true, engine.check())
            assertEquals(UpdateStatus.ReadyToInstall(m.versionName), engine.status.value)
            assertEquals(InstallResult.STARTED, engine.install())
            assertContentEquals(apkFile!!.readBytes(), installed.single())
        } finally {
            dir.deleteRecursively()
        }
    }
}
