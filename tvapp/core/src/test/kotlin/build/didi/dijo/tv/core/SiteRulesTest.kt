package build.didi.dijo.tv.core

import build.didi.dijo.tv.core.SiteRules.Resolution
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNull

class SiteRulesTest {
    @Test fun `relay url follows the Host header`() {
        assertEquals("ws://192.168.1.20:7330", SiteRules.relayUrlFor("192.168.1.20:8090"))
        assertEquals("ws://127.0.0.1:7330", SiteRules.relayUrlFor("127.0.0.1:8090"))
        assertEquals("ws://bravia.local:7330", SiteRules.relayUrlFor("bravia.local"))
        assertEquals("ws://[fe80::1]:7330", SiteRules.relayUrlFor("[fe80::1]:8090"))
    }

    @Test fun `hostile or missing Host falls back to loopback`() {
        for (h in listOf(null, "", "\"><script>", "a b:80", "[zz]:80", "evil/path")) {
            assertEquals("ws://127.0.0.1:7330", SiteRules.relayUrlFor(h), "for $h")
        }
    }

    @Test fun `html rewrite replaces every placeholder`() {
        val html = """<script>a="${SiteRules.RELAY_PLACEHOLDER}";b="${SiteRules.RELAY_PLACEHOLDER}"</script>"""
        assertEquals("""<script>a="ws://10.0.0.5:7330";b="ws://10.0.0.5:7330"</script>""", SiteRules.rewriteHtml(html, "10.0.0.5:8090"))
    }

    @Test fun `theme is linked last in head of doot pages`() {
        val html = "<html><head><link rel=\"stylesheet\" href=\"/_nuxt/a.css\"></head><body></body></html>"
        val themed = SiteRules.injectTheme(html, "host/over-under")
        assertTrue(themed.startsWith("<html><head><link rel=\"stylesheet\" href=\"/_nuxt/a.css\"><link rel=\"stylesheet\" id=\"dijo-theme\""))
        assertTrue(themed.endsWith("</script></head><body></body></html>"))
        assertEquals("no head", SiteRules.injectTheme("no head", ""))
    }

    @Test fun `host pages, and only host pages, hand the controls to a phone`() {
        val html = "<head></head>"
        val phonesDrive = "/dijo/phones-drive.js"
        assertTrue(phonesDrive in SiteRules.injectTheme(html, "host/over-under"))
        assertTrue(phonesDrive in SiteRules.injectTheme(html, "host/g/abc123"))
        assertTrue(phonesDrive !in SiteRules.injectTheme(html, "play/ABCD"), "phones")
        assertTrue(phonesDrive !in SiteRules.injectTheme(html, ""), "home")
        assertTrue(phonesDrive !in SiteRules.injectTheme(html, "hosting-guide"), "not a host page")
    }

    @Test fun `look decides which stylesheets start enabled`() {
        fun tag(html: String, id: String) = Regex("<link[^>]*id=\"$id\"[^>]*>").find(html)!!.value
        val html = "<head></head>"
        SiteRules.injectTheme(html, "", SiteRules.Look.FULL).let {
            assertTrue("media=\"all\"" in tag(it, "dijo-theme")); assertTrue("not all" in tag(it, "dijo-noblur"))
        }
        SiteRules.injectTheme(html, "", SiteRules.Look.NO_BLUR).let {
            assertTrue("media=\"all\"" in tag(it, "dijo-theme")); assertTrue("media=\"all\"" in tag(it, "dijo-noblur"))
        }
        SiteRules.injectTheme(html, "", SiteRules.Look.OFF).let {
            assertTrue("not all" in tag(it, "dijo-theme")); assertTrue("not all" in tag(it, "dijo-noblur"))
        }
        assertTrue("data-fps=\"true\"" in SiteRules.injectTheme(html, "", fps = true))
    }

    @Test fun `normalize rejects traversal`() {
        assertEquals("", SiteRules.normalize("/"))
        assertEquals("play/ABCD", SiteRules.normalize("/play//ABCD/"))
        assertEquals("a b.txt", SiteRules.normalize("/a%20b.txt"))
        assertNull(SiteRules.normalize("/../etc/passwd"))
        assertNull(SiteRules.normalize("/a/%2e%2e/%2e%2e/x"))
        assertNull(SiteRules.normalize("/a%00b"))
        assertNull(SiteRules.normalize("/%zz"))
    }

    private val files = setOf("index.html", "200.html", "games/index.html", "play/index.html",
        "about.html", "_nuxt/app.js", "covers/x.webp")

    private fun r(p: String) = SiteRules.resolve(p, files::contains)

    @Test fun `resolution order matches S1`() {
        assertEquals(Resolution.File("index.html", false), r(""))
        assertEquals(Resolution.File("_nuxt/app.js", false), r("_nuxt/app.js"))
        assertEquals(Resolution.File("play/index.html", false), r("play"))
        assertEquals(Resolution.File("about.html", false), r("about"))
    }

    @Test fun `unknown routes get the SPA shell, missing assets 404`() {
        assertEquals(Resolution.File("200.html", true), r("play/ABCD"))
        assertEquals(Resolution.File("200.html", true), r("games/category/party"))   // one shell: Doot's
        assertEquals(Resolution.NotFound, r("_nuxt/missing.js"))
        assertEquals(Resolution.NotFound, r("covers/nope.webp"))
    }

    @Test fun `mime types and caching`() {
        assertEquals("text/html; charset=utf-8", SiteRules.contentTypeOf("a/index.html"))
        assertEquals("text/javascript; charset=utf-8", SiteRules.contentTypeOf("_nuxt/x.mjs"))
        assertEquals("font/woff2", SiteRules.contentTypeOf("f.WOFF2"))
        assertEquals("audio/mpeg", SiteRules.contentTypeOf("audio/a.mp3"))
        assertEquals("application/octet-stream", SiteRules.contentTypeOf("noext"))
        assertEquals("no-cache", SiteRules.cacheControlFor("200.html", true))
        assertEquals("public, max-age=31536000, immutable", SiteRules.cacheControlFor("_nuxt/a.js", false))
    }
}
