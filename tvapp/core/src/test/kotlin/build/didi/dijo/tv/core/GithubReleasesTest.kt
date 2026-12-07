package build.didi.dijo.tv.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GithubReleasesTest {
    // Trimmed shape of GET /repos/{owner}/{repo}/releases/latest.
    private fun release(tag: String, assets: String, draft: Boolean = false, pre: Boolean = false) = """
        {"tag_name":"$tag","name":"$tag","draft":$draft,"prerelease":$pre,
         "assets":[$assets]}
    """
    private val apk = """{"name":"2-dijo-v2-update.apk","size":46716233,"content_type":"application/vnd.android.package-archive",
         "browser_download_url":"https://github.com/didi-build/dijo-games/releases/download/v2/2-dijo-v2-update.apk"}"""
    private val notes = """{"name":"SHA256SUMS","size":347,"browser_download_url":"https://example.invalid/SHA256SUMS"}"""

    @Test fun `picks the apk asset and the version from the tag`() {
        val r = GithubReleases.parse(release("v2", "$notes,$apk"))!!
        assertEquals(2, r.versionCode)
        assertEquals("2-dijo-v2-update.apk", r.apkName)
        assertEquals("https://github.com/didi-build/dijo-games/releases/download/v2/2-dijo-v2-update.apk", r.apkUrl)
        assertEquals(46716233, r.size)
    }

    @Test fun `ignores releases that are not ours or not ready`() {
        assertNull(GithubReleases.parse(release("v2", notes)))                 // no APK attached
        assertNull(GithubReleases.parse(release("version-2", apk)))            // tag not v<code>
        assertNull(GithubReleases.parse(release("v2", apk, draft = true)))
        assertNull(GithubReleases.parse(release("v2", apk, pre = true)))
    }

    @Test fun `tag convention`() {
        assertEquals(12, GithubReleases.versionCodeOf("v12"))
        assertEquals(3, GithubReleases.versionCodeOf(" v3 "))
        assertNull(GithubReleases.versionCodeOf("v0.1.3"))
        assertNull(GithubReleases.versionCodeOf("3"))
    }
}
