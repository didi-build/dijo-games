package build.didi.dijo.tv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.launcher.Move
import build.didi.dijo.tv.core.launcher.StickerSpring
import build.didi.dijo.tv.core.launcher.StickerWall
import build.didi.dijo.tv.sound.LocalUiSounds
import build.didi.dijo.tv.ui.sunny.Confetti
import build.didi.dijo.tv.ui.sunny.DesignPage
import build.didi.dijo.tv.ui.sunny.PeopleMark
import build.didi.dijo.tv.ui.sunny.PlayersChip
import build.didi.dijo.tv.ui.sunny.QrSticker
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.Sticker
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.SunnyWordmark
import build.didi.dijo.tv.ui.sunny.VibeChip
import build.didi.dijo.tv.ui.sunny.artOf
import build.didi.dijo.tv.ui.sunny.blobShape
import build.didi.dijo.tv.core.tutorial.Tutorial
import build.didi.dijo.tv.core.tutorial.Tutorials
import build.didi.dijo.tv.ui.preview.ScenePicture
import build.didi.dijo.tv.ui.preview.StageFrame
import build.didi.dijo.tv.ui.preview.rememberBeatClock
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.swirlReveal
import androidx.compose.ui.graphics.graphicsLayer
import build.didi.dijo.tv.ui.sunny.reducedMotion
import build.didi.dijo.tv.ui.sunny.styleOf
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** The update corner of the launcher: a check button, or the "Update ready" pill. */
data class UpdateUi(val checkLabel: String?, val readyVersion: String?)

/**
 * The launcher (D34, "Sunshine arcade"): a wall of game stickers on the right, the selected
 * game's logo, hook and a "moment of play" on the left, who's here and the join code top right.
 * The D-pad moves over the wall in a fixed order ([StickerWall]); OK picks the game for everyone.
 * Up from the wall's top row reaches the top bar (music, updates). Left alone, the selection
 * tours the games.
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
    onMove: () -> Unit = {},
) {
    if (games.isEmpty()) {
        DesignPage(Modifier.fillMaxSize().background(Sunny.Cream)) {
            Column(Modifier.padding(80.u)) {
                SText("No games yet", 56, display = true, weight = FontWeight.Black)
                SText("Games are Markdown files in the app's games folder.", 18, color = Sunny.InkSoft)
            }
        }
        return
    }
    var sel by rememberSaveable { mutableIntStateOf(0) }
    if (sel >= games.size) sel = 0
    val game = games[sel]
    val still = reducedMotion()
    val sounds = LocalUiSounds.current

    // The stickers' springs (D34 "Jelly"), stepped every frame.
    val springs = remember(games.size) { mutableStateListOf(*Array(games.size) { StickerSpring.Sticker() }) }
    var clock by remember { mutableLongStateOf(0L) }
    var selectedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(games.size) {
        var last = -1L
        while (true) withFrameMillis { t ->
            val dt = if (last < 0) 0f else (t - last) / 1000f
            last = t; clock = t
            for (i in springs.indices) {
                springs[i] = StickerSpring.step(springs[i], dt, i == sel, t - selectedAt, leanOf(i), still)
            }
        }
    }
    LaunchedEffect(sel) {
        springs[sel] = StickerSpring.select(springs[sel], leanOf(sel))
        selectedAt = clock
    }

    // The preview (D33, D34): a game left selected for PREVIEW_DELAY_MS plays its tutorial
    // silently in the hero's blob. When it ends the selection moves on to the next game, which
    // does the same, so a room left on the launcher tours every game. Any key stops it and starts
    // the wait again.
    var presses by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<Tutorial?>(null) }
    var run by remember { mutableIntStateOf(0) }
    LaunchedEffect(sel, presses, games.size) {
        preview = null
        delay(PREVIEW_DELAY_MS)
        val tutorial = Tutorials.of(games[sel].id)
        if (tutorial == null) { delay(NO_PREVIEW_MS); sel = (sel + 1) % games.size; return@LaunchedEffect }
        run++
        preview = tutorial
    }

    val wall = remember { FocusRequester() }
    val topBar = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(20) { withFrameMillis { }; if (runCatching { wall.requestFocus() }.isSuccess) return@LaunchedEffect }
    }

    DesignPage(
        Modifier.fillMaxSize().background(Sunny.Cream)
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) presses++; false },
    ) {
        // The sun behind the hero, and the confetti.
        Box(
            Modifier.absoluteOffset(230.u, 60.u).size(380.u).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Sunny.SunLight, Sunny.Sun))),
        )
        Confetti(still)

        Hero(game)
        PreviewBlob(preview, run, onEnd = { sel = (sel + 1) % games.size })

        TopBar(musicOn, update, onToggleMusic, onCheckUpdates, onShowUpdate, topBar, onDown = { wall.requestFocus() })
        HerePill(here, joinUrl, Modifier.align(Alignment.TopEnd).padding(top = 26.u, end = 30.u))

        Wall(
            games, sel, springs,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 80.u, end = 20.u).size(560.u, 620.u)
                .focusRequester(wall).focusable().testTag("sticker-wall")
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val move = when (e.key) {
                        Key.DirectionLeft -> Move.LEFT
                        Key.DirectionRight -> Move.RIGHT
                        Key.DirectionUp -> Move.UP
                        Key.DirectionDown -> Move.DOWN
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { sounds?.ok(); onPlay(games[sel]); return@onPreviewKeyEvent true }
                        else -> return@onPreviewKeyEvent false
                    }
                    val to = StickerWall.next(sel, games.size, move)
                    if (to == null) runCatching { topBar.requestFocus() } else if (to != sel) { sel = to; sounds?.move(to); onMove() }
                    true
                },
        )
    }
}

/** How long a game stays selected, its still picture showing, before its tutorial plays in the blob. */
const val PREVIEW_DELAY_MS = 4_000L

