package com.king.buddy.ui.draw

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import com.king.buddy.core.brain.MoodDef
import com.king.buddy.core.geometry.BuddyGeometry
import com.king.buddy.core.geometry.Geo
import com.king.buddy.core.idle.IdleAnim
import com.king.buddy.core.idle.IdlePlay
import com.king.buddy.core.skins.Outfit
import com.king.buddy.core.skins.Species
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The buddy, drawn with plain DrawScope calls (no Compose runtime here), so the exact same
 * code renders on the phone and in the desktop preview tool.
 *
 * Cuteness rules it follows (baby schema + kawaii): one big round head-body, big glossy
 * eyes set wide apart and low on the face, a tiny mouth tucked under them, chubby blush
 * cheeks, stubby paws with toe beans, soft outlines, and squashy bouncy motion.
 */
data class BuddyLook(
    val mood: MoodDef,
    val body: Color,
    val species: Species,
    val outfit: Outfit?,
    val musicOn: Boolean = false,
    val beat: Float = 0f,
    val gaze: Offset = Offset.Zero,
    val petTick: Int = 0,
    val idle: IdlePlay? = null,
    val scale: Float = 1f,
)

/** Animation values for one frame, worked out by the composable (or the preview tool). */
data class BuddyAnim(
    val t: Float = 0f,          // seconds, for gentle oscillations
    val open: Float = 1f,       // eyelids: 1 open, 0 shut (blinks)
    val jump: Float = 0f,       // 0..1 hop height when petted
    val squash: Float = 0f,     // -1 stretched tall .. +1 squashed flat
    val hearts: Float = 1f,     // 0..1 burst of hearts, 1 = none
    val beat: Float = 0f,       // smoothed music level
    val earTwitch: Float = 0f,  // -1 left ear .. +1 right ear
    val nowMs: Long = 0L,
)

private val Dark = Color(0xFF3B2F40)
private val Blue = Color(0xFF8FD3FF)
private val BlushPink = Color(0xFFFF8FAB)
private val HeartPink = Color(0xFFFF4F8B)
private val Bean = Color(0xFFFFA3BE)
private const val PI_F = PI.toFloat()

fun DrawScope.drawBuddy(look: BuddyLook, a: BuddyAnim) {
    val m = look.mood
    val g = BuddyGeometry.layout(size.width, size.height, look.scale)
    val t = a.t
    val wave = sin(t * PI_F * m.speed)
    val idle = look.idle?.anim
    val ip = look.idle?.progress(a.nowMs) ?: 0f

    var sx = 1f; var sy = 1f; var dx = 0f; var dy = 0f; var rot = 0f
    when (m.motion) {
        "bounce" -> {
            val amp = if (m.beat && look.musicOn && a.beat > 0.01f) a.beat * 0.22f else abs(wave) * 0.10f
            dy = -amp * g.bh
            sy = 1f + 0.03f * wave; sx = 1f - 0.02f * wave
        }
        "hop" -> {
            val h = abs(wave)
            dy = -h * g.bh * 0.12f
            val land = (1f - h).coerceIn(0f, 1f)
            sy = 1f - 0.07f * land * land; sx = 1f + 0.06f * land * land
        }
        "shake" -> { dx = wave * g.bw * 0.012f; sy = 1f + 0.02f * wave }
        "hide" -> { sy = 0.8f + 0.02f * wave; sx = 1.08f }
        "stretch" -> { val s = abs(sin(t * PI_F * 0.5f)); sy = 1f + 0.12f * s; sx = 1f - 0.06f * s }
        "wiggle" -> rot = wave * 7f
        "spin" -> rot = sin(t * PI_F * 0.8f) * 14f
        "tilt" -> rot = sin(t * PI_F * 0.45f) * 9f
        else -> {
            val b = if (m.eyes == "sleepy") 0.045f else 0.025f
            sy = 1f + b * wave; sx = 1f - b * 0.6f * wave
        }
    }

    var open = a.open
    var gaze = look.gaze + Offset(m.lookX, m.lookY)
    if (m.scan) gaze += Offset(sin(t * PI_F) * 0.9f, 0f)
    var eyes = m.eyes
    var mouth = m.mouth
    var paws = m.paws
    var yawn = 0f
    when (idle) {
        IdleAnim.STRETCH -> { val s = sin(ip * PI_F); sy = 1f + 0.14f * s; sx = 1f - 0.07f * s; eyes = "closed"; paws = "cheer" }
        IdleAnim.TAIL -> rot = ip * 360f
        IdleAnim.DOZE -> if (ip < 0.88f) {
            open = (1f - ip * 2.2f).coerceIn(0f, 1f)
            if (open <= 0.05f) eyes = "sleepy"
        } else {
            dy -= g.bh * 0.12f * sin((ip - 0.88f) / 0.12f * PI_F)
            eyes = "wide"
        }
        IdleAnim.YAWN -> {
            yawn = sin(ip * PI_F)
            mouth = "yawn"
            if (ip in 0.2f..0.8f) eyes = "closed"
        }
        IdleAnim.LOOK_AROUND -> gaze = Offset(sin(ip * 2 * PI_F) * 0.9f, 0f)
        IdleAnim.BLEP -> if (ip in 0.1f..0.9f) mouth = "blep"
        IdleAnim.WAVE -> { paws = "wave"; if (eyes == "normal") eyes = "happy" }
        null -> Unit
    }
    dy -= a.jump * g.bh * 0.35f
    sy *= 1f - 0.14f * a.squash
    sx *= 1f + 0.12f * a.squash
    gaze = Offset(gaze.x.coerceIn(-1f, 1f), gaze.y.coerceIn(-1f, 1f))

    val body = look.body
    val outline = lerp(body, Dark, 0.42f)
    val ow = g.bw * 0.022f

    if ("rain" in m.fx) drawRain(t)
    val shadowW = g.bw * 0.78f * (1f - a.jump * 0.3f)
    drawOval(Dark.copy(alpha = 0.10f), Offset(g.cx - shadowW / 2, g.ground - g.bh * 0.035f), Size(shadowW, g.bh * 0.08f))

    withTransform({
        translate(dx, dy)
        rotate(rot, Offset(g.cx, g.top + g.bh * 0.55f))
        scale(sx, sy, Offset(g.cx, g.ground))
    }) {
        if (m.accessory == "umbrella") drawUmbrella(g, t)
        drawTail(g, look.species, body, outline, ow, wave)
        drawEars(g, look.species, body, outline, ow, a.earTwitch)
        drawBody(g, body, outline, ow)
        drawFace(g, look.species, body, eyes, mouth, m.brows, m.blush, open, gaze, yawn, t)
        drawAccessory(g, m.accessory, t)
        look.outfit?.let { drawOutfit(g, it) }
        drawPaws(g, paws, body, outline, ow, t)
    }

    if ("notes" in m.fx && look.musicOn) drawNotes(g, t)
    if ("zzz" in m.fx || (idle == IdleAnim.DOZE && ip in 0.4f..0.88f)) drawZzz(g, t)
    if ("sparkles" in m.fx) drawSparkles(g, t)
    if ("steam" in m.fx) drawSteam(g, t)
    if ("hearts" in m.fx) drawFloatingHearts(g, t)
    drawHeartBurst(g, a.hearts, dy)
}

