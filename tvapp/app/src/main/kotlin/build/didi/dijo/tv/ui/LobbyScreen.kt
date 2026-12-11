package build.didi.dijo.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.tv.TvGame
import kotlin.math.ceil

/**
 * A game's lobby (design "TV · Game lobby"): who's in (and who's still deciding) mill around
 * the stage; newcomers pop in and everyone shifts to make room. Left: the game, the counts,
 * the join code, and who will start it.
 */
@Composable
fun LobbyScreen(g: TvGame, joinUrl: String?, joinAddress: String?, howToPlay: HowToPlay? = null) {
    val look = lookOf(g.game)
    Row(
        Modifier.fillMaxSize().background(Dijo.Bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(look.color.copy(alpha = 0.20f), Color.Transparent), center = Offset(size.width * 0.7f, size.height * 0.5f), radius = size.width * 0.55f))
        }.padding(start = 48.dp, top = 30.dp, end = 36.dp, bottom = 30.dp),
    ) {
        Column(Modifier.width(315.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Wordmark()
            Eyebrow("Up next · ${g.game.players.first}–${g.game.players.last} players", look.color)
            Display(g.game.title, 44.sp)
            Body("Check your phone: are you in, or watching this one?", 15.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${g.players.size}", color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 20.sp)
                Body(" in · ${g.undecided.size} deciding", 14.sp, maxLines = 1)
            }
            if (howToPlay != null) HowToPlayButton(howToPlay, look.color)
            if (joinUrl != null) JoinCard(joinUrl, joinAddress)
            Spacer(Modifier.weight(1f))
            DriverBanner(g, look.color)
            if (g.watchers.isNotEmpty()) WatchersPill(g.watchers)
        }
        Spacer(Modifier.width(18.dp))
        Crowd(g.players + g.undecided, undecided = g.undecided.map { it.id }.toSet(), driver = g.driver?.id, accent = look.color, modifier = Modifier.weight(1f).fillMaxHeight())
    }
}

/** The lobby's tutorial button: how long it runs, whether it's read aloud, and what OK does. */
class HowToPlay(val seconds: Int, val voiced: Boolean, val onPlay: () -> Unit)

