package com.king.buddy.ui.draw

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
import kotlin.math.sqrt

/**
 * The bunny, drawn with plain DrawScope calls (no Compose runtime here), so the exact same
 * code renders on the phone and in the desktop preview tool.
 *
 * The 3D look is all lighting, no outlines: one soft key light from the top left, warm
 * shadows instead of grey ones, a glow of reflected light around the edges, soft contact
 * and ambient-occlusion shadows where parts meet, and glossy eyes with two catchlights
 * (the reflections are what make a character look alive).
 *
 * Cuteness rules (baby schema + kawaii): one big round head-body, big eyes set wide apart
 * and low on the face, a tiny nose and mouth tucked under them, chubby blush cheeks, stubby
 * paws, and long ears that carry the mood: perky when happy, drooping when sad or sleepy.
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
    /** Soft glow of the mood's colour behind the bunny (its fur keeps its own colour). */
    val aura: Color? = null,
    /** It has a bed (room item): a cushion appears under it when it naps or loafs. */
    val cushion: Boolean = false,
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
    val x: Float = 0f,          // px from the middle: where it has hopped to
    val hop: Float = 0f,        // 0..1 through the current hop (0 = on the ground)
    val dir: Float = 0f,        // -1 hopping left .. +1 right
    val listen: Float = 0f,     // -1..1: one ear swivels toward a sound
)

// ---------------------------------------------------------------------- palette
private val Ink = Color(0xFF3A2433)          // eyes, mouth: a deep plum reads softer than black
private val InkSoft = Color(0xFF5E3A4E)
private val WarmShadow = Color(0xFFB0778C)   // shadows lean warm pink, never grey
private val DeepShadow = Color(0xFF6E4459)
private val BlushPink = Color(0xFFFF8FAB)
private val HeartPink = Color(0xFFFF4F8B)
private val Bean = Color(0xFFFFA3BE)
private val Tear = Color(0xFF8FD3FF)
private val Gold = Color(0xFFFFD166)
private val Leaf = Color(0xFF6CC56C)
private const val PI_F = PI.toFloat()

private fun lighter(c: Color, k: Float) = lerp(c, Color.White, k)
private fun shade(c: Color, k: Float) = lerp(c, WarmShadow, k)

/** A soft-lit ball: light from the top left, warm shadow at the far edge. */
private fun ballBrush(c: Offset, r: Float, base: Color, light: Float = 0.55f, dark: Float = 0.32f): Brush =
    Brush.radialGradient(
        0f to lighter(base, light), 0.42f to base, 1f to shade(base, dark),
        center = Offset(c.x - r * 0.38f, c.y - r * 0.45f), radius = max(r * 1.5f, 0.5f),
    )

private fun glow(c: Offset, r: Float, color: Color, alpha: Float): Brush =
    Brush.radialGradient(0f to color.copy(alpha = alpha), 1f to color.copy(alpha = 0f), center = c, radius = max(r, 0.5f))

private fun DrawScope.ball(c: Offset, rx: Float, ry: Float, base: Color, light: Float = 0.55f, dark: Float = 0.32f) {
    drawOval(brush = ballBrush(c, max(rx, ry), base, light, dark), topLeft = Offset(c.x - rx, c.y - ry), size = Size(rx * 2, ry * 2))
}

private fun DrawScope.softSpot(c: Offset, rx: Float, ry: Float, color: Color, alpha: Float) {
    if (rx <= 0f || ry <= 0f) return
    withTransform({ scale(1f, ry / rx, c) }) { drawCircle(brush = glow(c, rx, color, alpha), radius = rx, center = c) }
}

// ---------------------------------------------------------------------- the bunny
private fun bump(p: Float, edge: Float = 0.15f): Float = when { // 0 -> 1, hold, -> 0
    p < edge -> smooth(p / edge)
    p > 1f - edge -> smooth((1f - p) / edge)
    else -> 1f
}
private fun smooth(x: Float): Float { val c = x.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

fun DrawScope.drawBuddy(look: BuddyLook, a: BuddyAnim) {
    if (size.minDimension < 8f) return // nothing sensible to draw (and gradients need a radius)
    val m = look.mood
    val g = BuddyGeometry.layout(size.width, size.height, look.scale).shifted(a.x)
    val t = a.t
    if (g.bw < 8f) return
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
            val b = if (m.eyes == "sleepy") 0.045f else 0.025f // breathing
            sy = 1f + b * wave; sx = 1f - b * 0.6f * wave
        }
    }
    var open = a.open
    var gaze = look.gaze + Offset(m.lookX, m.lookY)
    if (m.scan) gaze += Offset(sin(t * PI_F) * 0.9f, 0f)
    var eyes = m.eyes
    var mouth = m.mouth
    var paws = m.paws
    var brows = m.brows
    var blush = m.blush
    var accessory = m.accessory
    var yawn = 0f
    var earKind: String? = null
    var feet = true
    var tailWag = 0f
    var flop = 0f                       // 0 sitting .. 1 lying on its side
    val fx = m.fx.toMutableSet()
    var puffAt: Offset? = null          // a little dust or sneeze puff
    var puffP = 0f
    var snack: String? = null
    var bites = 0f
    // the nose: rabbits twitch it all the time when awake, faster when curious, not at all when blissed out
    var noseRate = 4.5f
    var noseSteady = false
    when (idle) {
        IdleAnim.STRETCH -> { val s = sin(ip * PI_F); sy *= 1f + 0.14f * s; sx *= 1f - 0.07f * s; eyes = "closed"; paws = "cheer"; earKind = "tall" }
        IdleAnim.WIGGLE -> { rot = sin(ip * 4 * PI_F) * 6f; tailWag = sin(ip * 8 * PI_F) }
        IdleAnim.DOZE -> if (ip < 0.88f) {
            open = (1f - ip * 2.2f).coerceIn(0f, 1f)
            if (open <= 0.05f) { eyes = "sleepy"; earKind = "droop" }
            noseRate = 0f
        } else {
            dy -= g.bh * 0.12f * sin((ip - 0.88f) / 0.12f * PI_F)
            eyes = "wide"; earKind = "tall"
        }
        IdleAnim.YAWN -> {
            yawn = sin(ip * PI_F)
            mouth = "yawn"
            if (ip in 0.2f..0.8f) eyes = "closed"
            earKind = "back"
        }
        IdleAnim.LOOK_AROUND -> { gaze = Offset(sin(ip * 2 * PI_F) * 0.9f, 0f); earKind = "listen" }
        IdleAnim.BLEP -> if (ip in 0.1f..0.9f) mouth = "blep"
        IdleAnim.WAVE -> { paws = "wave"; if (eyes == "normal") eyes = "happy" }
        IdleAnim.GROOM -> {
            paws = "groom"; eyes = "closed"; earKind = "relaxedBack"; noseSteady = true
            mouth = if (ip in 0.55f..0.78f) "blep" else "cat"
            rot += sin(ip * 4 * PI_F) * 3f
        }
        IdleAnim.EAR_WASH -> {
            paws = "ear"; eyes = "closed"; earKind = "wash"; noseSteady = true
            mouth = if (ip in 0.3f..0.8f) "blep" else "cat"
            rot += -7f * bump(ip)
        }
        IdleAnim.PERISCOPE -> {
            val s = bump(ip, 0.2f)
            sy *= 1f + 0.17f * s; sx *= 1f - 0.08f * s; dy -= g.bh * 0.05f * s
            earKind = "tall"; eyes = "wide"; paws = "tuck"; noseRate = 9f
            gaze = Offset(sin(ip * 2 * PI_F) * 0.8f, -0.35f)
        }
        IdleAnim.LOAF -> {
            val s = bump(ip, 0.06f)
            sx *= 1f + 0.1f * s; sy *= 1f - 0.12f * s
            feet = false; paws = "none"; earKind = "back"; noseRate = 2f
            if (ip > 0.2f) { eyes = "sleepy"; noseRate = 0f }
        }
        IdleAnim.FLOP -> {
            flop = when {
                ip < 0.12f -> smooth(ip / 0.12f)
                ip > 0.9f -> 1f - smooth((ip - 0.9f) / 0.1f)
                else -> 1f
            }
            if (flop > 0.5f) { eyes = "closed"; mouth = "cat"; blush = "lines"; noseRate = 0f }
            earKind = "droop"
            if (ip in 0.2f..0.88f) fx += "flowers"
        }
        IdleAnim.BINKY -> {
            val h = sin(ip * PI_F)
            dy -= h * g.bh * 0.55f
            rot += sin(ip * 2 * PI_F) * 26f
            sx *= 1f - 0.25f * h // the mid-air twist
            if (ip > 0.88f) { sy *= 0.9f; sx *= 1.08f }
            eyes = "happy"; mouth = "grin"; earKind = "flick"
            if (ip in 0.25f..0.75f) fx += "sparkles"
        }
        IdleAnim.ZOOMIES -> {
            val env = bump(ip, 0.12f)
            val ph = ip * 3 * PI_F
            dx += sin(ph) * g.bw * 0.5f * env
            dy -= abs(sin(ip * 11 * PI_F)) * g.bh * 0.12f * env
            rot += cos(ph) * 10f * env
            eyes = "happy"; mouth = "grin"; earKind = "back"
            puffAt = Offset(g.cx + dx - cos(ph) * g.bw * 0.4f, g.ground - g.bh * 0.03f); puffP = (ip * 6f) % 1f
        }
        IdleAnim.SNIFF -> {
            val s = bump(ip, 0.25f)
            sx *= 1f + 0.04f * s; sy *= 1f + 0.03f * s; dy += g.bh * 0.015f * s
            earKind = "tall"; noseRate = 11f; gaze = Offset(0f, 0.45f * s)
        }
        IdleAnim.NUDGE -> {
            val s = bump(ip, 0.25f)
            val boop = if (ip in 0.42f..0.62f) sin((ip - 0.42f) / 0.2f * PI_F) else 0f
            val k = 1f + 0.07f * s + 0.05f * boop
            sx *= k; sy *= k; dy += g.bh * 0.02f * s
            eyes = "sparkle"; earKind = "relaxedBack"; fx += "question"
        }
        IdleAnim.EAR_SHAKE -> { earKind = "shake"; eyes = "closed"; dx += sin(ip * 12 * PI_F) * g.bw * 0.008f }
        IdleAnim.BLISS -> {
            val s = bump(ip, 0.2f)
            eyes = "closed"; mouth = "cat"; blush = "lines"; earKind = "relaxedBack"; noseRate = 0f
            rot += sin(ip * 2 * PI_F) * 3f; sy *= 1f - 0.035f * s; sx *= 1f + 0.02f * s
        }
        IdleAnim.CHIN -> {
            rot += sin(ip * 6 * PI_F) * 7f * bump(ip, 0.2f)
            eyes = "closed"; mouth = "cat"; blush = "lines"; earKind = "relaxed"; noseSteady = true
        }
        IdleAnim.SNEEZE -> when {
            ip < 0.45f -> {
                val k = ip / 0.45f
                if (ip > 0.22f) eyes = "squeeze"
                noseRate = 14f; dy -= g.bh * 0.03f * k; sy *= 1f + 0.03f * k; earKind = "tall"
            }
            ip < 0.62f -> {
                sy *= 0.88f; sx *= 1.08f; dy += g.bh * 0.03f; mouth = "o"; eyes = "squeeze"; earKind = "flick"
                puffAt = Offset(g.cx + dx, g.noseY + g.bh * 0.05f); puffP = (ip - 0.45f) / 0.17f
            }
            else -> { earKind = "shake"; eyes = "happy"; puffAt = Offset(g.cx + dx, g.noseY + g.bh * 0.05f); puffP = ((ip - 0.45f) / 0.35f).coerceAtMost(1f) }
        }
        IdleAnim.MUNCH -> {
            paws = "nibble"; mouth = "chew"; noseRate = 9f
            snack = look.idle?.snack ?: "carrot"
            bites = (ip * 4f).toInt().coerceAtMost(3) / 4f
            rot += sin(t * 9f) * 1.2f
        }
        IdleAnim.EARS_DOWN -> if (ip < 0.72f) {
            earKind = "flat"; eyes = "closed"; blush = "lines"; mouth = "cat"; noseRate = 0f
        } else {
            earKind = "shake"; eyes = "happy"
        }
        IdleAnim.THUMP -> {
            when {
                ip < 0.3f -> { sy *= 1f + 0.06f * (ip / 0.3f); dy -= g.bh * 0.04f * (ip / 0.3f) }
                ip < 0.42f -> { sy *= 0.9f; sx *= 1.06f; puffAt = Offset(g.cx + dx + g.bw * 0.22f, g.ground - g.bh * 0.02f); puffP = (ip - 0.3f) / 0.12f }
                else -> { puffAt = Offset(g.cx + dx + g.bw * 0.22f, g.ground - g.bh * 0.02f); puffP = ((ip - 0.3f) / 0.5f).coerceAtMost(1f) }
            }
            brows = "determined"; eyes = "smug"; mouth = "pout"; earKind = "tall"; fx += "anger"
        }
        IdleAnim.STARTLE -> {
            val h = sin(ip * PI_F)
            dy -= h * g.bh * 0.18f; sy *= 1f + 0.05f * h
            eyes = "wide"; mouth = "o"; earKind = "tall"; accessory = "exclaim"
        }
        IdleAnim.TAIL_FLICK -> { tailWag = sin(ip * 8 * PI_F); rot += sin(ip * 4 * PI_F) * 4f; eyes = if (ip < 0.4f) "wide" else "happy"; fx += "shine" }
        null -> Unit
    }
    // hopping around the room: up and over, leaning the way it goes, a soft squash on landing
    if (a.hop > 0f) {
        val h = sin(a.hop * PI_F)
        dy -= h * g.bh * 0.2f
        rot += a.dir * 7f * h
        sy *= 1f + 0.08f * h; sx *= 1f - 0.05f * h
        if (a.hop < 0.1f || a.hop > 0.9f) { sy *= 0.95f; sx *= 1.04f }
        if (earKind == null) earKind = "back"
    }
    dy -= a.jump * g.bh * 0.35f
    sy *= 1f - 0.14f * a.squash
    sx *= 1f + 0.12f * a.squash
    gaze = Offset(gaze.x.coerceIn(-1f, 1f), gaze.y.coerceIn(-1f, 1f))
    if (eyes in setOf("closed", "sleepy", "sob") || mouth == "yawn") noseRate = 0f
    val noseDy = if (noseRate <= 0f) 0f else {
        val active = noseSteady || noseRate >= 8f || sin(t * 1.3f + 0.6f) > -0.25f // bursts of twitching
        if (active) sin(t * 2 * PI_F * noseRate) * g.bw * 0.006f else 0f
    }

    val fur = look.body
    val ears = earPose(m, eyes, paws, wave, a.earTwitch, t, earKind, a.listen)

    look.aura?.let { drawCircle(brush = glow(Offset(g.cx, g.top + g.bh * 0.35f), g.bw * 1.05f, it, 0.38f), radius = g.bw * 1.05f, center = Offset(g.cx, g.top + g.bh * 0.35f)) }
    if ("rain" in fx) drawRain(t)
    if (look.cushion && (m.eyes == "sleepy" || idle == IdleAnim.LOAF || idle == IdleAnim.DOZE || idle == IdleAnim.FLOP)) drawCushion(g)
    // contact shadow: darker and smaller right under the bunny, lighter when it hops, long when it flops
    val lift = (a.jump + (-dy / g.bh).coerceAtLeast(0f) * (1f - flop)).coerceIn(0f, 1f)
    softSpot(Offset(g.cx + dx, g.ground - g.bh * 0.01f), g.bw * 0.5f * (1f - lift * 0.35f) * (1f + flop * 0.55f), g.bh * 0.075f, DeepShadow, 0.30f * (1f - lift * 0.5f))

    // the flop: it rolls onto its side around the spot where it sits, and settles on the floor
    val flopDeg = flop * 74f
    val fs = sin(flopDeg * PI_F / 180f)
    withTransform({
        translate(dx - g.bh * 0.5f * fs, dy - g.bw * 0.43f * fs)
        rotate(flopDeg, Offset(g.cx, g.ground))
        rotate(rot, Offset(g.cx, g.top + g.bh * 0.55f))
        scale(sx, sy, Offset(g.cx, g.ground))
    }) {
        if (accessory == "umbrella") drawUmbrella(g, t)
        drawTail(g, fur, tailWag)
        drawEars(g, look.species, fur, ears, back = true)
        drawBody(g, fur, feet)
        drawFace(g, fur, eyes, mouth, brows, blush, open, gaze, yawn, t, noseDy)
        drawAccessory(g, accessory, t)
        look.outfit?.let { drawOutfit(g, it, ears, t) }
        snack?.let { drawSnack(it, Offset(g.cx, g.mouthY + g.bh * 0.09f), g.bw * 0.19f * (1f - bites * 0.75f), t) }
        drawPaws(g, paws, fur, t)
    }

    puffAt?.let { drawPuff(it, g.bw * 0.05f, puffP) }
    if ("notes" in fx && look.musicOn) drawNotes(g, t)
    if ("zzz" in fx || (idle == IdleAnim.DOZE && ip in 0.4f..0.88f) || (idle == IdleAnim.LOAF && ip in 0.35f..0.95f)) drawZzz(g, t)
    if ("sparkles" in fx) drawSparkles(g, t)
    if ("steam" in fx) drawSteam(g, t)
    if ("hearts" in fx) drawFloatingHearts(g, t)
    drawEmotes(g, fx, t)
    drawHeartBurst(g, a.hearts, dy)
}

