package build.didi.dijo.tv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.tutorial.Tutorial
import build.didi.dijo.tv.core.tutorial.Tutorials
import build.didi.dijo.tv.ui.preview.BeatBars
import build.didi.dijo.tv.ui.preview.BeatClock
import build.didi.dijo.tv.ui.preview.ScenePicture
import build.didi.dijo.tv.ui.preview.StageFrame
import build.didi.dijo.tv.ui.preview.rememberBeatClock
import kotlinx.coroutines.delay

/** The update corner of the launcher: a check button, or the "Update ready" pill. */
data class UpdateUi(val checkLabel: String?, val readyVersion: String?)

/** Player-count filter values: null means any number. */
private val FILTER_VALUES: List<Int?> = listOf(null) + (2..12).toList()

/**
 * The launcher (D24, design "Launcher F"): the focused game fills the screen; a dock on the
 * right holds the player filter, the music toggle, the games and the update corner. Who is
 * here tonight and the join code sit top-left. OK on a game picks it for everyone.
 */
@Composable
fun LauncherScreen(
    games: List<LoadedGame>,
    here: List<Member>,
    joinUrl: String?,
    musicOn: Boolean,
    update: UpdateUi,
    onPlay: (LoadedGame) -> Unit,
    onToggleMusic: () -> Unit,
    onCheckUpdates: () -> Unit,
    onShowUpdate: () -> Unit,
) {
    var focusedId by rememberSaveable { mutableStateOf(games.firstOrNull()?.id) }
    // The filter follows how many are here, until someone changes it by hand.
    var chosenFilter by rememberSaveable { mutableStateOf<Int?>(null) }
    var filterTouched by rememberSaveable { mutableStateOf(false) }
    val autoFilter = here.count { it.connected }.takeIf { it >= 2 }?.coerceAtMost(12)
    val filter = if (filterTouched) chosenFilter else autoFilter
    // Steps from the latest value, so quick presses all count.
    fun stepFilter(by: Int) {
        val i = FILTER_VALUES.indexOf(if (filterTouched) chosenFilter else autoFilter).coerceAtLeast(0)
        chosenFilter = FILTER_VALUES[(i + by).coerceIn(0, FILTER_VALUES.lastIndex)]
        filterTouched = true
    }
    val focused = games.firstOrNull { it.id == focusedId } ?: games.firstOrNull()
    val look = focused?.let(::lookOf)
    val glow by animateColorAsState(look?.color ?: Dijo.Iris, tween(400), label = "glow")

    // The preview (D33): a game left selected for 4 s plays its scenes silently behind the hero.
    // When it's done the selection moves on to the next game and plays that one, so a room
    // left on the launcher tours every game. Any button stops it and starts the 4 s again.
    var presses by remember { mutableIntStateOf(0) }
    var previewing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Tutorial?>(null) }
    var run by remember { mutableIntStateOf(0) }
    /** Touring: the selection was moved on by a preview ending, not by a person. */
    var touring by remember { mutableStateOf(false) }
    var moveTo by remember { mutableStateOf<FocusMove?>(null) }
    var replays by remember { mutableIntStateOf(0) }
    LaunchedEffect(focused?.id, presses, replays) {
        previewing = false
        delay(if (touring) TOUR_DELAY_MS else PREVIEW_DELAY_MS)
        preview = focused?.let { Tutorials.of(it.id) } ?: return@LaunchedEffect
        run++
        previewing = true
    }
    fun nextInTour() {
        val here = games.indexOfFirst { it.id == focused?.id }
        val next = (1..games.size).map { games[(here + it) % games.size] }
            .firstOrNull { g -> (filter == null || filter in g.players) && Tutorials.of(g.id) != null }
        touring = true
        if (next == null || next.id == focused?.id) replays++ else moveTo = FocusMove(next.id, (moveTo?.n ?: 0) + 1)
    }
    val shown by animateFloatAsState(
        if (previewing) 1f else 0f, tween(if (previewing) 900 else 350), label = "preview",
        finishedListener = { if (it == 0f) preview = null },
    )
    val clock = preview?.let { t -> key(run) { rememberBeatClock(t, loop = false, onEnd = ::nextInTour) } }

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) { presses++; touring = false }; false }
            .background(Dijo.Bg)
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(glow.copy(alpha = 0.30f), Color.Transparent), center = Offset(size.width * 0.2f, size.height * 0.6f), radius = size.width * 0.55f))
            },
    ) {
        if (look != null) {
            StrokeIcon(look.icon, 390.dp, look.color, Modifier.offset(250.dp, 125.dp).alpha(0.14f * (1f - shown)), width = 0.7f)
        }
        if (clock != null && shown > 0f) {
            ScenePicture(clock, StageFrame.Launcher, Modifier.fillMaxSize().alpha(shown).testTag("launcher-preview"))
            // Darken under the title so it stays readable over the scene.
            Box(Modifier.fillMaxSize().alpha(shown).background(Brush.verticalGradient(0.45f to Color.Transparent, 0.82f to Dijo.Bg.copy(alpha = 0.9f))))
        }
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = 48.dp, top = 30.dp, end = 30.dp, bottom = 33.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Wordmark()
                    Spacer(Modifier.weight(1f))
                    HerePill(here, joinUrl)
                }
                Spacer(Modifier.weight(1f))
                if (focused != null && look != null) {
                    if (clock != null && shown > 0f) HowToLine(clock, look.color, Modifier.alpha(shown).padding(bottom = 14.dp))
                    // While touring the details stay aside between games, so the tour flows on.
                    GamePreview(focused, look, details = !previewing && !touring)
                } else {
                    Display("No games yet", 56.sp)
                    Body("Games are Markdown files in the app's games folder.", 18.sp)
                }
            }
            Dock(
                games = games,
                filter = filter,
                onFilterStep = ::stepFilter,
                musicOn = musicOn,
                update = update,
                focusedId = focused?.id,
                moveTo = moveTo,
                onFocus = { focusedId = it.id },
                onPlay = onPlay,
                onToggleMusic = onToggleMusic,
                onCheckUpdates = onCheckUpdates,
                onShowUpdate = onShowUpdate,
            )
        }
    }
}

