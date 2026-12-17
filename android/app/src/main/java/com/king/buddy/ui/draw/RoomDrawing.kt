package com.king.buddy.ui.draw

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.king.buddy.core.home.Room
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * The bunny's room, drawn behind it on the home stage. Soft and low-contrast on purpose so
 * the bunny and the text in front stay the stars. The window shows the real sky: the time of
 * day (sun or moon moving across) and your weather. At night the room dims and the fairy
 * lights and lamp glow.
 *
 * [col] is the share of the width the bunny's own area takes (the rest holds its name and
 * speech bubble); furniture stays mostly inside that area.
 */
data class RoomLook(
    val wall: Color,
    val hour: Int,
    val minute: Int,
    val weather: String?,
    val items: Set<String>,
    val col: Float = 0.66f,
)

private const val PI_R = PI.toFloat()
private val Wood = Color(0xFFE9C9A8)
private val WoodDark = Color(0xFFC99F7A)
private val Card = Color(0xFFE2B98C)
private val Curtain = Color(0xFFF7B6C8)

private fun mix(a: Color, b: Color, k: Float) = lerp(a, b, k.coerceIn(0f, 1f))

private fun softGlow(c: Offset, r: Float, color: Color, alpha: Float): Brush =
    Brush.radialGradient(0f to color.copy(alpha = alpha), 1f to color.copy(alpha = 0f), center = c, radius = max(r, 0.5f))

fun DrawScope.drawRoom(r: RoomLook, t: Float) {
    if (size.minDimension < 8f) return
    val w = size.width
    val h = size.height
    val bw = w * r.col
    val floorY = h * 0.74f
    val light = Room.daylight(r.hour, r.minute)
    val phase = Room.skyPhase(r.hour, r.minute)

    // wall, with a faint polka-dot paper
    drawRect(brush = Brush.verticalGradient(0f to mix(r.wall, Color.White, 0.25f), 1f to r.wall, startY = 0f, endY = floorY), size = Size(w, floorY))
    val dot = mix(r.wall, Color(0xFFB0778C), 0.12f)
    var yy = h * 0.05f
    var row = 0
    while (yy < floorY - h * 0.04f) {
        var xx = (if (row % 2 == 0) 0f else w * 0.035f) + w * 0.02f
        while (xx < w) {
            drawCircle(dot, h * 0.006f, Offset(xx, yy))
            xx += w * 0.07f
        }
        yy += h * 0.09f; row++
    }

    // floor: warm wooden boards, lighter toward the back, and a baseboard
    drawRect(brush = Brush.verticalGradient(0f to mix(Wood, Color.White, 0.25f), 1f to WoodDark, startY = floorY, endY = h),
        topLeft = Offset(0f, floorY), size = Size(w, h - floorY))
    for (k in 1..3) {
        val y = floorY + (h - floorY) * (k / 4f) * (k / 4f + 0.3f)
        drawLine(WoodDark.copy(alpha = 0.35f), Offset(0f, y), Offset(w, y), h * 0.003f)
    }
    drawRect(Color.White.copy(alpha = 0.85f), Offset(0f, floorY - h * 0.018f), Size(w, h * 0.022f))

    // sunlight through the window onto the floor (daytime only)
    val win = WindowBox(bw * 0.09f, h * 0.09f, bw * 0.31f, h * 0.36f)
    if (light > 0.05f && r.weather !in setOf("rain", "storm", "fog")) {
        val beam = Path().apply {
            moveTo(win.x, floorY); lineTo(win.x + win.w, floorY)
            lineTo(win.x + win.w * 1.55f, h); lineTo(win.x + win.w * 0.35f, h); close()
        }
        drawPath(beam, Color(0xFFFFF6D8).copy(alpha = 0.32f * light))
    }

    drawWindow(win, r, t, light, phase)
    if ("lights" in r.items) drawFairyLights(w, h, t, light)
    if ("shelf" in r.items) drawShelf(bw * 0.68f, h * 0.24f, bw * 0.27f, h)
    if ("hay" in r.items) drawHayRack(bw * 0.72f, h * 0.48f, bw * 0.2f, h)
    if ("castle" in r.items) drawCastle(bw * 0.02f, floorY + h * 0.13f, bw * 0.2f, h * 0.27f)
    if ("plant" in r.items) drawPlant(bw * 0.9f, floorY + h * 0.16f, h * 0.3f, t)
    if ("lamp" in r.items) drawLamp(w * 0.955f, floorY + h * 0.17f, h, light)
    if ("rug" in r.items) drawRug(bw * 0.5f, h * 0.925f, bw * 0.38f, h * 0.06f)

    // evening and night: the whole room takes the light of the hour
    when (phase) {
        "dusk" -> drawRect(Color(0xFFFF9F68).copy(alpha = 0.10f * (1f - light * 0.5f)), size = size)
        "dawn" -> drawRect(Color(0xFFFFB4C6).copy(alpha = 0.07f), size = size)
    }
    if (light < 1f) {
        drawRect(Color(0xFF1E2A55).copy(alpha = 0.30f * (1f - light)), size = size)
        // light sources stay bright in the dark
        if ("lights" in r.items) drawFairyLights(w, h, t, light, glowOnly = true)
        if ("lamp" in r.items) drawRect(brush = softGlow(Offset(w * 0.955f, h * 0.3f), h * 0.6f, Color(0xFFFFD58A), 0.35f * (1f - light)), size = size)
    }
}