// ---------------------------------------------------------------------- ears
/** Angle from straight up (degrees, + = clockwise), how much the tip flops, and length. */
private class Ear(val angle: Float, val bend: Float, val len: Float = 1f)
private class Ears(val left: Ear, val right: Ear) { fun side(s: Float) = if (s < 0) left else right }

/**
 * The ears tell you the mood at a glance: up and perky (happy, excited), relaxed (calm),
 * one flopped (curious), flat back (scared, or blissed out), drooping down the sides (sad,
 * sleepy). [kind] lets an action force a pose; [listen] swivels one ear like a little radar.
 */
private fun earPose(m: MoodDef, eyes: String, paws: String, wave: Float, twitch: Float, t: Float, kind0: String?, listen: Float): Ears {
    val kind = kind0 ?: when {
        eyes == "squeeze" || paws == "cover" -> "back"
        eyes == "sleepy" || eyes == "teary" || eyes == "sob" || m.mouth == "frown" || m.brows == "worried" -> "droop"
        eyes in setOf("happy", "heart", "sparkle", "wide", "wink") || paws == "cheer" || m.mouth == "grin" -> "up"
        m.brows == "raised" || eyes == "side" || eyes == "dizzy" || m.motion == "tilt" -> "one"
        else -> "relaxed"
    }
    val sway = wave * 4f + sin(t * 1.3f) * 1.5f // a little lag and life
    fun tw(side: Float) = if (twitch * side > 0f) abs(twitch) * 14f * side else 0f
    fun ls(side: Float) = if (listen * side > 0f) abs(listen) * 22f * side else 0f
    return when (kind) {
        "up" -> Ears(Ear(-7f - sway + tw(-1f) + ls(-1f), 0.08f), Ear(7f + sway + tw(1f) + ls(1f), 0.08f))
        "tall" -> Ears(Ear(-3f - sway * 0.3f + ls(-1f), 0.02f, 1.05f), Ear(3f + sway * 0.3f + ls(1f), 0.02f, 1.05f))
        "flick" -> Ears(Ear(-34f - sway, 0.05f), Ear(34f + sway, 0.05f))
        "droop" -> Ears(Ear(-138f - sway * 0.5f, 0.36f, 0.9f), Ear(138f + sway * 0.5f, 0.36f, 0.9f))
        "back" -> Ears(Ear(-58f, 0.2f, 0.8f), Ear(58f, 0.2f, 0.8f))
        "relaxedBack" -> Ears(Ear(-40f - sway * 0.4f, 0.28f, 0.9f), Ear(40f + sway * 0.4f, 0.28f, 0.9f))
        "flat" -> Ears(Ear(-74f, 0.14f, 0.74f), Ear(74f, 0.14f, 0.74f))
        "wash" -> Ears(Ear(-124f, 0.42f, 0.92f), Ear(17f + sway, 0.22f))
        "shake" -> { val k = sin(t * 42f) * 22f; Ears(Ear(-14f - k, 0.12f), Ear(14f + k, 0.12f)) }
        "listen" -> Ears(Ear(-10f - sway - abs(sin(t * 0.9f)) * 18f, 0.1f), Ear(10f + sway + abs(cos(t * 0.7f)) * 18f, 0.1f))
        "one" -> Ears(Ear(-10f - sway + tw(-1f), 0.1f), Ear(122f + sway * 0.5f, 0.32f, 0.9f))
        else -> Ears(Ear(-17f - sway + tw(-1f) + ls(-1f), 0.22f), Ear(17f + sway + tw(1f) + ls(1f), 0.22f))
    }
}

/**
 * One ear as a curved, bean-shaped outline: narrow at the base, widest a bit past the
 * middle, round at the tip. [bend] curls the top half outwards (and down when drooping).
 */
private fun earShape(base: Offset, side: Float, angleDeg: Float, len: Float, width: Float, bend: Float, from: Float = 0f, to: Float = 1f): Path {
    val ang = angleDeg * PI_F / 180f
    val dir = Offset(sin(ang), -cos(ang))
    val norm = Offset(cos(ang), sin(ang)) // points to the ear's right
    val curl = side * bend * len * 0.42f
    val end = base + dir * len + norm * curl
    val ctrl = base + dir * (len * 0.62f)
    fun at(u: Float): Offset { val v = 1f - u; return base * (v * v) + ctrl * (2 * v * u) + end * (u * u) }
    fun tangent(u: Float): Offset {
        val d = (ctrl - base) * (2 * (1 - u)) + (end - ctrl) * (2 * u)
        val l = sqrt(d.x * d.x + d.y * d.y).coerceAtLeast(0.001f)
        return d / l
    }
    fun half(u: Float): Float = width * 0.5f * (0.5f + 0.52f * sin(PI_F * (0.12f + 0.72f * u)))
    val n = 14
    val leftPts = ArrayList<Offset>(); val rightPts = ArrayList<Offset>()
    for (i in 0..n) {
        val u = from + (to - from) * i / n
        val p = at(u); val tg = tangent(u)
        val nn = Offset(-tg.y, tg.x)
        val w = half(u)
        leftPts += p + nn * w; rightPts += p - nn * w
    }
    val tipU = to
    val tip = at(tipU) + tangent(tipU) * (half(tipU) * 0.95f)
    return Path().apply {
        moveTo(leftPts[0].x, leftPts[0].y)
        for (i in 1 until leftPts.size) lineTo(leftPts[i].x, leftPts[i].y)
        quadraticBezierTo(tip.x + (leftPts.last().x - rightPts.last().x) * 0.5f, tip.y + (leftPts.last().y - rightPts.last().y) * 0.5f, tip.x, tip.y)
        quadraticBezierTo(tip.x - (leftPts.last().x - rightPts.last().x) * 0.5f, tip.y - (leftPts.last().y - rightPts.last().y) * 0.5f, rightPts.last().x, rightPts.last().y)
        for (i in rightPts.size - 2 downTo 0) lineTo(rightPts[i].x, rightPts[i].y)
        close()
    }
}

private fun DrawScope.drawEars(g: Geo, sp: Species, fur: Color, pose: Ears, back: Boolean) {
    for (side in listOf(-1f, 1f)) {
        val e = pose.side(side)
        val lop = sp.ears == "lop"
        val droopy = abs(e.angle) > 90f || lop
        // all ears grow from behind the head; drooping ones fall down past its sides
        if (!back) continue
        val angle = when {
            lop && abs(e.angle) <= 90f -> side * (146f - (90f - abs(e.angle)) * 0.2f) // lops hang, and lift a bit when happy
            lop -> side * 150f
            else -> e.angle
        }
        val bend = if (droopy) max(e.bend, 0.3f) else e.bend
        val len = g.earLen * e.len * (if (droopy) 0.92f else 1f)
        val base = if (droopy) Offset(g.cx + side * g.bw * 0.33f, g.top + g.bh * 0.12f) else Offset(g.earX(side), g.earY)
        val w = g.earW
        val shape = earShape(base, side, angle, len, w, bend)
        val mid = base + Offset(sin(angle * PI_F / 180f), -cos(angle * PI_F / 180f)) * (len * 0.45f)
        drawPath(shape, brush = Brush.radialGradient(
            0f to lighter(fur, 0.5f), 0.55f to fur, 1f to shade(fur, 0.38f),
            center = mid + Offset(-w * 0.35f, -len * 0.2f), radius = len * 0.75f,
        ))
        // the pink inside, a little shorter and narrower, deeper pink toward the head
        val inner = Color(sp.inner)
        val innerShape = earShape(base, side, angle, len, w * 0.5f, bend, from = 0.16f, to = 0.9f)
        drawPath(innerShape, brush = Brush.radialGradient(
            0f to lighter(inner, 0.35f), 0.6f to inner, 1f to lerp(inner, Color(0xFFE0708F), 0.45f),
            center = mid + Offset(-w * 0.1f, -len * 0.18f), radius = len * 0.62f,
        ))
    }
}