/** "How to play" (D33), focused when the lobby opens so OK plays it straight away. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HowToPlayButton(h: HowToPlay, accent: Color) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(20) {
            androidx.compose.runtime.withFrameMillis { }
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    Surface(
        onClick = h.onPlay,
        modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("how-to-play"),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = accent.copy(alpha = 0.14f), contentColor = Dijo.Ink,
            focusedContainerColor = accent.copy(alpha = 0.26f), focusedContentColor = Dijo.Ink,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, accent.copy(alpha = 0.45f))),
            focusedBorder = Border(BorderStroke(3.dp, Dijo.Ink)),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(accent.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                StrokeIcon(Icons.PLAY, 16.dp, accent, width = 2.4f)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Display("How to play", 18.sp, maxLines = 1, weight = FontWeight.ExtraBold)
                Body("${h.seconds} seconds${if (h.voiced) ", read aloud" else ""} · OK to watch", 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun JoinCard(joinUrl: String, joinAddress: String?) = Row(
    Modifier.clip(RoundedCornerShape(17.dp)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(17.dp)).padding(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Dijo.Ink).padding(6.dp)) { QrCode(joinUrl, 62.dp) }
    Spacer(Modifier.width(14.dp))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Display("Not in yet?", 17.sp, maxLines = 1, weight = FontWeight.ExtraBold)
        Body("Scan with your phone camera${joinAddress?.let { ", or open $it" } ?: ""}", 12.sp)
    }
}

@Composable
private fun DriverBanner(g: TvGame, accent: Color) = Row(
    Modifier.clip(RoundedCornerShape(15.dp)).background(accent.copy(alpha = 0.12f)).border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(15.dp)).padding(horizontal = 15.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    StrokeIcon(Icons.PHONE, 20.dp, accent)
    Spacer(Modifier.width(10.dp))
    val text = g.driver?.let { "${it.name} starts the game from their phone" } ?: "The first to say they're in starts the game"
    Body(text, 14.sp, color = Dijo.Ink, bold = true, maxLines = 2)
}

@Composable
private fun WatchersPill(watchers: List<Member>) = Row(
    Modifier.clip(RoundedCornerShape(50)).background(Dijo.Surface).border(1.dp, Dijo.Line, RoundedCornerShape(50)).padding(start = 6.dp, top = 6.dp, end = 14.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    // Side by side like the launcher's row (overlapped bare characters look cluttered).
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { watchers.take(5).forEach { m -> Avatar(m.character, 26.dp) } }
    Spacer(Modifier.width(10.dp))
    val names = if (watchers.size == 1) "${watchers[0].name} is" else "${watchers.size} are"
    Body("$names watching", 13.sp, maxLines = 1)
}

/** Loose, stable positions for [n] characters in a [w] x [h] stage: a jittered grid, rows offset. */
internal fun crowdPositions(ids: List<String>, w: Float, h: Float): List<Pair<Float, Float>> {
    val n = ids.size
    if (n == 0) return emptyList()
    val cols = when { n <= 2 -> n; n <= 4 -> 2; n <= 9 -> 3; else -> 4 }
    val rows = ceil(n / cols.toFloat()).toInt()
    val cw = w / cols
    val rh = h / rows
    fun jitter(s: String, k: Int): Float { var x = k; for (c in s) x = (x * 31 + c.code) % 9973; return (x % 1000) / 1000f - 0.5f }
    return ids.mapIndexed { i, id ->
        val r = i / cols
        val inRow = if (r == rows - 1) n - r * cols else cols
        val c = i % cols
        val shift = (cols - inRow) * cw / 2 + if (r % 2 == 1) cw * 0.18f else -cw * 0.08f
        (shift + (c + 0.5f) * cw + jitter(id, 7) * cw * 0.34f) to ((r + 0.5f) * rh + jitter(id, 13) * rh * (if (rows >= 4) 0.12f else 0.3f))
    }
}

@Composable
private fun Crowd(people: List<Member>, undecided: Set<String>, driver: String?, accent: Color, modifier: Modifier) = BoxWithConstraints(modifier) {
    if (people.isEmpty()) {
        Body("Waiting for someone to say they're in…", 18.sp, Modifier.align(Alignment.Center), color = Dijo.Mute)
        return@BoxWithConstraints
    }
    val size: Dp = when { people.size > 12 -> 54.dp; people.size > 8 -> 64.dp; else -> 76.dp }
    val positions = crowdPositions(people.map { it.id }, maxWidth.value, maxHeight.value)
    people.forEachIndexed { i, m ->
        key(m.id) {
            val (x, y) = positions[i]
            val ax by animateDpAsState(x.dp, tween(650, easing = FastOutSlowInEasing), label = "x")
            val ay by animateDpAsState(y.dp, tween(650, easing = FastOutSlowInEasing), label = "y")
            val pop = remember { Animatable(0.2f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f)) }
            val bob by rememberInfiniteTransition(label = "bob").animateFloat(
                0f, -6f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse, StartOffset(((m.id.hashCode() and 0x7fff) % 1600))), label = "bob",
            )
            Column(
                Modifier.offset(ax - 52.dp, ay - size / 2 - 10.dp + bob.dp).width(104.dp).scale(pop.value).alpha(if (m.id in undecided) 0.45f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Avatar(m.character, size, label = m.name)
                Text(m.name, color = Dijo.Ink, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                val (tag, color) = when {
                    m.id == driver -> "Driving" to accent
                    m.id in undecided -> "Deciding…" to Dijo.Mute
                    else -> "In" to Dijo.Mute
                }
                Text(tag, color = color, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}
