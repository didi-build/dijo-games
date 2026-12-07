package build.didi.dijo.tv.core.launcher

import kotlin.test.Test
import kotlin.test.assertEquals

class LauncherTest {
    private fun game(id: String, min: Int, max: Int?, shelf: String = "a", featured: Int? = null) =
        Game(id, id, "", shelf, featured, Players(min, max, null), null, "/host/$id")

    private val catalog = Catalog(
        shelves = listOf(Shelf("a", "A"), Shelf("b", "B"), Shelf("empty", "Empty")),
        games = listOf(
            game("duo", 2, 2, "a"), game("party", 3, null, "a", featured = 2),
            game("small", 3, 6, "b", featured = 1), game("big", 6, 12, "b"),
        ),
    )

    @Test fun `any shows everything, empty shelves dropped, featured sorted`() {
        val v = buildView(catalog, PlayerChip.ANY)
        assertEquals(listOf("a", "b"), v.shelves.map { it.shelf.id })
        assertEquals(listOf("small", "party"), v.featured.map { it.id })
        assertEquals(listOf("duo", "party", "small", "big"), v.all.map { it.id })
    }

    @Test fun `chips match the web launcher rules`() {
        fun ids(c: PlayerChip) = buildView(catalog, c).all.map { it.id }
        assertEquals(listOf("duo"), ids(PlayerChip.TWO))
        assertEquals(listOf("party", "small"), ids(PlayerChip.FOUR))
        // 5–8: "big" (6–12) fits at 6, "small" (3–6) fits at 5.
        assertEquals(listOf("party", "small", "big"), ids(PlayerChip.FIVE_TO_EIGHT))
        assertEquals(listOf("party", "big"), ids(PlayerChip.NINE_PLUS))
    }

    @Test fun `player labels`() {
        assertEquals("2 players", Players(2, 2, null).label)
        assertEquals("3+ players", Players(3, null, null).label)
        assertEquals("3–8 players", Players(3, 8, null).label)
    }
}