// ---------------------------------------------------------------------- body
/** The mochi: round on top, a little wider and flatter at the bottom, with fluffy cheeks. */
private fun mochi(g: Geo) = Path().apply {
    val t = g.top; val b = g.bottom; val l = g.left; val r = g.right; val cx = g.cx; val bw = g.bw; val bh = g.bh
    moveTo(cx, t)
    cubicTo(cx + bw * 0.3f, t, r, t + bh * 0.22f, r, t + bh * 0.58f)
    cubicTo(r + bw * 0.012f, t + bh * 0.66f, r - bw * 0.004f, t + bh * 0.72f, r - bw * 0.01f, t + bh * 0.76f) // cheek fluff
    cubicTo(r - bw * 0.03f, b - bh * 0.04f, cx + bw * 0.34f, b, cx, b)
    cubicTo(cx - bw * 0.34f, b, l + bw * 0.03f, b - bh * 0.04f, l + bw * 0.01f, t + bh * 0.76f)
    cubicTo(l + bw * 0.004f, t + bh * 0.72f, l - bw * 0.012f, t + bh * 0.66f, l, t + bh * 0.58f)
    cubicTo(l, t + bh * 0.22f, cx - bw * 0.3f, t, cx, t)
    close()
}

private fun bodyBrush(g: Geo, fur: Color): Brush = Brush.radialGradient(
    0f to lighter(fur, 0.62f), 0.36f to lighter(fur, 0.12f), 0.7f to fur, 1f to shade(fur, 0.42f),
    center = Offset(g.cx - g.bw * 0.2f, g.top + g.bh * 0.24f), radius = g.bw * 0.98f,
)

private fun DrawScope.drawTail(g: Geo, fur: Color, wag: Float = 0f) {
    val c = Offset(g.right - g.bw * 0.03f + wag * g.bw * 0.025f, g.bottom - g.bh * 0.2f - abs(wag) * g.bh * 0.01f)
    ball(c, g.bw * 0.095f, g.bw * 0.09f, lighter(fur, 0.35f), light = 0.7f, dark = 0.2f)
}

private fun DrawScope.drawBody(g: Geo, fur: Color, feet: Boolean = true) {
    val brush = bodyBrush(g, fur)
    // feet, poking out under the tummy (tucked away when it sits as a loaf)
    if (feet) for (side in listOf(-1f, 1f)) {
        val c = Offset(g.cx + side * g.bw * 0.2f, g.bottom - g.bh * 0.015f)
        ball(c, g.bw * 0.13f, g.bh * 0.075f, fur, light = 0.45f, dark = 0.38f)
        for (k in listOf(-1f, 1f)) { // two little toe creases
            val x = c.x + k * g.bw * 0.035f
            drawLine(shade(fur, 0.55f).copy(alpha = 0.7f), Offset(x, c.y + g.bh * 0.02f), Offset(x, c.y + g.bh * 0.058f), g.bw * 0.009f, StrokeCap.Round)
        }
    }
    val body = mochi(g)
    drawPath(body, brush = brush)
    clipPath(body) {
        // lighter tummy
        softSpot(Offset(g.cx, g.top + g.bh * 0.86f), g.bw * 0.3f, g.bh * 0.2f, lighter(fur, 0.75f), 0.85f)
        // the soft-3D edge: a shadow band just inside the silhouette, then bounced light at the rim
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.Transparent, 0.7f to Color.Transparent,
                0.9f to WarmShadow.copy(alpha = 0.16f), 1f to Color(0xFFFFE6EF).copy(alpha = 0.32f),
                center = Offset(g.cx, g.top + g.bh * 0.5f), radius = g.bw * 0.62f,
            ),
            radius = g.bw * 0.62f, center = Offset(g.cx, g.top + g.bh * 0.5f),
        )
        // sheen on the forehead
        withTransform({ rotate(-22f, Offset(g.cx - g.bw * 0.18f, g.top + g.bh * 0.17f)) }) {
            softSpot(Offset(g.cx - g.bw * 0.18f, g.top + g.bh * 0.17f), g.bw * 0.17f, g.bh * 0.08f, Color.White, 0.7f)
        }
    }
    // a fluffy forehead tuft, lit like the head so there's no seam
    val tx = g.cx + g.bw * 0.02f
    val ty = g.top + g.bh * 0.012f
    val tuft = Path().apply {
        moveTo(tx - g.bw * 0.08f, ty + g.bh * 0.035f)
        quadraticBezierTo(tx - g.bw * 0.085f, ty - g.bh * 0.03f, tx - g.bw * 0.04f, ty - g.bh * 0.02f)
        quadraticBezierTo(tx - g.bw * 0.03f, ty - g.bh * 0.075f, tx + g.bw * 0.01f, ty - g.bh * 0.05f)
        quadraticBezierTo(tx + g.bw * 0.05f, ty - g.bh * 0.085f, tx + g.bw * 0.06f, ty - g.bh * 0.03f)
        quadraticBezierTo(tx + g.bw * 0.095f, ty - g.bh * 0.01f, tx + g.bw * 0.07f, ty + g.bh * 0.035f)
        close()
    }
    drawPath(tuft, brush = brush)
}

// ---------------------------------------------------------------------- face
private fun DrawScope.glossyEye(cx: Float, cy: Float, w: Float, h: Float, r: Float, k: Float, sparkle: Boolean, teary: Boolean, t: Float) {
    drawOval(
        brush = Brush.radialGradient(
            0f to Color(0xFF7B4A6C), 0.45f to Color(0xFF3A2236), 1f to Color(0xFF1B0F19),
            center = Offset(cx, cy + h * 0.28f), radius = h * 0.78f,
        ),
        topLeft = Offset(cx - w / 2, cy - h / 2), size = Size(w, h),
    )
    // candy glow in the lower half of the iris
    softSpot(Offset(cx, cy + h * 0.2f), w * 0.36f, h * 0.22f, Color(0xFFD98AB4), 0.55f)
    // catchlights: a big soft one toward the light, a small one opposite
    if (sparkle) {
        drawPath(star(cx - w * 0.14f, cy - h * 0.16f, r * 0.55f, 4, 0.32f), Color.White)
    } else {
        drawCircle(brush = glow(Offset(cx - w * 0.16f, cy - h * 0.2f), r * 0.5f * k, Color.White, 1f), radius = r * 0.5f * k, center = Offset(cx - w * 0.16f, cy - h * 0.2f))
        drawCircle(Color.White, r * 0.32f * k, Offset(cx - w * 0.16f, cy - h * 0.2f))
    }
    drawCircle(Color.White.copy(alpha = 0.95f), r * 0.14f * k, Offset(cx + w * 0.2f, cy + h * 0.17f))
    // thin reflected rim along the bottom
    drawArc(Color.White.copy(alpha = 0.28f), 30f, 120f, false, Offset(cx - w * 0.4f, cy - h * 0.38f), Size(w * 0.8f, h * 0.8f),
        style = Stroke(width = r * 0.1f, cap = StrokeCap.Round))
    if (teary) {
        val wob = sin(t * 5f) * r * 0.05f
        drawArc(Tear.copy(alpha = 0.8f), 15f, 150f, false, Offset(cx - w * 0.52f, cy - h * 0.08f + wob), Size(w * 1.04f, h * 0.66f),
            style = Stroke(width = r * 0.24f, cap = StrokeCap.Round))
        drawCircle(Color.White, r * 0.1f, Offset(cx + w * 0.05f, cy + h * 0.28f + wob))
    }
}

