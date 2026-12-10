package build.didi.dijo.tv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import build.didi.dijo.tv.R

/** The night theme (design canvas "dijo game screens"): dark ground, Iris accent, Nunito + Inter. */
object Dijo {
    val Bg = Color(0xFF06080C)
    val Bg2 = Color(0xFF0A0D12)
    val Surface = Color(0x0FFFFFFF)
    val Surface2 = Color(0x17FFFFFF)
    val Ink = Color(0xFFF4F7FA)
    val InkSoft = Color(0xFFB3BDCB)
    val Mute = Color(0xFF7F8A9C)
    val Line = Color(0x24FFFFFF)
    val Iris = Color(0xFF8E8CFF)
    val IrisInk = Color(0xFF0B0A1F)
    val GlowBlue = Color(0xFF4DA3FF)
    val GlowViolet = Color(0xFFB18CFF)
    val Ok = Color(0xFF5EEAD4)
    val Bad = Color(0xFFFF7A8A)

    val Display = FontFamily(Font(R.font.nunito_extrabold, FontWeight.ExtraBold), Font(R.font.nunito_black, FontWeight.Black))
    val Body = FontFamily(Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_semibold, FontWeight.SemiBold))
}
