package build.didi.dijo.tv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import build.didi.dijo.tv.core.game.block.Entry

/** A Mad Libs story with its filled-in words in [accent]; a one-liner as it is. */
fun storyText(e: Entry, accent: Color): AnnotatedString = buildAnnotatedString {
    e.segments.forEach { seg -> if (seg.filled) withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Black)) { append(seg.text) } else append(seg.text) }
}