private fun DrawScope.drawEye(ex: Float, ey: Float, r: Float, kind: String, open: Float, gaze: Offset, fur: Color, t: Float, side: Float) {
    val lx = gaze.x * r * 0.45f
    val ly = gaze.y * r * 0.35f
    val lid = Stroke(width = r * 0.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // a soft socket shadow gives the eyes depth
    softSpot(Offset(ex, ey - r * 0.25f), r * 1.35f, r * 1.25f, WarmShadow, 0.12f)
    when (kind) {
        "happy" -> drawArc(Ink, 200f, 140f, false, Offset(ex - r * 1.0f, ey - r * 0.55f), Size(r * 2.0f, r * 1.6f), style = lid)
        "sleepy" -> drawArc(Ink, 20f, 140f, false, Offset(ex - r * 0.95f, ey - r * 0.9f), Size(r * 1.9f, r * 1.3f), style = lid)
        "closed" -> drawArc(Ink, 25f, 130f, false, Offset(ex - r * 0.85f, ey - r * 0.75f), Size(r * 1.7f, r * 1.1f), style = lid)
        "squeeze" -> {
            val p = Path().apply { // "> <": each chevron points toward the middle of the face
                moveTo(ex + side * r * 0.75f, ey - r * 0.7f)
                lineTo(ex - side * r * 0.55f, ey)
                lineTo(ex + side * r * 0.75f, ey + r * 0.7f)
            }
            drawPath(p, Ink, style = lid)
        }
        "heart" -> {
            val s = r * (0.98f + 0.07f * sin(t * 7f))
            val c = Offset(ex + lx * 0.5f, ey + ly * 0.5f)
            drawPath(heart(c.x, c.y, s), brush = Brush.radialGradient(
                0f to Color(0xFFFF9EC0), 0.6f to HeartPink, 1f to Color(0xFFC2185B), center = Offset(c.x - s * 0.4f, c.y - s * 0.5f), radius = s * 1.8f))
            drawCircle(Color.White.copy(alpha = 0.9f), s * 0.22f, Offset(c.x - s * 0.45f, c.y - s * 0.35f))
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
            drawPath(p, Ink, style = Stroke(width = r * 0.26f, cap = StrokeCap.Round))
        }
        "wink" -> if (side < 0f) {
            drawArc(Ink, 200f, 140f, false, Offset(ex - r * 1.0f, ey - r * 0.55f), Size(r * 2.0f, r * 1.6f), style = lid)
        } else {
            glossyEye(ex + lx, ey + ly, r * 1.86f, r * 2.2f * open.coerceAtLeast(0.3f), r, 1f, false, false, t)
        }
        "dot" -> { // tiny shocked eyes
            drawOval(Ink, Offset(ex - r * 0.42f + lx * 0.5f, ey - r * 0.5f + ly * 0.5f), Size(r * 0.84f, r * 1.0f))
            drawCircle(Color.White, r * 0.16f, Offset(ex - r * 0.12f + lx * 0.5f, ey - r * 0.22f + ly * 0.5f))
        }
        "sob" -> { // squeezed shut with little rivers of tears
            drawArc(Ink, 200f, 140f, false, Offset(ex - r * 1.0f, ey - r * 0.35f), Size(r * 2.0f, r * 1.4f), style = lid)
            val flow = (t * 1.6f) % 1f
            val tear = Path().apply {
                moveTo(ex + side * r * 0.2f, ey + r * 0.3f)
                quadraticBezierTo(ex + side * r * 0.5f, ey + r * 1.6f, ex + side * r * 0.35f, ey + r * 2.6f)
            }
            drawPath(tear, Tear.copy(alpha = 0.85f), style = Stroke(width = r * 0.42f, cap = StrokeCap.Round))
            drawCircle(Tear, r * 0.26f, Offset(ex + side * r * 0.38f, ey + r * (1.2f + flow * 1.6f)))
        }
        "smug" -> { // half-lidded, chin up: "hmph"
            clipPath(Path().apply { addRect(Rect(ex - r * 2f, ey - r * 0.12f, ex + r * 2f, ey + r * 2f)) }) {
                glossyEye(ex + lx * 0.4f, ey + r * 0.2f, r * 1.7f, r * 1.8f, r, 0.9f, false, false, t)
            }
            drawLine(Ink, Offset(ex - r * 0.95f, ey - r * 0.12f), Offset(ex + r * 0.95f, ey - r * 0.12f + side * r * 0.12f), r * 0.32f, StrokeCap.Round)
        }
        "side" -> { // half-lidded, looking sideways: suspicious (only the lower half of the eye shows)
            val off = r * 0.45f
            clipPath(Path().apply { addRect(Rect(ex - r * 2f, ey - r * 0.2f, ex + r * 2.6f, ey + r * 2f)) }) {
                glossyEye(ex + off, ey + r * 0.15f, r * 1.7f, r * 1.7f, r, 0.9f, false, false, t)
            }
            drawLine(Ink, Offset(ex - r * 0.9f, ey - r * 0.2f), Offset(ex + r * 0.95f + off, ey - r * 0.2f), r * 0.3f, StrokeCap.Round)
        }
        else -> { // normal, wide, sparkle, teary: big glossy eyes
            if (open < 0.3f) { // mid-blink: a soft closed curve reads cuter than a flat slit
                drawArc(Ink, 25f, 130f, false, Offset(ex - r * 0.85f, ey - r * 0.7f), Size(r * 1.7f, r * 1.0f), style = lid)
                return
            }
            val k = when (kind) { "wide" -> 1.14f; "teary" -> 1.07f; else -> 1f }
            glossyEye(ex + lx, ey + ly, r * 1.86f * k, r * 2.2f * k * open, r, k, kind == "sparkle", kind == "teary", t)
        }
    }
}

private fun DrawScope.drawFace(
    g: Geo, fur: Color, eyes: String, mouth: String, brows: String, blush: String,
    open: Float, gaze: Offset, yawn: Float, t: Float, noseDy: Float = 0f,
) {
    val r = g.eyeR
    // a slightly lighter muzzle puff around the nose and mouth (shows on darker fur); it twitches with the nose,
    // and puffs out when it chews
    val chewing = mouth == "chew"
    val puff = if (chewing) 1f + 0.12f * abs(sin(t * 9f)) else 1f
    for (side in listOf(-1f, 1f)) softSpot(Offset(g.cx + side * g.bw * 0.055f * puff, g.mouthY - g.bh * 0.005f + noseDy * 0.5f), g.bw * 0.085f * puff, g.bh * 0.06f, lighter(fur, 0.8f), 0.7f)

    for (side in listOf(-1f, 1f)) {
        val ex = g.cx + side * g.eyeDx
        val ey = g.eyeY
        drawEye(ex, ey, r, eyes, open, gaze, fur, t, side)
        val outerX = ex + side * r * 1.0f
        val innerX = ex - side * r * 1.0f
        val by = ey - r * 1.95f
        val browStroke = r * 0.26f
        val browColor = shade(fur, 0.9f).copy(alpha = 0.85f)
        when (brows) {
            "determined" -> drawLine(browColor, Offset(outerX, by - r * 0.35f), Offset(innerX, by + r * 0.25f), browStroke, StrokeCap.Round)
            "worried" -> drawLine(browColor, Offset(outerX, by + r * 0.25f), Offset(innerX, by - r * 0.35f), browStroke, StrokeCap.Round)
            "raised" -> drawArc(browColor, 205f, 130f, false, Offset(ex - r * 0.9f, by - r * 0.4f), Size(r * 1.8f, r * 1.0f),
                style = Stroke(width = browStroke, cap = StrokeCap.Round))
        }
        if (blush != "none") {
            val bc = Offset(g.cx + side * g.blushDx, g.blushY)
            softSpot(bc, g.bw * 0.095f, g.bh * 0.058f, BlushPink, if (blush == "lines") 0.8f else 0.62f)
            drawCircle(Color.White.copy(alpha = 0.55f), g.bw * 0.009f, bc + Offset(-g.bw * 0.03f, -g.bh * 0.018f))
            if (blush == "lines") {
                for (k in -1..1) {
                    val x = bc.x + k * g.bw * 0.032f
                    drawLine(Color(0xFFFF5C8A).copy(alpha = 0.75f), Offset(x + g.bw * 0.008f, bc.y - g.bh * 0.02f),
                        Offset(x - g.bw * 0.008f, bc.y + g.bh * 0.02f), r * 0.13f, StrokeCap.Round)
                }
            }
        }
    }

    // a tiny pink nose, glossy like a jellybean
    val nw = g.bw * 0.052f
    val ny = g.noseY + noseDy
    val nose = Path().apply {
        moveTo(g.cx - nw / 2, ny - nw * 0.2f)
        quadraticBezierTo(g.cx, ny - nw * 0.42f, g.cx + nw / 2, ny - nw * 0.2f)
        quadraticBezierTo(g.cx + nw * 0.42f, ny + nw * 0.22f, g.cx, ny + nw * 0.36f)
        quadraticBezierTo(g.cx - nw * 0.42f, ny + nw * 0.22f, g.cx - nw / 2, ny - nw * 0.2f)
        close()
    }
    drawPath(nose, brush = Brush.radialGradient(0f to Color(0xFFFFC2D3), 0.55f to Color(0xFFFF8FAB), 1f to Color(0xFFE76F94),
        center = Offset(g.cx - nw * 0.15f, ny - nw * 0.2f), radius = nw * 0.8f))
    drawCircle(Color.White.copy(alpha = 0.85f), nw * 0.1f, Offset(g.cx - nw * 0.14f, ny - nw * 0.16f))

    val mx = g.cx
    val my = g.mouthY
    val mw = g.bw * 0.05f
    val stroke = Stroke(width = r * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val tongue = Color(0xFFFF8FAB)
    fun teeth(y: Float) { // two little bunny teeth
        for (k in listOf(-1f, 1f)) drawRoundRect(Color.White, Offset(mx + (if (k < 0) -mw * 0.3f else mw * 0.02f), y), Size(mw * 0.28f, mw * 0.36f), CornerRadius(mw * 0.08f, mw * 0.08f))
    }
    // the little line from nose to mouth that makes a bunny face
    if (mouth !in setOf("o", "open", "yawn", "grin", "pout")) drawLine(InkSoft, Offset(mx, ny + nw * 0.32f), Offset(mx, my - mw * 0.05f), r * 0.2f, StrokeCap.Round)
    when (mouth) {
        "chew" -> { // munch munch: the little mouth opens and closes fast, teeth showing
            val c = (sin(t * 18f) + 1f) / 2f
            if (c > 0.45f) {
                drawOval(Ink, Offset(mx - mw * 0.32f, my - mw * 0.1f), Size(mw * 0.64f, mw * (0.35f + 0.4f * c)))
                teeth(my - mw * 0.12f)
            } else {
                drawArc(InkSoft, 10f, 160f, false, Offset(mx - mw, my - mw * 0.45f), Size(mw, mw * 0.8f), style = stroke)
                drawArc(InkSoft, 10f, 160f, false, Offset(mx, my - mw * 0.45f), Size(mw, mw * 0.8f), style = stroke)
            }
        }
        "pout" -> { // a tiny puckered "3"
            drawArc(InkSoft, 270f, 180f, false, Offset(mx - mw * 0.25f, my - mw * 0.25f), Size(mw * 0.5f, mw * 0.45f), style = stroke)
            drawArc(InkSoft, 270f, 180f, false, Offset(mx - mw * 0.25f, my + mw * 0.2f), Size(mw * 0.5f, mw * 0.45f), style = stroke)
        }
        "smirk" -> {
            val p = Path().apply {
                moveTo(mx - mw * 0.55f, my + mw * 0.2f)
                quadraticBezierTo(mx + mw * 0.2f, my + mw * 0.45f, mx + mw * 0.75f, my - mw * 0.15f)
            }
            drawPath(p, InkSoft, style = stroke)
        }
        "cat", "blep" -> {
            drawArc(InkSoft, 10f, 160f, false, Offset(mx - mw, my - mw * 0.45f), Size(mw, mw * 0.8f), style = stroke)
            drawArc(InkSoft, 10f, 160f, false, Offset(mx, my - mw * 0.45f), Size(mw, mw * 0.8f), style = stroke)
            if (mouth == "blep") {
                drawRoundRect(tongue, Offset(mx - mw * 0.38f, my + mw * 0.25f), Size(mw * 0.76f, mw * 0.9f), CornerRadius(mw * 0.38f, mw * 0.38f))
                drawLine(lerp(tongue, Ink, 0.25f), Offset(mx, my + mw * 0.4f), Offset(mx, my + mw * 0.85f), r * 0.1f, StrokeCap.Round)
            }
        }
        "grin" -> {
            val p = Path().apply {
                moveTo(mx - mw * 0.9f, my - mw * 0.15f)
                quadraticBezierTo(mx, my - mw * 0.35f, mx + mw * 0.9f, my - mw * 0.15f)
                quadraticBezierTo(mx + mw * 0.6f, my + mw * 1.1f, mx, my + mw * 1.1f)
                quadraticBezierTo(mx - mw * 0.6f, my + mw * 1.1f, mx - mw * 0.9f, my - mw * 0.15f)
                close()
            }
            drawPath(p, Ink)
            softSpot(Offset(mx, my + mw * 0.75f), mw * 0.5f, mw * 0.25f, tongue, 1f)
            teeth(my - mw * 0.22f)
        }
        "open" -> {
            drawOval(Ink, Offset(mx - mw * 0.5f, my - mw * 0.2f), Size(mw * 1.0f, mw * 1.2f))
            softSpot(Offset(mx, my + mw * 0.75f), mw * 0.32f, mw * 0.18f, tongue, 1f)
            teeth(my - mw * 0.2f)
        }
        "o" -> drawOval(Ink, Offset(mx - mw * 0.3f, my - mw * 0.05f), Size(mw * 0.6f, mw * 0.72f))
        "flat" -> drawLine(InkSoft, Offset(mx - mw * 0.45f, my + mw * 0.15f), Offset(mx + mw * 0.45f, my + mw * 0.15f), r * 0.24f, StrokeCap.Round)
        "frown" -> drawArc(InkSoft, 200f, 140f, false, Offset(mx - mw * 0.65f, my + mw * 0.05f), Size(mw * 1.3f, mw * 0.9f), style = stroke)
        "sleepy" -> drawOval(InkSoft.copy(alpha = 0.85f), Offset(mx - mw * 0.22f, my + mw * 0.05f), Size(mw * 0.44f, mw * 0.36f))
        "wavy" -> {
            val p = Path().apply {
                moveTo(mx - mw * 0.8f, my + mw * 0.2f)
                for (i in 1..4) lineTo(mx - mw * 0.8f + i * mw * 0.4f, my + mw * (if (i % 2 == 0) 0.2f else -0.1f))
            }
            drawPath(p, InkSoft, style = stroke)
        }
        "yawn" -> {
            val h = mw * (0.6f + 1.4f * yawn)
            drawOval(Ink, Offset(mx - mw * 0.6f, my - mw * 0.2f), Size(mw * 1.2f, h))
            softSpot(Offset(mx, my - mw * 0.2f + h * 0.72f), mw * 0.38f, h * 0.18f, tongue, 1f)
        }
        else -> { // smile: a soft "ω"
            drawArc(InkSoft, 15f, 150f, false, Offset(mx - mw * 0.9f, my - mw * 0.5f), Size(mw * 0.9f, mw * 0.85f), style = stroke)
            drawArc(InkSoft, 15f, 150f, false, Offset(mx, my - mw * 0.5f), Size(mw * 0.9f, mw * 0.85f), style = stroke)
        }
    }
}

// ---------------------------------------------------------------------- paws
/** One stubby paw. [beans]: 0 none, 1 toe beans (palm out), 2 finger creases (back of the paw). */
private fun DrawScope.paw(c: Offset, w: Float, h: Float, angle: Float, fur: Color, beans: Int) {
    softSpot(c + Offset(w * 0.12f, h * 0.32f), w * 0.55f, h * 0.35f, DeepShadow, 0.16f) // contact shadow on the tummy
    withTransform({ rotate(angle, c) }) {
        ball(c, w / 2, h / 2, fur, light = 0.6f, dark = 0.3f)
        when (beans) {
            1 -> {
                drawOval(brush = ballBrush(Offset(c.x, c.y + h * 0.13f), w * 0.2f, Bean, 0.4f, 0.2f), topLeft = Offset(c.x - w * 0.2f, c.y - h * 0.02f), size = Size(w * 0.4f, h * 0.3f))
                for (k in -1..1) drawCircle(brush = ballBrush(Offset(c.x + k * w * 0.22f, c.y - h * 0.2f), w * 0.08f, Bean, 0.4f, 0.2f),
                    radius = w * 0.08f, center = Offset(c.x + k * w * 0.22f, c.y - h * 0.22f + abs(k) * h * 0.05f))
            }
            2 -> for (k in -1..1) {
                val x = c.x + k * w * 0.2f
                drawLine(shade(fur, 0.5f).copy(alpha = 0.6f), Offset(x, c.y - h * 0.46f), Offset(x, c.y - h * 0.28f), w * 0.05f, StrokeCap.Round)
            }
            else -> for (k in listOf(-1f, 1f)) { // two toe creases at the bottom of a resting paw
                val x = c.x + k * w * 0.16f
                drawLine(shade(fur, 0.5f).copy(alpha = 0.55f), Offset(x, c.y + h * 0.28f), Offset(x, c.y + h * 0.44f), w * 0.05f, StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawPaws(g: Geo, pose: String, fur: Color, t: Float) {
    val w = g.bw * 0.15f
    val h = g.bh * 0.15f
    when (pose) {
        "cheer" -> { // little paws up beside the cheeks: yay!
            val bob = sin(t * 7f) * g.bh * 0.02f
            for (side in listOf(-1f, 1f)) {
                val c = Offset(g.cx + side * g.bw * 0.5f, g.top + g.bh * 0.4f + side * bob)
                // a stubby arm from the side of the body up to the paw
                drawLine(brush = bodyBrush(g, fur), start = Offset(g.cx + side * g.bw * 0.4f, g.top + g.bh * 0.62f), end = c, strokeWidth = w * 0.62f, cap = StrokeCap.Round)
                paw(c, w * 0.85f, h * 1.2f, side * 30f, fur, 1)
            }
        }
        "wave" -> {
            paw(Offset(g.cx - g.bw * 0.16f, g.pawY), w * 0.85f, h, 8f, fur, 0)
            paw(Offset(g.right - g.bw * 0.02f, g.top + g.bh * 0.42f), w * 0.85f, h * 1.25f, 30f + sin(t * 9f) * 20f, fur, 1)
        }
        "cover" -> for (side in listOf(-1f, 1f)) { // hiding the eyes: 🙈
            paw(Offset(g.cx + side * g.eyeDx * 0.85f, g.eyeY - g.bh * 0.01f), w * 1.5f, h * 1.4f, side * -20f, fur, 2)
        }
        "hold" -> for (side in listOf(-1f, 1f)) { // holding the controller (drawn just before)
            paw(Offset(g.cx + side * g.bw * 0.15f, g.bottom - g.bh * 0.2f), w * 0.8f, h * 0.7f, side * -20f, fur, 0)
        }
        "groom" -> for (side in listOf(-1f, 1f)) { // washing its face: paws rub up and down over the cheeks
            val ph = t * 9f + side * 1.3f
            val c = Offset(g.cx + side * (g.bw * 0.13f + cos(ph) * g.bw * 0.02f), g.mouthY + g.bh * 0.01f + sin(ph) * g.bh * 0.035f)
            paw(c, w * 0.85f, h * 1.15f, side * -28f, fur, 2)
        }
        "ear" -> { // holding its left ear down to clean it
            val bob = sin(t * 8f) * g.bh * 0.02f
            for (side in listOf(-1f, 1f)) {
                val c = Offset(g.cx - g.bw * 0.34f + side * g.bw * 0.07f, g.top + g.bh * 0.42f + side * bob)
                paw(c, w * 0.8f, h * 1.1f, 35f, fur, 2)
            }
        }
        "tuck" -> for (side in listOf(-1f, 1f)) { // standing up: paws held to the chest
            paw(Offset(g.cx + side * g.bw * 0.075f, g.pawY - g.bh * 0.07f), w * 0.7f, h * 0.85f, side * -18f, fur, 0)
        }
        "nibble" -> for (side in listOf(-1f, 1f)) { // holding a snack up to the mouth
            paw(Offset(g.cx + side * g.bw * 0.085f, g.mouthY + g.bh * 0.11f), w * 0.72f, h * 0.9f, side * -38f, fur, 0)
        }
        "none" -> Unit // tucked away (a loaf)
        else -> for (side in listOf(-1f, 1f)) { // resting on the tummy
            paw(Offset(g.cx + side * g.bw * 0.16f, g.pawY), w * 0.82f, h, side * -10f, fur, 0)
        }
    }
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

/** A triangle with a softly rounded tip (hats). */
private fun softTri(a: Offset, tip: Offset, b: Offset, round: Float = 0.22f) = Path().apply {
    val p1 = tip + (a - tip) * round
    val p2 = tip + (b - tip) * round
    moveTo(a.x, a.y)
    lineTo(p1.x, p1.y)
    quadraticBezierTo(tip.x, tip.y, p2.x, p2.y)
    lineTo(b.x, b.y)
    close()
}

private fun DrawScope.shinyHeart(c: Offset, s: Float, alpha: Float = 1f) {
    drawPath(heart(c.x, c.y, s), brush = Brush.radialGradient(
        0f to Color(0xFFFFA8C8).copy(alpha = alpha), 0.6f to HeartPink.copy(alpha = alpha), 1f to Color(0xFFD81B60).copy(alpha = alpha),
        center = Offset(c.x - s * 0.4f, c.y - s * 0.5f), radius = s * 1.8f))
    drawCircle(Color.White.copy(alpha = 0.85f * alpha), s * 0.22f, Offset(c.x - s * 0.45f, c.y - s * 0.3f))
}

private fun DrawScope.shinyStar(c: Offset, r: Float, color: Color = Gold, alpha: Float = 1f) {
    drawPath(star(c.x, c.y, r), brush = Brush.radialGradient(
        0f to lighter(color, 0.6f).copy(alpha = alpha), 0.6f to color.copy(alpha = alpha), 1f to lerp(color, Color(0xFFD08A00), 0.5f).copy(alpha = alpha),
        center = Offset(c.x - r * 0.3f, c.y - r * 0.4f), radius = r * 1.4f))
}

// ---------------------------------------------------------------------- mood accessories
private fun DrawScope.drawAccessory(g: Geo, accessory: String, t: Float) {
    val r = g.eyeR
    when (accessory) {
        "glasses" -> {
            val fr = r * 1.5f
            for (side in listOf(-1f, 1f)) {
                val c = Offset(g.cx + side * g.eyeDx, g.eyeY)
                drawCircle(Color.White.copy(alpha = 0.16f), fr, c)
                drawArc(Color.White.copy(alpha = 0.55f), 200f, 60f, false, Offset(c.x - fr * 0.75f, c.y - fr * 0.75f), Size(fr * 1.5f, fr * 1.5f),
                    style = Stroke(width = r * 0.14f, cap = StrokeCap.Round))
                drawCircle(Color(0xFF4A3553), fr, c, style = Stroke(width = r * 0.24f))
            }
            drawLine(Color(0xFF4A3553), Offset(g.cx - g.eyeDx + fr, g.eyeY - r * 0.2f), Offset(g.cx + g.eyeDx - fr, g.eyeY - r * 0.2f), r * 0.22f, StrokeCap.Round)
        }
        "headset" -> {
            drawArc(Color(0xFF4A3553), 180f, 180f, false, Offset(g.left + g.bw * 0.04f, g.top - g.bh * 0.04f), Size(g.bw * 0.92f, g.bh * 0.86f),
                style = Stroke(width = g.bw * 0.035f, cap = StrokeCap.Round))
            for (side in listOf(-1f, 1f)) {
                val c = Offset(if (side < 0) g.left + g.bw * 0.03f else g.right - g.bw * 0.03f, g.top + g.bh * 0.42f)
                drawRoundRect(brush = ballBrush(c, g.bw * 0.08f, Color(0xFF8E7AB5)), topLeft = Offset(c.x - g.bw * 0.05f, c.y - g.bh * 0.1f),
                    size = Size(g.bw * 0.1f, g.bh * 0.2f), cornerRadius = CornerRadius(g.bw * 0.05f, g.bw * 0.05f))
            }
            val micEnd = Offset(g.cx - g.bw * 0.13f, g.mouthY + g.bh * 0.04f)
            drawLine(Color(0xFF4A3553), Offset(g.left + g.bw * 0.05f, g.top + g.bh * 0.5f), micEnd, g.bw * 0.016f, StrokeCap.Round)
            ball(micEnd, g.bw * 0.022f, g.bw * 0.022f, Color(0xFF6C5B7B))
        }
        "controller" -> {
            val cw = g.bw * 0.42f
            val ch = g.bh * 0.17f
            val x = g.cx - cw / 2
            val y = g.bottom - g.bh * 0.29f
            drawRoundRect(brush = Brush.linearGradient(0f to Color(0xFFA394C9), 1f to Color(0xFF6C5B9B), start = Offset(x, y), end = Offset(x, y + ch)),
                topLeft = Offset(x, y), size = Size(cw, ch), cornerRadius = CornerRadius(ch * 0.5f, ch * 0.5f))
            drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(x + cw * 0.12f, y + ch * 0.1f), Size(cw * 0.76f, ch * 0.22f), CornerRadius(ch * 0.11f, ch * 0.11f))
            drawCircle(Color.White.copy(alpha = 0.9f), ch * 0.15f, Offset(x + cw * 0.22f, y + ch * 0.55f))
            ball(Offset(x + cw * 0.76f, y + ch * 0.42f), ch * 0.11f, ch * 0.11f, BlushPink)
            ball(Offset(x + cw * 0.86f, y + ch * 0.64f), ch * 0.11f, ch * 0.11f, Tear)
        }
        "sweat" -> {
            val x = g.right - g.bw * 0.14f; val y = g.top + g.bh * 0.24f; val s = g.bw * 0.045f
            drawPath(Path().apply {
                moveTo(x, y - s * 1.4f)
                quadraticBezierTo(x + s, y, x, y + s * 0.8f)
                quadraticBezierTo(x - s, y, x, y - s * 1.4f)
                close()
            }, brush = Brush.radialGradient(0f to Color(0xFFE6F6FF), 0.6f to Tear, 1f to Color(0xFF5AB4E8), center = Offset(x - s * 0.3f, y - s * 0.2f), radius = s * 1.4f))
            drawCircle(Color.White.copy(alpha = 0.9f), s * 0.18f, Offset(x - s * 0.25f, y - s * 0.1f))
        }
        "tear" -> {
            val c = Offset(g.cx + g.eyeDx + r * 0.6f, g.eyeY + r * 1.2f + (t * 30f % (r * 2f)))
            drawOval(brush = Brush.radialGradient(0f to Color(0xFFE6F6FF), 1f to Tear, center = c, radius = r * 0.5f), topLeft = Offset(c.x - r * 0.3f, c.y - r * 0.45f), size = Size(r * 0.6f, r * 0.9f))
        }
        "sleepmask" -> {
            drawLine(Color(0xFF7A6BD1), Offset(g.left + g.bw * 0.03f, g.eyeY - r * 0.6f), Offset(g.right - g.bw * 0.03f, g.eyeY - r * 0.6f), r * 0.45f)
            val tl = Offset(g.cx - g.eyeDx - r * 1.9f, g.eyeY - r * 1.5f)
            val sz = Size((g.eyeDx + r * 1.9f) * 2, r * 2.9f)
            drawRoundRect(brush = Brush.linearGradient(0f to Color(0xFFC3B6FF), 1f to Color(0xFF8B79E6), start = tl, end = Offset(tl.x, tl.y + sz.height)),
                topLeft = tl, size = sz, cornerRadius = CornerRadius(r * 1.4f, r * 1.4f))
            for (side in listOf(-1f, 1f)) {
                drawArc(Color.White.copy(alpha = 0.9f), 20f, 140f, false, Offset(g.cx + side * g.eyeDx - r * 0.8f, g.eyeY - r * 0.6f),
                    Size(r * 1.6f, r * 1.0f), style = Stroke(width = r * 0.26f, cap = StrokeCap.Round))
            }
        }
        "stars" -> for (i in 0 until 3) {
            val ang = t * 2.5f + i * 2 * PI_F / 3
            shinyStar(Offset(g.cx + cos(ang) * g.bw * 0.36f, g.top - g.bh * 0.12f + sin(ang) * g.bh * 0.08f), g.bw * 0.05f)
        }
        "exclaim" -> {
            val x = g.right + g.bw * 0.04f
            val tl = Offset(x, g.top - g.bh * 0.22f)
            drawRoundRect(brush = Brush.linearGradient(0f to Color(0xFFFF9478), 1f to Color(0xFFE5482A), start = tl, end = Offset(x + g.bw * 0.05f, tl.y)),
                topLeft = tl, size = Size(g.bw * 0.05f, g.bh * 0.19f), cornerRadius = CornerRadius(g.bw * 0.025f, g.bw * 0.025f))
            ball(Offset(x + g.bw * 0.025f, g.top + g.bh * 0.05f), g.bw * 0.028f, g.bw * 0.028f, Color(0xFFFF6B4A))
        }
        "bowl" -> { // a little bowl with a carrot in it
            val c = Offset(g.right + g.bw * 0.16f, g.ground - g.bh * 0.07f)
            val carrot = Path().apply {
                moveTo(c.x - g.bw * 0.02f, c.y - g.bh * 0.06f)
                lineTo(c.x + g.bw * 0.07f, c.y - g.bh * 0.24f)
                lineTo(c.x + g.bw * 0.035f, c.y - g.bh * 0.05f)
                close()
            }
            drawPath(carrot, brush = Brush.linearGradient(0f to Color(0xFFFFB25B), 1f to Color(0xFFF07B1F), start = Offset(c.x, c.y), end = Offset(c.x + g.bw * 0.06f, c.y)))
            for (k in listOf(-1f, 0f, 1f)) drawLine(Leaf, Offset(c.x + g.bw * 0.07f, c.y - g.bh * 0.24f),
                Offset(c.x + g.bw * (0.07f + k * 0.03f), c.y - g.bh * 0.31f), g.bw * 0.012f, StrokeCap.Round)
            drawArc(brush = Brush.linearGradient(0f to Color.White, 1f to Color(0xFFE9D9E4), start = Offset(c.x, c.y - g.bh * 0.08f), end = Offset(c.x, c.y + g.bh * 0.06f)),
                startAngle = 0f, sweepAngle = 180f, useCenter = true, topLeft = Offset(c.x - g.bw * 0.11f, c.y - g.bh * 0.09f), size = Size(g.bw * 0.22f, g.bh * 0.15f))
            drawOval(Color(0xFFF5A3BD), Offset(c.x - g.bw * 0.11f, c.y - g.bh * 0.035f), Size(g.bw * 0.22f, g.bh * 0.03f))
        }
        "battery" -> {
            val x = g.right + g.bw * 0.02f
            val y = g.top - g.bh * 0.05f
            drawRoundRect(Color.White, Offset(x, y), Size(g.bw * 0.16f, g.bh * 0.12f), CornerRadius(g.bw * 0.02f, g.bw * 0.02f))
            drawRoundRect(Color(0xFF4A3553), Offset(x, y), Size(g.bw * 0.16f, g.bh * 0.12f), CornerRadius(g.bw * 0.02f, g.bw * 0.02f), style = Stroke(width = g.bw * 0.012f))
            drawRect(Color(0xFF4A3553), Offset(x + g.bw * 0.16f, y + g.bh * 0.035f), Size(g.bw * 0.02f, g.bh * 0.05f))
            drawRoundRect(Color(0xFFE63946), Offset(x + g.bw * 0.015f, y + g.bh * 0.02f), Size(g.bw * 0.035f, g.bh * 0.08f), CornerRadius(g.bw * 0.008f, g.bw * 0.008f))
        }
        "thermometer" -> {
            val a = Offset(g.cx + g.bw * 0.05f, g.mouthY + g.bh * 0.02f)
            val b = Offset(g.cx + g.bw * 0.24f, g.mouthY + g.bh * 0.13f)
            drawLine(Color.White, a, b, g.bw * 0.035f, StrokeCap.Round)
            drawLine(Color(0xFFE63946), a, Offset((a.x + b.x) / 2, (a.y + b.y) / 2), g.bw * 0.016f, StrokeCap.Round)
            ball(a, g.bw * 0.026f, g.bw * 0.026f, Color(0xFFE63946))
        }
    }
}

/** Behind the bunny, leaning on its shoulder, canopy over its head. */
private fun DrawScope.drawUmbrella(g: Geo, t: Float) {
    val grip = Offset(g.right - g.bw * 0.08f, g.bottom - g.bh * 0.3f)
    withTransform({ rotate(-9f + sin(t * 1.5f) * 2f, grip) }) {
        val top = g.top - g.bh * 0.8f
        drawLine(Color(0xFF4A3553), grip, Offset(grip.x, top + g.bh * 0.3f), g.bw * 0.022f, StrokeCap.Round)
        val cl = grip.x - g.bw * 0.5f
        val cw = g.bw * 1.0f
        drawArc(brush = Brush.radialGradient(0f to Color(0xFFFFD3E2), 0.6f to Color(0xFFFFA8C5), 1f to Color(0xFFE77FA6),
            center = Offset(cl + cw * 0.35f, top + g.bh * 0.12f), radius = cw * 0.75f),
            startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(cl, top), size = Size(cw, g.bh * 0.66f))
        for (k in 0 until 4) {
            drawArc(Color(0xFFFF8FB4), 0f, 180f, true, Offset(cl + k * cw / 4, top + g.bh * 0.28f), Size(cw / 4, g.bh * 0.1f))
        }
        ball(Offset(grip.x, top), g.bw * 0.02f, g.bw * 0.02f, Color(0xFF8E7AB5))
    }
}

// ---------------------------------------------------------------------- outfits
/** A knit or felt hat dome over the top of the head; ears come out through it. */
private fun DrawScope.hatDome(g: Geo, base: Color, h: Float = 0.36f, drop: Float = 0f) {
    val tl = Offset(g.cx - g.bw * 0.36f, g.top - g.bh * (h * 0.42f - drop))
    val sz = Size(g.bw * 0.72f, g.bh * h)
    drawArc(brush = ballBrush(Offset(g.cx, tl.y + sz.height * 0.5f), g.bw * 0.4f, base, 0.45f, 0.35f),
        startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = tl, size = sz)
}

private fun DrawScope.drawOutfit(g: Geo, o: Outfit, ears: Ears, t: Float) {
    val c = Color(o.color)
    when (o.type) {
        "bow" -> { // a satin bow at the base of the right ear
            val k = Offset(g.earX(1f) + g.bw * 0.05f, g.earY + g.bh * 0.02f)
            val w = g.bw * 0.11f
            for (s in listOf(-1f, 1f)) {
                val loop = softTri(k, Offset(k.x + s * w, k.y - w * 0.7f), Offset(k.x + s * w, k.y + w * 0.7f), 0.3f)
                drawPath(loop, brush = Brush.linearGradient(0f to lighter(c, 0.45f), 1f to shade(c, 0.3f), start = Offset(k.x, k.y - w * 0.7f), end = Offset(k.x, k.y + w * 0.7f)))
                drawLine(Color.White.copy(alpha = 0.45f), Offset(k.x + s * w * 0.3f, k.y - w * 0.28f), Offset(k.x + s * w * 0.75f, k.y - w * 0.45f), w * 0.09f, StrokeCap.Round)
            }
            ball(k, w * 0.26f, w * 0.3f, c)
        }
        "beanie" -> {
            hatDome(g, c)
            val bandTl = Offset(g.cx - g.bw * 0.39f, g.top + g.bh * 0.07f)
            drawRoundRect(brush = Brush.linearGradient(0f to lighter(c, 0.25f), 1f to shade(c, 0.35f), start = bandTl, end = Offset(bandTl.x, bandTl.y + g.bh * 0.1f)),
                topLeft = bandTl, size = Size(g.bw * 0.78f, g.bh * 0.1f), cornerRadius = CornerRadius(g.bh * 0.05f, g.bh * 0.05f))
            for (i in 0..12) { // knit ribbing
                val x = bandTl.x + g.bw * 0.03f + i * g.bw * 0.06f
                drawLine(shade(c, 0.45f).copy(alpha = 0.5f), Offset(x, bandTl.y + g.bh * 0.02f), Offset(x, bandTl.y + g.bh * 0.08f), g.bw * 0.008f, StrokeCap.Round)
            }
            ball(Offset(g.cx, g.top - g.bh * 0.16f), g.bw * 0.07f, g.bw * 0.07f, Color(0xFFFFF7FA), 0.6f, 0.25f) // pom-pom
        }
        "strawberry" -> {
            hatDome(g, c, 0.42f, drop = 0.06f)
            softSpot(Offset(g.cx, g.top + g.bh * 0.1f), g.bw * 0.34f, g.bh * 0.025f, DeepShadow, 0.25f) // sits snugly on the head
            for (i in 0 until 9) { // seeds
                val ang = PI_F * (1.08f + i * 0.1f)
                val rr = if (i % 2 == 0) 0.28f else 0.18f
                val p = Offset(g.cx + cos(ang) * g.bw * rr, g.top + g.bh * 0.1f + sin(ang) * g.bh * rr * 0.9f)
                drawOval(Color(0xFFFFE08A), Offset(p.x - g.bw * 0.008f, p.y - g.bw * 0.012f), Size(g.bw * 0.016f, g.bw * 0.024f))
            }
            for (k in -2..2) { // leafy collar on top
                val tip = Offset(g.cx + k * g.bw * 0.06f, g.top - g.bh * 0.15f - (2 - abs(k)) * g.bh * 0.02f)
                drawPath(softTri(Offset(g.cx - g.bw * 0.03f, g.top - g.bh * 0.07f), tip, Offset(g.cx + g.bw * 0.03f, g.top - g.bh * 0.07f), 0.35f),
                    brush = Brush.linearGradient(0f to Color(0xFF9BE08F), 1f to Color(0xFF3FA34D), start = tip, end = Offset(g.cx, g.top - g.bh * 0.05f)))
            }
            drawLine(Color(0xFF3FA34D), Offset(g.cx, g.top - g.bh * 0.11f), Offset(g.cx + g.bw * 0.02f, g.top - g.bh * 0.21f), g.bw * 0.014f, StrokeCap.Round)
        }
        "flower" -> { // a flower crown across the top of the head
            for (i in 0 until 5) {
                val u = i / 4f
                val p = Offset(g.cx + (u - 0.5f) * g.bw * 0.62f, g.top + g.bh * (0.1f - 0.08f * sin(u * PI_F)))
                val col = if (i % 2 == 0) c else lerp(c, Color.White, 0.45f)
                if (i < 4) drawOval(Leaf, Offset(p.x + g.bw * 0.03f, p.y - g.bh * 0.005f), Size(g.bw * 0.05f, g.bh * 0.03f))
                for (pp in 0 until 5) {
                    val ang = pp * 2 * PI_F / 5 + i
                    val pc = p + Offset(cos(ang) * g.bw * 0.03f, sin(ang) * g.bw * 0.03f)
                    ball(pc, g.bw * 0.025f, g.bw * 0.025f, col, 0.5f, 0.2f)
                }
                ball(p, g.bw * 0.018f, g.bw * 0.018f, Gold)
            }
        }
        "sprout" -> { // a tiny sprout growing from the top of the head
            val base = Offset(g.cx + g.bw * 0.01f, g.top + g.bh * 0.01f)
            val tipY = g.top - g.bh * 0.15f + sin(t * 2f) * g.bh * 0.005f
            drawLine(Color(0xFF4CAF50), base, Offset(base.x, tipY), g.bw * 0.014f, StrokeCap.Round)
            for (s in listOf(-1f, 1f)) withTransform({ rotate(s * (38f + sin(t * 2f) * 4f), Offset(base.x, tipY)) }) {
                val tl = Offset(base.x - g.bw * 0.035f, tipY - g.bh * 0.11f)
                drawOval(brush = Brush.linearGradient(0f to Color(0xFFB4EFA0), 1f to Color(0xFF43A047), start = tl, end = Offset(tl.x, tl.y + g.bh * 0.11f)),
                    topLeft = tl, size = Size(g.bw * 0.07f, g.bh * 0.11f))
            }
        }
        "clip" -> shinyStar(Offset(g.earX(-1f) - g.bw * 0.04f, g.earY + g.bh * 0.04f), g.bw * 0.07f, c)
        "scarf" -> { // a cosy knit band that follows the round of the body, with a tail hanging down
            val y = g.top + g.bh * 0.705f
            val band = Path().apply {
                moveTo(g.left + g.bw * 0.03f, y - g.bh * 0.03f)
                quadraticBezierTo(g.cx, y + g.bh * 0.07f, g.right - g.bw * 0.03f, y - g.bh * 0.03f)
            }
            val bw = g.bh * 0.105f
            drawPath(band, brush = Brush.linearGradient(0f to lighter(c, 0.35f), 1f to shade(c, 0.4f), start = Offset(g.cx, y - bw), end = Offset(g.cx, y + bw * 1.4f)),
                style = Stroke(width = bw, cap = StrokeCap.Round))
            clipPath(Path().apply { addBand(this, g, y, bw) }) {
                for (i in -4..4) drawLine(Color.White.copy(alpha = 0.55f), Offset(g.cx + i * g.bw * 0.1f, y - bw), Offset(g.cx + i * g.bw * 0.1f - g.bw * 0.03f, y + bw * 1.2f), g.bw * 0.022f)
            }
            val knot = Offset(g.cx + g.bw * 0.22f, y + g.bh * 0.035f)
            val tail = Path().apply {
                moveTo(knot.x - g.bw * 0.04f, knot.y)
                lineTo(knot.x + g.bw * 0.05f, knot.y)
                lineTo(knot.x + g.bw * 0.07f, knot.y + g.bh * 0.17f)
                lineTo(knot.x - g.bw * 0.01f, knot.y + g.bh * 0.18f)
                close()
            }
            drawPath(tail, brush = Brush.linearGradient(0f to c, 1f to shade(c, 0.45f), start = knot, end = Offset(knot.x, knot.y + g.bh * 0.18f)))
            for (k in 0..3) drawLine(shade(c, 0.3f), Offset(knot.x - g.bw * 0.005f + k * g.bw * 0.022f, knot.y + g.bh * 0.18f),
                Offset(knot.x - g.bw * 0.005f + k * g.bw * 0.022f, knot.y + g.bh * 0.21f), g.bw * 0.01f, StrokeCap.Round)
            ball(knot, g.bw * 0.05f, g.bh * 0.045f, c, 0.4f, 0.35f)
        }
        "crown" -> {
            val baseY = g.top + g.bh * 0.05f
            val l = g.cx - g.bw * 0.16f
            val w = g.bw * 0.32f
            val p = Path().apply {
                moveTo(l, baseY)
                lineTo(l, baseY - g.bh * 0.11f); lineTo(l + w * 0.22f, baseY - g.bh * 0.04f)
                lineTo(l + w * 0.5f, baseY - g.bh * 0.18f); lineTo(l + w * 0.78f, baseY - g.bh * 0.04f)
                lineTo(l + w, baseY - g.bh * 0.11f); lineTo(l + w, baseY); close()
            }
            drawPath(p, brush = Brush.linearGradient(0f to Color(0xFFFFF1B8), 0.5f to Color(0xFFFFCD3C), 1f to Color(0xFFD99A1E), start = Offset(l, baseY - g.bh * 0.18f), end = Offset(l + w, baseY)))
            ball(Offset(g.cx, baseY - g.bh * 0.05f), g.bw * 0.022f, g.bw * 0.022f, Color(0xFFE6397A))
            for (s in listOf(-1f, 1f)) ball(Offset(g.cx + s * w * 0.3f, baseY - g.bh * 0.025f), g.bw * 0.013f, g.bw * 0.013f, Color(0xFF59B7FF))
        }
        "wizard" -> {
            drawOval(brush = Brush.linearGradient(0f to lighter(c, 0.2f), 1f to shade(c, 0.45f), start = Offset(g.cx, g.top), end = Offset(g.cx, g.top + g.bh * 0.1f)),
                topLeft = Offset(g.cx - g.bw * 0.28f, g.top - g.bh * 0.0f), size = Size(g.bw * 0.56f, g.bh * 0.1f))
            val cone = softTri(Offset(g.cx - g.bw * 0.17f, g.top + g.bh * 0.04f), Offset(g.cx + g.bw * 0.1f, g.top - g.bh * 0.55f), Offset(g.cx + g.bw * 0.17f, g.top + g.bh * 0.04f))
            drawPath(cone, brush = ballBrush(Offset(g.cx, g.top - g.bh * 0.2f), g.bw * 0.25f, c, 0.4f, 0.4f))
            shinyStar(Offset(g.cx - g.bw * 0.01f, g.top - g.bh * 0.15f), g.bw * 0.04f)
            shinyStar(Offset(g.cx + g.bw * 0.06f, g.top - g.bh * 0.33f), g.bw * 0.025f)
        }
        "santa" -> {
            val p = Path().apply {
                moveTo(g.cx - g.bw * 0.27f, g.top + g.bh * 0.07f)
                quadraticBezierTo(g.cx - g.bw * 0.05f, g.top - g.bh * 0.42f, g.cx + g.bw * 0.36f, g.top - g.bh * 0.16f)
                quadraticBezierTo(g.cx + g.bw * 0.2f, g.top - g.bh * 0.05f, g.cx + g.bw * 0.27f, g.top + g.bh * 0.07f)
                close()
            }
            drawPath(p, brush = ballBrush(Offset(g.cx, g.top - g.bh * 0.12f), g.bw * 0.3f, c, 0.35f, 0.4f))
            val brim = Offset(g.cx - g.bw * 0.31f, g.top + g.bh * 0.02f)
            drawRoundRect(brush = Brush.linearGradient(0f to Color.White, 1f to Color(0xFFEDE3EA), start = brim, end = Offset(brim.x, brim.y + g.bh * 0.1f)),
                topLeft = brim, size = Size(g.bw * 0.62f, g.bh * 0.1f), cornerRadius = CornerRadius(g.bh * 0.05f, g.bh * 0.05f))
            ball(Offset(g.cx + g.bw * 0.37f, g.top - g.bh * 0.15f), g.bw * 0.055f, g.bw * 0.055f, Color.White, 0.3f, 0.2f)
        }
        "party" -> {
            withTransform({ rotate(-12f, Offset(g.cx - g.bw * 0.04f, g.top + g.bh * 0.03f)) }) {
                val cone = softTri(Offset(g.cx - g.bw * 0.15f, g.top + g.bh * 0.05f), Offset(g.cx - g.bw * 0.04f, g.top - g.bh * 0.42f), Offset(g.cx + g.bw * 0.07f, g.top + g.bh * 0.05f), 0.1f)
                drawPath(cone, brush = ballBrush(Offset(g.cx - g.bw * 0.04f, g.top - g.bh * 0.12f), g.bw * 0.18f, c, 0.45f, 0.35f))
                clipPath(cone) {
                    for (i in 0..4) {
                        val y = g.top + g.bh * 0.05f - i * g.bh * 0.1f
                        drawLine(Color.White.copy(alpha = 0.75f), Offset(g.cx - g.bw * 0.2f, y), Offset(g.cx + g.bw * 0.12f, y - g.bh * 0.06f), g.bw * 0.022f)
                    }
                }
                ball(Offset(g.cx - g.bw * 0.04f, g.top - g.bh * 0.43f), g.bw * 0.04f, g.bw * 0.04f, Gold)
            }
        }
        "witch" -> {
            drawOval(brush = Brush.linearGradient(0f to Color(0xFF5A4466), 1f to Color(0xFF2B1D33), start = Offset(g.cx, g.top), end = Offset(g.cx, g.top + g.bh * 0.12f)),
                topLeft = Offset(g.cx - g.bw * 0.4f, g.top + g.bh * 0.0f), size = Size(g.bw * 0.8f, g.bh * 0.12f))
            val cone = softTri(Offset(g.cx - g.bw * 0.18f, g.top + g.bh * 0.05f), Offset(g.cx - g.bw * 0.08f, g.top - g.bh * 0.5f), Offset(g.cx + g.bw * 0.18f, g.top + g.bh * 0.05f), 0.15f)
            drawPath(cone, brush = ballBrush(Offset(g.cx, g.top - g.bh * 0.15f), g.bw * 0.22f, Color(0xFF4A3553), 0.3f, 0.3f))
            drawRect(c, Offset(g.cx - g.bw * 0.17f, g.top - g.bh * 0.04f), Size(g.bw * 0.34f, g.bh * 0.06f))
            drawRoundRect(Gold, Offset(g.cx - g.bw * 0.03f, g.top - g.bh * 0.045f), Size(g.bw * 0.06f, g.bh * 0.07f), CornerRadius(g.bw * 0.01f, g.bw * 0.01f), style = Stroke(width = g.bw * 0.012f))
        }
    }
}

/** The scarf band's outline (a curved strip), for clipping its stripes. */
private fun addBand(p: Path, g: Geo, y: Float, w: Float) {
    p.moveTo(g.left, y - g.bh * 0.03f - w / 2)
    p.quadraticBezierTo(g.cx, y + g.bh * 0.07f - w / 2, g.right, y - g.bh * 0.03f - w / 2)
    p.lineTo(g.right, y - g.bh * 0.03f + w / 2)
    p.quadraticBezierTo(g.cx, y + g.bh * 0.07f + w / 2, g.left, y - g.bh * 0.03f + w / 2)
    p.close()
}

// ---------------------------------------------------------------------- effects
private fun DrawScope.drawNotes(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.5f + i / 3f) % 1f
        val x = g.cx + g.bw * 0.48f + sin((p + i) * 6f) * g.bw * 0.05f + i * g.bw * 0.04f
        val y = g.top + g.bh * 0.35f - p * g.bh * 0.7f
        val a = (1f - p).coerceIn(0f, 1f)
        val c = Color(0xFFE76F9A).copy(alpha = a)
        val rr = g.bw * 0.028f
        drawOval(brush = Brush.radialGradient(0f to Color(0xFFFFB3CC).copy(alpha = a), 1f to c, center = Offset(x - rr * 0.4f, y - rr * 0.3f), radius = rr * 1.6f),
            topLeft = Offset(x - rr * 1.2f, y - rr), size = Size(rr * 2.4f, rr * 2f))
        drawLine(c, Offset(x + rr * 1.1f, y), Offset(x + rr * 1.1f, y - rr * 5f), rr * 0.5f)
        drawLine(c, Offset(x + rr * 1.1f, y - rr * 5f), Offset(x + rr * 2.6f, y - rr * 3.6f), rr * 0.5f)
    }
}

private fun DrawScope.drawZzz(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.5f + i / 3f) % 1f
        val s = g.bw * 0.04f * (1f + i * 0.5f)
        val x = g.cx + g.bw * 0.4f + p * g.bw * 0.12f + i * s
        val y = g.top - p * g.bh * 0.3f + g.bh * 0.02f
        val c = Color(0xFF8E86C9).copy(alpha = (1f - p).coerceIn(0f, 1f))
        val z = Path().apply { moveTo(x, y); lineTo(x + s * 2, y); lineTo(x, y + s * 2); lineTo(x + s * 2, y + s * 2) }
        drawPath(z, c, style = Stroke(width = s * 0.42f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawSparkles(g: Geo, t: Float) {
    val spots = listOf(Offset(-0.6f, -0.05f), Offset(0.62f, 0.05f), Offset(-0.5f, 0.6f), Offset(0.54f, 0.65f), Offset(0.12f, -0.55f))
    spots.forEachIndexed { i, s ->
        val k = (sin(t * 4f + i * 1.7f) + 1f) / 2f
        val c = Offset(g.cx + s.x * g.bw, g.top + s.y * g.bh)
        val r = g.bw * 0.035f * (0.6f + k * 0.6f)
        drawCircle(brush = glow(c, r * 2.2f, Gold, 0.35f * k), radius = r * 2.2f, center = c)
        drawPath(star(c.x, c.y, r, 4, 0.3f), Color(0xFFFFE9A8).copy(alpha = 0.4f + k * 0.6f))
    }
}

private fun DrawScope.drawSteam(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.6f + i / 3f) % 1f
        val x = g.cx + (i - 1) * g.bw * 0.2f
        val y0 = g.top - g.bh * 0.08f - p * g.bh * 0.35f
        val path = Path().apply {
            moveTo(x, y0)
            for (k in 1..4) lineTo(x + sin(k + t * 3f) * g.bw * 0.025f, y0 - k * g.bh * 0.04f)
        }
        drawPath(path, Color.White.copy(alpha = (0.85f * (1f - p)).coerceIn(0f, 1f)), style = Stroke(width = g.bw * 0.02f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawRain(t: Float) {
    for (i in 0 until 14) {
        val x = size.width * ((i * 0.137f + 0.05f) % 1f)
        val p = (t * 0.7f + i * 0.21f) % 1f
        val y = p * size.height
        drawLine(Tear.copy(alpha = 0.5f), Offset(x, y), Offset(x - size.width * 0.008f, y + size.height * 0.035f), size.minDimension * 0.006f, StrokeCap.Round)
    }
}

private fun DrawScope.drawFloatingHearts(g: Geo, t: Float) {
    for (i in 0 until 3) {
        val p = (t * 0.35f + i / 3f) % 1f
        val x = g.cx + (i - 1) * g.bw * 0.46f + sin(t * 2f + i) * g.bw * 0.03f
        val y = g.top + g.bh * 0.12f - p * g.bh * 0.55f
        shinyHeart(Offset(x, y), g.bw * 0.032f * (0.8f + 0.3f * i), (1f - p) * 0.9f)
    }
}

private fun DrawScope.drawHeartBurst(g: Geo, t: Float, lift: Float) {
    if (t >= 1f) return
    for (i in 0 until 5) {
        val x = g.cx + (i - 2) * g.bw * 0.17f + sin(t * 6f + i) * g.bw * 0.03f
        val y = g.top + lift - g.bh * 0.15f - t * g.bh * 0.5f - (i % 2) * g.bh * 0.08f
        shinyHeart(Offset(x, y), g.bw * 0.036f * (0.8f + (i % 3) * 0.2f), max(0f, 1f - t))
    }
}

// ---------------------------------------------------------------------- its bed
/** A plump round cushion under the bunny when it naps (the "Bunny bed" room item). */
private fun DrawScope.drawCushion(g: Geo) {
    val c = Offset(g.cx, g.ground - g.bh * 0.015f)
    val rx = g.bw * 0.66f
    val ry = g.bh * 0.15f
    val base = Color(0xFFF6B8CB)
    drawOval(brush = Brush.radialGradient(0f to lighter(base, 0.5f), 0.6f to base, 1f to shade(base, 0.35f),
        center = Offset(c.x - rx * 0.3f, c.y - ry * 0.6f), radius = rx * 1.2f), topLeft = Offset(c.x - rx, c.y - ry), size = Size(rx * 2, ry * 2))
    // a softer top, then a stitched rim
    drawOval(lighter(base, 0.35f).copy(alpha = 0.8f), Offset(c.x - rx * 0.82f, c.y - ry * 0.78f), Size(rx * 1.64f, ry * 1.1f))
    val dash = g.bw * 0.03f
    var x = c.x - rx * 0.78f
    while (x < c.x + rx * 0.78f) {
        val k = (x - c.x) / (rx * 0.85f)
        val y = c.y + ry * 0.55f * sqrt((1f - k * k).coerceAtLeast(0f))
        drawLine(Color.White.copy(alpha = 0.7f), Offset(x, y), Offset(x + dash * 0.6f, y), g.bw * 0.008f, StrokeCap.Round)
        x += dash
    }
}

// ---------------------------------------------------------------------- snacks
/** A little snack held up to the mouth while it munches. [s] is its size. */
fun DrawScope.drawSnack(id: String, c: Offset, s: Float, t: Float = 0f) {
    if (s < 1f) return
    when (id) {
        "hay" -> { // a little bundle of hay, tied in the middle
            for (k in -3..3) {
                val x = c.x + k * s * 0.09f
                drawLine(lerp(Color(0xFFE9C46A), Color(0xFFC9A227), (k + 3) / 6f), Offset(x - s * 0.12f, c.y - s * 0.55f), Offset(x + s * 0.12f, c.y + s * 0.5f), s * 0.07f, StrokeCap.Round)
            }
            drawLine(Color(0xFFB5838D), Offset(c.x - s * 0.36f, c.y), Offset(c.x + s * 0.36f, c.y), s * 0.1f, StrokeCap.Round)
        }
        "lettuce" -> {
            val leaf = Path().apply {
                moveTo(c.x, c.y + s * 0.55f)
                cubicTo(c.x - s * 0.75f, c.y + s * 0.2f, c.x - s * 0.5f, c.y - s * 0.7f, c.x, c.y - s * 0.6f)
                cubicTo(c.x + s * 0.5f, c.y - s * 0.7f, c.x + s * 0.75f, c.y + s * 0.2f, c.x, c.y + s * 0.55f)
                close()
            }
            drawPath(leaf, brush = Brush.radialGradient(0f to Color(0xFFC7F0A4), 0.6f to Color(0xFF7CCB5B), 1f to Color(0xFF3E9A3A), center = Offset(c.x - s * 0.15f, c.y - s * 0.2f), radius = s))
            drawLine(Color(0xFFE6F8D2), Offset(c.x, c.y + s * 0.5f), Offset(c.x, c.y - s * 0.45f), s * 0.07f, StrokeCap.Round)
        }
        "parsley" -> {
            drawLine(Color(0xFF4E9F3D), Offset(c.x, c.y + s * 0.6f), Offset(c.x, c.y - s * 0.1f), s * 0.07f, StrokeCap.Round)
            for ((ox, oy) in listOf(-0.25f to -0.25f, 0.22f to -0.3f, 0f to -0.5f, -0.1f to 0.05f, 0.18f to 0.02f)) {
                val p = Offset(c.x + ox * s, c.y + oy * s)
                ball(p, s * 0.2f, s * 0.18f, Color(0xFF5DBB47), light = 0.45f, dark = 0.3f)
            }
        }
        "carrot" -> {
            val body = Path().apply {
                moveTo(c.x - s * 0.22f, c.y - s * 0.35f)
                quadraticBezierTo(c.x, c.y - s * 0.45f, c.x + s * 0.22f, c.y - s * 0.35f)
                lineTo(c.x + s * 0.03f, c.y + s * 0.6f)
                quadraticBezierTo(c.x, c.y + s * 0.66f, c.x - s * 0.03f, c.y + s * 0.6f)
                close()
            }
            drawPath(body, brush = Brush.linearGradient(0f to Color(0xFFFFB25B), 1f to Color(0xFFEF6C1A), start = Offset(c.x - s * 0.2f, c.y), end = Offset(c.x + s * 0.2f, c.y)))
            for (k in 0..2) drawLine(Color(0xFFD9580F).copy(alpha = 0.6f), Offset(c.x - s * 0.12f, c.y - s * 0.15f + k * s * 0.22f), Offset(c.x - s * 0.02f, c.y - s * 0.13f + k * s * 0.22f), s * 0.04f, StrokeCap.Round)
            for (k in listOf(-1f, 0f, 1f)) drawLine(Leaf, Offset(c.x, c.y - s * 0.4f), Offset(c.x + k * s * 0.22f, c.y - s * 0.78f), s * 0.08f, StrokeCap.Round)
        }
        "strawberry" -> {
            val b = Path().apply {
                moveTo(c.x, c.y + s * 0.6f)
                cubicTo(c.x - s * 0.7f, c.y + s * 0.1f, c.x - s * 0.5f, c.y - s * 0.45f, c.x, c.y - s * 0.38f)
                cubicTo(c.x + s * 0.5f, c.y - s * 0.45f, c.x + s * 0.7f, c.y + s * 0.1f, c.x, c.y + s * 0.6f)
                close()
            }
            drawPath(b, brush = Brush.radialGradient(0f to Color(0xFFFF8A8A), 0.6f to Color(0xFFE63946), 1f to Color(0xFFB2182B), center = Offset(c.x - s * 0.15f, c.y - s * 0.1f), radius = s * 0.9f))
            for ((ox, oy) in listOf(-0.2f to -0.05f, 0.18f to -0.08f, 0f to 0.15f, -0.12f to 0.32f, 0.14f to 0.3f, 0f to -0.2f)) {
                drawOval(Color(0xFFFFE08A), Offset(c.x + ox * s - s * 0.03f, c.y + oy * s - s * 0.04f), Size(s * 0.06f, s * 0.08f))
            }
            for (k in -2..2) drawLine(Leaf, Offset(c.x, c.y - s * 0.4f), Offset(c.x + k * s * 0.13f, c.y - s * 0.4f - (2 - abs(k)) * s * 0.06f - s * 0.05f), s * 0.08f, StrokeCap.Round)
        }
        "apple" -> { // an apple slice: red skin, cream flesh, two seeds
            drawArc(brush = Brush.linearGradient(0f to Color(0xFFFF6B6B), 1f to Color(0xFFC92A2A), start = Offset(c.x, c.y - s * 0.5f), end = Offset(c.x, c.y + s * 0.5f)),
                startAngle = -10f, sweepAngle = 200f, useCenter = true, topLeft = Offset(c.x - s * 0.55f, c.y - s * 0.45f), size = Size(s * 1.1f, s * 0.9f))
            drawArc(Color(0xFFFFF4D6), -6f, 192f, true, Offset(c.x - s * 0.48f, c.y - s * 0.38f), Size(s * 0.96f, s * 0.72f))
            for (k in listOf(-1f, 1f)) drawOval(Color(0xFF5C3D2E), Offset(c.x + k * s * 0.1f - s * 0.04f, c.y + s * 0.02f), Size(s * 0.08f, s * 0.13f))
        }
        "blueberry" -> for ((ox, oy) in listOf(-0.22f to 0.12f, 0.22f to 0.12f, 0f to -0.2f)) {
            val p = Offset(c.x + ox * s, c.y + oy * s)
            ball(p, s * 0.26f, s * 0.26f, Color(0xFF4C6EF5), light = 0.5f, dark = 0.45f)
            drawCircle(Color(0xFF2B3A8C), s * 0.05f, p + Offset(0f, -s * 0.16f))
        }
        "banana" -> {
            drawArc(brush = Brush.linearGradient(0f to Color(0xFFFFF3A0), 1f to Color(0xFFF2C200), start = Offset(c.x, c.y - s * 0.4f), end = Offset(c.x, c.y + s * 0.4f)),
                startAngle = 200f, sweepAngle = 140f, useCenter = false, topLeft = Offset(c.x - s * 0.6f, c.y - s * 0.4f), size = Size(s * 1.2f, s * 1.0f),
                style = Stroke(width = s * 0.32f, cap = StrokeCap.Round))
        }
        "dandelion" -> {
            drawLine(Leaf, Offset(c.x, c.y + s * 0.65f), Offset(c.x, c.y), s * 0.07f, StrokeCap.Round)
            for (i in 0 until 12) {
                val ang = i * PI_F / 6f
                drawLine(Color(0xFFFFD43B), Offset(c.x, c.y - s * 0.12f), Offset(c.x + cos(ang) * s * 0.34f, c.y - s * 0.12f + sin(ang) * s * 0.34f), s * 0.11f, StrokeCap.Round)
            }
            drawCircle(Color(0xFFF59F00), s * 0.12f, Offset(c.x, c.y - s * 0.12f))
        }
        else -> drawCircle(Color(0xFFFFB25B), s * 0.3f, c)
    }
}

// ---------------------------------------------------------------------- puffs and emotes
/** A small cloud of dust (a thump, zoomies) or a sneeze, growing and fading over [p] 0..1. */
private fun DrawScope.drawPuff(c: Offset, r: Float, p: Float) {
    if (p <= 0f || p >= 1f) return
    val a = (1f - p) * 0.8f
    for (i in 0 until 4) {
        val ang = PI_F * (0.9f + i * 0.4f)
        val d = r * (0.5f + p * 2.2f)
        val pc = c + Offset(cos(ang) * d, sin(ang) * d * 0.5f - p * r)
        drawCircle(brush = glow(pc, r * (0.6f + p), Color.White, a), radius = r * (0.6f + p), center = pc)
    }
}

/** Little emotes by the head: ? … 💢 💡 flowers and a twinkle. */
private fun DrawScope.drawEmotes(g: Geo, fx: Set<String>, t: Float) {
    val bob = sin(t * 3f) * g.bh * 0.02f
    val spot = Offset(g.right + g.bw * 0.02f, g.top - g.bh * 0.05f + bob)
    if ("question" in fx) {
        val s = g.bw * 0.07f
        val c = spot + Offset(0f, -s * 0.2f)
        val tilt = sin(t * 2.4f) * 8f
        withTransform({ rotate(tilt, c) }) {
            val q = Path().apply {
                moveTo(c.x - s * 0.5f, c.y - s * 0.45f)
                cubicTo(c.x - s * 0.5f, c.y - s * 1.15f, c.x + s * 0.6f, c.y - s * 1.15f, c.x + s * 0.55f, c.y - s * 0.45f)
                cubicTo(c.x + s * 0.5f, c.y - s * 0.05f, c.x, c.y - s * 0.05f, c.x, c.y + s * 0.35f)
            }
            drawPath(q, Color(0xFF8E7CC3), style = Stroke(width = s * 0.34f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(Color(0xFF8E7CC3), s * 0.2f, Offset(c.x, c.y + s * 0.85f))
        }
    }
    if ("anger" in fx) { // a cute cross vein, pulsing
        val s = g.bw * 0.085f * (1f + 0.12f * abs(sin(t * 6f)))
        val c = Offset(g.cx + g.bw * 0.34f, g.top + g.bh * 0.1f)
        for (k in 0 until 4) {
            val ang = PI_F / 4f + k * PI_F / 2f
            // four little strokes bowing toward a gap in the middle: the anime "anger vein"
            val o = c + Offset(cos(ang) * s * 0.95f, sin(ang) * s * 0.95f)
            drawArc(Color(0xFFFF4D6D), (ang * 180f / PI_F) + 140f, 80f, false, Offset(o.x - s * 0.62f, o.y - s * 0.62f), Size(s * 1.24f, s * 1.24f),
                style = Stroke(width = s * 0.2f, cap = StrokeCap.Round))
        }
    }
    if ("dots" in fx) { // a thought bubble filling with "…"
        val c = spot + Offset(-g.bw * 0.02f, 0f)
        val w = g.bw * 0.22f
        drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(c.x - w / 2, c.y - w * 0.28f), Size(w, w * 0.56f), CornerRadius(w * 0.28f, w * 0.28f))
        drawCircle(Color.White.copy(alpha = 0.92f), w * 0.07f, Offset(c.x - w * 0.42f, c.y + w * 0.38f))
        val n = ((t * 2f) % 4f).toInt()
        for (i in 0 until 3) drawCircle(Ink.copy(alpha = if (i < n) 0.8f else 0.18f), w * 0.06f, Offset(c.x - w * 0.24f + i * w * 0.24f, c.y))
    }
    if ("idea" in fx) { // a glowing lightbulb
        val c = Offset(g.cx + g.bw * 0.05f, g.top - g.bh * 0.42f + bob)
        val r = g.bw * 0.07f
        drawCircle(brush = glow(c, r * 2.6f, Gold, 0.5f), radius = r * 2.6f, center = c)
        ball(c, r, r, Color(0xFFFFE066), light = 0.7f, dark = 0.2f)
        drawRoundRect(Color(0xFFB0A8B9), Offset(c.x - r * 0.45f, c.y + r * 0.8f), Size(r * 0.9f, r * 0.5f), CornerRadius(r * 0.15f, r * 0.15f))
        for (k in -1..1) {
            val ang = -PI_F / 2 + k * 0.7f
            drawLine(Gold, c + Offset(cos(ang), sin(ang)) * (r * 1.4f), c + Offset(cos(ang), sin(ang)) * (r * 1.9f), r * 0.22f, StrokeCap.Round)
        }
    }
    if ("flowers" in fx) for (i in 0 until 3) { // little blossoms drifting up: total contentment
        val p = (t * 0.25f + i / 3f) % 1f
        val c = Offset(g.cx + (i - 1) * g.bw * 0.5f + sin(t + i) * g.bw * 0.04f, g.top + g.bh * 0.25f - p * g.bh * 0.6f)
        val r = g.bw * 0.03f
        val a = (1f - p) * 0.9f
        for (k in 0 until 5) {
            val ang = k * 2 * PI_F / 5 + t * 0.6f
            drawCircle(Color(0xFFFFB3C6).copy(alpha = a), r * 0.6f, c + Offset(cos(ang), sin(ang)) * r * 0.7f)
        }
        drawCircle(Color(0xFFFFE066).copy(alpha = a), r * 0.45f, c)
    }
    if ("shine" in fx) { // a twinkle by the ear
        val k = (sin(t * 5f) + 1f) / 2f
        val c = Offset(g.left - g.bw * 0.02f, g.top + g.bh * 0.05f)
        val r = g.bw * 0.05f * (0.6f + k * 0.5f)
        drawCircle(brush = glow(c, r * 2f, Gold, 0.4f * k), radius = r * 2f, center = c)
        drawPath(star(c.x, c.y, r, 4, 0.28f), Color(0xFFFFF1B8))
    }
    if ("puff" in fx) drawPuff(Offset(g.cx + g.bw * 0.25f, g.ground - g.bh * 0.02f), g.bw * 0.05f, (t * 0.8f) % 1f)
}