// ---------------------------------------------------------------------- shapes
private fun star(cx: Float, cy: Float, r: Float, points: Int = 5, inner: Float = 0.45f) = Path().apply {
    for (i in 0 until points * 2) {
        val ang = -PI_F / 2 + i * PI_F / points
        val rr = if (i % 2 == 0) r else r * inner
        val x = cx + cos(ang) * rr
        val y = cy + sin(ang) * rr
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun heart(cx: Float, cy: Float, s: Float) = Path().apply {
    moveTo(cx, cy + s * 0.9f)
    cubicTo(cx - s * 1.6f, cy - s * 0.2f, cx - s * 0.9f, cy - s * 1.2f, cx, cy - s * 0.4f)
    cubicTo(cx + s * 0.9f, cy - s * 1.2f, cx + s * 1.6f, cy - s * 0.2f, cx, cy + s * 0.9f)
    close()
}

/** A triangle with a softly rounded tip (ears, hats). */
private fun softTri(a: Offset, tip: Offset, b: Offset, round: Float = 0.22f) = Path().apply {
    val p1 = tip + (a - tip) * round
    val p2 = tip + (b - tip) * round
    moveTo(a.x, a.y)
    lineTo(p1.x, p1.y)
    quadraticBezierTo(tip.x, tip.y, p2.x, p2.y)
    lineTo(b.x, b.y)
    close()
}

/** The mochi: round on top, a little wider and flatter at the bottom. */
private fun mochi(g: Geo) = Path().apply {
    val t = g.top; val b = g.bottom; val l = g.left; val r = g.right; val cx = g.cx; val bw = g.bw; val bh = g.bh
    moveTo(cx, t)
    cubicTo(cx + bw * 0.34f, t, r, t + bh * 0.26f, r, t + bh * 0.62f)
    cubicTo(r, b - bh * 0.05f, cx + bw * 0.36f, b, cx, b)
    cubicTo(cx - bw * 0.36f, b, l, b - bh * 0.05f, l, t + bh * 0.62f)
    cubicTo(l, t + bh * 0.26f, cx - bw * 0.34f, t, cx, t)
    close()
}

private fun DrawScope.fillAndOutline(path: Path, fill: Color, outline: Color, ow: Float) {
    drawPath(path, fill)
    drawPath(path, outline, style = Stroke(width = ow, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.ovalOutlined(fill: Color, outline: Color, ow: Float, topLeft: Offset, size: Size) {
    drawOval(fill, topLeft, size)
    drawOval(outline, topLeft, size, style = Stroke(width = ow))
}

// ---------------------------------------------------------------------- body
private fun DrawScope.drawTail(g: Geo, sp: Species, body: Color, outline: Color, ow: Float, wave: Float) {
    val baseX = g.right - g.bw * 0.10f
    val baseY = g.bottom - g.bh * 0.20f
    when (sp.tail) {
        "cat" -> { // short, chubby, with a curl at the tip
            val sway = 0.03f * wave
            val p = Path().apply {
                moveTo(baseX, baseY)
                cubicTo(
                    g.right + g.bw * 0.16f, baseY + g.bh * 0.02f,
                    g.right + g.bw * (0.17f + sway), g.top + g.bh * 0.52f,
                    g.right + g.bw * (0.07f + sway), g.top + g.bh * 0.42f,
                )
                quadraticBezierTo(g.right + g.bw * (0.03f + sway), g.top + g.bh * 0.36f, g.right + g.bw * (0.08f + sway), g.top + g.bh * 0.33f)
            }
            drawPath(p, outline, style = Stroke(width = g.bw * 0.09f + ow * 2, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p, body, style = Stroke(width = g.bw * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        "puff" -> {
            val r = g.bw * 0.09f
            val c = Offset(g.right - g.bw * 0.01f, baseY)
            drawCircle(lerp(body, Color.White, 0.4f), r, c)
            drawCircle(outline, r, c, style = Stroke(width = ow))
        }
        "fox" -> {
            val tip = Offset(g.right + g.bw * (0.17f + 0.03f * wave), g.top + g.bh * 0.28f)
            val p = Path().apply {
                moveTo(baseX, baseY + g.bh * 0.05f)
                quadraticBezierTo(g.right + g.bw * 0.30f, baseY, tip.x, tip.y)
                quadraticBezierTo(g.right + g.bw * 0.0f, g.top + g.bh * 0.42f, baseX, baseY - g.bh * 0.12f)
                close()
            }
            fillAndOutline(p, body, outline, ow)
            drawCircle(Color(sp.inner), g.bw * 0.065f, tip + Offset(-g.bw * 0.025f, g.bh * 0.045f))
        }
    }
}

private fun DrawScope.drawEars(g: Geo, sp: Species, body: Color, outline: Color, ow: Float, twitch: Float) {
    val inner = Color(sp.inner)
    for (side in listOf(-1f, 1f)) {
        val tw = if (twitch * side > 0f) abs(twitch) else 0f
        when (sp.ears) {
            "cat", "fox" -> {
                val tall = if (sp.ears == "fox") 0.27f else 0.15f
                val ex = g.cx + side * g.bw * 0.29f
                val a = Offset(ex - side * g.bw * 0.16f, g.top + g.bh * 0.22f)
                val tip = Offset(ex + side * g.bw * 0.04f, g.top - g.bh * tall)
                val b = Offset(ex + side * g.bw * 0.16f, g.top + g.bh * 0.16f)
                withTransform({ rotate(side * tw * 16f, Offset(ex, g.top + g.bh * 0.18f)) }) {
                    val tipColor = if (sp.ears == "fox") lerp(body, Dark, 0.35f) else body
                    fillAndOutline(softTri(a, tip, b), tipColor, outline, ow)
                    val c = Offset((a.x + tip.x + b.x) / 3f, (a.y + tip.y + b.y) / 3f)
                    fun shrink(p: Offset) = c + (p - c) * 0.55f
                    drawPath(softTri(shrink(a), shrink(tip), shrink(b), 0.3f), inner)
                }
            }
            "bunny" -> {
                val ex = g.cx + side * g.bw * 0.19f
                withTransform({ rotate(side * (12f + tw * 14f), Offset(ex, g.top + g.bh * 0.1f)) }) {
                    ovalOutlined(body, outline, ow, Offset(ex - g.bw * 0.09f, g.top - g.bh * 0.55f), Size(g.bw * 0.18f, g.bh * 0.72f))
                    drawOval(inner, Offset(ex - g.bw * 0.045f, g.top - g.bh * 0.45f), Size(g.bw * 0.09f, g.bh * 0.5f))
                }
            }
            "round" -> {
                val c = Offset(g.cx + side * g.bw * 0.33f, g.top + g.bh * 0.09f - tw * g.bh * 0.03f)
                drawCircle(body, g.bw * 0.12f, c)
                drawCircle(outline, g.bw * 0.12f, c, style = Stroke(width = ow))
                drawCircle(inner, g.bw * 0.065f, c)
            }
            "frog" -> {
                val c = Offset(g.cx + side * g.bw * 0.23f, g.top + g.bh * 0.07f)
                drawCircle(body, g.bw * 0.13f, c)
                drawCircle(outline, g.bw * 0.13f, c, style = Stroke(width = ow))
                drawCircle(Color.White.copy(alpha = 0.5f), g.bw * 0.035f, c + Offset(-g.bw * 0.04f, -g.bw * 0.04f))
            }
        }
    }
}

private fun DrawScope.drawBody(g: Geo, body: Color, outline: Color, ow: Float) {
    for (side in listOf(-1f, 1f)) { // feet peek out underneath
        val x = g.cx + side * g.bw * 0.2f - g.bw * 0.1f
        ovalOutlined(body, outline, ow, Offset(x, g.bottom - g.bh * 0.09f), Size(g.bw * 0.2f, g.bh * 0.14f))
    }
    fillAndOutline(mochi(g), body, outline, ow)
    drawOval(lerp(body, Color.White, 0.5f).copy(alpha = 0.6f), Offset(g.cx - g.bw * 0.24f, g.top + g.bh * 0.66f),
        Size(g.bw * 0.48f, g.bh * 0.28f))
    withTransform({ rotate(-24f, Offset(g.cx - g.bw * 0.22f, g.top + g.bh * 0.16f)) }) {
        drawOval(Color.White.copy(alpha = 0.5f), Offset(g.cx - g.bw * 0.30f, g.top + g.bh * 0.12f), Size(g.bw * 0.15f, g.bh * 0.07f))
    }
    for (side in listOf(-1f, 1f)) { // toe lines
        val fx = g.cx + side * g.bw * 0.2f
        for (k in listOf(-1f, 1f)) {
            val x = fx + k * g.bw * 0.03f
            drawLine(outline, Offset(x, g.bottom + g.bh * 0.005f), Offset(x, g.bottom + g.bh * 0.035f), ow * 0.8f, StrokeCap.Round)
        }
    }
}

// ---------------------------------------------------------------------- face
private fun DrawScope.drawEye(ex: Float, ey: Float, r: Float, kind: String, open: Float, gaze: Offset, body: Color, t: Float, side: Float) {
    val lx = gaze.x * r * 0.45f
    val ly = gaze.y * r * 0.35f
    val lid = Stroke(width = r * 0.42f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (kind) {
        "happy" -> drawArc(Dark, 200f, 140f, false, Offset(ex - r * 1.0f, ey - r * 0.55f), Size(r * 2.0f, r * 1.6f), style = lid)
        "sleepy" -> drawArc(Dark, 20f, 140f, false, Offset(ex - r * 0.95f, ey - r * 0.9f), Size(r * 1.9f, r * 1.3f), style = lid)
        "closed" -> drawArc(Dark, 25f, 130f, false, Offset(ex - r * 0.85f, ey - r * 0.75f), Size(r * 1.7f, r * 1.1f), style = lid)
        "squeeze" -> {
            val p = Path().apply {
                // "> <": each chevron points toward the middle of the face
                moveTo(ex + side * r * 0.75f, ey - r * 0.7f)
                lineTo(ex - side * r * 0.55f, ey)
                lineTo(ex + side * r * 0.75f, ey + r * 0.7f)
            }
            drawPath(p, Dark, style = lid)
        }
        "heart" -> {
            val s = r * (0.95f + 0.06f * sin(t * 7f))
            drawPath(heart(ex + lx * 0.5f, ey + ly * 0.5f, s), HeartPink)
            drawCircle(Color.White.copy(alpha = 0.85f), r * 0.2f, Offset(ex - r * 0.35f, ey - r * 0.3f))
        }
        "dizzy" -> {
            val p = Path()
            for (k in 0..36) {
                val ang = k * 0.42f + t * 6f * side
                val rr = r * 0.95f * k / 36f
                val x = ex + cos(ang) * rr
                val y = ey + sin(ang) * rr
                if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            drawPath(p, Dark, style = Stroke(width = r * 0.28f, cap = StrokeCap.Round))
        }
        "side" -> {
            val off = r * 0.5f
            drawOval(Dark, Offset(ex - r * 0.92f + off, ey - r * 0.8f), Size(r * 1.84f, r * 1.9f))
            drawRect(body, Offset(ex - r * 1.6f, ey - r * 1.6f), Size(r * 3.2f + off, r * 1.25f))
            drawLine(Dark, Offset(ex - r * 1.0f, ey - r * 0.35f), Offset(ex + r * 1.0f + off, ey - r * 0.35f), r * 0.34f, StrokeCap.Round)
            drawCircle(Color.White, r * 0.22f, Offset(ex + off + r * 0.25f, ey + r * 0.05f))
        }
        else -> { // normal, wide, sparkle, teary: big glossy eyes
            if (open < 0.3f) { // mid-blink: a soft closed curve reads cuter than a flat slit
                drawArc(Dark, 25f, 130f, false, Offset(ex - r * 0.85f, ey - r * 0.7f), Size(r * 1.7f, r * 1.0f), style = lid)
                return
            }
            val k = when (kind) { "wide" -> 1.16f; "teary" -> 1.08f; else -> 1f }
            val w = r * 1.84f * k
            val h = r * 2.16f * k * open
            val cx = ex + lx
            val cy = ey + ly
            drawOval(Dark, Offset(cx - w / 2, cy - h / 2), Size(w, h))
            // a soft coloured glow in the lower half, like candy eyes
            drawOval(Color(0xFF6B5A86).copy(alpha = 0.55f), Offset(cx - w * 0.32f, cy + h * 0.02f), Size(w * 0.64f, h * 0.36f))
            if (kind == "sparkle") {
                drawPath(star(cx + w * 0.16f, cy - h * 0.18f, r * 0.5f, 4, 0.32f), Color.White)
            } else {
                drawCircle(Color.White, r * 0.36f * k, Offset(cx + w * 0.17f, cy - h * 0.2f))
            }
            drawCircle(Color.White, r * 0.16f * k, Offset(cx - w * 0.18f, cy + h * 0.2f))
            if (kind == "teary") {
                drawCircle(Color.White, r * 0.1f, Offset(cx + w * 0.22f, cy + h * 0.12f))
                val wob = sin(t * 5f) * r * 0.05f
                drawArc(Blue.copy(alpha = 0.75f), 15f, 150f, false, Offset(cx - w * 0.52f, cy - h * 0.1f + wob), Size(w * 1.04f, h * 0.68f),
                    style = Stroke(width = r * 0.22f, cap = StrokeCap.Round))
            }
        }
    }
}

private fun DrawScope.drawFace(
    g: Geo, sp: Species, body: Color, eyes: String, mouth: String, brows: String, blush: String,
    open: Float, gaze: Offset, yawn: Float, t: Float,
) {
    val r = g.eyeR
    for (side in listOf(-1f, 1f)) {
        val ex = g.cx + side * g.eyeDx
        val ey = g.eyeY
        drawEye(ex, ey, r, eyes, open, gaze, body, t, side)
        val outerX = ex + side * r * 1.0f
        val innerX = ex - side * r * 1.0f
        val by = ey - r * 1.9f
        val browStroke = r * 0.28f
        when (brows) {
            "determined" -> drawLine(Dark, Offset(outerX, by - r * 0.35f), Offset(innerX, by + r * 0.25f), browStroke, StrokeCap.Round)
            "worried" -> drawLine(Dark, Offset(outerX, by + r * 0.25f), Offset(innerX, by - r * 0.35f), browStroke, StrokeCap.Round)
            "raised" -> drawArc(Dark, 205f, 130f, false, Offset(ex - r * 0.9f, by - r * 0.4f), Size(r * 1.8f, r * 1.0f),
                style = Stroke(width = browStroke, cap = StrokeCap.Round))
        }
        if (blush != "none") {
            val bc = Offset(g.cx + side * g.blushDx, g.blushY)
            val bwid = g.bw * 0.135f
            val bhgt = g.bh * 0.075f
            drawOval(BlushPink.copy(alpha = if (blush == "lines") 0.7f else 0.5f), Offset(bc.x - bwid / 2, bc.y - bhgt / 2), Size(bwid, bhgt))
            if (blush == "lines") {
                for (k in -1..1) {
                    val x = bc.x + k * bwid * 0.26f
                    drawLine(Color(0xFFFF5C8A).copy(alpha = 0.8f), Offset(x + bwid * 0.06f, bc.y - bhgt * 0.32f),
                        Offset(x - bwid * 0.06f, bc.y + bhgt * 0.32f), r * 0.14f, StrokeCap.Round)
                }
            }
        }
        if (sp.whiskers) {
            val wx = g.cx + side * (g.blushDx + g.bw * 0.08f)
            for (k in listOf(-1f, 1f)) {
                drawLine(Dark.copy(alpha = 0.32f), Offset(wx, g.blushY + k * g.bh * 0.022f),
                    Offset(wx + side * g.bw * 0.09f, g.blushY + k * g.bh * 0.042f), r * 0.13f, StrokeCap.Round)
            }
        }
    }

    sp.nose?.let { c ->
        val ny = g.eyeY + g.bh * 0.015f
        val w = g.bw * 0.034f
        val p = Path().apply {
            moveTo(g.cx - w / 2, ny)
            quadraticBezierTo(g.cx, ny - w * 0.25f, g.cx + w / 2, ny)
            quadraticBezierTo(g.cx + w * 0.1f, ny + w * 0.55f, g.cx, ny + w * 0.6f)
            quadraticBezierTo(g.cx - w * 0.1f, ny + w * 0.55f, g.cx - w / 2, ny)
            close()
        }
        drawPath(p, Color(c))
    }

    val mx = g.cx
    val my = g.mouthY
    val mw = g.bw * 0.045f
    val stroke = Stroke(width = r * 0.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val tongue = Color(0xFFFF8FAB)
    when (mouth) {
        "cat", "blep" -> {
            drawArc(Dark, 10f, 160f, false, Offset(mx - mw, my - mw * 0.45f), Size(mw, mw * 0.8f), style = stroke)
            drawArc(Dark, 10f, 160f, false, Offset(mx, my - mw * 0.45f), Size(mw, mw * 0.8f), style = stroke)
            if (mouth == "blep") {
                drawRoundRect(tongue, Offset(mx - mw * 0.42f, my + mw * 0.15f), Size(mw * 0.84f, mw * 1.0f), CornerRadius(mw * 0.42f, mw * 0.42f))
                drawLine(lerp(tongue, Dark, 0.25f), Offset(mx, my + mw * 0.35f), Offset(mx, my + mw * 0.85f), r * 0.1f, StrokeCap.Round)
            }
        }
        "grin" -> {
            drawArc(Dark, 0f, 180f, true, Offset(mx - mw * 0.85f, my - mw * 0.45f), Size(mw * 1.7f, mw * 1.6f))
            drawOval(tongue, Offset(mx - mw * 0.45f, my + mw * 0.05f), Size(mw * 0.9f, mw * 0.3f))
        }
        "open" -> {
            drawOval(Dark, Offset(mx - mw * 0.5f, my - mw * 0.25f), Size(mw * 1.0f, mw * 1.25f))
            drawOval(tongue, Offset(mx - mw * 0.3f, my + mw * 0.45f), Size(mw * 0.6f, mw * 0.4f))
        }
        "o" -> drawOval(Dark, Offset(mx - mw * 0.32f, my - mw * 0.1f), Size(mw * 0.64f, mw * 0.78f))
        "flat" -> drawLine(Dark, Offset(mx - mw * 0.5f, my + mw * 0.15f), Offset(mx + mw * 0.5f, my + mw * 0.15f), r * 0.3f, StrokeCap.Round)
        "frown" -> drawArc(Dark, 200f, 140f, false, Offset(mx - mw * 0.7f, my), Size(mw * 1.4f, mw * 1.0f), style = stroke)
        "sleepy" -> drawOval(Dark.copy(alpha = 0.8f), Offset(mx - mw * 0.25f, my), Size(mw * 0.5f, mw * 0.42f))
        "wavy" -> {
            val p = Path().apply {
                moveTo(mx - mw * 0.8f, my + mw * 0.2f)
                for (i in 1..4) lineTo(mx - mw * 0.8f + i * mw * 0.4f, my + mw * (if (i % 2 == 0) 0.2f else -0.1f))
            }
            drawPath(p, Dark, style = stroke)
        }
        "yawn" -> {
            val h = mw * (0.6f + 1.4f * yawn)
            drawOval(Dark, Offset(mx - mw * 0.6f, my - mw * 0.2f), Size(mw * 1.2f, h))
            drawOval(tongue, Offset(mx - mw * 0.35f, my - mw * 0.2f + h * 0.55f), Size(mw * 0.7f, h * 0.35f))
        }
        else -> drawArc(Dark, 20f, 140f, false, Offset(mx - mw * 0.7f, my - mw * 0.7f), Size(mw * 1.4f, mw * 1.1f), style = stroke)
    }
}

// ---------------------------------------------------------------------- paws
/** One stubby paw. [beans]: 0 none, 1 toe beans + pad (palm out), 2 just the little toes (back of the paw). */
private fun DrawScope.paw(c: Offset, w: Float, h: Float, angle: Float, body: Color, outline: Color, ow: Float, beans: Int) {
    withTransform({ rotate(angle, c) }) {
        ovalOutlined(body, outline, ow, Offset(c.x - w / 2, c.y - h / 2), Size(w, h))
        when (beans) {
            1 -> { // toe beans!
                drawOval(Bean, Offset(c.x - w * 0.2f, c.y - h * 0.02f), Size(w * 0.4f, h * 0.3f))
                for (k in -1..1) drawCircle(Bean, w * 0.085f, Offset(c.x + k * w * 0.22f, c.y - h * 0.22f + abs(k) * h * 0.05f))
            }
            2 -> for (k in -1..1) { // finger lines along the top of the paw
                val x = c.x + k * w * 0.2f
                drawLine(outline, Offset(x, c.y - h * 0.48f), Offset(x, c.y - h * 0.3f), ow * 0.8f, StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawPaws(g: Geo, pose: String, body: Color, outline: Color, ow: Float, t: Float) {
    val w = g.bw * 0.15f
    val h = g.bh * 0.17f
    when (pose) {
        "cheer" -> { // little arms up: \o/
            val bob = sin(t * 7f) * g.bh * 0.02f
            paw(Offset(g.left + g.bw * 0.01f, g.top + g.bh * 0.42f + bob), w * 0.85f, h * 1.25f, -38f, body, outline, ow, 1)
            paw(Offset(g.right - g.bw * 0.01f, g.top + g.bh * 0.42f - bob), w * 0.85f, h * 1.25f, 38f, body, outline, ow, 1)
        }
        "wave" -> {
            paw(Offset(g.left + g.bw * 0.05f, g.pawY), w * 0.85f, h, 16f, body, outline, ow, 0)
            paw(Offset(g.right + g.bw * 0.0f, g.top + g.bh * 0.40f), w * 0.85f, h * 1.25f, 30f + sin(t * 9f) * 20f, body, outline, ow, 1)
        }
        "cover" -> for (side in listOf(-1f, 1f)) { // hiding the eyes: 🙈 (backs of the paws, fingers up)
            paw(Offset(g.cx + side * g.eyeDx * 0.82f, g.eyeY - g.bh * 0.02f), w * 1.55f, h * 1.35f, side * -22f, body, outline, ow, 2)
        }
        "hold" -> for (side in listOf(-1f, 1f)) { // holding the controller (drawn just before)
            paw(Offset(g.cx + side * g.bw * 0.15f, g.bottom - g.bh * 0.21f), w * 0.8f, h * 0.62f, side * -20f, body, outline, ow, 0)
        }
        else -> for (side in listOf(-1f, 1f)) {
            paw(Offset(g.cx + side * (g.bw * 0.44f), g.pawY), w * 0.85f, h, side * -16f, body, outline, ow, 0)
        }
    }
}

// ---------------------------------------------------------------------- mood accessories
private fun DrawScope.drawAccessory(g: Geo, accessory: String, t: Float) {
    val r = g.eyeR
    when (accessory) {
        "glasses" -> {
            val fr = r * 1.5f
            for (side in listOf(-1f, 1f)) drawCircle(Dark, fr, Offset(g.cx + side * g.eyeDx, g.eyeY), style = Stroke(width = r * 0.22f))
            drawLine(Dark, Offset(g.cx - g.eyeDx + fr, g.eyeY - r * 0.2f), Offset(g.cx + g.eyeDx - fr, g.eyeY - r * 0.2f), r * 0.22f, StrokeCap.Round)
        }
        "headset" -> {
            drawArc(Dark, 180f, 180f, false, Offset(g.left + g.bw * 0.02f, g.top - g.bh * 0.06f), Size(g.bw * 0.96f, g.bh * 0.9f),
                style = Stroke(width = g.bw * 0.03f, cap = StrokeCap.Round))
            for (side in listOf(-1f, 1f)) {
                val x = if (side < 0) g.left - g.bw * 0.02f else g.right - g.bw * 0.06f
                drawRoundRect(Color(0xFF6C5B7B), Offset(x, g.top + g.bh * 0.32f), Size(g.bw * 0.08f, g.bh * 0.18f), CornerRadius(14f, 14f))
            }
            drawLine(Dark, Offset(g.left + g.bw * 0.03f, g.top + g.bh * 0.48f), Offset(g.cx - g.bw * 0.12f, g.mouthY + g.bh * 0.03f),
                g.bw * 0.018f, StrokeCap.Round)
            drawCircle(Dark, g.bw * 0.018f, Offset(g.cx - g.bw * 0.12f, g.mouthY + g.bh * 0.03f))
        }
        "controller" -> {
            val cw = g.bw * 0.42f
            val ch = g.bh * 0.17f
            val x = g.cx - cw / 2
            val y = g.bottom - g.bh * 0.28f
            drawRoundRect(Color(0xFF6C5B7B), Offset(x, y), Size(cw, ch), CornerRadius(ch * 0.5f, ch * 0.5f))
            drawCircle(Color.White.copy(alpha = 0.9f), ch * 0.16f, Offset(x + cw * 0.2f, y + ch * 0.5f))
            drawCircle(BlushPink, ch * 0.11f, Offset(x + cw * 0.78f, y + ch * 0.36f))
            drawCircle(Blue, ch * 0.11f, Offset(x + cw * 0.86f, y + ch * 0.62f))
        }
        "sweat" -> drawPath(Path().apply {
            val x = g.right - g.bw * 0.14f; val y = g.top + g.bh * 0.2f; val s = g.bw * 0.045f
            moveTo(x, y - s * 1.4f)
            quadraticBezierTo(x + s, y, x, y + s * 0.8f)
            quadraticBezierTo(x - s, y, x, y - s * 1.4f)
            close()
        }, Blue)
        "tear" -> drawOval(Blue, Offset(g.cx + g.eyeDx + r * 0.55f, g.eyeY + r * 0.9f + (t * 30f % (r * 2f))), Size(r * 0.6f, r * 0.9f))
        "sleepmask" -> {
            drawLine(Color(0xFF7A6BD1), Offset(g.left + g.bw * 0.03f, g.eyeY - r * 0.6f), Offset(g.right - g.bw * 0.03f, g.eyeY - r * 0.6f), r * 0.45f)
            drawRoundRect(Color(0xFF9D8DF1), Offset(g.cx - g.eyeDx - r * 1.9f, g.eyeY - r * 1.5f),
                Size((g.eyeDx + r * 1.9f) * 2, r * 2.9f), CornerRadius(r * 1.4f, r * 1.4f))
            for (side in listOf(-1f, 1f)) {
                drawArc(Color.White.copy(alpha = 0.9f), 20f, 140f, false, Offset(g.cx + side * g.eyeDx - r * 0.8f, g.eyeY - r * 0.6f),
                    Size(r * 1.6f, r * 1.0f), style = Stroke(width = r * 0.28f, cap = StrokeCap.Round))
            }
        }
        "stars" -> for (i in 0 until 3) {
            val ang = t * 2.5f + i * 2 * PI_F / 3
            val c = Offset(g.cx + cos(ang) * g.bw * 0.35f, g.top - g.bh * 0.1f + sin(ang) * g.bh * 0.08f)
            drawPath(star(c.x, c.y, g.bw * 0.05f), Color(0xFFFFD166))
        }
        "exclaim" -> {
            val x = g.right + g.bw * 0.02f
            drawRoundRect(Color(0xFFFF6B4A), Offset(x, g.top - g.bh * 0.25f), Size(g.bw * 0.05f, g.bh * 0.2f), CornerRadius(20f, 20f))
            drawCircle(Color(0xFFFF6B4A), g.bw * 0.028f, Offset(x + g.bw * 0.025f, g.top + g.bh * 0.04f))
        }
        "bowl" -> {
            val c = Offset(g.right + g.bw * 0.14f, g.ground - g.bh * 0.06f)
            drawArc(Color.White, 180f, 180f, true, Offset(c.x - g.bw * 0.09f, c.y - g.bh * 0.12f), Size(g.bw * 0.18f, g.bh * 0.12f))
            drawArc(Color(0xFFE76F51), 0f, 180f, true, Offset(c.x - g.bw * 0.11f, c.y - g.bh * 0.08f), Size(g.bw * 0.22f, g.bh * 0.14f))
        }
        "battery" -> {
            val x = g.right + g.bw * 0.02f
            val y = g.top - g.bh * 0.05f
            drawRoundRect(Dark, Offset(x, y), Size(g.bw * 0.16f, g.bh * 0.12f), CornerRadius(6f, 6f), style = Stroke(width = g.bw * 0.015f))
            drawRect(Dark, Offset(x + g.bw * 0.16f, y + g.bh * 0.035f), Size(g.bw * 0.02f, g.bh * 0.05f))
            drawRect(Color(0xFFE63946), Offset(x + g.bw * 0.015f, y + g.bh * 0.02f), Size(g.bw * 0.035f, g.bh * 0.08f))
        }
        "thermometer" -> {
            val a = Offset(g.cx + g.bw * 0.03f, g.mouthY + g.bh * 0.01f)
            val b = Offset(g.cx + g.bw * 0.22f, g.mouthY + g.bh * 0.13f)
            drawLine(Color.White, a, b, g.bw * 0.035f, StrokeCap.Round)
            drawLine(Color(0xFFE63946), a, Offset((a.x + b.x) / 2, (a.y + b.y) / 2), g.bw * 0.018f, StrokeCap.Round)
            drawCircle(Color(0xFFE63946), g.bw * 0.025f, a)
        }
    }
}

/** Behind the buddy, leaning on its shoulder, canopy over its head. */
private fun DrawScope.drawUmbrella(g: Geo, t: Float) {
    val grip = Offset(g.right - g.bw * 0.08f, g.bottom - g.bh * 0.3f)
    withTransform({ rotate(-9f + sin(t * 1.5f) * 2f, grip) }) {
        val top = g.top - g.bh * 0.62f
        drawLine(Dark, grip, Offset(grip.x, top + g.bh * 0.3f), g.bw * 0.022f, StrokeCap.Round)
        val cl = grip.x - g.bw * 0.46f
        val cw = g.bw * 0.92f
        drawArc(Color(0xFFFFA8C5), 180f, 180f, true, Offset(cl, top), Size(cw, g.bh * 0.62f))
        for (k in 0 until 4) { // scalloped edge
            drawArc(Color(0xFFFF8FB4), 0f, 180f, true, Offset(cl + k * cw / 4, top + g.bh * 0.26f), Size(cw / 4, g.bh * 0.1f))
        }
        drawCircle(Dark, g.bw * 0.018f, Offset(grip.x, top))
    }
}

// ---------------------------------------------------------------------- outfits
private fun DrawScope.drawOutfit(g: Geo, o: Outfit) {
    val c = Color(o.color)
    val edge = lerp(c, Dark, 0.35f)
    val ow = g.bw * 0.016f
    when (o.type) {
        "bow" -> {
            val k = Offset(g.cx + g.bw * 0.27f, g.top + g.bh * 0.1f)
            val w = g.bw * 0.11f
            for (s in listOf(-1f, 1f)) fillAndOutline(softTri(k, Offset(k.x + s * w, k.y - w * 0.65f), Offset(k.x + s * w, k.y + w * 0.65f), 0.15f), c, edge, ow)
            drawCircle(edge, w * 0.3f, k)
        }
        "beanie" -> {
            drawArc(c, 180f, 180f, true, Offset(g.left + g.bw * 0.14f, g.top - g.bh * 0.17f), Size(g.bw * 0.72f, g.bh * 0.46f))
            drawRoundRect(lerp(c, Dark, 0.18f), Offset(g.left + g.bw * 0.12f, g.top + g.bh * 0.04f), Size(g.bw * 0.76f, g.bh * 0.1f), CornerRadius(20f, 20f))
            drawCircle(Color.White, g.bw * 0.06f, Offset(g.cx, g.top - g.bh * 0.19f))
        }
        "flower" -> {
            val k = Offset(g.cx - g.bw * 0.27f, g.top + g.bh * 0.08f)
            for (i in 0 until 5) {
                val ang = i * 2 * PI_F / 5
                drawCircle(c, g.bw * 0.045f, k + Offset(cos(ang) * g.bw * 0.05f, sin(ang) * g.bw * 0.05f))
            }
            drawCircle(Color.White, g.bw * 0.035f, k)
        }
        "scarf" -> {
            val y = g.mouthY + g.bh * 0.12f
            drawRoundRect(c, Offset(g.left + g.bw * 0.04f, y), Size(g.bw * 0.92f, g.bh * 0.1f), CornerRadius(30f, 30f))
            drawRoundRect(lerp(c, Dark, 0.15f), Offset(g.cx + g.bw * 0.18f, y + g.bh * 0.05f), Size(g.bw * 0.1f, g.bh * 0.2f), CornerRadius(12f, 12f))
        }
        "crown" -> {
            val baseY = g.top + g.bh * 0.04f
            val l = g.cx - g.bw * 0.18f
            val w = g.bw * 0.36f
            val p = Path().apply {
                moveTo(l, baseY)
                lineTo(l, baseY - g.bh * 0.12f); lineTo(l + w * 0.2f, baseY - g.bh * 0.04f)
                lineTo(l + w * 0.5f, baseY - g.bh * 0.2f); lineTo(l + w * 0.8f, baseY - g.bh * 0.04f)
                lineTo(l + w, baseY - g.bh * 0.12f); lineTo(l + w, baseY); close()
            }
            fillAndOutline(p, c, edge, ow)
            drawCircle(Color(0xFFE63946), g.bw * 0.02f, Offset(g.cx, baseY - g.bh * 0.06f))
        }
        "wizard" -> {
            drawOval(lerp(c, Dark, 0.25f), Offset(g.cx - g.bw * 0.3f, g.top + g.bh * 0.0f), Size(g.bw * 0.6f, g.bh * 0.1f))
            fillAndOutline(softTri(Offset(g.cx - g.bw * 0.2f, g.top + g.bh * 0.04f), Offset(g.cx + g.bw * 0.1f, g.top - g.bh * 0.6f),
                Offset(g.cx + g.bw * 0.2f, g.top + g.bh * 0.04f)), c, edge, ow)
            drawPath(star(g.cx, g.top - g.bh * 0.18f, g.bw * 0.04f), Color(0xFFFFD166))
        }
        "santa" -> {
            val p = Path().apply {
                moveTo(g.cx - g.bw * 0.28f, g.top + g.bh * 0.07f)
                quadraticBezierTo(g.cx - g.bw * 0.05f, g.top - g.bh * 0.42f, g.cx + g.bw * 0.36f, g.top - g.bh * 0.18f)
                quadraticBezierTo(g.cx + g.bw * 0.2f, g.top - g.bh * 0.06f, g.cx + g.bw * 0.28f, g.top + g.bh * 0.07f)
                close()
            }
            fillAndOutline(p, c, edge, ow)
            drawRoundRect(Color.White, Offset(g.cx - g.bw * 0.32f, g.top + g.bh * 0.02f), Size(g.bw * 0.64f, g.bh * 0.1f), CornerRadius(30f, 30f))
            drawCircle(Color.White, g.bw * 0.055f, Offset(g.cx + g.bw * 0.37f, g.top - g.bh * 0.17f))
        }
        "party" -> {
            fillAndOutline(softTri(Offset(g.cx - g.bw * 0.13f, g.top + g.bh * 0.05f), Offset(g.cx, g.top - g.bh * 0.46f),
                Offset(g.cx + g.bw * 0.13f, g.top + g.bh * 0.05f), 0.1f), c, edge, ow)
            for (i in 1..3) {
                val y = g.top + g.bh * 0.05f - i * g.bh * 0.12f
                val half = g.bw * 0.13f * (1f - i * 0.25f)
                drawLine(Color.White, Offset(g.cx - half, y), Offset(g.cx + half, y), g.bw * 0.015f)
            }
            drawCircle(Color(0xFFFFD166), g.bw * 0.04f, Offset(g.cx, g.top - g.bh * 0.46f))
        }
        "witch" -> {
            drawOval(Dark, Offset(g.cx - g.bw * 0.42f, g.top + g.bh * 0.0f), Size(g.bw * 0.84f, g.bh * 0.12f))
            drawPath(softTri(Offset(g.cx - g.bw * 0.19f, g.top + g.bh * 0.04f), Offset(g.cx - g.bw * 0.05f, g.top - g.bh * 0.52f),
                Offset(g.cx + g.bw * 0.19f, g.top + g.bh * 0.04f), 0.15f), Dark)
            drawRect(c, Offset(g.cx - g.bw * 0.18f, g.top - g.bh * 0.04f), Size(g.bw * 0.36f, g.bh * 0.06f))
        }
    }
}

// ---------------------------------------------------------------------- effects
private fun DrawScope.drawNotes(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.5f + i / 3f) % 1f
        val x = g.cx + g.bw * 0.45f + sin((p + i) * 6f) * g.bw * 0.05f + i * g.bw * 0.04f
        val y = g.top + g.bh * 0.35f - p * g.bh * 0.7f
        val c = Color(0xFFE76F9A).copy(alpha = (1f - p).coerceIn(0f, 1f))
        val rr = g.bw * 0.028f
        drawOval(c, Offset(x - rr * 1.2f, y - rr), Size(rr * 2.4f, rr * 2f))
        drawLine(c, Offset(x + rr * 1.1f, y), Offset(x + rr * 1.1f, y - rr * 5f), rr * 0.5f)
        drawLine(c, Offset(x + rr * 1.1f, y - rr * 5f), Offset(x + rr * 2.6f, y - rr * 3.6f), rr * 0.5f)
    }
}

private fun DrawScope.drawZzz(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.5f + i / 3f) % 1f
        val s = g.bw * 0.04f * (1f + i * 0.5f)
        val x = g.cx + g.bw * 0.38f + p * g.bw * 0.12f + i * s
        val y = g.top - p * g.bh * 0.3f + g.bh * 0.05f
        val c = Color(0xFF7A7FB5).copy(alpha = (1f - p).coerceIn(0f, 1f))
        val z = Path().apply { moveTo(x, y); lineTo(x + s * 2, y); lineTo(x, y + s * 2); lineTo(x + s * 2, y + s * 2) }
        drawPath(z, c, style = Stroke(width = s * 0.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawSparkles(g: Geo, t: Float) {
    val spots = listOf(Offset(-0.58f, -0.05f), Offset(0.6f, 0.05f), Offset(-0.48f, 0.6f), Offset(0.52f, 0.65f), Offset(0.1f, -0.32f))
    spots.forEachIndexed { i, s ->
        val k = (sin(t * 4f + i * 1.7f) + 1f) / 2f
        drawPath(star(g.cx + s.x * g.bw, g.top + s.y * g.bh, g.bw * 0.035f * (0.6f + k * 0.6f), 4, 0.3f),
            Color(0xFFFFD166).copy(alpha = 0.3f + k * 0.7f))
    }
}

private fun DrawScope.drawSteam(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.6f + i / 3f) % 1f
        val x = g.cx + (i - 1) * g.bw * 0.18f
        val y0 = g.top - g.bh * 0.05f - p * g.bh * 0.35f
        val path = Path().apply {
            moveTo(x, y0)
            for (k in 1..4) lineTo(x + sin(k + t * 3f) * g.bw * 0.025f, y0 - k * g.bh * 0.04f)
        }
        drawPath(path, Color.White.copy(alpha = (0.8f * (1f - p)).coerceIn(0f, 1f)), style = Stroke(width = g.bw * 0.018f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawRain(t: Float) {
    for (i in 0 until 14) {
        val x = size.width * ((i * 0.137f + 0.05f) % 1f)
        val p = (t * 0.7f + i * 0.21f) % 1f
        val y = p * size.height
        drawLine(Blue.copy(alpha = 0.5f), Offset(x, y), Offset(x - size.width * 0.008f, y + size.height * 0.035f), 3f, StrokeCap.Round)
    }
}

private fun DrawScope.drawFloatingHearts(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.35f + i / 3f) % 1f
        val x = g.cx + (i - 1) * g.bw * 0.42f + sin(t * 2f + i) * g.bw * 0.03f
        val y = g.top + g.bh * 0.15f - p * g.bh * 0.55f
        drawPath(heart(x, y, g.bw * 0.03f * (0.8f + 0.3f * i)), HeartPink.copy(alpha = (1f - p) * 0.85f))
    }
}

private fun DrawScope.drawHeartBurst(g: Geo, t: Float, lift: Float) {
    if (t >= 1f) return
    for (i in 0 until 5) {
        val x = g.cx + (i - 2) * g.bw * 0.16f + sin(t * 6f + i) * g.bw * 0.03f
        val y = g.top + lift - g.bh * 0.12f - t * g.bh * 0.5f - (i % 2) * g.bh * 0.08f
        drawPath(heart(x, y, g.bw * 0.035f * (0.8f + (i % 3) * 0.2f)), HeartPink.copy(alpha = max(0f, 1f - t)))
    }
}
