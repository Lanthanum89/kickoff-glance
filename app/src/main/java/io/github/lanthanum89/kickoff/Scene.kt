package io.github.lanthanum89.kickoff

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// The picture: a pitch, a goal and a ball. Drawn on a plain canvas, so the screen, the widget and the tests share it.
// Nothing here is a real club's: the kits are plain colours with plain names.

data class Kit(val name: String, val shirt: Int, val trim: Int)

val KITS = listOf(
    Kit("Red", 0xFFD93A3A.toInt(), 0xFFFFFFFF.toInt()),
    Kit("Blue", 0xFF2F6FDE.toInt(), 0xFFFFFFFF.toInt()),
    Kit("Yellow", 0xFFFFD23F.toInt(), 0xFF1F7A3A.toInt()),
    Kit("Green", 0xFF2E9E4F.toInt(), 0xFFFFE066.toInt()),
    Kit("Orange", 0xFFFF8A1F.toInt(), 0xFF1B1B1B.toInt()),
    Kit("Purple", 0xFF7B4BD6.toInt(), 0xFFFFD23F.toInt()),
    Kit("Sky", 0xFF7CCBF5.toInt(), 0xFF1C2F52.toInt()),
    Kit("Black", 0xFF2B2B2B.toInt(), 0xFFFFFFFF.toInt()),
)

enum class Ball(val title: String) { CLASSIC("Classic"), STAR("Star"), STRIPES("Stripes") }

private const val INK = 0xFF1B1B1B.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

/** The colours of the sky, top and bottom. It is the sky that changes with the state: the pitch stays a pitch. */
fun sky(play: Play, night: Boolean): Pair<Int, Int> = when (play) {
    Play.VERY_LOW -> if (night) 0xFF5E1A10.toInt() to 0xFF8A2A18.toInt() else 0xFFE8502B.toInt() to 0xFFF58A5C.toInt()
    Play.TIME_OUT, Play.VERY_HIGH -> if (night) 0xFF4A3508.toInt() to 0xFF6B4E10.toInt() else 0xFFFFB627.toInt() to 0xFFFFD98A.toInt()
    Play.NO_BALL -> if (night) 0xFF1B1F27.toInt() to 0xFF2A303B.toInt() else 0xFFAEB6C2.toInt() to 0xFFD5DAE1.toInt()
    else -> if (night) 0xFF0E1B33.toInt() to 0xFF1C2F52.toInt() else 0xFF6EC3FA.toInt() to 0xFFC8E9FF.toInt()
}

