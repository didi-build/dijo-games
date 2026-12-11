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
    val look = lookOf(game)
    Box(
        Modifier.fillMaxSize().testTag("tutorial").background(Dijo.Bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(look.color.copy(alpha = 0.20f), Color.Transparent), center = Offset(size.width * 0.5f, size.height * 0.4f), radius = size.width * 0.5f))
        },
    ) {
        ScenePicture(clock, StageFrame.Tutorial, Modifier.fillMaxSize())
        Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Wordmark()
            Spacer(Modifier.weight(1f))
            Eyebrow("${game.title} · How to play", look.color)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Dijo.Bg.copy(alpha = 0.92f), Dijo.Bg)))
                .padding(start = 72.dp, end = 72.dp, top = 28.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BeatBars(clock, look.color, Modifier.widthIn(max = 380.dp).fillMaxWidth())
            Text(
                clock.beat.caption, Modifier.testTag("tutorial-caption"),
                color = Dijo.Ink, fontFamily = Dijo.Display, fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 36.sp,
                textAlign = TextAlign.Center, maxLines = 2,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StrokeIcon(Icons.PHONE, 17.dp, Dijo.Ok)
                Spacer(Modifier.width(8.dp))
                Body(clock.beat.phone, 15.sp, color = Color(0xFF9FF3E4), maxLines = 1, bold = true)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Dijo.Surface2).padding(horizontal = 7.dp, vertical = 2.dp)) {
                    Body("Back", 11.sp, color = Dijo.Ink, bold = true, maxLines = 1)
                }
                Spacer(Modifier.width(6.dp))
                Body("Skip", 11.sp, maxLines = 1)
            }
        }
    }
}

/** One bar per beat: done ones full, the current one filling. */
@Composable
fun BeatBars(clock: BeatClock, color: Color, modifier: Modifier = Modifier) {
    val n = clock.tutorial.beats.size
    Layout(
        content = {
            repeat(n) { k ->
                Box(Modifier.height(3.dp).clip(RoundedCornerShape(50)).background(Dijo.Ink.copy(alpha = 0.18f)).drawBehind {
                    val filled = when {
                        k < clock.index -> 1f
                        k == clock.index -> clock.fraction
                        else -> 0f
                    }
                    drawRect(color, size = size.copy(width = size.width * filled))
                })
            }
        },
        modifier = modifier.height(3.dp),
    ) { measurables, constraints ->
        val gap = 5.dp.roundToPx()
        val w = ((constraints.maxWidth - gap * (n - 1)) / n).coerceAtLeast(1)
        val placeables = measurables.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(w, 3.dp.roundToPx())) }
        layout(constraints.maxWidth, 3.dp.roundToPx()) {
            placeables.forEachIndexed { k, p -> p.place(k * (w + gap), 0) }
        }
    }
}
