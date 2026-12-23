package build.didi.dijo.tv.ui.sunny

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import build.didi.dijo.tv.ui.Dijo

/** A sunny pill button: white with an ink edge; focused, ink with a sun ring, a little bigger. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SunnyButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Int = 24) = Surface(
    onClick = onClick,
    modifier = modifier,
    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
    colors = ClickableSurfaceDefaults.colors(containerColor = Color.White, contentColor = Sunny.Ink, focusedContainerColor = Sunny.Ink, focusedContentColor = Color.White),
    border = ClickableSurfaceDefaults.border(
        border = Border(BorderStroke(4.u, Sunny.Ink)),
        focusedBorder = Border(BorderStroke(5.u, Sunny.Sun), inset = (-4).u),
    ),
    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
) {
    Box(Modifier.padding(horizontal = 28.u, vertical = 8.u)) {
        Text(label, color = LocalContentColor.current, fontFamily = Dijo.Body, fontWeight = FontWeight.Black, fontSize = size.us, maxLines = 1)
    }
}
