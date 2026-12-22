package build.didi.dijo.tv.ui.sunny

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView

/**
 * A launcher "moment of play" (D34) that's alive: its rendered loop ([loop], an animated WebP
 * from `scripts/render-preview-loops.mjs`) playing over and over. Falls back to the [still]
 * picture, which has the same size and framing, when animations are off or the loop can't be
 * decoded (as in screen tests).
 */
@Composable
fun LivingPreview(@RawRes loop: Int, @DrawableRes still: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val moving = !reducedMotion()
    val anim = remember(loop, moving) {
        if (!moving) null
        else runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, loop)) as? AnimatedImageDrawable }.getOrNull()
    }
    if (anim == null) {
        Image(painterResource(still), null, modifier)
        return
    }
    DisposableEffect(anim) {
        anim.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        anim.start()
        onDispose { anim.stop() }
    }
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_XY } },
        update = { it.setImageDrawable(anim) },
        modifier = modifier,
    )
}