private class WindowBox(val x: Float, val y: Float, val w: Float, val h: Float)

private fun DrawScope.drawWindow(b: WindowBox, r: RoomLook, t: Float, light: Float, phase: String) {
    val weather = r.weather ?: "clear"
    val grey = weather in setOf("cloud", "rain", "drizzle", "storm", "snow", "fog")
    var top = when (phase) { "night" -> Color(0xFF1B2A4A); "dawn" -> Color(0xFFFFB8A8); "dusk" -> Color(0xFFFF9B7A); else -> Color(0xFF8EC9FF) }
    var bottom = when (phase) { "night" -> Color(0xFF3A4E7A); "dawn" -> Color(0xFFC9E4FF); "dusk" -> Color(0xFF7A69A8); else -> Color(0xFFD9EFFF) }
    if (grey) { top = mix(top, Color(0xFF9AA3B5), 0.55f); bottom = mix(bottom, Color(0xFFC4CAD6), 0.55f) }
    val flash = weather == "storm" && (t % 7f) < 0.12f
    val pane = Size(b.w, b.h)
    val radius = CornerRadius(b.w * 0.06f, b.w * 0.06f)
    drawRoundRect(brush = Brush.verticalGradient(0f to top, 1f to bottom, startY = b.y, endY = b.y + b.h), topLeft = Offset(b.x, b.y), size = pane, cornerRadius = radius)
    if (flash) drawRoundRect(Color.White.copy(alpha = 0.6f), Offset(b.x, b.y), pane, radius)

    // sun or moon across the window
    val arc = Room.skyArc(r.hour, r.minute)
    val cx = b.x + b.w * (0.15f + 0.7f * arc)
    val cy = b.y + b.h * (0.62f - 0.4f * sin(arc * PI_R))
    val rr = b.w * 0.1f
    if (weather in setOf("clear", "partly")) {
        if (phase == "night") {
            drawCircle(brush = softGlow(Offset(cx, cy), rr * 2.5f, Color(0xFFFFF4D6), 0.35f), radius = rr * 2.5f, center = Offset(cx, cy))
            drawCircle(Color(0xFFFFF4D6), rr, Offset(cx, cy))
            drawCircle(mix(top, bottom, 0.3f), rr * 0.85f, Offset(cx + rr * 0.45f, cy - rr * 0.25f)) // crescent
            for (i in 0 until 7) {
                val sx = b.x + b.w * ((i * 0.37f + 0.08f) % 1f)
                val sy = b.y + b.h * ((i * 0.23f + 0.06f) % 0.55f)
                val tw = (sin(t * 2.2f + i * 1.7f) + 1f) / 2f
                drawCircle(Color.White.copy(alpha = 0.4f + 0.5f * tw), b.w * 0.012f, Offset(sx, sy))
            }
        } else {
            drawCircle(brush = softGlow(Offset(cx, cy), rr * 3f, Color(0xFFFFE8A3), 0.55f), radius = rr * 3f, center = Offset(cx, cy))
            drawCircle(Color(0xFFFFE07A), rr, Offset(cx, cy))
        }
    }
    // clouds drift by
    val clouds = when (weather) { "clear" -> 0; "partly" -> 2; else -> 3 }
    for (i in 0 until clouds) {
        val drift = ((t * 0.01f + i * 0.37f) % 1.3f) - 0.15f
        val c = Offset(b.x + b.w * drift, b.y + b.h * (0.22f + i * 0.17f))
        val cc = if (grey) Color(0xFFE3E6EE) else Color.White
        for ((ox, rx) in listOf(-0.6f to 0.5f, 0f to 0.7f, 0.65f to 0.5f)) {
            drawCircle(cc.copy(alpha = 0.9f), b.w * 0.06f * (rx + 0.6f), c + Offset(ox * b.w * 0.07f, 0f))
        }
    }
    when (weather) {
        "rain", "drizzle", "storm" -> for (i in 0 until 12) {
            val x = b.x + b.w * ((i * 0.173f + 0.04f) % 1f)
            val p = (t * 1.1f + i * 0.29f) % 1f
            val y = b.y + p * b.h
            drawLine(Color.White.copy(alpha = 0.55f), Offset(x, y), Offset(x - b.w * 0.02f, (y + b.h * 0.08f).coerceAtMost(b.y + b.h)), b.w * 0.008f, StrokeCap.Round)
        }
        "snow" -> for (i in 0 until 14) {
            val p = (t * 0.25f + i * 0.13f) % 1f
            val x = b.x + b.w * ((i * 0.31f + 0.05f + sin(t + i) * 0.02f) % 1f)
            drawCircle(Color.White.copy(alpha = 0.9f), b.w * 0.012f, Offset(x, b.y + p * b.h))
        }
        "fog" -> drawRoundRect(Color.White.copy(alpha = 0.45f), Offset(b.x, b.y), pane, radius)
    }
    // the white wooden frame: a cross in the middle, a deeper sill below
    val frame = b.w * 0.035f
    drawRoundRect(Color.White, Offset(b.x, b.y), pane, radius, style = Stroke(width = frame))
    drawLine(Color.White, Offset(b.x + b.w / 2, b.y), Offset(b.x + b.w / 2, b.y + b.h), frame * 0.8f)
    drawLine(Color.White, Offset(b.x, b.y + b.h * 0.5f), Offset(b.x + b.w, b.y + b.h * 0.5f), frame * 0.8f)
    drawRoundRect(brush = Brush.verticalGradient(0f to Color.White, 1f to Color(0xFFEADCE3), startY = b.y + b.h, endY = b.y + b.h + frame * 2.2f),
        topLeft = Offset(b.x - frame * 1.5f, b.y + b.h - frame * 0.2f), size = Size(b.w + frame * 3f, frame * 2.2f), cornerRadius = CornerRadius(frame, frame))
    // curtains gathered at the sides, with tie-backs
    for (side in listOf(-1f, 1f)) {
        val x0 = if (side < 0) b.x - b.w * 0.08f else b.x + b.w * 1.08f
        val inner = if (side < 0) b.x + b.w * 0.1f else b.x + b.w * 0.9f
        val p = Path().apply {
            moveTo(x0, b.y - b.h * 0.08f)
            lineTo(inner, b.y - b.h * 0.08f)
            quadraticBezierTo(inner - side * b.w * 0.02f, b.y + b.h * 0.42f, x0 + side * b.w * 0.05f, b.y + b.h * 0.55f)
            quadraticBezierTo(x0 + side * b.w * 0.02f, b.y + b.h * 0.85f, x0 + side * b.w * 0.06f, b.y + b.h * 1.08f)
            lineTo(x0, b.y + b.h * 1.08f)
            close()
        }
        drawPath(p, brush = Brush.linearGradient(0f to mix(Curtain, Color.White, 0.35f), 1f to Curtain, start = Offset(x0, 0f), end = Offset(inner, 0f)))
        drawCircle(Color(0xFFE8879F), b.w * 0.025f, Offset(x0 + side * b.w * 0.05f, b.y + b.h * 0.55f))
    }
    drawRoundRect(Color(0xFFD9A1B3), Offset(b.x - b.w * 0.12f, b.y - b.h * 0.11f), Size(b.w * 1.24f, b.h * 0.04f), CornerRadius(b.h * 0.02f, b.h * 0.02f))
}

