package build.didi.dijo.tv.ui.sunny

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.util.lerp

/**
 * A card that grows out of [from] into [to] (design units) while [open], with the page dimmed
 * behind it, and shrinks back into [from] when closed (D34, How to play). [content] is there only
 * while open, so what it shows ends the moment it's closed; the shrinking card is just its colour.
 */
@Composable
fun GrowCard(open: Boolean, from: Rect, to: Rect, color: Color, still: Boolean, content: @Composable () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (still) p.snapTo(if (open) 1f else 0f)
        else if (open) p.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 260f))
        else p.animateTo(0f, tween(320))
    }
    val k = p.value
    if (k <= 0.001f && !open) return
    DesignPage {
        Box(Modifier.fillMaxSize().background(Sunny.Ink.copy(alpha = 0.45f * k.coerceIn(0f, 1f))))
        val x = lerp(from.left, to.left, k)
        val y = lerp(from.top, to.top, k)
        val w = lerp(from.width, to.width, k)
        val h = lerp(from.height, to.height, k)
        val r = lerp(18f, 36f, k.coerceIn(0f, 1f))
        Box(
            Modifier.absoluteOffset(x.u, y.u).size(w.u, h.u).clip(RoundedCornerShape(r.u)).background(color)
                .border(4.u, Sunny.Ink, RoundedCornerShape(r.u)),
        ) { if (open) content() }
    }
}
