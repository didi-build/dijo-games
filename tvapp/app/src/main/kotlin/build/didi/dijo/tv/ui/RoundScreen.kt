package build.didi.dijo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import build.didi.dijo.tv.core.game.night.Member
import build.didi.dijo.tv.core.game.night.Reaction
import build.didi.dijo.tv.core.game.tv.TvGame
import build.didi.dijo.tv.core.game.tv.TvRound

/** One round on the TV: every game draws its rounds on the Breakout game screens (D35), start to reveal. */
@Composable
fun RoundScreen(g: TvGame, r: TvRound, now: Long) = SunnyRoundScreen(g, r, now)

/**
 * Watchers' reactions (D22, D35): each emoji floats up from the bottom right like a video call's
 * reactions, big first, with a small tag underneath saying who sent it, swaying gently as it rises
 * and fading out over 5 seconds.
 */
@Composable
fun ReactionsLayer(reactions: List<Reaction>, names: Map<String, Member>, now: Long) = Box(Modifier.fillMaxSize()) {
    reactions.forEach { re ->
        val m = names[re.member] ?: return@forEach
        val t = ((now - re.at) / 5000f).coerceIn(0f, 1f)
        val eased = 1 - (1 - t) * (1 - t)
        val alpha = when { t < 0.12f -> t / 0.12f; t > 0.85f -> (1 - t) / 0.15f; else -> 1f }
        val lane = (re.seq % 3).toInt() * 34
        val sway = (kotlin.math.sin(t * 2 * Math.PI * 1.5) * 10).toFloat()
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = (36 + lane).dp, bottom = 80.dp)
                .offset(x = sway.dp, y = (-330 * eased).dp).alpha(alpha),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(re.emoji, fontSize = 52.sp, lineHeight = 56.sp)
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White).border(2.dp, Color(0xFF1B1530), RoundedCornerShape(50))
                    .padding(start = 3.dp, top = 2.dp, end = 10.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(m.character, 18.dp)
                Spacer(Modifier.width(5.dp))
                Text(m.name, color = Color(0xFF1B1530), fontFamily = Dijo.Body, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}
