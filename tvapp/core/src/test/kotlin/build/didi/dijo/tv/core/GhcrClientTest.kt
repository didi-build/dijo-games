package build.didi.dijo.tv.core

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Network test, opt-in (GHCR_TEST=1): proves the anonymous token + manifest flow against a
 * public package (the CLASP relay image). Blob download is not tested here because the spike
 * sandbox blocks pkg-containers.githubusercontent.com; the TV is not behind that proxy.
 */
class GhcrClientTest {
    @Test fun `anonymous pull token and manifest from a public package`() {
        if (System.getenv("GHCR_TEST") != "1") return println("GHCR_TEST!=1, skipped")
        val c = GhcrClient("lumencanvas/clasp-relay")
        val m = c.manifest("latest")
        println("manifest keys: ${m.keys}")
        assertTrue("layers" in m)
        // A Docker image has no APK layer, so latest() reports "no release" rather than failing.
        assertTrue(c.latest("latest") == null)
    }
}