/** Black or white, whichever reads better on this colour. */
fun inkOn(color: Int): Int {
    fun lin(c: Int) = (c / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
    val l = 0.2126 * lin(Color.red(color)) + 0.7152 * lin(Color.green(color)) + 0.0722 * lin(Color.blue(color))
    return if (l > 0.3) INK else WHITE
}

private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
private fun line(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color; style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
}

/** Which way the ball is going, across and down, each from -1 to 1. Null when it is steady or not known. */
private fun heading(a: Arrow?): Pair<Float, Float>? = when (a) {
    Arrow.UP_FAST, Arrow.UP -> 0f to -1f
    Arrow.UP_SLOW -> 0.7f to -0.7f
    Arrow.DOWN_SLOW -> 0.7f to 0.7f
    Arrow.DOWN, Arrow.DOWN_FAST -> 0f to 1f
    else -> null
}

/**
 * The whole picture. spin turns the ball, from 0 to 1 for one full turn, so the screen can roll it.
 * The ball is on the centre spot when in range or low, up in the air when high, and gone when there is no reading.
 */
fun drawScene(c: Canvas, w: Float, h: Float, play: Play, arrow: Arrow?, kit: Kit, ball: Ball, night: Boolean, spin: Float = 0f) {
    val unit = min(w, h)
    val horizon = h * 0.5f
    val lost = play == Play.NO_BALL
    val stopped = play == Play.TIME_OUT || play == Play.VERY_LOW

    // Sky
    val (top, bottom) = sky(play, night)
    c.drawRect(0f, 0f, w, horizon, Paint().apply { shader = LinearGradient(0f, 0f, 0f, horizon, top, bottom, Shader.TileMode.CLAMP) })
    if (night) {
        val star = fill(0xCCFFFFFF.toInt())
        for (i in 0 until 14) c.drawCircle(w * ((i * 0.618f + 0.07f) % 1f), horizon * (0.08f + (i * 0.377f) % 0.7f), unit * (0.004f + (i % 3) * 0.002f), star)
        c.drawCircle(w * 0.84f, horizon * 0.24f, unit * 0.07f, fill(0xFFF4F1DE.toInt()))
        c.drawCircle(w * 0.84f - unit * 0.03f, horizon * 0.24f - unit * 0.015f, unit * 0.06f, fill(top))
    } else if (!lost) {
        c.drawCircle(w * 0.84f, horizon * 0.24f, unit * 0.08f, fill(0xFFFFE066.toInt()))
        if (!stopped) { // the whistle has the sky to itself
            cloud(c, w * 0.2f, horizon * 0.3f, unit * 0.06f)
            cloud(c, w * 0.62f, horizon * 0.16f, unit * 0.045f)
        }
    } else {
        cloud(c, w * 0.25f, horizon * 0.3f, unit * 0.07f)
        cloud(c, w * 0.7f, horizon * 0.22f, unit * 0.06f)
    }

    // Pitch, in mown stripes that get deeper towards the front
    val grass = when {
        lost && night -> intArrayOf(0xFF27352B.toInt(), 0xFF222F26.toInt())
        lost -> intArrayOf(0xFF7E9A82.toInt(), 0xFF738E77.toInt())
        night -> intArrayOf(0xFF1F5A2A.toInt(), 0xFF1A4D24.toInt())
        else -> intArrayOf(0xFF4CAF50.toInt(), 0xFF419E46.toInt())
    }
    var y = horizon
    var stripe = (h - horizon) * 0.07f
    var i = 0
    while (y < h) {
        c.drawRect(0f, y, w, min(h, y + stripe), fill(grass[i % 2]))
        y += stripe
        stripe *= 1.35f
        i++
    }
    val chalk = line(if (night || lost) 0xAAFFFFFF.toInt() else 0xDDFFFFFF.toInt(), unit * 0.012f)
    val spotY = horizon + (h - horizon) * 0.58f
    c.drawLine(0f, spotY, w, spotY, chalk)
    c.drawOval(RectF(w * 0.5f - unit * 0.34f, spotY - unit * 0.12f, w * 0.5f + unit * 0.34f, spotY + unit * 0.12f), chalk)

    // Goal on the far line, with corner flags in the kit's colours
    val goalW = min(w * 0.56f, unit * 0.9f)
    val goalH = min(horizon * 0.34f, goalW * 0.42f)
    val gl = w * 0.5f - goalW / 2
    val net = line(if (night) 0x55FFFFFF else 0x88FFFFFF.toInt(), unit * 0.004f)
    for (k in 1 until 10) c.drawLine(gl + goalW * k / 10, horizon - goalH, gl + goalW * k / 10, horizon, net)
    for (k in 1 until 4) c.drawLine(gl, horizon - goalH * k / 4, gl + goalW, horizon - goalH * k / 4, net)
    val post = line(WHITE, unit * 0.022f)
    c.drawLine(gl, horizon, gl, horizon - goalH, post)
    c.drawLine(gl, horizon - goalH, gl + goalW, horizon - goalH, post)
    c.drawLine(gl + goalW, horizon - goalH, gl + goalW, horizon, post)
    c.drawLine(0f, horizon, w, horizon, chalk)
    for (x in listOf(w * 0.06f, w * 0.94f)) {
        val poleTop = horizon - unit * 0.16f
        c.drawLine(x, horizon, x, poleTop, line(WHITE, unit * 0.01f))
        val dir = if (x < w / 2) 1 else -1
        val flag = Path().apply {
            moveTo(x, poleTop); lineTo(x + dir * unit * 0.08f, poleTop + unit * 0.03f); lineTo(x, poleTop + unit * 0.06f); close()
        }
        c.drawPath(flag, fill(kit.shirt))
        c.drawPath(flag, line(kit.trim, unit * 0.006f))
    }

    // Play stopped: a whistle in the sky. Bigger, with more noise, when it can't wait.
    if (play == Play.TIME_OUT) whistle(c, w * 0.42f, horizon * 0.3f, unit * 0.11f, 2)
    if (play == Play.VERY_LOW) whistle(c, w * 0.42f, horizon * 0.32f, unit * 0.15f, 3)

    if (lost) return

    // The ball
    val r = unit * 0.115f
    val go = if (play == Play.WARMING_UP) null else heading(arrow)
    val ground = spotY - r * 0.9f
    val cy = when (play) {
        Play.HIGH -> horizon * 0.62f
        Play.VERY_HIGH -> horizon * 0.36f
        else -> ground - (if (go != null && go.second < 0) r * 1.5f else 0f) // lifts off the grass as it starts to climb
    }
    val cx = w * 0.5f
    val lift = ((ground - cy) / (ground - horizon * 0.36f)).coerceIn(0f, 1f)
    val shade = r * (1f - 0.45f * lift)
    c.drawOval(RectF(cx - shade, spotY - shade * 0.22f, cx + shade, spotY + shade * 0.22f), fill(0x40000000))

    if (go != null) {
        // Where it has just been, fading out behind it
        val fast = arrow == Arrow.UP_FAST || arrow == Arrow.DOWN_FAST
        val n = if (fast) 3 else 2
        for (k in n downTo 1) {
            c.drawCircle(cx - go.first * r * 1.05f * k, cy - go.second * r * 1.05f * k, r * (1f - 0.16f * k), fill(Color.argb(110 - 30 * k, 255, 255, 255)))
        }
    } else if (arrow == Arrow.FLAT && play != Play.WARMING_UP && !stopped) {
        // Rolling along. Not while play is stopped: then the ball stays still on its spot.
        val dash = line(0xCCFFFFFF.toInt(), unit * 0.014f)
        for (k in 0 until 3) {
            val yy = cy - r * 0.5f + r * 0.5f * k
            c.drawLine(cx - r * 2.3f + r * 0.2f * k, yy, cx - r * 1.45f, yy, dash)
        }
    }
    ball(c, cx, cy, r, ball, spin)
}

/** How wide the arrow beside the number is, as a share of its height: a fast rise or drop has two. */
fun arrowWidth(a: Arrow): Float = if (a == Arrow.UP_FAST || a == Arrow.DOWN_FAST) 1.9f else 1f

/**
 * The arrow that sits beside the number, the same way the grown-ups' arrow points: straight across when steady,
 * sloping for a gentle change, straight up or down for a fast one, and doubled for a very fast one.
 * It fills a box h high and h times [arrowWidth] wide.
 */
fun drawArrow(c: Canvas, w: Float, h: Float, arrow: Arrow, ink: Int) {
    val go = heading(arrow) ?: (1f to 0f)
    val s = h * 0.42f
    val angle = Math.toDegrees(Math.atan2(go.second.toDouble(), go.first.toDouble())).toFloat()
    val shape = Path().apply {
        moveTo(s, 0f); lineTo(0f, -s * 0.85f); lineTo(0f, -s * 0.35f); lineTo(-s, -s * 0.35f)
        lineTo(-s, s * 0.35f); lineTo(0f, s * 0.35f); lineTo(0f, s * 0.85f); close()
    }
    val paint = fill(ink).apply { pathEffect = android.graphics.CornerPathEffect(s * 0.12f) }
    val centres = if (arrowWidth(arrow) > 1f) listOf(h * 0.5f, w - h * 0.5f) else listOf(w * 0.5f)
    for (x in centres) {
        c.save()
        c.translate(x, h * 0.5f)
        c.rotate(angle)
        c.drawPath(shape, paint)
        c.restore()
    }
}

private fun cloud(c: Canvas, x: Float, y: Float, s: Float) {
    val p = fill(0xE6FFFFFF.toInt())
    c.drawCircle(x, y, s, p)
    c.drawCircle(x + s * 1.1f, y + s * 0.15f, s * 0.8f, p)
    c.drawCircle(x - s * 1.1f, y + s * 0.2f, s * 0.7f, p)
    c.drawRoundRect(RectF(x - s * 1.8f, y + s * 0.1f, x + s * 1.9f, y + s * 0.95f), s * 0.5f, s * 0.5f, p)
}

private fun whistle(c: Canvas, x: Float, y: Float, s: Float, rays: Int) {
    val yellow = fill(0xFFFFD23F.toInt())
    val edge = line(INK, s * 0.12f)
    val mouth = RectF(x - s * 0.2f, y - s * 0.75f, x + s * 1.7f, y - s * 0.1f)
    c.drawRoundRect(mouth, s * 0.12f, s * 0.12f, yellow)
    c.drawRoundRect(mouth, s * 0.12f, s * 0.12f, edge)
    c.drawCircle(x, y, s * 0.8f, yellow)
    c.drawCircle(x, y, s * 0.8f, edge)
    c.drawCircle(x, y, s * 0.3f, fill(INK))
    c.drawCircle(x - s * 0.75f, y - s * 0.75f, s * 0.22f, line(INK, s * 0.1f)) // the ring for its cord
    // Noise coming out of the far side
    val loud = line(WHITE, s * 0.14f)
    for (k in 1..rays) {
        val rr = s * (1.2f + 0.45f * k)
        c.drawArc(RectF(x - rr, y - rr, x + rr, y + rr), 150f, 60f, false, loud)
    }
}

private fun ball(c: Canvas, cx: Float, cy: Float, r: Float, kind: Ball, spin: Float) {
    c.save()
    c.clipPath(Path().apply { addCircle(cx, cy, r, Path.Direction.CW) })
    c.rotate(spin * 360f, cx, cy)
    when (kind) {
        Ball.CLASSIC -> {
            c.drawCircle(cx, cy, r, fill(WHITE))
            val dark = fill(INK)
            c.drawPath(polygon(cx, cy, r * 0.36f, 5, -90f), dark)
            for (k in 0 until 5) {
                val a = (-90 + 72 * k) * PI / 180
                val px = cx + (r * 1.02f) * cos(a).toFloat()
                val py = cy + (r * 1.02f) * sin(a).toFloat()
                c.drawPath(polygon(px, py, r * 0.36f, 5, -90f + 72 * k + 180), dark)
                c.drawLine(cx + r * 0.36f * cos(a).toFloat(), cy + r * 0.36f * sin(a).toFloat(), cx + r * 0.7f * cos(a).toFloat(), cy + r * 0.7f * sin(a).toFloat(), line(INK, r * 0.06f))
            }
        }
        Ball.STAR -> {
            c.drawCircle(cx, cy, r, fill(0xFFFFD23F.toInt()))
            c.drawPath(star(cx, cy, r * 0.62f), fill(0xFF2F6FDE.toInt()))
        }
        Ball.STRIPES -> {
            c.drawCircle(cx, cy, r, fill(0xFFFF8A1F.toInt()))
            val band = line(WHITE, r * 0.22f)
            c.drawArc(RectF(cx - r * 1.6f, cy - r * 1.3f, cx + r * 0.2f, cy + r * 1.3f), -60f, 120f, false, band)
            c.drawArc(RectF(cx - r * 0.2f, cy - r * 1.3f, cx + r * 1.6f, cy + r * 1.3f), 120f, 120f, false, band)
        }
    }
    c.restore()
    c.drawCircle(cx, cy, r, line(INK, r * 0.09f))
}

private fun polygon(cx: Float, cy: Float, r: Float, sides: Int, startDeg: Float) = Path().apply {
    for (k in 0 until sides) {
        val a = (startDeg + 360f / sides * k) * PI / 180
        val x = cx + r * cos(a).toFloat()
        val y = cy + r * sin(a).toFloat()
        if (k == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun star(cx: Float, cy: Float, r: Float) = Path().apply {
    for (k in 0 until 10) {
        val a = (-90 + 36 * k) * PI / 180
        val rr = if (k % 2 == 0) r else r * 0.42f
        val x = cx + rr * cos(a).toFloat()
        val y = cy + rr * sin(a).toFloat()
        if (k == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * The levels line: low, in range and high, with a marker where the reading is and the two numbers where the parts meet.
 * It names where the number sits and nothing else. No part is called good or bad, and nothing is counted or kept.
 * at is from levelAt, or null to leave the marker off. sp is how many pixels one sp of text is.
 */
fun drawLevels(c: Canvas, w: Float, h: Float, at: Float?, band: Band, ink: Int, sp: Float, face: android.graphics.Typeface?) {
    val r = h * 0.11f
    val pad = r * 1.6f
    val left = pad
    val right = w - pad
    val mid = h * 0.5f
    fun x(f: Float) = left + (right - left) * f
    val veryLow = levelAt(VERY_LOW_MGDL, band)
    val parts = listOf(
        0f to 0xFFE8502B.toInt(), veryLow to 0xFFFFB627.toInt(), LINE_LOW_END to 0xFF4CAF50.toInt(),
        LINE_HIGH_START to 0xFFFFD98A.toInt(), LINE_VERY_HIGH_START to 0xFFFFB627.toInt(), 1f to 0,
    )
    c.save()
    c.clipPath(Path().apply { addRoundRect(RectF(left, mid - r, right, mid + r), r, r, Path.Direction.CW) })
    for (i in 0 until parts.size - 1) c.drawRect(x(parts[i].first), mid - r, x(parts[i + 1].first), mid + r, fill(parts[i].second))
    c.restore()

    val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 15 * sp; textAlign = Paint.Align.CENTER; typeface = face }
    val figures = Paint(words).apply { textSize = 13 * sp; alpha = 190 }
    c.drawText("Low", x(LINE_LOW_END / 2), h - 2 * sp, words)
    c.drawText("In range", x((LINE_LOW_END + LINE_HIGH_START) / 2), h - 2 * sp, words)
    c.drawText("High", x((LINE_HIGH_START + 1f) / 2), h - 2 * sp, words)
    for ((f, g) in listOf(LINE_LOW_END to HYPO_MGDL, LINE_HIGH_START to band.high.coerceIn(HYPO_MGDL + 1, VERY_HIGH_MGDL - 1))) {
        c.drawLine(x(f), mid - r * 1.5f, x(f), mid + r * 1.5f, line(ink, 1.5f * sp))
        c.drawText(mmol(g), x(f), mid - r * 1.5f - 4 * sp, figures)
    }
    if (at != null) {
        c.drawCircle(x(at), mid, r * 1.7f, fill(WHITE))
        // Always dark on white, so it shows on the dark card too
        c.drawCircle(x(at), mid, r * 1.7f, line(INK, 3f * sp))
        c.drawCircle(x(at), mid, r * 0.55f, fill(INK))
    }
}

/** A football shirt in the kit's colours, for the button that changes it. */
fun drawShirt(c: Canvas, cx: Float, cy: Float, s: Float, kit: Kit) {
    val body = Path().apply {
        moveTo(cx - s * 0.32f, cy - s * 0.5f)
        lineTo(cx - s * 0.62f, cy - s * 0.34f); lineTo(cx - s * 0.5f, cy - s * 0.02f); lineTo(cx - s * 0.36f, cy - s * 0.1f)
        lineTo(cx - s * 0.36f, cy + s * 0.5f); lineTo(cx + s * 0.36f, cy + s * 0.5f); lineTo(cx + s * 0.36f, cy - s * 0.1f)
        lineTo(cx + s * 0.5f, cy - s * 0.02f); lineTo(cx + s * 0.62f, cy - s * 0.34f); lineTo(cx + s * 0.32f, cy - s * 0.5f)
        quadTo(cx, cy - s * 0.28f, cx - s * 0.32f, cy - s * 0.5f)
        close()
    }
    c.drawPath(body, fill(kit.shirt))
    c.save()
    c.clipPath(body)
    c.drawRect(cx - s * 0.08f, cy - s * 0.5f, cx + s * 0.08f, cy + s * 0.5f, fill(kit.trim))
    c.restore()
    c.drawPath(body, line(INK, s * 0.06f))
}

/** Just the ball, for the button that changes it and for the app's notification. */
fun drawBall(c: Canvas, cx: Float, cy: Float, r: Float, kind: Ball) = ball(c, cx, cy, r, kind, 0f)

fun bitmap(w: Int, h: Int, draw: (Canvas) -> Unit): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
