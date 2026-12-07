package build.didi.dijo.tv.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateManifestTest {
    private val sha = "a".repeat(64)
    private fun json(code: String = "3", name: String = "\"v3\"", url: String = "\"https://example.com/a.apk\"", sha256: String = "\"$sha\"") =
        """{"versionCode": $code, "versionName": $name, "apkUrl": $url, "sha256": $sha256, "extra": true}"""

    @Test fun `reads the dijo-tv format, unknown keys ignored`() {
        assertEquals(UpdateManifest(3, "v3", "https://example.com/a.apk", sha), UpdateManifest.parse(json()))
    }

    @Test fun `upper-case checksum is accepted as lower-case`() {
        assertEquals(sha, UpdateManifest.parse(json(sha256 = "\"${sha.uppercase()}\""))!!.sha256)
    }

    @Test fun `rejects anything the app should not trust`() {
        assertNull(UpdateManifest.parse(json(url = "\"http://example.com/a.apk\"")), "plain http")
        assertNull(UpdateManifest.parse(json(sha256 = "\"abc\"")), "short checksum")
        assertNull(UpdateManifest.parse(json(code = "0")), "version code 0")
        assertNull(UpdateManifest.parse(json(code = "\"3\"")), "version code as a string")
        assertNull(UpdateManifest.parse(json(name = "\" \"")), "blank version name")
        assertNull(UpdateManifest.parse("""{"versionCode": 3}"""), "missing fields")
        assertNull(UpdateManifest.parse("<html>Not Found</html>"), "not JSON")
        assertNull(UpdateManifest.parse("[1,2]"), "not an object")
    }
}
