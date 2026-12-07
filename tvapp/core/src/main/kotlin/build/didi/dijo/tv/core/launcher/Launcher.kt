package build.didi.dijo.tv.core.launcher

/**
 * The launcher's catalog model and filter rules, ported 1:1 from the web launcher
 * (catalog/contract.ts and launcher/src/lib/filter.ts) so the native spike shows exactly the
 * same games. Plain Kotlin: parsing JSON is the app's job, these rules are unit-tested here.
 */
data class Shelf(val id: String, val name: String)

data class Players(val min: Int, val max: Int?, val bestWith: IntRange?) {
    fun fits(n: Int): Boolean = min <= n && n <= (max ?: Int.MAX_VALUE)

    /** Card label, e.g. "3–8 players", "4+ players", "2 players". */
    val label: String get() = when {
        max == null -> "$min+ players"
        max == min -> "$min players"
        else -> "$min–$max players"
    }
}

data class Game(
    val id: String,
    val name: String,
    val blurb: String,
    val shelf: String,
    val featured: Int?,
    val players: Players,
    /** Site path of the cover image, e.g. "/covers/quip-clash.jpg". */
    val cover: String?,
    /** Site path that starts hosting, e.g. "/host/quip-clash". */
    val host: String,
)

data class Catalog(val shelves: List<Shelf>, val games: List<Game>)

/** D14 player chips: Any · 2 · 3 · 4 · 5–8 · 9+. [range] null = Any. */
enum class PlayerChip(val label: String, val range: IntRange?) {
    ANY("Any", null), TWO("2", 2..2), THREE("3", 3..3), FOUR("4", 4..4),
    FIVE_TO_EIGHT("5–8", 5..8), NINE_PLUS("9+", 9..Int.MAX_VALUE);

    /** Does the game fit ANY count in the range? The best witness is the game's own minimum
     *  clamped into the range: if that count doesn't fit, no count in the range does. */
    fun fits(game: Game): Boolean {
        val r = range ?: return true
        return game.players.fits(game.players.min.coerceIn(r.first, r.last))
    }
}

data class ShelfRow(val shelf: Shelf, val games: List<Game>)

data class LauncherView(val featured: List<Game>, val shelves: List<ShelfRow>) {
    val all: List<Game> get() = shelves.flatMap { it.games }
}

fun buildView(catalog: Catalog, chip: PlayerChip): LauncherView {
    val visible = catalog.games.filter(chip::fits)
    val featured = visible.filter { it.featured != null }.sortedBy { it.featured }
    val shelves = catalog.shelves
        .map { s -> ShelfRow(s, visible.filter { it.shelf == s.id }) }
        .filter { it.games.isNotEmpty() }
    return LauncherView(featured, shelves)
}
