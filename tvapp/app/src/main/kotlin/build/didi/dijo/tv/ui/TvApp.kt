package build.didi.dijo.tv.ui

import build.didi.dijo.tv.core.game.night.RoundState
import build.didi.dijo.tv.core.game.tv.countdownCue
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import build.didi.dijo.tv.ui.sunny.LocalDesignUnit
import build.didi.dijo.tv.ui.sunny.SunnyWordmark
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Rect
import build.didi.dijo.tv.sound.LocalUiSounds
import build.didi.dijo.tv.core.game.tv.cuesBetween
import build.didi.dijo.tv.ui.sunny.DesignPage
import build.didi.dijo.tv.ui.sunny.GrowCard
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.SunnyButton
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.u
import androidx.compose.foundation.border
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import build.didi.dijo.tv.ui.sunny.reducedMotion
import build.didi.dijo.tv.ui.sunny.styleOf
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.game.night.Character
import build.didi.dijo.tv.core.game.night.Phase
import build.didi.dijo.tv.core.game.tv.TvState
import build.didi.dijo.tv.core.tutorial.Tutorials
import build.didi.dijo.tv.ui.preview.TutorialScreen

/** Everything the TV screens can ask for. */
class TvActions(
    val onPlay: (LoadedGame) -> Unit,
    val onClose: () -> Unit,
    val onPlayAgain: (LoadedGame) -> Unit,
    val onToggleMusic: () -> Unit,
    val onCheckUpdates: () -> Unit,
    val onInstallUpdate: () -> Unit,
    /** A tutorial started or stopped reading aloud (the music dips under it). */
    val onVoice: (Boolean) -> Unit = {},
)

/**
 * The whole TV: the launcher when no game is picked, otherwise the game's lobby, rounds or
 * results, with watchers' reactions on top. Back from a game returns to the launcher (asking
 * first if a round is under way); Back on the launcher leaves the app.
 */
@Composable
fun TvApp(
    tv: TvState,
    games: List<LoadedGame>,
    joinUrl: String?,
    joinAddress: String?,
    now: Long,
    musicOn: Boolean,
    update: UpdateUi,
    actions: TvActions,
    intro: Boolean = false,
) = LiveCharacters {
    androidx.compose.runtime.CompositionLocalProvider(build.didi.dijo.tv.ui.sunny.LocalJoinUrl provides joinUrl) {
        TvAppBody(tv, games, joinUrl, joinAddress, now, musicOn, update, actions, intro)
    }
}

/** The app's screens, with every character on them alive (D35). */
@Composable
private fun TvAppBody(
    tv: TvState,
    games: List<LoadedGame>,
    joinUrl: String?,
    joinAddress: String?,
    now: Long,
    musicOn: Boolean,
    update: UpdateUi,
    actions: TvActions,
    intro: Boolean,
) {
    // The game's sounds (D38): each change of the TV's state, heard.
    val gameSounds = LocalUiSounds.current
    val lastTv = remember { arrayOf<TvState?>(null) }
    LaunchedEffect(tv) {
        lastTv[0]?.let { before -> cuesBetween(before, tv).forEach { gameSounds?.cue(it) } }
        lastTv[0] = tv
    }
    // A timer's last five seconds beep (D43), whichever game and timer it is.
    val lastNow = remember { longArrayOf(now) }
    SideEffect {
        val r = tv.game?.round
        if (r != null && r.state == RoundState.OPEN) countdownCue(r.deadline, lastNow[0], now)?.let { gameSounds?.cue(it) }
        lastNow[0] = now
    }
    var showUpdate by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val g = tv.game

    BackHandler(enabled = g != null && !confirmLeave) {
        if (g?.phase == Phase.ROUND) confirmLeave = true else actions.onClose()
    }

    Box(Modifier.fillMaxSize().background(Sunny.Cream)) {
        when {
            g == null -> LauncherScreen(
                games, tv.here, joinUrl, musicOn, update,
                onPlay = actions.onPlay, onToggleMusic = actions.onToggleMusic,
                onCheckUpdates = actions.onCheckUpdates, onShowUpdate = { showUpdate = true },
            )
            g.phase == Phase.LOBBY -> {
                val tutorial = Tutorials.of(g.game.id)
                var watching by remember(g.game.id) { mutableStateOf(false) }
                // The tutorial lies over the lobby rather than replacing it, so Back (or its end)
                // returns to the lobby just as it was: no one pops in again, focus is still on How to play.
                val sounds = LocalUiSounds.current
                LobbyScreen(g, joinUrl, joinAddress, onHowToPlay = tutorial?.let { { sounds?.open(); watching = true } }, onBack = { sounds?.back(); actions.onClose() })
                // How to play grows out of its button into a card over the live lobby (D34).
                if (tutorial != null) GrowCard(
                    open = watching, from = HOW_TO_PLAY_BUTTON, to = HOW_TO_PLAY_CARD, color = styleOf(g.game).color, still = reducedMotion(),
                ) {
                    TutorialScreen(g.game, tutorial, onDone = { sounds?.close(); watching = false }, onVoice = actions.onVoice)
                }
            }
            g.phase == Phase.ROUND && g.round != null -> RoundScreen(g, g.round!!, now)
            else -> {
                val playAgain = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { playAgain.requestFocus() } }
                val verdicts = g.mostLikely?.takeIf { g.standings.all { it.second == 0 } }
                FinalResultsScreen(g, verdicts, onPlayAgain = { actions.onPlayAgain(g.game) }, onBack = actions.onClose, playAgain = playAgain)
            }
        }
        if (g != null) ReactionsLayer(tv.reactions, tv.here.associateBy { it.id }, now)
        // The start-up picture plays once, when the app opens: not every time the launcher comes
        // back (that replayed it after Back from a lobby, like the app restarting).
        var introDone by rememberSaveable { mutableStateOf(!intro) }
        if (g != null) introDone = true
        if (!introDone) Intro(onDone = { introDone = true })
        if (confirmLeave) LeaveConfirm(onLeave = { confirmLeave = false; actions.onClose() }, onStay = { confirmLeave = false })
        if (showUpdate && update.readyVersion != null) UpdatePanel(update.readyVersion, onInstall = { showUpdate = false; actions.onInstallUpdate() }, onDismiss = { showUpdate = false })
    }
}

