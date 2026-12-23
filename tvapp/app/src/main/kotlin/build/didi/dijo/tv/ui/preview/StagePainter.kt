package build.didi.dijo.tv.ui.preview

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import build.didi.dijo.tv.core.game.night.CharacterArt
import build.didi.dijo.tv.core.tutorial.Answers
import build.didi.dijo.tv.core.tutorial.Arrows
import build.didi.dijo.tv.core.tutorial.Badge
import build.didi.dijo.tv.core.tutorial.Bar
import build.didi.dijo.tv.core.tutorial.Bowl
import build.didi.dijo.tv.core.tutorial.Bubble
import build.didi.dijo.tv.core.tutorial.Card
import build.didi.dijo.tv.core.tutorial.Cast
import build.didi.dijo.tv.core.tutorial.Chain
import build.didi.dijo.tv.core.tutorial.Chips
import build.didi.dijo.tv.core.tutorial.Counter
import build.didi.dijo.tv.core.tutorial.Crown
import build.didi.dijo.tv.core.tutorial.Doodle
import build.didi.dijo.tv.core.tutorial.Doodles
import build.didi.dijo.tv.core.tutorial.HeldSketch
import build.didi.dijo.tv.core.tutorial.OverHead
import build.didi.dijo.tv.core.tutorial.Part
import build.didi.dijo.tv.core.tutorial.Peek
import build.didi.dijo.tv.core.tutorial.Picks
import build.didi.dijo.tv.core.tutorial.Pose
import build.didi.dijo.tv.core.tutorial.Pin
import build.didi.dijo.tv.core.tutorial.Prompt
import build.didi.dijo.tv.core.tutorial.Question
import build.didi.dijo.tv.core.tutorial.Scale
import build.didi.dijo.tv.core.tutorial.Scene
import build.didi.dijo.tv.core.tutorial.Sketch
import build.didi.dijo.tv.core.tutorial.Slip
import build.didi.dijo.tv.core.tutorial.Stamp
import build.didi.dijo.tv.core.tutorial.Target
import build.didi.dijo.tv.core.tutorial.Tick
import build.didi.dijo.tv.core.tutorial.Timer
import build.didi.dijo.tv.core.tutorial.Title
import build.didi.dijo.tv.core.tutorial.Tone
import build.didi.dijo.tv.core.tutorial.Trophy
import build.didi.dijo.tv.core.tutorial.Typing
import build.didi.dijo.tv.core.tutorial.Vote
import build.didi.dijo.tv.ui.Dijo
import build.didi.dijo.tv.ui.Icons
import build.didi.dijo.tv.ui.drawCharacter
import build.didi.dijo.tv.ui.optionColor
import build.didi.dijo.tv.ui.sunny.Sunny
import build.didi.dijo.tv.ui.svgPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws one beat of a tutorial on a 1600 x 900 stage, [t] ms into the beat. The cast stand in a
 * row; parts over a character sit above their head, the rest centre stage. Everything here is
 * a pure function of the scene and the time, so the same beat always looks the same.
 */