/** On a tour, how long a game without a tutorial stays selected after the wait. */
const val NO_PREVIEW_MS = 4_000L

/** Each sticker's resting tilt (degrees), and which way it leans when it springs. */
private val TILTS = listOf(-4f, 3f, -2f, 4f, -5f, 3f, -3f, 4f)
private fun tiltOf(i: Int) = TILTS[i % TILTS.size]
private fun leanOf(i: Int) = if (tiltOf(i) < 0) 1 else -1

/** Sticker centres on the wall (design units), from the prototype; other counts get a generated layout. */
private val SPOTS_8 = listOf(135 to 78, 410 to 101, 160 to 225, 420 to 275, 135 to 376, 400 to 431, 175 to 527, 430 to 559)

private fun spot(i: Int, count: Int): Pair<Int, Int> {
    if (count == 8) return SPOTS_8[i]
    val rows = (count + 1) / 2
    val rowH = 620 / rows
    val r = i / 2
    val x = if (i % 2 == 0) 145 + (r * 37) % 40 - 20 else 415 + (r * 53) % 40 - 20
    val y = rowH * r + rowH / 2 + if (i % 2 == 1) rowH / 6 else 0
    return x to y.coerceAtMost(620 - rowH / 3)
}

private val FADED = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.75f) })

@Composable
private fun Wall(games: List<LoadedGame>, sel: Int, springs: List<StickerSpring.Sticker>, modifier: Modifier) = Box(modifier) {
    val rows = (games.size + 1) / 2
    val maxH = minOf(130, 620 / rows - 10)
    games.forEachIndexed { i, g ->
        val (cx, cy) = spot(i, games.size)
        val style = styleOf(g)
        val art = artOf(style)
        val on = i == sel
        val s = springs.getOrNull(i) ?: StickerSpring.Sticker()
        val boxW = 200
        Box(
            Modifier.absoluteOffset((cx - boxW / 2).u, (cy - maxH / 2).u).size(boxW.u, maxH.u)
                .zIndex(if (on) 1f else 0f)
                .semantics { contentDescription = g.title }.testTag(if (on) "sticker-selected" else "sticker"),
            contentAlignment = Alignment.Center,
        ) {
            // The blob stays still; only the sticker on it springs.
            Box(
                Modifier.padding(horizontal = (boxW * 0.16f).u, vertical = (maxH * 0.14f).u).fillMaxSize()
                    .rotate(listOf(-8f, 6f, -4f, 7f, -6f, 4f, -5f, 8f)[i % 8])
                    .then(if (on) Modifier.offset(y = 2.u) else Modifier),
            ) {
                if (on) Box(Modifier.fillMaxSize().scale(1.12f).clip(blobShape(i)).background(Sunny.Sun))
                Box(Modifier.fillMaxSize().offset(y = 6.u).clip(blobShape(i)).background(if (on) Sunny.Ink else style.edge))
                Box(
                    Modifier.fillMaxSize().clip(blobShape(i)).background(style.color)
                        .then(if (on) Modifier.border(4.u, Sunny.Ink, blobShape(i)) else Modifier).alpha(if (on) 1f else 0.8f),
                )
            }
            Box(Modifier.scale(s.scale).rotate(s.tilt + tiltOf(i)).alpha(if (on) 1f else 0.72f)) {
                if (art != null) Sticker(art.stacked, boxW, maxH, filter = if (on) null else FADED)
                else TitleSticker(g.title)
            }
        }
    }
}

