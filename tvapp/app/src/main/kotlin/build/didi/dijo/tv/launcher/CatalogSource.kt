package build.didi.dijo.tv.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import build.didi.dijo.tv.HostState
import build.didi.dijo.tv.core.launcher.Catalog
import build.didi.dijo.tv.core.launcher.Game
import build.didi.dijo.tv.core.launcher.Players
import build.didi.dijo.tv.core.launcher.Shelf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Reads the launcher catalog and covers straight from the site the service extracted
 * (games/catalog.json and covers/), the same files the web launcher fetches over HTTP.
 */
object CatalogSource {
    /** Waits (up to ~30 s) for the service to extract the site, then parses the catalog. */
    suspend fun load(): Catalog = withContext(Dispatchers.IO) {
        repeat(60) {
            val dir = HostState.siteDir
            if (dir != null) {
                val f = File(dir, "games/catalog.json")
                if (f.isFile) return@withContext parse(f.readText())
            }
            delay(500)
        }
        error("the games site was not ready after 30 s")
    }

    internal fun parse(json: String): Catalog {
        val root = JSONObject(json)
        val shelves = root.getJSONArray("shelves").let { a ->
            (0 until a.length()).map { a.getJSONObject(it).let { s -> Shelf(s.getString("id"), s.getString("name")) } }
        }
        val games = root.getJSONArray("games").let { a ->
            (0 until a.length()).map { i ->
                val g = a.getJSONObject(i)
                val p = g.getJSONObject("players")
                val best = p.optJSONArray("bestWith")?.let { it.getInt(0)..it.getInt(1) }
                Game(
                    id = g.getString("id"),
                    name = g.getString("name"),
                    blurb = g.optString("blurb"),
                    shelf = g.getString("shelf"),
                    featured = if (g.isNull("featured")) null else g.getInt("featured"),
                    players = Players(p.getInt("min"), if (p.isNull("max")) null else p.getInt("max"), best),
                    cover = if (g.isNull("cover")) null else g.getString("cover"),
                    host = g.getString("host"),
                )
            }
        }
        return Catalog(shelves, games)
    }
}

/**
 * Decodes covers (2560x1440 JPEGs) down to card or hero size, cached. RGB_565 halves memory for
 * cards (covers have no alpha); heroes need ARGB for their faded edges.
 */
object Covers {
    /** CARD: opaque, quarter size. HERO: half size with its left, top and bottom edges faded to
     *  transparent (baked into the bitmap), so it melts into the page behind it. */
    enum class Size(val sample: Int) { CARD(4), HERO(2) }

    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun load(path: String, size: Size): Bitmap? {
        val key = "${size.name}:$path"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            val dir = HostState.siteDir ?: return@withContext null
            val f = File(dir, path.trimStart('/'))
            if (!f.isFile) return@withContext null
            val opts = BitmapFactory.Options().apply { inSampleSize = size.sample; inPreferredConfig = Bitmap.Config.RGB_565 }
            val bmp = BitmapFactory.decodeFile(f.path, opts) ?: return@withContext null
            (if (size == Size.HERO) fadeEdges(bmp) else bmp).also { cache.put(key, it) }
        }
    }

    fun cached(path: String, size: Size): Bitmap? = cache.get("${size.name}:$path")

    /** Multiplies each pixel's alpha by a left-edge ramp and a top/bottom ramp. Done on the
     *  pixels directly (~1M ints, a few ms) so it looks the same on every device. */
    internal fun fadeEdges(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val col = FloatArray(w) { x -> fadeX(x / (w - 1f)) }
        for (y in 0 until h) {
            val ry = fadeY(y / (h - 1f))
            val row = y * w
            for (x in 0 until w) {
                val a = (255 * col[x] * ry).toInt()
                px[row + x] = (a shl 24) or (px[row + x] and 0x00FFFFFF)
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** 0 at the left edge, eased up to fully opaque at 70% of the width. */
    private fun fadeX(t: Float): Float = smooth((t / 0.7f).coerceIn(0f, 1f))
    /** Soft top (first 18%) and bottom (last 45%). */
    private fun fadeY(t: Float): Float = smooth((t / 0.18f).coerceIn(0f, 1f)) * smooth(((1f - t) / 0.45f).coerceIn(0f, 1f))
    private fun smooth(t: Float) = t * t * (3 - 2 * t)
}