private fun DrawScope.drawFairyLights(w: Float, h: Float, t: Float, light: Float, glowOnly: Boolean = false) {
    val colors = listOf(Color(0xFFFFD166), Color(0xFFFF8FAB), Color(0xFF9BE7C4), Color(0xFFA0C4FF))
    val sag = h * 0.05f
    fun at(x: Float): Offset {
        val seg = w / 3f
        val local = (x % seg) / seg
        return Offset(x, h * 0.035f + sag * sin(local * PI_R))
    }
    if (!glowOnly) {
        var x = 0f
        val step = w / 60f
        while (x < w) {
            drawLine(Color(0xFF8C7A86).copy(alpha = 0.6f), at(x), at(x + step), h * 0.003f)
            x += step
        }
    }
    val n = 16
    for (i in 0 until n) {
        val p = at(w * (i + 0.5f) / n) + Offset(0f, h * 0.012f)
        val c = colors[i % colors.size]
        val tw = 0.65f + 0.35f * sin(t * 2f + i * 1.3f)
        if (glowOnly) {
            drawCircle(brush = softGlow(p, h * 0.045f, c, 0.55f * tw * (1f - light)), radius = h * 0.045f, center = p)
            drawCircle(c, h * 0.009f, p)
        } else {
            drawCircle(brush = softGlow(p, h * 0.025f, c, 0.35f * tw), radius = h * 0.025f, center = p)
            drawCircle(c, h * 0.009f, p)
        }
    }
}