/** A game without sticker art: its title on a white label. */
@Composable
private fun TitleSticker(title: String) = Box(
    Modifier.clip(RoundedCornerShape(12.u)).background(Sunny.White).border(3.u, Sunny.Ink, RoundedCornerShape(12.u))
        .padding(horizontal = 14.u, vertical = 8.u),
) { SText(title, 22, display = true, weight = FontWeight.Black, maxLines = 2) }

/** The selected game: its moment of play in a blob, its one-line logo, hook, vibes and player count. */
@Composable
private fun Hero(game: LoadedGame) {
    val style = styleOf(game)
    val art = artOf(style)
    Crossfade(game.id, animationSpec = tween(350), label = "hero") { _ ->
        Box(Modifier.fillMaxSize()) {
            if (art != null) {
                val p = painterResource(art.preview)
                val w = p.intrinsicSize.width / 1.5f
                val h = p.intrinsicSize.height / 1.5f
                Image(p, null, Modifier.absoluteOffset((360 - w / 2).u, (254 - h / 2).u).size(w.u, h.u).testTag("launcher-preview"))
            }
            Column(Modifier.absoluteOffset(56.u, 452.u).width(600.u), verticalArrangement = Arrangement.spacedBy(12.u)) {
                Box(Modifier.size(600.u, 150.u), contentAlignment = Alignment.BottomStart) {
                    if (art != null) Sticker(art.line, 600, 150, label = game.title)
                    else SText(game.title, 64, display = true, weight = FontWeight.Black, maxLines = 2)
                }
                SText(style.hook, 30, display = true, weight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.u), verticalAlignment = Alignment.CenterVertically) {
                    style.vibes.forEachIndexed { i, v -> VibeChip(v, if (i == 0) style.color else Sunny.White) }
                    Spacer(Modifier.width(4.u))
                    PlayersChip(game.players.let { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" })
                }
            }
        }
    }
}

/**
 * The selected game's tutorial, silent, in the hero's blob (the same blob as its still picture,
 * from the prototype: 520 x 340 at 100, 84, tilted 2 degrees), with the caption as a subtitle.
 * [run] restarts it; [onEnd] is called when it has played once.
 */
@Composable
private fun PreviewBlob(tutorial: Tutorial?, run: Int, onEnd: () -> Unit) {
    var last by remember { mutableStateOf(tutorial) }
    if (tutorial != null) last = tutorial
    val still = reducedMotion()
    AnimatedVisibility(
        tutorial != null,
        enter = if (still) fadeIn(tween(400)) else EnterTransition.None,
        exit = if (still) fadeOut(tween(250)) else ExitTransition.None,
    ) {
        val t = last ?: return@AnimatedVisibility
        val clock = key(run) { rememberBeatClock(t, loop = false, onEnd = onEnd) }
        // It swirls in over the still picture (and quickly back out when a button is pressed).
        val swirl by transition.animateFloat(
            transitionSpec = { if (targetState == EnterExitState.Visible) tween(SWIRL_IN_MS, easing = FastOutSlowInEasing) else tween(SWIRL_OUT_MS) },
            label = "swirl",
        ) { if (still || it == EnterExitState.Visible) 1f else 0f }
        Box(
            Modifier.absoluteOffset(100.u, 84.u).size(520.u, 340.u).rotate(-2f)
                .swirlReveal { swirl }
                .drop(Sunny.Ink, HeroBlob, 8.u).clip(HeroBlob).background(PREVIEW_BG)
                .border(4.u, Sunny.Ink, HeroBlob).testTag("launcher-playing"),
        ) {
            // The scene inside twists into place as the swirl opens.
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = -70f * (1f - swirl); val k = 0.7f + 0.3f * swirl; scaleX = k; scaleY = k }) {
            ScenePicture(clock, PREVIEW_FRAME, Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(PREVIEW_BG.copy(alpha = 0f), PREVIEW_BG.copy(alpha = 0.9f), PREVIEW_BG)))
                    .padding(start = 70.u, end = 70.u, top = 22.u, bottom = 34.u),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    clock.beat.caption, Modifier.testTag("launcher-caption"), color = Sunny.White,
                    fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 19.us, lineHeight = 22.us,
                    textAlign = TextAlign.Center, maxLines = 2,
                )
            }
            }
        }
    }
}