/** The focused game's title and details; [details] (description, OK row) step aside while its preview plays. */
@Composable
private fun GamePreview(game: LoadedGame, look: GameLook, details: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
    val range = game.players.let { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }
    val rounds = game.roundCount.let { if (it == 1) "1 round" else "$it rounds" }
    Eyebrow("${look.kindLabel} · $range players · $rounds", look.color)
    Display(game.title, 72.sp, maxLines = 2)
    AnimatedVisibility(details, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            game.spec.description?.let { Body(it, 18.sp, Modifier.widthIn(max = 450.dp), color = Color(0xFFD5DCE5)) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(look.color).padding(horizontal = 22.dp, vertical = 12.dp)) {
                    Text("OK to play", color = Dijo.IrisInk, fontFamily = Dijo.Display, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                }
                Spacer(Modifier.width(14.dp))
                Body("Everyone here gets asked: in, or watch?", 13.sp, maxLines = 1)
            }
        }
    }
}

/** "How to play" and the current beat's caption, over the title while the preview plays. */
@Composable
private fun HowToLine(clock: BeatClock, color: Color, modifier: Modifier) = Column(
    modifier.widthIn(max = 470.dp).testTag("launcher-howto"),
    verticalArrangement = Arrangement.spacedBy(7.dp),
) {
    BeatBars(clock, color, Modifier.fillMaxWidth())
    Row {
        Text("How to play", color = color, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Body(clock.beat.caption, 14.sp, color = Dijo.Ink, maxLines = 2)
    }
}

/** How long a game stays selected before its preview plays (D33). */
const val PREVIEW_DELAY_MS = 4_000L

/** On a tour, the pause between one game's preview and the next. */
const val TOUR_DELAY_MS = 1_200L

/** A request to move the selection to a game ([n] makes each request new, even to the same game). */
private data class FocusMove(val id: String, val n: Int)

/** Characters shown in "here tonight" before the rest become "+N". */
private const val SHOWN_HERE = 8

@Composable
private fun HerePill(here: List<Member>, joinUrl: String?) {
    val present = here.filter { it.connected }
    Row(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Dijo.Bg.copy(alpha = 0.55f)).border(1.dp, Dijo.Line, RoundedCornerShape(16.dp))
            .padding(start = 14.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                if (present.isEmpty()) "Scan to join" else "${present.size} here tonight · scan to join",
                color = Dijo.InkSoft, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1,
            )
            // Bare characters side by side: no backing disc (it showed as a black ring on the TV).
            if (present.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                present.take(SHOWN_HERE).forEach { m -> Avatar(m.character, 26.dp, label = m.name) }
                if (present.size > SHOWN_HERE) {
                    Text("+${present.size - SHOWN_HERE}", color = Dijo.InkSoft, fontFamily = Dijo.Body, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        if (joinUrl != null) {
            Box(Modifier.clip(RoundedCornerShape(9.dp)).background(Dijo.Ink).padding(5.dp)) { QrCode(joinUrl, 44.dp) }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Dock(
    games: List<LoadedGame>,
    filter: Int?,
    onFilterStep: (Int) -> Unit,
    musicOn: Boolean,
    update: UpdateUi,
    focusedId: String?,
    moveTo: FocusMove?,
    onFocus: (LoadedGame) -> Unit,
    onPlay: (LoadedGame) -> Unit,
    onToggleMusic: () -> Unit,
    onCheckUpdates: () -> Unit,
    onShowUpdate: () -> Unit,
) = Column(
    Modifier
        .width(285.dp)
        .fillMaxHeight()
        .padding(top = 18.dp, end = 18.dp, bottom = 18.dp)
        .clip(RoundedCornerShape(24.dp))
        .background(Dijo.Bg.copy(alpha = 0.62f))
        .border(1.dp, Dijo.Line, RoundedCornerShape(24.dp))
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    // The filter has its row to itself: it takes Left/Right, so nothing beside it could get focus.
    FilterControl(filter, onFilterStep, Modifier.fillMaxWidth())
    val rows = remember(games) { games.associate { it.id to FocusRequester() } }
    val list = rememberLazyListState()
    /** Focuses a game's row once it's laid out (a request before that is dropped). */
    suspend fun focusRow(id: String) {
        repeat(20) {
            androidx.compose.runtime.withFrameMillis { }
            if (runCatching { rows.getValue(id).requestFocus() }.isSuccess) return
        }
    }
    LaunchedEffect(games.isNotEmpty()) { games.firstOrNull()?.let { focusRow(it.id) } }
    // The tour moving on: scroll the next game into view, then select it.
    LaunchedEffect(moveTo) {
        val move = moveTo ?: return@LaunchedEffect
        val i = games.indexOfFirst { it.id == move.id }.takeIf { it >= 0 } ?: return@LaunchedEffect
        if (list.layoutInfo.visibleItemsInfo.none { it.index == i }) list.animateScrollToItem(i)
        focusRow(move.id)
    }
    LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        itemsIndexed(games, key = { _, g -> g.id }) { _, game ->
            val fits = filter == null || filter in game.players
            GameRow(
                game, fits, focused = game.id == focusedId,
                modifier = Modifier.focusRequester(rows.getValue(game.id)),
                onFocus = { onFocus(game) }, onClick = { onPlay(game) },
            )
        }
    }
    // Below the games (Down from the last one): music and updates.
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconToggle(if (musicOn) Icons.SPEAKER_ON else Icons.SPEAKER_OFF, if (musicOn) "Music on" else "Music off", musicOn, onToggleMusic)
        when {
            update.readyVersion != null -> SmallButton("Update ready", accent = Dijo.Iris, onClick = onShowUpdate)
            update.checkLabel != null -> SmallButton(update.checkLabel, accent = null, onClick = onCheckUpdates)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FilterControl(filter: Int?, onStep: (Int) -> Unit, modifier: Modifier) {
    Surface(
        onClick = {},
        modifier = modifier.testTag("players-filter").onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) {
                Key.DirectionLeft -> { onStep(-1); true }
                Key.DirectionRight -> { onStep(1); true }
                else -> false
            }
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Dijo.Surface2, contentColor = Dijo.InkSoft, focusedContainerColor = Dijo.Ink, focusedContentColor = Dijo.Bg),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StrokeIcon(Icons.CHEVRON_LEFT, 14.dp, Dijo.Mute, width = 2.4f)
            Spacer(Modifier.weight(1f))
            if (filter == null) {
                Text("Any number of players", fontFamily = Dijo.Body, fontSize = 13.sp, maxLines = 1)
            } else {
                Text("For ", fontFamily = Dijo.Body, fontSize = 13.sp)
                Text("$filter", fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 17.sp)
                Text(" players", fontFamily = Dijo.Body, fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            StrokeIcon(Icons.CHEVRON_RIGHT, 14.dp, Dijo.Mute, width = 2.4f)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun IconToggle(icon: String, label: String, on: Boolean, onClick: () -> Unit) = Surface(
    onClick = onClick,
    modifier = Modifier.size(40.dp),
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
    colors = ClickableSurfaceDefaults.colors(containerColor = Dijo.Surface2, contentColor = if (on) Dijo.Ink else Dijo.Mute, focusedContainerColor = Dijo.Ink, focusedContentColor = Dijo.Bg),
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        StrokeIcon(icon, 18.dp, androidx.tv.material3.LocalContentColor.current)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GameRow(game: LoadedGame, fits: Boolean, focused: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val look = lookOf(game)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().alpha(if (fits) 1f else 0.4f).onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, contentColor = Dijo.Ink, focusedContainerColor = Dijo.Surface2, focusedContentColor = Dijo.Ink),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Dijo.Ink))),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 7.dp, height = 24.dp).clip(RoundedCornerShape(50)).background(look.color))
            Spacer(Modifier.width(12.dp))
            Text(game.title, Modifier.weight(1f), fontFamily = Dijo.Display, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 1)
            if (!fits) Text("${game.players.first}–${game.players.last}", color = Dijo.Mute, fontFamily = Dijo.Body, fontSize = 11.sp)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SmallButton(label: String, accent: Color?, onClick: () -> Unit) = Surface(
    onClick = onClick,
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
    colors = ClickableSurfaceDefaults.colors(
        containerColor = Dijo.Surface, contentColor = if (accent != null) Dijo.Ink else Dijo.Mute,
        focusedContainerColor = Dijo.Ink, focusedContentColor = Dijo.Bg,
    ),
    border = ClickableSurfaceDefaults.border(border = Border(BorderStroke(1.dp, accent?.copy(alpha = 0.6f) ?: Color.Transparent))),
) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (accent != null) { Box(Modifier.size(7.dp).clip(CircleShape).background(accent)); Spacer(Modifier.width(8.dp)) }
        Text(label, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
    }
}

/** Space helper for previews and screens. */
@Composable
fun VSpace(dp: Int) = Spacer(Modifier.height(dp.dp))