private fun DrawScope.drawShelf(x: Float, y: Float, w: Float, h: Float) {
    // books leaning on each other, a jar of carrot treats, on a little wooden plank
    val books = listOf(Color(0xFFA0C4FF) to 0.13f, Color(0xFFFFADAD) to 0.16f, Color(0xFFCAFFBF) to 0.12f, Color(0xFFFFD6A5) to 0.14f)
    var bx = x + w * 0.05f
    books.forEachIndexed { i, (c, bh) ->
        val bwid = w * 0.09f
        drawRoundRect(c, Offset(bx, y - h * bh), Size(bwid, h * bh), CornerRadius(bwid * 0.2f, bwid * 0.2f))
        drawLine(Color.White.copy(alpha = 0.6f), Offset(bx + bwid * 0.3f, y - h * bh * 0.8f), Offset(bx + bwid * 0.3f, y - h * bh * 0.2f), bwid * 0.12f)
        bx += bwid * 1.08f
        if (i == 3) bx += w * 0.04f
    }
    // the jar
    val jx = x + w * 0.62f
    val jw = w * 0.22f
    val jh = h * 0.12f
    drawRoundRect(Color.White.copy(alpha = 0.55f), Offset(jx, y - jh), Size(jw, jh), CornerRadius(jw * 0.25f, jw * 0.25f))
    for (k in 0..2) drawSnack("carrot", Offset(jx + jw * (0.3f + k * 0.2f), y - jh * 0.45f), jh * 0.55f)
    drawRoundRect(Color(0xFFF7B6C8), Offset(jx - jw * 0.05f, y - jh - h * 0.015f), Size(jw * 1.1f, h * 0.02f), CornerRadius(h * 0.01f, h * 0.01f))
    drawRoundRect(brush = Brush.verticalGradient(0f to Wood, 1f to WoodDark, startY = y, endY = y + h * 0.02f),
        topLeft = Offset(x, y), size = Size(w, h * 0.02f), cornerRadius = CornerRadius(h * 0.006f, h * 0.006f))
    drawRect(Color(0xFF6E4459).copy(alpha = 0.08f), Offset(x + w * 0.04f, y + h * 0.02f), Size(w * 0.92f, h * 0.012f))
}