/** How long the preview takes to swirl in, and back out. */
private const val SWIRL_IN_MS = 1_100
private const val SWIRL_OUT_MS = 350

/** Where the tutorial's stage sits in the blob: centred, the cast above the subtitle. */
private val PREVIEW_FRAME = StageFrame(centreX = 0.5f, top = 0.07f, height = 0.86f)

/** The night stage the tutorial scenes are drawn for (the tutorial card's ground). */
private val PREVIEW_BG = androidx.compose.ui.graphics.Color(0xFF221B3D)

/** The hero blob's lopsided oval: CSS `border-radius: 58% 42% 55% 45% / 52% 60% 40% 48%`. */
private val HeroBlob = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    addRoundRect(
        androidx.compose.ui.geometry.RoundRect(
            0f, 0f, w, h,
            topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(0.58f * w, 0.52f * h),
            topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(0.42f * w, 0.60f * h),
            bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(0.55f * w, 0.40f * h),
            bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(0.45f * w, 0.48f * h),
        ),
    )
}

/** The wordmark, the music button and the update corner. Down returns to the wall. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBar(
    musicOn: Boolean, update: UpdateUi, onToggleMusic: () -> Unit, onCheckUpdates: () -> Unit, onShowUpdate: () -> Unit,
    first: FocusRequester, onDown: () -> Unit,
) = Row(
    Modifier.absoluteOffset(56.u, 26.u).onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown) { onDown(); true } else false
    },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.u),
) {
    SunnyWordmark()
    Surface(
        onClick = onToggleMusic,
        modifier = Modifier.size(46.u).focusRequester(first).testTag("music")
            .semantics { contentDescription = if (musicOn) "Music on" else "Music off" },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (musicOn) Sunny.White else Sunny.Red.copy(alpha = 0.18f), contentColor = Sunny.Ink,
            focusedContainerColor = Sunny.Ink, focusedContentColor = Sunny.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.u, Sunny.Ink)),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            StrokeIcon(if (musicOn) Icons.SPEAKER_ON else Icons.SPEAKER_OFF, 24.u, androidx.tv.material3.LocalContentColor.current, width = 2.4f)
        }
    }
    when {
        update.readyVersion != null -> PillButton("Update ready", Sunny.Lime, onShowUpdate)
        update.checkLabel != null -> PillButton(update.checkLabel, Sunny.White, onCheckUpdates)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PillButton(label: String, fill: androidx.compose.ui.graphics.Color, onClick: () -> Unit) = Surface(
    onClick = onClick,
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
    colors = ClickableSurfaceDefaults.colors(containerColor = fill, contentColor = Sunny.Ink, focusedContainerColor = Sunny.Ink, focusedContentColor = Sunny.White),
    border = ClickableSurfaceDefaults.border(border = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.u, Sunny.Ink))),
) {
    Box(Modifier.padding(horizontal = 14.u, vertical = 8.u)) {
        SText(label, 13, color = androidx.tv.material3.LocalContentColor.current)
    }
}

/** Faces shown in the pill before the rest become "+N". */
private const val SHOWN_HERE = 6

/** Who's here tonight (their faces) and the join code. */
@Composable
private fun HerePill(here: List<Member>, joinUrl: String?, modifier: Modifier) {
    val present = here.filter { it.connected }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.drop(Sunny.GoldEdge, RoundedCornerShape(50), 5.u).clip(RoundedCornerShape(50)).background(Sunny.White)
                .padding(start = if (present.isEmpty()) 16.u else 8.u, top = 6.u, bottom = 6.u, end = if (joinUrl != null) 10.u else 16.u),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (present.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy((-8).u)) {
                    present.take(SHOWN_HERE).forEach { m ->
                        Box(Modifier.size(34.u).clip(CircleShape).background(Sunny.Cream).border(2.u, Sunny.White, CircleShape), contentAlignment = Alignment.Center) {
                            Avatar(m.character, 30.u, label = m.name)
                        }
                    }
                }
                if (present.size > SHOWN_HERE) SText("+${present.size - SHOWN_HERE}", 13, Modifier.padding(start = 10.u))
                Spacer(Modifier.width(10.u))
            }
            Column {
                if (present.isNotEmpty()) SText("${present.size} here tonight", 14)
                SText("Scan to join", 15, display = true, weight = FontWeight.Black)
            }
            if (joinUrl != null) {
                Spacer(Modifier.width(14.u))
                QrSticker(joinUrl, 56, 5f, Modifier.padding(vertical = 0.u).testTag("join-qr"))
            }
        }
    }
}
