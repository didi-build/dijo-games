package build.didi.dijo.tv.ui.sunny

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.ui.lookOf

/**
 * The "Sunshine arcade" look (D34): cream ground, sunshine yellow, ink outlines, pink pop.
 * Used by the launcher and the game page; the game screens keep the night theme ([Dijo]) until
 * they get their own design round.
 */
object Sunny {
    val Cream = Color(0xFFFFF4D6)
    val Sun = Color(0xFFFFD23F)
    val SunLight = Color(0xFFFFE27A)
    val Ink = Color(0xFF1B1530)
    val InkSoft = Color(0xFF4D4565)
    val InkMute = Color(0xFF7A7290)
    val Pink = Color(0xFFFF8FC7)
    val Violet = Color(0xFF5B2BE0)
    val VioletEdge = Color(0xFF3E17B3)
    val Lime = Color(0xFFC6F36B)
    val LimeEdge = Color(0xFF7FA62E)
    val GoldEdge = Color(0xFFF0C23A)
    val Red = Color(0xFFFF5D73)
    val White = Color.White

    /** Confetti colours. */
    val Confetti = listOf(
        Color(0xFFFF8FC7), Color(0xFF8BC34A), Color(0xFF5B2BE0), Color(0xFFFF8A3D),
        Color(0xFF4DA3FF), Color(0xFFFFD23F), Color(0xFF5EEAD4), Color(0xFFFF5D73),
    )
}

/**
 * How a game presents itself (D34): its colour and the darker edge under it, a one-line hook,
 * three one-word vibes, and the base name of its sticker images (see [StickerArt]).
 */
data class GameStyle(
    val color: Color,
    val edge: Color,
    val hook: String,
    val vibes: List<String>,
    val art: String?,
)

/** Styles for the catalog's games, by game id. */
internal val GAME_STYLES: Map<String, GameStyle> = mapOf(
    "imposter" to GameStyle(Color(0xFF4DA3FF), Color(0xFF2F7FD6), "One of you is faking it.", listOf("Bluff", "Deduce", "Talk"), "fake_out"),
    "heads-up" to GameStyle(Color(0xFFFF6B5B), Color(0xFFD9473A), "Guess the word on your head.", listOf("Loud", "Acting", "Fast"), "heads_up"),
    "most-likely-to" to GameStyle(Color(0xFFC6F36B), Color(0xFF8DB83A), "Who in this room would…?", listOf("Callouts", "Spicy", "Votes"), "most_likely"),
    "pictionary" to GameStyle(Color(0xFF3FCB6B), Color(0xFF2A9E4F), "Draw fast. Guess faster.", listOf("Drawing", "Race", "Guess"), "doodle_dash"),
    "quip-clash" to GameStyle(Color(0xFFFF8FC7), Color(0xFFD9609F), "Funniest answer wins.", listOf("Laughs", "Writing", "Votes"), "quip_clash"),
    "telestrations" to GameStyle(Color(0xFFFFB86B), Color(0xFFD98A3A), "Draw it, guess it, lose it.", listOf("Drawing", "Chaos", "Chain"), "mixed_signals"),
    "trivia" to GameStyle(Color(0xFF5EEAD4), Color(0xFF2BB39C), "Answer your way out.", listOf("Brains", "Spooky", "Race"), "trivia"),
    "wavelength" to GameStyle(Color(0xFF8E8CFF), Color(0xFF6260D9), "Read each other's minds.", listOf("Clever", "Talky", "Dial"), "wavelength"),
)

/** A game's style; games outside the catalog (tests, future games) get one from their colour and text. */
fun styleOf(game: LoadedGame): GameStyle = GAME_STYLES[game.id] ?: run {
    val look = lookOf(game)
    val hook = game.spec.description?.substringBefore(". ")?.trimEnd('.')?.let { "$it." } ?: game.title
    GameStyle(look.color, look.color.copy(alpha = 1f).darker(), hook, listOf(look.kindLabel), null)
}

private fun Color.darker(f: Float = 0.82f) = Color(red * f, green * f, blue * f, alpha)

/**
 * The design was drawn on a 1280 x 720 page; [u] turns its numbers into this screen's size, so
 * layout code can use the prototype's numbers directly.
 */
class DesignUnit(val px: Dp)

val LocalDesignUnit = compositionLocalOf { DesignUnit(0.75.dp) }

val Number.u: Dp @Composable get() = LocalDesignUnit.current.px * toFloat()
val Number.us: TextUnit @Composable get() = (LocalDesignUnit.current.px.value * toFloat()).sp

/** Lays out [content] on the 1280 x 720 design page, scaled to fill the available width. */
@Composable
fun DesignPage(modifier: Modifier = Modifier.fillMaxSize(), content: @Composable BoxScope.() -> Unit) =
    BoxWithConstraints(modifier) {
        CompositionLocalProvider(LocalDesignUnit provides DesignUnit(maxWidth / 1280f)) { content() }
    }