private fun DrawScope.drawHayRack(x: Float, y: Float, w: Float, h: Float) {
    // a wooden rack on the wall, stuffed with hay (rabbits nibble hay all day)
    val rh = h * 0.13f
    for (i in 0 until 26) {
        val px = x + w * (0.05f + (i * 0.037f) % 0.9f)
        val tilt = ((i * 7) % 5 - 2) * w * 0.02f
        drawLine(lerp(Color(0xFFE9C46A), Color(0xFFC9A227), (i % 4) / 3f), Offset(px, y + rh * 0.3f), Offset(px + tilt, y - rh * (0.25f + (i % 3) * 0.12f)), h * 0.004f, StrokeCap.Round)
    }
    drawRoundRect(Wood, Offset(x, y), Size(w, rh), CornerRadius(w * 0.05f, w * 0.05f), style = Stroke(width = h * 0.008f))
    for (k in 1..4) drawLine(WoodDark, Offset(x + w * k / 5f, y), Offset(x + w * k / 5f, y + rh), h * 0.006f)
}

private fun DrawScope.drawCastle(x: Float, ground: Float, w: Float, hh: Float) {
    // a cardboard castle: rabbits love to hide in boxes
    val top = ground - hh
    drawRect(brush = Brush.horizontalLight(x, w), topLeft = Offset(x, top + hh * 0.25f), size = Size(w, hh * 0.75f))
    val tw = w * 0.28f
    for (k in 0..1) {
        val tx = if (k == 0) x - tw * 0.1f else x + w - tw * 0.9f
        drawRect(Card, Offset(tx, top), Size(tw, hh))
        for (b in 0..1) drawRect(Card, Offset(tx + b * tw * 0.6f, top - hh * 0.07f), Size(tw * 0.4f, hh * 0.08f))
    }
    // the arched doorway
    val dw = w * 0.32f
    val dx = x + (w - dw) / 2
    drawRoundRect(Color(0xFF7A5A44).copy(alpha = 0.75f), Offset(dx, ground - hh * 0.42f), Size(dw, hh * 0.42f), CornerRadius(dw / 2, dw / 2))
    drawRect(Color(0xFF7A5A44).copy(alpha = 0.75f), Offset(dx, ground - hh * 0.2f), Size(dw, hh * 0.2f))
    // tape and a drawn heart
    drawLine(Color(0xFFF4E3C1), Offset(x + w * 0.1f, top + hh * 0.45f), Offset(x + w * 0.9f, top + hh * 0.45f), hh * 0.03f)
    drawCircle(Color(0xFFFF8FAB), w * 0.03f, Offset(x + w * 0.5f, top + hh * 0.33f))
    drawRect(Color(0xFF6E4459).copy(alpha = 0.12f), Offset(x - tw * 0.1f, ground - hh * 0.03f), Size(w + tw * 0.2f, hh * 0.03f))
}

/** Card colour, a touch lighter on the left (the light comes from the window). */
private fun Brush.Companion.horizontalLight(x: Float, w: Float): Brush =
    linearGradient(0f to mix(Card, Color.White, 0.2f), 1f to mix(Card, Color(0xFFB0778C), 0.15f), start = Offset(x, 0f), end = Offset(x + w, 0f))