/** A modal over the screen, as a sunny card: D-pad can't wander behind it, Back closes it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Dialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().background(Sunny.Ink.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
        DesignPage {
            val shape = RoundedCornerShape(26.u)
            Column(
                Modifier.align(Alignment.Center).width(560.u).rotate(-1f).drop(Sunny.Ink, shape, 8.u).background(Color.White, shape).border(5.u, Sunny.Ink, shape)
                    .padding(horizontal = 36.u, vertical = 30.u)
                    .focusProperties { exit = { FocusRequester.Cancel } }
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(12.u),
            ) { content() }
        }
    }
}

@Composable
private fun LeaveConfirm(onLeave: () -> Unit, onStay: () -> Unit) = Dialog(onStay) {
    val stay = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { stay.requestFocus() } }
    SText("Leave this game?", 40, display = true, weight = FontWeight.Black)
    SText("Everyone goes back to waiting for the next game. Scores from this one are lost.", 20, maxLines = 3, weight = FontWeight.Bold, color = Sunny.InkSoft)
    Spacer(Modifier.height(8.u))
    Row(horizontalArrangement = Arrangement.spacedBy(16.u)) {
        SunnyButton("Keep playing", onStay, Modifier.focusRequester(stay), size = 22)
        SunnyButton("Leave", onLeave, size = 22)
    }
}

@Composable
private fun UpdatePanel(version: String, onInstall: () -> Unit, onDismiss: () -> Unit) = Dialog(onDismiss) {
    val install = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { install.requestFocus() } }
    Box(Modifier.background(Sunny.Lime, RoundedCornerShape(50)).border(3.u, Sunny.Ink, RoundedCornerShape(50)).padding(horizontal = 14.u, vertical = 2.u)) {
        SText("Update ready", 18, weight = FontWeight.Black)
    }
    SText("dijo games $version is ready", 34, display = true, weight = FontWeight.Black, maxLines = 2)
    SText("Installing takes about a minute. dijo games closes and opens again by itself.", 20, maxLines = 3, weight = FontWeight.Bold, color = Sunny.InkSoft)
    SText("Android may ask you to confirm.", 16, weight = FontWeight.Bold, color = Sunny.InkMute)
    Spacer(Modifier.height(8.u))
    Row(horizontalArrangement = Arrangement.spacedBy(16.u)) {
        SunnyButton("Install", onInstall, Modifier.focusRequester(install), size = 22)
        SunnyButton("Not now", onDismiss, size = 22)
    }
}

/**
 * The start-up picture (D40): on the launcher's cream, the wordmark and the three characters of
 * the TV banner pop in; then the wordmark glides to its place top-left, the characters shrink into
 * the "here tonight" pill, and the launcher shows through. Laid out on the 1280 x 720 design page.
 */
@Composable
private fun Intro(onDone: () -> Unit) = DesignPage(Modifier.fillMaxSize().testTag("intro")) {
    val move = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f))
        kotlinx.coroutines.delay(500)
        move.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
        fade.animateTo(0f, tween(450, easing = LinearEasing))
        onDone()
    }
    if (fade.value <= 0f) return@DesignPage
    val m = move.value
    val unit = LocalDesignUnit.current.px
    val density = LocalDensity.current
    var word by remember { mutableStateOf(IntSize.Zero) }
    val ww = with(density) { word.width.toDp() } / unit
    val wh = with(density) { word.height.toDp() } / unit
    fun lerp(a: Float, b: Float) = a + (b - a) * m
    Box(Modifier.fillMaxSize().alpha(fade.value)) {
        Box(Modifier.fillMaxSize().alpha(1 - m).background(Sunny.Cream))
        // Wordmark: centred at 3x, to its launcher spot (the top bar at 56, 26, beside a 46-unit button) at 1x.
        val scale = lerp(3f, 1f)
        SunnyWordmark(
            modifier = Modifier
                .absoluteOffset(lerp(640f - ww * 1.5f, 56f).u, lerp(250f - wh * 1.5f, 26f + (46f - wh) / 2).u)
                .onSizeChanged { word = it }
                .graphicsLayer { transformOrigin = TransformOrigin(0f, 0f); scaleX = scale; scaleY = scale },
        )
        // Characters: below the wordmark, up into the pill's faces (top right).
        val crew = listOf(Character("mint", "ghost", "silly"), Character("iris", "round", "happy"), Character("mango", "cat", "wink"))
        val k = lerp(1f, 0.25f) * pop.value
        Row(
            Modifier.absoluteOffset((lerp(640f, 975f) - 179f).u, (lerp(480f, 66f) - 55f).u)
                .graphicsLayer { scaleX = k; scaleY = k }.alpha(1f - m),
            horizontalArrangement = Arrangement.spacedBy(14.u),
        ) { crew.forEach { Avatar(it, 110.u, ink = Sunny.Ink) } }
    }
}

/** Where the game page's How to play button sits, and the card it grows into (design units). */
private val HOW_TO_PLAY_BUTTON = Rect(160f, 590f, 518f, 656f)
private val HOW_TO_PLAY_CARD = Rect(150f, 60f, 1130f, 660f)
