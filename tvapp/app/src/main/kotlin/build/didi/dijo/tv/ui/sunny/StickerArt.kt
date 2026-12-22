package build.didi.dijo.tv.ui.sunny

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import build.didi.dijo.tv.R

/**
 * A game's sticker images (D34), rendered from the locked design by
 * `tvapp/scripts/render-stickers.mjs`: the logo stacked (launcher tiles) and on one line
 * (hero, game page), the launcher's "moment of play" preview blob (still, and as a living loop from
 * `render-preview-loops.mjs`), and the game page's stage scene.
 */
data class StickerArt(
    @DrawableRes val stacked: Int, @DrawableRes val line: Int, @DrawableRes val preview: Int, @DrawableRes val stage: Int,
    @RawRes val previewLoop: Int,
)

private val ART = mapOf(
    "fake_out" to StickerArt(R.drawable.logo_fake_out_stacked, R.drawable.logo_fake_out_line, R.drawable.preview_fake_out, R.drawable.stage_fake_out, R.raw.preview_fake_out_loop),
    "heads_up" to StickerArt(R.drawable.logo_heads_up_stacked, R.drawable.logo_heads_up_line, R.drawable.preview_heads_up, R.drawable.stage_heads_up, R.raw.preview_heads_up_loop),
    "most_likely" to StickerArt(R.drawable.logo_most_likely_stacked, R.drawable.logo_most_likely_line, R.drawable.preview_most_likely, R.drawable.stage_most_likely, R.raw.preview_most_likely_loop),
    "doodle_dash" to StickerArt(R.drawable.logo_doodle_dash_stacked, R.drawable.logo_doodle_dash_line, R.drawable.preview_doodle_dash, R.drawable.stage_doodle_dash, R.raw.preview_doodle_dash_loop),
    "quip_clash" to StickerArt(R.drawable.logo_quip_clash_stacked, R.drawable.logo_quip_clash_line, R.drawable.preview_quip_clash, R.drawable.stage_quip_clash, R.raw.preview_quip_clash_loop),
    "mixed_signals" to StickerArt(R.drawable.logo_mixed_signals_stacked, R.drawable.logo_mixed_signals_line, R.drawable.preview_mixed_signals, R.drawable.stage_mixed_signals, R.raw.preview_mixed_signals_loop),
    "trivia" to StickerArt(R.drawable.logo_trivia_stacked, R.drawable.logo_trivia_line, R.drawable.preview_trivia, R.drawable.stage_trivia, R.raw.preview_trivia_loop),
    "wavelength" to StickerArt(R.drawable.logo_wavelength_stacked, R.drawable.logo_wavelength_line, R.drawable.preview_wavelength, R.drawable.stage_wavelength, R.raw.preview_wavelength_loop),
)

/** The art for a style, or null for games without stickers (they show their title as text). */
fun artOf(style: GameStyle): StickerArt? = style.art?.let { ART[it] }
