package build.didi.dijo.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

/** Big display type (Nunito). */
@Composable
fun Display(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = Dijo.Ink, maxLines: Int = 2, weight: FontWeight = FontWeight.Black) =
    Text(text, modifier, color = color, fontFamily = Dijo.Display, fontWeight = weight, fontSize = size, lineHeight = size * 1.05f, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** Body text (Inter). */
@Composable
fun Body(text: String, size: TextUnit = 16.sp, modifier: Modifier = Modifier, color: Color = Dijo.InkSoft, maxLines: Int = 3, bold: Boolean = false) =
    Text(text, modifier, color = color, fontFamily = Dijo.Body, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, fontSize = size, lineHeight = size * 1.4f, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** Small uppercase label. */
@Composable
fun Eyebrow(text: String, color: Color, modifier: Modifier = Modifier) =
    Text(text.uppercase(), modifier, color = color, fontFamily = Dijo.Body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 1.sp, maxLines = 1)

@Composable
fun Wordmark(size: TextUnit = 22.sp, modifier: Modifier = Modifier) = Display("dijo", size, modifier, maxLines = 1)

/** A D-pad button: pill shaped, white when focused (the big focus ring the TV needs). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    accent: Color = Dijo.Iris,
    size: TextUnit = 18.sp,
) = Surface(
    onClick = onClick,
    modifier = modifier,
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
    colors = ClickableSurfaceDefaults.colors(
        containerColor = if (primary) accent else Dijo.Surface,
        contentColor = if (primary) Dijo.IrisInk else Dijo.Ink,
        focusedContainerColor = Dijo.Ink,
        focusedContentColor = Dijo.Bg,
    ),
    border = ClickableSurfaceDefaults.border(
        border = Border(BorderStroke(1.dp, if (primary) Color.Transparent else Dijo.Line)),
        focusedBorder = Border(BorderStroke(3.dp, accent), inset = (-5).dp),
    ),
    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
) {
    Box(Modifier.padding(horizontal = 26.dp, vertical = 13.dp), contentAlignment = Alignment.Center) {
        Text(label, fontFamily = Dijo.Display, fontWeight = FontWeight.ExtraBold, fontSize = size, maxLines = 1)
    }
}