internal class StagePainter(
    private val tm: TextMeasurer,
    private val scene: Scene,
    private val t: Long,
    private val beatMillis: Long,
    /** When a cue word of the narration is said (null: no voice, cues ignored). */
    private val cueAt: ((String) -> Long?)? = null,
    /**
     * Non-null when drawing the beat before as it fades out: only its marks and centre stage (the
     * new beat draws the cast), leaving out these parts, which the new beat carries on showing.
     */
    private val outgoing: List<Part>? = null,
    /** How the cast stood in the beat before: they move from there smoothly, not in a snap. */
    private val poseBefore: Pose = Pose(),
    /** Time on one clock for the whole tutorial, so the cast's idle motion never jumps at a cut. */
    private val now: Long = t,
    /** The living characters' clock (D35): faces blink, grin and glint; null when animations are off. */
    private val live: Long? = null,
) {
    /** Opacity applied to whatever is being drawn (a part fading in or out). */
    private var a = 1f

    /** The pose once its cue has been said (before that, everyone stands as normal). */
    private val poseIn = ((t - scene.poseStart(cueAt)).toFloat() / 400f).coerceIn(0f, 1f)
    private val pose = if (poseIn > 0f) scene.pose else Pose()
    /** How far into the beat the cast have moved from how they stood in the beat before. */
    private val settle = (t.toFloat() / 400f).coerceIn(0f, 1f)
    private fun blend(before: Float, after: Float) = before + (after - before) * settle

    /** How dim [who] is: 1 normal, down to 0.28, faded in as the pose arrives (and from how the beat before left them). */
    private fun dimOf(who: Cast) = blend(if (who in poseBefore.dim) 0.28f else 1f, if (who in pose.dim) 1f - 0.72f * poseIn else 1f)

    fun DrawScope.paint() {
        val parts = scene.parts
        // Spotlight under everything.
        pose.spotlight?.let { who ->
            val x = xOf(who)
            drawOval(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.20f * poseIn), Color.Transparent), center = Offset(x, FEET - 260), radius = 340f),
                topLeft = Offset(x - 270, FEET - 600), size = Size(540f, 640f),
            )
        }
        // Centre-stage parts first (behind the cast's own marks).
        fun shown(p: Part) = outgoing == null || outgoing.none { kept -> sameThing(kept, p) }
        parts.forEachIndexed { i, p -> if (p !is OverHead && p !is Slip && p !is Vote && p !is Arrows && p !is Stamp && shown(p)) part(i, p) }
        if (outgoing == null) cast()
        parts.forEachIndexed { i, p -> if (p is OverHead && shown(p)) part(i, p) }
        parts.forEachIndexed { i, p -> if ((p is Slip || p is Vote || p is Arrows || p is Stamp) && shown(p)) part(i, p) }
    }

    /** The same thing on stage, even if the new beat reveals more of it (an answer, its authors). */
    private fun sameThing(a: Part, b: Part) = a == b ||
        (a is Question && b is Question && a.text == b.text) ||
        (a is Answers && b is Answers && a.texts == b.texts)

    // ---- timing ----

    /**
     * When something already on stage reveals more (an answer lights up, authors appear): on its
     * part's cue word when there is one; else soon after the beat starts if it was carried in,
     * or a moment after it appears.
     */
    private fun revealAt(i: Int, carriedMs: Long, freshMs: Long): Long =
        scene.cues[i]?.let { cueAt?.invoke(it) } ?: if (i < scene.carried) carriedMs else startOf(i) + freshMs

    private fun startOf(i: Int) = scene.startOf(i, cueAt)
    private fun since(i: Int) = t - startOf(i)
    private fun progress(i: Int, ms: Long) = if (i < scene.carried) 1f else (since(i).toFloat() / ms).coerceIn(0f, 1f)

    /** An over-head part fades as the next one over the same head arrives. */
    private fun replacedFade(i: Int, who: Cast): Float {
        val next = scene.parts.withIndex().firstOrNull { (j, p) -> j > i && p is OverHead && p.who == who && p !is Crown && p !is Bar } ?: return 1f
        if (scene.parts[i] is Bar) return 1f
        return 1f - ((t - startOf(next.index)).toFloat() / 220f).coerceIn(0f, 1f)
    }

    private fun DrawScope.part(i: Int, p: Part) {
        val pIn = progress(i, 450)
        if (pIn <= 0f) return
        val fade = if (p is OverHead && p !is Crown) replacedFade(i, p.who) else 1f
        if (fade <= 0f) return
        // Marks over a dimmed character dim with them.
        a = (pIn * 2f).coerceAtMost(1f) * fade * (if (p is OverHead) dimOf(p.who) else 1f)
        when (p) {
            is Bubble -> pop(pIn, Offset(xOf(p.who), SLOT)) { bubble(p) }
            is Badge -> pop(pIn, Offset(xOf(p.who), SLOT - 50)) { badge(xOf(p.who), SLOT - 50, p.text, p.tone) }
            is Card -> pop(pIn, Offset(xOf(p.who), SLOT - 70)) { card(p) }
            is Peek -> pop(pIn, Offset(xOf(p.who), SLOT)) { phone(xOf(p.who)) { cx, cy -> label(p.text, cx, cy, 22f, INK, maxWidth = 96f) } }
            is Typing -> pop(pIn, Offset(xOf(p.who), SLOT)) { typing(xOf(p.who), i) }
            is Tick -> pop(pIn, Offset(xOf(p.who), SLOT - 40)) { tick(xOf(p.who), SLOT - 40) }
            is Crown -> crown(p.who, pIn)
            is Trophy -> pop(pIn, Offset(xOf(p.who), SLOT)) { trophy(p) }
            is Bar -> bar(p, progress(i, 700))
            is Picks -> picks(p, i)
            is HeldSketch -> pop(pIn, Offset(xOf(p.who), SLOT)) { heldSketch(p, i) }
            is Slip -> slip(p, i)
            is Title -> rise(pIn) { title(p.text) }
            is Bowl -> rise(pIn) { bowl(p.ballot) }
            is Prompt -> rise(pIn) { prompt(p.text) }
            is Chips -> chips(p, i)
            is Question -> question(p, i)
            is Timer -> timer(p, i)
            is Counter -> counter(p, i)
            is Arrows -> arrows(p, i)
            is Scale -> rise(pIn) { scaleBar(p) }
            is Target -> target(p, pIn)
            is Pin -> pin(p, i)
            is Answers -> answers(p, i)
            is Vote -> vote(p, i)
            is Sketch -> sketch(p, i)
            is Chain -> chain(p, i)
            is Stamp -> stamp(p, i)
        }
        a = 1f
    }

    // ---- the cast ----

    private fun DrawScope.cast() {
        Cast.entries.forEach { who ->
            val x = xOf(who)
            val dim = dimOf(who)
            drawOval(INK.copy(alpha = 0.22f * dim), topLeft = Offset(x - 80, FEET - 8), size = Size(160f, 26f))
            val forward = blend(if (poseBefore.forward == who) 1.12f else 1f, if (pose.forward == who) 1.12f else 1f)
            // Always alive: a gentle idle bob and breath, each in their own rhythm; a livelier bounce
            // when the pose says so (talking it over), blended in and out rather than switched.
            val idle = sin((now + who.ordinal * 530) / 2_100.0 * 2 * PI).toFloat() * 9f
            val lively = sin((now + who.ordinal * 180) / 1_100.0 * 2 * PI).toFloat() * 12f
            val w = blend(if (poseBefore.bob) 1f else 0f, if (pose.bob) poseIn else 0f)
            val bob = idle * (1 - w) + lively * w
            val breath = 1f + 0.025f * sin((now + who.ordinal * 410) / 1_900.0 * 2 * PI).toFloat()
            val tilt = if (pose.wobble == who) (sin(now / 900.0 * 2 * PI) * 5).toFloat() * poseIn else 0f
            val stretch = if (pose.stretch == who) 1f + 0.12f * ((sin(now / 700.0 * 2 * PI).toFloat() + 1) / 2) else 1f
            withTransform({
                translate(0f, bob - (forward - 1f) * 60f)
                rotate(tilt, Offset(x, FEET))
                scale(forward, forward * stretch * breath, Offset(x, FEET))
            }) {
                translate(x - BODY / 2, FEET - BODY) {
                    drawCharacter(who.character, BODY, face = pose.faces[who] ?: who.character.face, alpha = dim, time = live, seed = who.ordinal + 1, outline = true)
                }
            }
        }
    }

    // ---- over-head parts ----

    private fun DrawScope.bubble(p: Bubble) {
        val x = xOf(p.who)
        val layout = measure(p.text, 34f, maxWidth = 180f, decoration = if (p.struck) TextDecoration.LineThrough else null)
        val w = layout.size.width + 48f
        val h = layout.size.height + 30f
        val top = SLOT - 24 - h
        val tilt = if (p.wobbly) -5f else 0f
        rotate(tilt, Offset(x, top + h / 2)) {
            val body = Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(x - w / 2, top, x + w / 2, top + h, CornerRadius(22f)))
                moveTo(x - 16, top + h - 1); lineTo(x - 4, SLOT); lineTo(x + 14, top + h - 1); close()
            }
            stickerPath(body, Color.White, alpha = a * (if (p.struck) 0.8f else 1f))
            drawText(layout, color = if (p.struck) Sunny.Red else INK, topLeft = Offset(x - layout.size.width / 2f, top + 15), alpha = a)
        }
    }

    private fun DrawScope.badge(cx: Float, cy: Float, text: String, tone: Tone) {
        val layout = measure(text, 40f, color = if (tone == Tone.BAD) Color.White else INK)
        val w = maxOf(72f, layout.size.width + 36f)
        stickerRect(Offset(cx - w / 2, cy - 36), Size(w, 72f), 36f, toneColor(tone))
        drawText(layout, topLeft = Offset(cx - layout.size.width / 2f, cy - layout.size.height / 2f), alpha = a)
    }

    private fun DrawScope.card(p: Card) {
        val x = xOf(p.who)
        val bad = p.tone == Tone.BAD
        val main = measure(p.text, if (p.text.length > 12) 26f else 40f, color = if (bad) Color.White else INK, maxWidth = 190f)
        val note = p.note?.let { measure(it, 20f, color = if (bad) Color.White else Sunny.InkSoft, font = Dijo.Body, weight = FontWeight.Bold, maxWidth = 190f) }
        val h = maxOf(104f, main.size.height + (note?.size?.height ?: 0) + 34f)
        val top = SLOT - 20 - h
        stickerRect(Offset(x - 105, top), Size(210f, h), 18f, if (bad) Sunny.Red else Color.White)
        val textTop = top + (h - main.size.height - (note?.size?.height ?: 0)) / 2
        drawText(main, topLeft = Offset(x - main.size.width / 2f, textTop), alpha = a)
        note?.let { drawText(it, topLeft = Offset(x - it.size.width / 2f, textTop + main.size.height), alpha = a) }
    }

    /** A phone held up over a head; [content] draws on its screen, centred at (cx, cy). */
    private fun DrawScope.phone(x: Float, content: DrawScope.(Float, Float) -> Unit) {
        val top = SLOT - 170
        stickerRect(Offset(x - 62, top), Size(124f, 160f), 20f, INK)
        drawRoundRect(Color.White, Offset(x - 52, top + 12), Size(104f, 124f), CornerRadius(10f), alpha = a)
        drawRoundRect(Color.White, Offset(x - 14, top + 144), Size(28f, 6f), CornerRadius(3f), alpha = a)
        content(x, top + 72)
    }

    private fun DrawScope.typing(x: Float, i: Int) {
        val top = SLOT - 96
        val body = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(x - 70, top, x + 70, top + 70, CornerRadius(35f)))
            moveTo(x - 14, top + 69); lineTo(x - 4, SLOT - 8); lineTo(x + 12, top + 69); close()
        }
        stickerPath(body, Color.White)
        repeat(3) { k ->
            val lift = ((sin((since(i) / 600.0 - k * 0.18) * 2 * PI).toFloat() + 1) / 2) * 10
            drawCircle(Sunny.InkMute, 10f, Offset(x - 32 + k * 32, top + 35 - lift), alpha = a)
        }
    }

    private fun DrawScope.tick(cx: Float, cy: Float) {
        drawCircle(INK, 36f, Offset(cx, cy + 6), alpha = a)
        drawCircle(Sunny.Lime, 36f, Offset(cx, cy), alpha = a)
        drawCircle(INK, 36f, Offset(cx, cy), alpha = a, style = Stroke(5f))
        val check = Path().apply { moveTo(cx - 16, cy + 1); lineTo(cx - 4, cy + 13); lineTo(cx + 17, cy - 11) }
        drawPath(check, INK, alpha = a, style = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    private fun DrawScope.crown(who: Cast, p: Float) {
        val x = xOf(who)
        val bar = scene.parts.filterIsInstance<Bar>().firstOrNull { it.who == who }
        val base = if (bar != null) SLOT - barHeight(bar.points) - 74 else FEET - BODY * (if (pose.forward == who) 1.12f else 1f) + 16
        val drop = (1f - easeOut(p)) * -120f
        withTransform({ translate(x - 54, base - 92 + drop); scale(4.5f, 4.5f, Offset.Zero) }) {
            drawPath(svgPath(Icons.CROWN), GOLD, alpha = a)
            drawPath(svgPath(Icons.CROWN), INK, alpha = a, style = Stroke(1.1f, join = StrokeJoin.Round))
        }
    }

    private fun DrawScope.trophy(p: Trophy) {
        val x = xOf(p.who)
        withTransform({ translate(x - 36, SLOT - 160); scale(3f, 3f, Offset.Zero) }) {
            drawPath(svgPath(Icons.TROPHY), INK, alpha = a, style = Stroke(3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(svgPath(Icons.TROPHY), GOLD, alpha = a, style = Stroke(2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val layout = measure(p.label, 26f, color = INK, maxWidth = 260f)
        val w = layout.size.width + 30f
        stickerRect(Offset(x - w / 2, SLOT - 76), Size(w, 50f), 25f, GOLD, edge = 4f, shadow = 5f)
        drawText(layout, topLeft = Offset(x - layout.size.width / 2f, SLOT - 51 - layout.size.height / 2f), alpha = a)
    }

    private fun barHeight(points: Int) = 40f + points * 26f

    private fun DrawScope.bar(p: Bar, grow: Float) {
        val x = xOf(p.who)
        val h = barHeight(p.points) * easeOut(grow)
        if (h > 1f) stickerRect(Offset(x - 56, SLOT - 20 - h), Size(112f, h), 14f, castColor(p.who))
        if (grow > 0.6f) label("${p.points}", x, SLOT - 20 - h + 30, 38f, INK)
    }

    private fun DrawScope.picks(p: Picks, i: Int) {
        val x = xOf(p.who)
        val choose = ((since(i) - 1_700).toFloat() / 400f).coerceIn(0f, 1f)
        p.words.forEachIndexed { k, w ->
            val pk = ((since(i) - k * 250).toFloat() / 450f).coerceIn(0f, 1f)
            if (pk <= 0f) return@forEachIndexed
            val chosen = k == p.chosen
            val angle = (k - 1) * 13f * (1f - (if (chosen) choose else 0f))
            val lift = if (chosen) choose * 50f else 0f
            val alpha = a * (pk * 2).coerceAtMost(1f) * (if (chosen) 1f else 1f - 0.75f * choose)
            withTransform({
                rotate(angle, Offset(x, SLOT + 140))
                scale(easeOutBack(pk), easeOutBack(pk), Offset(x, SLOT - 60))
                translate(0f, -lift - k * 4f)
            }) {
                stickerRect(Offset(x - 105, SLOT - 130), Size(210f, 76f), 16f, if (chosen && choose > 0f) castColor(p.who) else Color.White, alpha = alpha)
                label(w, x, SLOT - 92, 30f, INK, alpha = alpha)
            }
        }
    }

    private fun DrawScope.heldSketch(p: HeldSketch, i: Int) {
        val x = xOf(p.who)
        paper(x - 95, SLOT - 162, 190f, 142f)
        doodle(p.doodle, Offset(x - 95, SLOT - 162), 190f / 400f, ((since(i) - 300).toFloat() / 1_800f).coerceIn(0f, 1f), strokeWidth = 7f)
    }

    // ---- centre stage ----

    private fun DrawScope.slip(p: Slip, i: Int) {
        val k = progress(i, 750)
        if (k >= 1f) return
        val from = Offset(xOf(p.who), SLOT)
        val to = Offset(CENTRE, BOWL_Y - 10)
        val e = easeInOut(k)
        val pos = Offset(from.x + (to.x - from.x) * e, from.y + (to.y - from.y) * e - sin(e * PI).toFloat() * 120)
        rotate(e * 260f, pos) {
            drawRoundRect(Color.White, pos - Offset(34f, 22f), Size(68f, 44f), CornerRadius(6f), alpha = 1f - e * 0.3f)
            drawRoundRect(INK, pos - Offset(34f, 22f), Size(68f, 44f), CornerRadius(6f), alpha = 1f - e * 0.3f, style = Stroke(3.5f))
            drawLine(Sunny.InkMute, pos - Offset(20f, 6f), pos + Offset(18f, -6f), 4f, alpha = 1f - e * 0.3f)
            drawLine(Sunny.InkMute, pos - Offset(20f, -6f), pos + Offset(8f, 6f), 4f, alpha = 1f - e * 0.3f)
        }
    }

    private fun DrawScope.bowl(ballot: Boolean) {
        // A ballot box shakes as each slip lands.
        val landed = scene.parts.withIndex().filter { (j, p) -> p is Slip && since(j) in 700L..900L }
        val shake = if (ballot && landed.isNotEmpty()) (sin(t / 30.0) * 6).toFloat() else 0f
        translate(shake, 0f) {
            if (ballot) {
                stickerRect(Offset(CENTRE - 130, BOWL_Y - 40), Size(260f, 170f), 18f, Color.White)
                drawRoundRect(INK, Offset(CENTRE - 70, BOWL_Y - 20), Size(140f, 16f), CornerRadius(8f), alpha = a)
                label("VOTES", CENTRE, BOWL_Y + 70, 30f, INK)
            } else {
                val body = Path().apply {
                    moveTo(CENTRE - 170, BOWL_Y); quadraticTo(CENTRE, BOWL_Y + 250, CENTRE + 170, BOWL_Y); close()
                }
                stickerPath(body, Color.White.copy(alpha = 0.85f), edge = 6f)
                drawOval(Color.White, Offset(CENTRE - 170, BOWL_Y - 18), Size(340f, 36f), alpha = a)
                drawOval(INK, Offset(CENTRE - 170, BOWL_Y - 18), Size(340f, 36f), alpha = a, style = Stroke(6f))
            }
        }
    }

    private fun DrawScope.title(text: String) {
        val layout = measure(text, 36f, color = Color.White)
        val w = layout.size.width + 64f
        rotate(-2f, Offset(CENTRE, 93f)) {
            drawRect(INK.copy(alpha = 0.3f), Offset(CENTRE - w / 2 + 8, 66f), Size(w, 72f), alpha = a)
            drawRect(INK, Offset(CENTRE - w / 2, 58f), Size(w, 72f), alpha = a)
            drawText(layout, topLeft = Offset(CENTRE - layout.size.width / 2f, 94f - layout.size.height / 2f), alpha = a)
        }
    }

    private fun DrawScope.prompt(text: String) {
        val layout = measure(text, 46f, color = INK, maxWidth = 820f)
        val h = layout.size.height + 70f
        stickerRect(Offset(CENTRE - 460, 70f), Size(920f, h), 28f, Color.White)
        drawText(layout, topLeft = Offset(CENTRE - layout.size.width / 2f, 105f), alpha = a)
    }

    private fun DrawScope.chips(p: Chips, i: Int) {
        val layouts = p.labels.map { measure(it, 30f, color = INK) }
        val widths = layouts.map { it.size.width + 52f }
        var x = CENTRE - (widths.sum() + 18f * (widths.size - 1)) / 2
        val offAt = 250L + p.labels.size * 160L + 900L
        layouts.forEachIndexed { k, layout ->
            val pk = ((since(i) - k * 160).toFloat() / 400f).coerceIn(0f, 1f)
            if (pk > 0f) {
                val off = k in p.off && since(i) > offAt
                val alpha = (pk * 2).coerceAtMost(1f) * (if (off) 0.32f else 1f)
                val y = 120f + (1f - easeOut(pk)) * 60f
                stickerRect(Offset(x, y - 34), Size(widths[k], 68f), 34f, if (off) Color.White else optionColor(k), alpha = alpha, edge = 4f, shadow = 5f)
                drawText(layout, topLeft = Offset(x + 26, y - layout.size.height / 2f), alpha = alpha)
            }
            x += widths[k] + 18f
        }
    }

    private fun DrawScope.question(p: Question, i: Int) {
        val pIn = progress(i, 450)
        val reveal = if (p.right == null) 0f else ((t - revealAt(i, 500, 1_200)).toFloat() / 400f).coerceIn(0f, 1f)
        val head = measure(p.text, 40f, color = INK, maxWidth = 1100f)
        drawText(head, topLeft = Offset(CENTRE - head.size.width / 2f, 50f + (1f - easeOut(pIn)) * 40), alpha = a)
        p.answers.forEachIndexed { k, text ->
            val pk = if (i < scene.carried) 1f else ((since(i) - 200 - k * 120).toFloat() / 400f).coerceIn(0f, 1f)
            if (pk <= 0f) return@forEachIndexed
            val col = k % 2
            val row = k / 2
            val left = CENTRE - 370 + col * 380f
            val top = 140f + row * 86f
            val alpha = (pk * 2).coerceAtMost(1f) * (if (p.right != null && k != p.right) 1f - 0.7f * reveal else 1f)
            if (k == p.right && reveal > 0f) drawRoundRect(Sunny.Lime, Offset(left - 10, top - 10), Size(380f, 92f), CornerRadius(26f), alpha = reveal)
            stickerRect(Offset(left, top), Size(360f, 72f), 18f, optionColor(k), alpha = alpha, edge = 4f, shadow = 5f)
            withTransform({ translate(left + 18, top + 18); scale(1.5f, 1.5f, Offset.Zero) }) {
                drawPath(svgPath(CharacterArt.OPTION_SHAPES[k % CharacterArt.OPTION_SHAPES.size]), INK, alpha = alpha)
            }
            val layout = measure(text, 32f, color = INK)
            drawText(layout, topLeft = Offset(left + 70, top + 36 - layout.size.height / 2f), alpha = alpha)
        }
    }

    private fun DrawScope.timer(p: Timer, i: Int) {
        val run = (beatMillis - startOf(i) - 300).coerceAtLeast(1)
        val left = 1f - (since(i).toFloat() / run).coerceIn(0f, 1f)
        val c = Offset(1340f, 120f)
        drawCircle(INK, 76f, c + Offset(0f, 7f), alpha = a)
        drawCircle(Color.White, 76f, c, alpha = a)
        drawCircle(INK, 76f, c, alpha = a, style = Stroke(5f))
        drawCircle(INK.copy(alpha = 0.12f), 58f, c, alpha = a, style = Stroke(12f))
        drawArc(if (left < 0.3f) Sunny.Red else INK, -90f, 360f * left, false, c - Offset(58f, 58f), Size(116f, 116f), alpha = a, style = Stroke(12f, cap = StrokeCap.Round))
        label("${(p.seconds * left).roundToInt().coerceAtLeast(1)}", c.x, c.y, 44f, INK)
    }

    private fun DrawScope.counter(p: Counter, i: Int) {
        val n = ((since(i) - 400) / 800L + 1).toInt().coerceIn(0, p.upTo)
        val bump = if (n > 0) 1f + 0.25f * (1f - ((since(i) - 400 - (n - 1) * 800L).toFloat() / 250f).coerceIn(0f, 1f)) else 1f
        val x = 550f
        label(p.label.uppercase(), x, 110f, 30f, INK, font = Dijo.Body, weight = FontWeight.Black)
        scale(bump, bump, Offset(x, 210f)) { label("$n", x, 210f, 120f, INK) }
    }

    private fun DrawScope.arrows(p: Arrows, i: Int) {
        val to = xOf(p.to)
        p.from.forEachIndexed { k, who ->
            val pk = ((since(i) - k * 450).toFloat() / 700f).coerceIn(0f, 1f)
            if (i < scene.carried || pk <= 0f) return@forEachIndexed
            val from = xOf(who)
            val side = if (from < to) 1f else -1f
            // A hand-off to a neighbour hops low between the heads, under anything they hold up;
            // votes arc high over everyone.
            val handOff = p.from.size == 1 && abs(who.ordinal - p.to.ordinal) == 1
            val end = if (handOff) Offset(to - side * 72f, FEET - 110) else Offset(to - side * 50f, SLOT - 10)
            val path = Path().apply {
                if (handOff) {
                    moveTo(from + side * 72f, FEET - 110)
                    quadraticTo((from + to) / 2, FEET - 230, end.x, end.y)
                } else {
                    moveTo(from, SLOT - 20)
                    quadraticTo((from + to) / 2, 120f - abs(who.ordinal - p.to.ordinal) * 20f, end.x, end.y)
                }
            }
            trimmed(path, easeOut(pk), INK, 17f)
            trimmed(path, easeOut(pk), castColor(who), 10f)
            if (pk >= 1f) { drawCircle(castColor(who), 15f, end, alpha = a); drawCircle(INK, 15f, end, alpha = a, style = Stroke(4f)) }
        }
    }

    private fun scaleX(at: Float) = 400f + at * 800f

    private fun DrawScope.scaleBar(p: Scale) {
        drawRoundRect(INK, Offset(400f, SCALE_Y - 14 + 6), Size(800f, 28f), CornerRadius(14f), alpha = a)
        drawRoundRect(
            Brush.horizontalGradient(listOf(COLD, HOT), startX = 400f, endX = 1200f),
            Offset(400f, SCALE_Y - 14), Size(800f, 28f), CornerRadius(14f), alpha = a,
        )
        drawRoundRect(INK, Offset(400f, SCALE_Y - 14), Size(800f, 28f), CornerRadius(14f), alpha = a, style = Stroke(5f))
        label(p.left, 400f, SCALE_Y + 52, 30f, INK)
        label(p.right, 1200f, SCALE_Y + 52, 30f, INK)
    }

    private fun DrawScope.target(p: Target, pIn: Float) {
        val seenBy = p.seenBy
        if (seenBy == null) {
            val x = scaleX(p.at)
            val h = 90f * easeOutBack(pIn)
            drawRoundRect(Color.White.copy(alpha = 0.6f), Offset(x - 50, SCALE_Y - h / 2), Size(100f, h), CornerRadius(10f), alpha = a)
            drawRoundRect(INK, Offset(x - 50, SCALE_Y - h / 2), Size(100f, h), CornerRadius(10f), alpha = a, style = Stroke(4f))
            drawRoundRect(INK, Offset(x - 5, SCALE_Y - h / 2), Size(10f, h), CornerRadius(5f), alpha = a)
        } else {
            pop(pIn, Offset(xOf(seenBy), SLOT)) {
                phone(xOf(seenBy)) { cx, cy ->
                    drawRoundRect(Brush.horizontalGradient(listOf(COLD, HOT), startX = cx - 48, endX = cx + 48), Offset(cx - 48, cy - 6), Size(96f, 12f), CornerRadius(6f), alpha = a)
                    val tx = cx - 48 + p.at * 96
                    drawRoundRect(INK, Offset(tx - 9, cy - 30), Size(18f, 60f), CornerRadius(6f), alpha = a)
                    label("target", cx, cy + 46, 20f, Sunny.InkSoft, font = Dijo.Body, weight = FontWeight.Bold)
                }
            }
        }
    }

    private fun DrawScope.pin(p: Pin, i: Int) {
        val k = if (i < scene.carried) 1f else easeInOut(progress(i, 900))
        val x = scaleX(0.5f + (p.at - 0.5f) * k + (if (k < 1f) sin(k * PI * 2).toFloat() * 0.04f else 0f))
        drawLine(INK, Offset(x, SCALE_Y - 70), Offset(x, SCALE_Y), 7f, alpha = a)
        drawCircle(castColor(p.who), 24f, Offset(x, SCALE_Y - 82), alpha = a)
        drawCircle(INK, 24f, Offset(x, SCALE_Y - 82), alpha = a, style = Stroke(5f))
    }

    /** Where card [k] of [n] sits in a row (centre x, width). */
    private fun cardSlot(k: Int, n: Int): Pair<Float, Float> {
        val w = minOf(290f, (1140f - 24f * (n - 1)) / n)
        val x0 = CENTRE - (w * n + 24f * (n - 1)) / 2
        return x0 + k * (w + 24f) + w / 2 to w
    }

    private fun DrawScope.answers(p: Answers, i: Int) {
        val n = p.texts.size
        val who = ((t - revealAt(i, 300, 1_000)).toFloat() / 400f).coerceIn(0f, 1f)
        p.texts.forEachIndexed { k, text ->
            val pk = if (i < scene.carried) 1f else ((since(i) - k * 150).toFloat() / 450f).coerceIn(0f, 1f)
            if (pk <= 0f) return@forEachIndexed
            val (cx, w) = cardSlot(k, n)
            val y = ANSWERS_Y + (1f - easeOut(pk)) * 50
            val alpha = (pk * 2).coerceAtMost(1f)
            stickerRect(Offset(cx - w / 2, y - 70), Size(w, 140f), 20f, Color.White, alpha = alpha)
            label(text, cx, y, 32f, INK, maxWidth = w - 30, alpha = alpha)
            val author = p.authors?.getOrNull(k)
            if (author != null && who > 0f) {
                translate(cx + w / 2 - 44, y - 104) { scale(easeOutBack(who), easeOutBack(who), Offset(30f, 30f)) { drawCharacter(author.character, 60f, outline = true) } }
            }
        }
    }

    private fun DrawScope.vote(p: Vote, i: Int) {
        val listed = scene.parts.filterIsInstance<Answers>().firstOrNull()?.texts?.size
            ?: scene.parts.filterIsInstance<Chain>().firstOrNull()?.links?.size ?: return
        val chain = scene.parts.any { it is Chain }
        val (cx, w) = if (chain) chainSlot(p.on, listed) else cardSlot(p.on, listed)
        val earlier = scene.parts.take(i).count { it is Vote && it.on == p.on }
        val k = if (i < scene.carried) 1f else easeInOut(progress(i, 650))
        val end = Offset(cx - w / 2 + 34 + earlier * 40, (if (chain) CHAIN_Y else ANSWERS_Y) + 90)
        val from = Offset(xOf(p.who), SLOT)
        val pos = Offset(from.x + (end.x - from.x) * k, from.y + (end.y - from.y) * k - sin(k * PI).toFloat() * 80)
        drawCircle(castColor(p.who), 17f, pos)
        drawCircle(INK, 17f, pos, style = Stroke(4f))
    }

    private fun DrawScope.sketch(p: Sketch, i: Int) {
        val pIn = progress(i, 450)
        val w = 330f
        val h = w * 0.75f
        val left = CENTRE - w / 2
        val top = 58f + (1f - easeOut(pIn)) * 30
        paper(left, top, w, h)
        val draw = if (i < scene.carried) 1f else ((since(i) - 300).toFloat() / (beatMillis - 900).coerceAtLeast(1)).coerceIn(0f, 1f)
        doodle(p.doodle, Offset(left, top), w / 400f, draw, strokeWidth = 8f)
    }

    private fun chainSlot(k: Int, n: Int): Pair<Float, Float> {
        val w = 196f
        val gap = 34f
        val x0 = CENTRE - (w * n + gap * (n - 1)) / 2
        return x0 + k * (w + gap) + w / 2 to w
    }

    private fun DrawScope.chain(p: Chain, i: Int) {
        val n = p.links.size
        val votes = scene.parts.withIndex().filter { (j, part) -> part is Vote && (j < scene.carried || since(j) > 650) }.map { (it.value as Vote).on }
        p.links.forEachIndexed { k, link ->
            val pk = if (i < scene.carried) 1f else ((since(i) - k * 450).toFloat() / 450f).coerceIn(0f, 1f)
            if (pk <= 0f) return@forEachIndexed
            val (cx, w) = chainSlot(k, n)
            val alpha = (pk * 2).coerceAtMost(1f)
            val top = CHAIN_Y - 74 + (1f - easeOut(pk)) * 40
            if (link.doodle != null) {
                paper(cx - w / 2, top, w, 148f, alpha)
                doodle(link.doodle!!, Offset(cx - w / 2 + 2, top), (w - 4) / 400f, if (i < scene.carried) 1f else pk, strokeWidth = 5f, alpha = alpha)
            } else {
                stickerRect(Offset(cx - w / 2, top), Size(w, 148f), 18f, Color.White, alpha = alpha)
                label(link.text.orEmpty(), cx, top + 74, 27f, INK, maxWidth = w - 24, alpha = alpha)
            }
            if (k in votes) drawRoundRect(Sunny.Lime, Offset(cx - w / 2 - 10, top - 10), Size(w + 20, 168f), CornerRadius(24f), alpha = alpha, style = Stroke(8f))
            translate(cx - 22, top + 160) { drawCharacter(link.who.character, 44f, alpha = alpha, outline = true) }
            if (k < n - 1) label("›", cx + w / 2 + 17, CHAIN_Y, 44f, INK, alpha = alpha)
        }
    }

    private fun DrawScope.stamp(p: Stamp, i: Int) {
        val k = progress(i, 300)
        val c = p.over?.let { Offset(xOf(it) + 190, SLOT - 220) } ?: Offset(CENTRE, 180f)
        val s = 1.7f - 0.7f * easeOut(k)
        val layout = measure(p.text, 42f, color = Sunny.Red)
        val w = layout.size.width + 44f
        withTransform({ rotate(-10f, c); scale(s, s, c) }) {
            drawRoundRect(Color.White.copy(alpha = 0.92f), c - Offset(w / 2, 44f), Size(w, 88f), CornerRadius(14f), alpha = a)
            drawRoundRect(Sunny.Red, c - Offset(w / 2, 44f), Size(w, 88f), CornerRadius(14f), alpha = a, style = Stroke(7f))
            drawText(layout, topLeft = c - Offset(layout.size.width / 2f, layout.size.height / 2f), alpha = a)
        }
    }

    // ---- drawing helpers ----

    private fun DrawScope.paper(left: Float, top: Float, w: Float, h: Float, alpha: Float = a) {
        stickerRect(Offset(left, top), Size(w, h), 14f, Color.White, alpha = alpha, edge = 4f, shadow = 6f)
    }

    /** Draws a doodle's first [k] (0 to 1) of strokes onto a 400 x 300 page at [at], scaled by [s]. */
    private fun DrawScope.doodle(d: Doodle, at: Offset, s: Float, k: Float, strokeWidth: Float, color: Color = INK_DARK, alpha: Float = a) {
        val contours = contoursOf(d)
        val shown = k * contours.size
        withTransform({ translate(at.x, at.y); scale(s, s, Offset.Zero) }) {
            contours.forEachIndexed { j, path ->
                val part = (shown - j).coerceIn(0f, 1f)
                if (part > 0f) trimmed(path, part, color, strokeWidth / s, alpha)
            }
        }
    }

    /** The first [k] (0 to 1) of [path], stroked. */
    private fun DrawScope.trimmed(path: Path, k: Float, color: Color, width: Float, alpha: Float = a) {
        val style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (k >= 1f) { drawPath(path, color, alpha, style); return }
        val measure = PathMeasure().apply { setPath(path, false) }
        val out = Path()
        measure.getSegment(0f, measure.length * k, out, true)
        drawPath(out, color, alpha, style)
    }

    private fun DrawScope.pop(p: Float, anchor: Offset, block: DrawScope.() -> Unit) {
        val s = easeOutBack(p)
        scale(s, s, anchor) { block() }
    }

    private fun DrawScope.rise(p: Float, block: DrawScope.() -> Unit) = translate(0f, (1f - easeOut(p)) * 40f) { block() }

    /** A sunny sticker: an ink drop below, the fill, an ink edge. */
    private fun DrawScope.stickerRect(topLeft: Offset, size: Size, radius: Float, fill: Color, alpha: Float = a, edge: Float = 5f, shadow: Float = 8f) {
        drawRoundRect(INK, topLeft + Offset(0f, shadow), size, CornerRadius(radius), alpha = alpha)
        drawRoundRect(fill, topLeft, size, CornerRadius(radius), alpha = alpha)
        drawRoundRect(INK, topLeft, size, CornerRadius(radius), alpha = alpha, style = Stroke(edge))
    }

    /** [stickerRect] for any shape (a speech bubble with its tail). */
    private fun DrawScope.stickerPath(path: Path, fill: Color, alpha: Float = a, edge: Float = 5f, shadow: Float = 8f) {
        translate(0f, shadow) { drawPath(path, INK, alpha = alpha) }
        drawPath(path, fill, alpha = alpha)
        drawPath(path, INK, alpha = alpha, style = Stroke(edge, join = StrokeJoin.Round))
    }

    private fun DrawScope.measure(
        text: String,
        size: Float,
        color: Color = INK,
        maxWidth: Float = 1400f,
        font: FontFamily = Dijo.Display,
        weight: FontWeight = FontWeight.Black,
        decoration: TextDecoration? = null,
    ): TextLayoutResult = tm.measure(
        AnnotatedString(text),
        TextStyle(color = color, fontFamily = font, fontWeight = weight, fontSize = size.toSp(), lineHeight = (size * 1.12f).toSp(), textAlign = TextAlign.Center, textDecoration = decoration),
        constraints = Constraints(maxWidth = maxWidth.roundToInt()),
    )

    private fun DrawScope.label(
        text: String, cx: Float, cy: Float, size: Float, color: Color, maxWidth: Float = 1400f,
        font: FontFamily = Dijo.Display, weight: FontWeight = FontWeight.Black, alpha: Float = a,
    ) {
        val layout = measure(text, size, color, maxWidth, font, weight)
        drawText(layout, topLeft = Offset(cx - layout.size.width / 2f, cy - layout.size.height / 2f), alpha = alpha)
    }

    companion object {
        const val WIDTH = 1600f
        const val HEIGHT = 900f
        const val CENTRE = 800f
        const val FEET = 600f
        const val BODY = 180f
        /** The bottom of the space over the heads, where marks sit. */
        const val SLOT = 395f
        const val BOWL_Y = 230f
        const val SCALE_Y = 150f
        const val ANSWERS_Y = 150f
        const val CHAIN_Y = 160f

        fun xOf(who: Cast) = 425f + who.ordinal * 250f
        fun castColor(who: Cast) = Color(CharacterArt.color(who.character.color))

        private val GOLD = Sunny.Sun
        private val INK = Sunny.Ink
        private val INK_DARK = Sunny.Ink
        private val COLD = Color(0xFF4DA3FF)
        private val HOT = Color(0xFFFF6B7F)

        private fun toneColor(t: Tone) = when (t) {
            Tone.PLAIN -> Color.White
            Tone.GOOD -> Sunny.Lime
            Tone.BAD -> Sunny.Red
            Tone.GOLD -> GOLD
        }

        private val contourCache = HashMap<Doodle, List<Path>>()
        /** A doodle's strokes, one path per pen-down (each "M" starts a new one). */
        fun contoursOf(d: Doodle): List<Path> = synchronized(contourCache) {
            contourCache.getOrPut(d) { Doodles.strokes(d).flatMap { it.split(Regex("(?=M)")).filter(String::isNotBlank) }.map(::svgPath) }
        }

        private fun easeOut(p: Float) = 1f - (1f - p) * (1f - p) * (1f - p)
        private fun easeInOut(p: Float) = if (p < 0.5f) 4 * p * p * p else 1 - (-2 * p + 2).let { it * it * it } / 2
        private fun easeOutBack(p: Float): Float {
            val c1 = 1.70158f
            val c3 = c1 + 1
            val q = p - 1
            return 1 + c3 * q * q * q + c1 * q * q
        }
    }
}