private fun DrawScope.drawPlant(cx: Float, ground: Float, hh: Float, t: Float) {
    val potW = hh * 0.36f
    val potH = hh * 0.3f
    val leafColors = listOf(Color(0xFF6CC56C), Color(0xFF4FA35A), Color(0xFF86D98A))
    for (i in 0 until 7) {
        val ang = (-70f + i * 23f + sin(t * 0.8f + i) * 3f) * PI_R / 180f
        val len = hh * (0.5f + (i % 3) * 0.12f)
        val base = Offset(cx, ground - potH)
        val tip = base + Offset(sin(ang) * len, -kotlin.math.cos(ang) * len)
        val mid = base + (tip - base) * 0.5f
        val nrm = Offset(-(tip.y - base.y), tip.x - base.x) * 0.18f
        val leaf = Path().apply {
            moveTo(base.x, base.y)
            quadraticBezierTo(mid.x + nrm.x, mid.y + nrm.y, tip.x, tip.y)
            quadraticBezierTo(mid.x - nrm.x, mid.y - nrm.y, base.x, base.y)
            close()
        }
        drawPath(leaf, leafColors[i % 3])
    }
    val pot = Path().apply {
        moveTo(cx - potW / 2, ground - potH); lineTo(cx + potW / 2, ground - potH)
        lineTo(cx + potW * 0.38f, ground); lineTo(cx - potW * 0.38f, ground); close()
    }
    drawPath(pot, brush = Brush.linearGradient(0f to Color(0xFFFFC2A8), 1f to Color(0xFFE0896B), start = Offset(cx - potW / 2, 0f), end = Offset(cx + potW / 2, 0f)))
    drawRect(Color(0xFFFFD9C7), Offset(cx - potW * 0.52f, ground - potH - potH * 0.08f), Size(potW * 1.04f, potH * 0.16f))
    drawOval(Color(0xFF6E4459).copy(alpha = 0.15f), Offset(cx - potW * 0.5f, ground - potH * 0.08f), Size(potW, potH * 0.18f))
}

private fun DrawScope.drawLamp(cx: Float, ground: Float, h: Float, light: Float) {
    val shadeTop = h * 0.22f
    val on = light < 0.85f
    if (on) drawCircle(brush = softGlow(Offset(cx, shadeTop + h * 0.08f), h * 0.3f, Color(0xFFFFD58A), 0.45f), radius = h * 0.3f, center = Offset(cx, shadeTop + h * 0.08f))
    drawLine(Color(0xFF9C8A96), Offset(cx, shadeTop + h * 0.1f), Offset(cx, ground), h * 0.008f)
    drawOval(Color(0xFF9C8A96), Offset(cx - h * 0.04f, ground - h * 0.012f), Size(h * 0.08f, h * 0.02f))
    val shade = Path().apply {
        moveTo(cx - h * 0.04f, shadeTop); lineTo(cx + h * 0.04f, shadeTop)
        lineTo(cx + h * 0.075f, shadeTop + h * 0.1f); lineTo(cx - h * 0.075f, shadeTop + h * 0.1f); close()
    }
    drawPath(shade, if (on) Color(0xFFFFE6A8) else Color(0xFFFFF1DD))
}

private fun DrawScope.drawRug(cx: Float, cy: Float, rx: Float, ry: Float) {
    drawOval(Color(0xFFF7C8D6), Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
    drawOval(Color(0xFFFFF1F5), Offset(cx - rx * 0.8f, cy - ry * 0.8f), Size(rx * 1.6f, ry * 1.6f), style = Stroke(width = ry * 0.16f))
    drawOval(Color(0xFFF3A9C0), Offset(cx - rx * 0.55f, cy - ry * 0.55f), Size(rx * 1.1f, ry * 1.1f), style = Stroke(width = ry * 0.12f))
}
