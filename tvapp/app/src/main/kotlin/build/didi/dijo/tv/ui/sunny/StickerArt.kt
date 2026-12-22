package build.didi.dijo.tv.ui.sunny

import androidx.annotation.DrawableRes
import build.didi.dijo.tv.R

/**
 * A game's sticker images (D34), rendered from the locked design by
 * `tvapp/scripts/render-stickers.mjs`: the logo stacked (launcher tiles) and on one line
 * (hero, game page), and the launcher's "moment of play" preview blob.
 */
data class StickerArt(@DrawableRes val stacked: Int, @DrawableRes val line: Int, @DrawableRes val preview: Int)

private val ART = mapOf(
    "fake_out" to StickerArt(R.drawable.logo_fake_out_stacked, R.drawable.logo_fake_out_line, R.drawable.preview_fake_out),
    "heads_up" to StickerArt(R.drawable.logo_heads_up_stacked, R.drawable.logo_heads_up_line, R.drawable.preview_heads_up),
    "most_likely" to StickerArt(R.drawable.logo_most_likely_stacked, R.drawable.logo_most_likely_line, R.drawable.preview_most_likely),
    "doodle_dash" to StickerArt(R.drawable.logo_doodle_dash_stacked, R.drawable.logo_doodle_dash_line, R.drawable.preview_doodle_dash),
    "quip_clash" to StickerArt(R.drawable.logo_quip_clash_stacked, R.drawable.logo_quip_clash_line, R.drawable.preview_quip_clash),
    "mixed_signals" to StickerArt(R.drawable.logo_mixed_signals_stacked, R.drawable.logo_mixed_signals_line, R.drawable.preview_mixed_signals),
    "trivia" to StickerArt(R.drawable.logo_trivia_stacked, R.drawable.logo_trivia_line, R.drawable.preview_trivia),
    "wavelength" to StickerArt(R.drawable.logo_wavelength_stacked, R.drawable.logo_wavelength_line, R.drawable.preview_wavelength),
)

/** The art for a style, or null for games without stickers (they show their title as text). */
fun artOf(style: GameStyle): StickerArt? = style.art?.let { ART[it] }
