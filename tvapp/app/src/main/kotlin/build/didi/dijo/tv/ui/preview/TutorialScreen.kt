package build.didi.dijo.tv.ui.preview

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.LoadedGame
import build.didi.dijo.tv.core.tutorial.Tutorial
import build.didi.dijo.tv.ui.Body
import build.didi.dijo.tv.ui.Dijo
import build.didi.dijo.tv.ui.Eyebrow
import build.didi.dijo.tv.ui.Icons
import build.didi.dijo.tv.ui.StrokeIcon
import build.didi.dijo.tv.ui.Wordmark
import build.didi.dijo.tv.ui.lookOf
import androidx.compose.foundation.border
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import build.didi.dijo.tv.ui.sunny.GameStage
import build.didi.dijo.tv.ui.sunny.SText
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.sunny.drop
import build.didi.dijo.tv.ui.sunny.u
import build.didi.dijo.tv.ui.sunny.us

/**
 * The lobby's "How to play" (D33): the game's scenes full screen, the caption large (and read
 * aloud when there's a [LocalNarrator]), the phones' side underneath. Back skips; at the end it
 * returns by itself. [onVoice] says when a voice is reading, so the music can dip.
 */
@Composable
fun TutorialScreen(game: LoadedGame, tutorial: Tutorial, onDone: () -> Unit, onVoice: (Boolean) -> Unit = {}) {
    val narrator = LocalNarrator.current
    BackHandler { narrator?.stop(); onDone() }
    DisposableEffect(narrator) {
        onVoice(narrator != null)
        onDispose { narrator?.stop(); onVoice(false) }
    }
    val clock = rememberBeatClock(tutorial, loop = false, narrator = narrator, onEnd = onDone)
    // The game's own stage (D35): its colour and stripes, its logo sticker; the cast act it out
    // above a cream panel with the caption and the phones' side; how to skip sits bottom left.
    val live = build.didi.dijo.tv.ui.LocalLiveClock.current
    GameStage(game, Modifier.testTag("tutorial"), drift = live) {
        // Behind the scene: the game's motifs drifting up the sides, and the stripes sliding slowly.
        TutorialBackdrop(game.id, live, Modifier.fillMaxSize())
        ScenePicture(clock, StageFrame.Tutorial, Modifier.fillMaxSize())
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 22.u, end = 28.u).rotate(3f)
                .drop(Sunny.Ink, RoundedCornerShape(50), 4.u).background(Color.White, RoundedCornerShape(50)).border(3.5.u, Sunny.Ink, RoundedCornerShape(50))
                .padding(horizontal = 16.u, vertical = 4.u),
        ) { SText("How to play", 26, weight = FontWeight.Black) }
        val edge = 5.u
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(PANEL.u).background(Sunny.Cream)
                .drawBehind { drawRect(Sunny.Ink, size = Size(size.width, edge.toPx())) }
                .padding(start = 60.u, end = 60.u, top = 18.u, bottom = 50.u),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.u),
        ) {
            BeatBars(clock, Sunny.Ink, Modifier.widthIn(max = 460.u).fillMaxWidth())
            Text(
                clock.beat.caption, Modifier.testTag("tutorial-caption"),
                color = Sunny.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 44.us, lineHeight = 48.us,
                textAlign = TextAlign.Center, maxLines = 2,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StrokeIcon(Icons.PHONE, 26.u, Sunny.InkSoft)
                Spacer(Modifier.width(8.u))
                SText(clock.beat.phone, 24, color = Sunny.InkSoft, weight = FontWeight.ExtraBold)
            }
        }
        // How to skip, on its own at the card's bottom left.
        Row(Modifier.align(Alignment.BottomStart).padding(start = 28.u, bottom = 14.u), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(Sunny.Ink, RoundedCornerShape(6.u)).padding(horizontal = 8.u, vertical = 1.u)) {
                SText("Back", 18, color = Color.White, weight = FontWeight.Black)
            }
            Spacer(Modifier.width(6.u))
            SText("to skip", 18, color = Sunny.InkMute, weight = FontWeight.Bold)
        }
    }
}

/** The cream panel under the scene, in design units. */
private const val PANEL = 244

/** One bar per beat: done ones full, the current one filling. */
@Composable
fun BeatBars(clock: BeatClock, color: Color, modifier: Modifier = Modifier) {
    val n = clock.tutorial.beats.size
    Layout(
        content = {
            repeat(n) { k ->
                Box(Modifier.height(5.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).drawBehind {
                    val filled = when {
                        k < clock.index -> 1f
                        k == clock.index -> clock.fraction
                        else -> 0f
                    }
                    drawRect(color, size = size.copy(width = size.width * filled))
                })
            }
        },
        modifier = modifier.height(5.dp),
    ) { measurables, constraints ->
        val gap = 5.dp.roundToPx()
        val w = ((constraints.maxWidth - gap * (n - 1)) / n).coerceAtLeast(1)
        val placeables = measurables.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(w, 5.dp.roundToPx())) }
        layout(constraints.maxWidth, 5.dp.roundToPx()) {
            placeables.forEachIndexed { k, p -> p.place(k * (w + gap), 0) }
        }
    }
}
