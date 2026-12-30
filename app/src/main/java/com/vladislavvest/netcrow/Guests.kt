package com.vladislavvest.netcrow

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Кто выглядывает на дневном и ночном фоне, если его коснуться. Всё в точках картинки фона, время в секундах от касания. */
internal class Guests {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()

    private fun ease(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    /** Плавно появился, побыл, плавно ушёл. */
    private fun stay(age: Float, a: Float = .1f, b: Float = Spot.VISIT) = ease((age - a) / .45f) * ease((b - age) / .45f)
    private fun Int.fade(k: Float) = (this and 0xFFFFFF) or (((this ushr 24) * k.coerceIn(0f, 1f)).toInt() shl 24)
    private fun Canvas.dot(x: Float, y: Float, r: Float, color: Int) { p.color = color; drawCircle(x, y, r, p) }
    private fun Canvas.oval(x: Float, y: Float, rx: Float, ry: Float, color: Int) { p.color = color; drawOval(x - rx, y - ry, x + rx, y + ry, p) }
    private fun Canvas.arc(x: Float, y: Float, rx: Float, ry: Float, from: Float, sweep: Float, w: Float, color: Int) {
        line.color = color; line.strokeWidth = w; drawArc(x - rx, y - ry, x + rx, y + ry, from, sweep, false, line)
    }
    private inline fun Canvas.at(x: Float, y: Float, sx: Float = 1f, sy: Float = sx, turn: Float = 0f, f: () -> Unit) {
        val n = save(); translate(x, y); if (turn != 0f) rotate(turn); scale(sx, sy); f(); restoreToCount(n)
    }
    /** Глаз-точка с бликом, shut = закрыт. */
    private fun Canvas.eye(x: Float, y: Float, r: Float, shut: Boolean) {
        if (shut) arc(x, y - r * .3f, r, r * .8f, 20f, 140f, r * .5f, INK) else { dot(x, y, r, INK); dot(x + r * .35f, y - r * .35f, r * .35f, WHITE) }
    }
    private fun blink(age: Float) = age in 1.3f..1.45f || age in 2.4f..2.55f

    /** Месяц открывает глаз, подмигивает и снова засыпает. */
    fun moon(c: Canvas, age: Float) {
        val k = stay(age, 0f)
        val open = age in .8f..1.5f || age in 1.8f..2.4f
        c.at(829f, 122f) {
            if (open) { c.dot(0f, 0f, 4.6f, 0xFF5A3A1E.toInt().fade(k)); c.dot(1.4f, -1.6f, 1.5f, WHITE.fade(k)) }
            else c.arc(0f, -2f, 5.5f, 4.5f, 20f, 140f, 2.4f, 0xFF5A3A1E.toInt().fade(k))
            c.oval(5f, 11f, 4.5f, 3f, 0x99E8845A.toInt().fade(k))
            c.arc(-4f, 17f, 6f, 6f, 10f, 120f, 2.4f, 0xFF5A3A1E.toInt().fade(k))
        }
        // «з-з-з» всплывают от сонного месяца
        for (i in 0 until 3) {
            val v = (age - .3f - i * .55f) / 1.9f
            if (v !in 0f..1f) continue
            val s = 7f + 9 * v
            c.at(745f - 46 * v + 6 * sin(v * 6), 128f - 62 * v, turn = -10f) {
                path.reset(); path.moveTo(-s / 2, -s / 2); path.lineTo(s / 2, -s / 2); path.lineTo(-s / 2, s / 2); path.lineTo(s / 2, s / 2)
                line.color = 0xFFFBE3AE.toInt().fade(minOf(1f, v / .15f, (1 - v) / .35f)); line.strokeWidth = 2.8f; c.drawPath(path, line)
            }
        }
    }

    /** В домике гаснет и загорается свет, и в окно выглядывает кот. */
    fun window(c: Canvas, age: Float) {
        val dark = ease((age - .1f) / .15f) * ease((.85f - age) / .15f)
        val n = c.save()
        path.reset(); path.addArc(733f, 1402f, 779f, 1448f, 180f, 180f); path.lineTo(779f, 1449f); path.lineTo(733f, 1449f); path.close()
        c.clipPath(path)
        c.drawColor(0xE61A1C2C.toInt().fade(dark))
        val up = ease((age - 1f) / .5f) * ease((Spot.VISIT - age) / .45f)
        if (up > 0) c.at(756f + 3 * sin(age * 2.2f), 1470f - 32 * up) {
            c.oval(0f, 22f, 17f, 20f, CAT)
            for (e in intArrayOf(-1, 1)) { path.reset(); path.moveTo(e * 15f, -4f); path.lineTo(e * 13f, -20f); path.lineTo(e * 3f, -11f); path.close(); p.color = CAT; c.drawPath(path, p) }
            c.oval(0f, 0f, 16f, 13f, CAT)
            for (e in intArrayOf(-1, 1)) if (blink(age)) c.arc(e * 6.5f, -2f, 3f, 2f, 20f, 140f, 1.6f, 0xFFF6D86A.toInt()) else { c.oval(e * 6.5f, -1f, 3.8f, 4f, 0xFFF6D86A.toInt()); c.oval(e * 6.5f, -1f, 1.3f, 3.2f, INK) }
            c.dot(0f, 4.5f, 1.6f, 0xFFE79A9A.toInt())
        }
        c.restoreToCount(n)
        // переплёт окна остаётся впереди
        if (up > 0 || dark > 0) { line.color = 0xFF6E3F1C.toInt(); line.strokeWidth = 3.4f; c.drawLine(756f, 1403f, 756f, 1449f, line); c.drawLine(734f, 1427f, 778f, 1427f, line) }
    }

    private fun heart(s: Float) {
        path.reset(); path.moveTo(0f, s * .9f)
        path.cubicTo(-s * 1.5f, -s * .15f, -s * .75f, -s * 1.15f, 0f, -s * .4f); path.cubicTo(s * .75f, -s * 1.15f, s * 1.5f, -s * .15f, 0f, s * .9f); path.close()
    }

    /** Дымок из трубы сердечками. */
    fun smoke(c: Canvas, s: Spot, age: Float) {
        for (k in 0 until 4) {
            val v = (age - k * .55f) / 1.9f
            if (v !in 0f..1f) continue
            c.at(s.doorX + 20 * sin(v * 5 + k * 1.3f), s.doorY - 8 - 165 * v, turn = 12 * sin(v * 5 + k)) {
                heart(9 + 15 * ease(v * 1.4f)); p.color = 0xFFE9DDF0.toInt().fade(.75f * minOf(1f, v / .15f, (1 - v) / .5f)); c.drawPath(path, p)
            }
        }
    }

    /** Из ёлки выглядывает сова, крутит головой и моргает. */
    fun owl(c: Canvas, s: Spot, age: Float) {
        val k = stay(age)
        if (k <= 0) return
        val hoot = if (age in .9f..1.2f || age in 1.35f..1.8f) .06f * sin(age * 26) else 0f
        c.at(s.doorX, s.doorY + 14 * (1 - k), k * (1 + hoot), k * (1 - hoot)) {
            c.oval(0f, 12f, 25f, 31f, 0xFF7A5636.toInt())
            c.oval(0f, 20f, 16f, 20f, 0xFFD9B88A.toInt())
            for (r in 0 until 3) for (x in -1..1) c.arc(x * 8f + (r % 2) * 3f, 14f + r * 7, 3.4f, 3f, 10f, 160f, 1.8f, 0xFF8E6A45.toInt())
            for (e in intArrayOf(-1, 1)) c.at(e * 23f, 14f, turn = e * -12f) { c.oval(0f, 0f, 7f, 20f, 0xFF5E4128.toInt()) }
            c.at(5 * sin(age * 1.9f), -12f, turn = 13 * sin(age * 1.9f)) {
                for (e in intArrayOf(-1, 1)) { path.reset(); path.moveTo(e * 22f, -4f); path.lineTo(e * 20f, -25f); path.lineTo(e * 6f, -14f); path.close(); p.color = 0xFF5E4128.toInt(); c.drawPath(path, p) }
                c.oval(0f, 0f, 25f, 19f, 0xFF7A5636.toInt())
                for (e in intArrayOf(-1, 1)) {
                    c.dot(e * 10f, 0f, 11f, 0xFFF1DDB8.toInt())
                    if (blink(age)) c.arc(e * 10f, -2f, 6f, 4f, 20f, 140f, 2.4f, INK) else { c.dot(e * 10f, 0f, 7.6f, 0xFFF4B73A.toInt()); c.dot(e * 10f, 0f, 4.6f, INK); c.dot(e * 10f + 1.7f, -1.8f, 1.6f, WHITE) }
                }
                path.reset(); path.moveTo(-3.6f, 5f); path.lineTo(3.6f, 5f); path.lineTo(0f, 12f); path.close(); p.color = 0xFFE08A32.toInt(); c.drawPath(path, p)
            }
        }
    }

    /** Солнце улыбается и подмигивает. */
    fun sun(c: Canvas, age: Float) {
        val k = stay(age, 0f)
        c.at(772f, 146f, turn = 5 * sin(age * 3) * k) {
            val brown = 0xFF8A5316.toInt()
            for (e in intArrayOf(-1, 1)) {
                if (e == 1 && age in 1.5f..2f) c.arc(13f, -6f, 6f, 5f, 200f, 140f, 3f, brown.fade(k)) else { c.oval(e * 13f, -7f, 4.2f, 5.6f, brown.fade(k)); c.dot(e * 13f + 1.4f, -9f, 1.6f, WHITE.fade(k)) }
                c.oval(e * 22f, 6f, 6.5f, 4.2f, 0x99F08A5A.toInt().fade(k))
            }
            c.arc(0f, 3f, 12f, 11f, 15f, 150f, 3.2f, brown.fade(k))
        }
    }

    /** Из облака падают капли, и под ним вырастает маленькая радуга. */
    fun rain(c: Canvas, s: Spot, age: Float) {
        for (i in 0 until 9) {
            val v = (age - .1f - ORDER[i] * .13f) / .75f
            if (v !in 0f..1f) continue
            val x = s.doorX + (i - 4) * 17f; val y = s.doorY + 105 * v * v
            path.reset(); path.moveTo(x, y - 11); path.cubicTo(x + 2, y - 4, x + 5.5f, y - 1, x + 5.5f, y + 2.5f); path.cubicTo(x + 5.5f, y + 10, x - 5.5f, y + 10, x - 5.5f, y + 2.5f); path.cubicTo(x - 5.5f, y - 1, x - 2, y - 4, x, y - 11); path.close()
            p.color = 0xF04F9BDC.toInt().fade(minOf(1f, v / .15f, (1 - v) / .25f)); c.drawPath(path, p)
        }
        val grow = ease((age - 1.1f) / .8f); val k = grow * ease((Spot.VISIT - age) / .7f)
        if (k > 0) for ((i, color) in RAINBOW.withIndex()) (92f - i * 7.5f).let { r -> c.arc(s.doorX, s.doorY + 118, r, r, 180f, 180f * grow, 7.8f, color.fade(k * .85f)) }
    }

    /** Из ромашки вылетает бабочка, порхает и садится обратно. */
    fun butterfly(c: Canvas, s: Spot, age: Float) {
        val u = ease(age / Spot.VISIT) * 2 * PI.toFloat()
        val x = s.doorX - 75 * sin(u) - 26 * sin(2 * u); val y = s.doorY - 90 * (1 - cos(u)) + 7 * sin(age * 9)
        val r = 24f * ease(age / .3f) * ease((Spot.VISIT - age) / .3f)
        val open = .3f + .7f * abs(sin(age * 9))
        c.at(x, y, r, turn = -16 * cos(u)) {
            for (e in floatArrayOf(-open, open)) c.at(0f, 0f, e, 1f) {
                c.oval(.6f, -.45f, .56f, .58f, 0xFF7E6BC9.toInt()); c.oval(.62f, -.45f, .34f, .36f, 0xFFB9A8F0.toInt())
                c.oval(.45f, .4f, .4f, .42f, 0xFFF08BB0.toInt()); c.dot(.47f, .42f, .16f, 0xFFFFE1A6.toInt())
            }
            p.color = 0xFF4A3020.toInt(); c.drawRoundRect(-.09f, -.6f, .09f, .7f, .09f, .09f, p)
            line.color = 0xFF4A3020.toInt(); line.strokeWidth = .05f; c.drawLine(0f, -.55f, -.24f, -.95f, line); c.drawLine(0f, -.55f, .24f, -.95f, line)
        }
    }

    /** Из травы поднимается ёжик с земляникой на иголках, водит носом и прячется. */
    fun hedgehog(c: Canvas, s: Spot, age: Float) {
        val up = ease((age - .15f) / .55f) * ease((Spot.VISIT - age) / .5f)
        if (up <= 0) return
        val n = c.save()
        c.clipRect(s.doorX - 90, s.doorY - 120, s.doorX + 90, s.doorY)
        c.at(s.doorX, s.doorY - 17 + 78 * (1 - up) + 1.5f * sin(age * 7), 1.05f) {
            // иголки двумя рядами
            for ((ring, color) in intArrayOf(0xFF4B3426.toInt(), 0xFF6D4C35.toInt()).withIndex()) {
                path.reset(); val a0 = 178f; val a1 = 372f; val m = 13
                for (i in 0..m * 2) {
                    val a = Math.toRadians((a0 + (a1 - a0) * i / (m * 2)).toDouble()); val r = (if (i % 2 == 0) 44f else 56f) - ring * 9
                    val x = 6 + (r * 1.04f * cos(a)).toFloat(); val y = -8 + (r * sin(a)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.lineTo(54f - ring * 9, 20f); path.lineTo(-42f + ring * 9, 20f); path.close(); p.color = color; c.drawPath(path, p)
            }
            // мордочка
            c.oval(-14f, -8f, 27f, 23f, 0xFFF0CFA2.toInt()); c.oval(-31f, 0f, 15f, 10f, 0xFFF0CFA2.toInt())
            c.dot(8f, -27f, 8f, 0xFF6D4C35.toInt()); c.dot(8f, -26f, 4.6f, 0xFFE3AE86.toInt())
            c.dot(-45f + 1.5f * sin(age * 12), -2f, 5.2f, INK); c.dot(-46.5f, -3.8f, 1.5f, WHITE)
            c.eye(-22f, -13f, 4.4f, blink(age)); c.eye(-3f, -13f, 4.4f, blink(age))
            c.oval(-8f, -2f, 5f, 3.2f, 0x88E8845A.toInt()); c.arc(-25f, 4f, 8f, 5f, 20f, 130f, 2.2f, 0xFF6B3E22.toInt())
            // земляника на спине
            c.at(30f, -49f, turn = 14f) {
                path.reset(); path.moveTo(0f, 16f); path.cubicTo(-16f, 4f, -13f, -10f, 0f, -8f); path.cubicTo(13f, -10f, 16f, 4f, 0f, 16f); path.close(); p.color = 0xFFD93A26.toInt(); c.drawPath(path, p)
                for ((x, y) in listOf(-5f to -1f, 4f to -2f, 0f to 5f)) c.oval(x, y, 1f, 1.6f, 0xFFF8D27A.toInt())
                for (a in -1..1) c.at(0f, -8f, turn = a * 48f) { c.oval(0f, -4f, 2.6f, 5.5f, 0xFF5C8A2A.toInt()) }
            }
        }
        c.restoreToCount(n)
        // травинки впереди, чтобы ёжик выглядывал из травы
        for (i in -8..8) {
            val h = (11 + 13 * abs(sin(i * 2.3f))) * minOf(1f, up * 1.6f); val x = s.doorX + i * 9.5f; val lean = 7 * sin(i * 1.7f) + 1.5f * sin(age * 3 + i)
            val low = s.doorY + 12 + 8 * abs(sin(i * 1.3f))
            path.reset(); path.moveTo(x, low); path.quadTo(x - 6, s.doorY - h * .3f, x + lean, s.doorY - h); path.quadTo(x + 6, s.doorY - h * .2f, x, low); path.close()
            p.color = GRASS[abs(i) % 3].fade(minOf(1f, up * 2)); c.drawPath(path, p)
        }
    }

    /** Кузнечик: прыг, прыг, прыг, и пропал в траве. */
    fun hopper(c: Canvas, s: Spot, age: Float) {
        val hop = (age / 1.1f); val i = hop.toInt()
        if (i > 2) return
        val u = ((hop - i) / .62f).coerceAtMost(1f)
        val x = s.doorX + (i + ease(u)) * 82 - 120; val y = s.doorY - 105 * 4 * u * (1 - u) * (1 - .15f * i)
        val fly = u in .02f..0.98f
        val k = ease(age / .2f) * ease((3.3f - age) / .3f)
        c.at(x, y, 1.15f * k, turn = if (fly) -26 + 52 * u else 0f) {
            val dark = 0xFF3F7A22.toInt(); val body = 0xFF7DBB3A.toInt()
            line.color = dark; line.strokeWidth = 4.4f
            path.reset(); path.moveTo(-2f, 2f); if (fly) { path.lineTo(-22f, 7f); path.lineTo(-40f, 14f) } else { path.lineTo(-17f, -20f); path.lineTo(-27f, 13f) }; c.drawPath(path, line)
            line.strokeWidth = 2.6f; c.drawLine(9f, 5f, if (fly) 3f else 7f, 13f, line); c.drawLine(17f, 5f, if (fly) 12f else 18f, 13f, line)
            c.oval(0f, 0f, 25f, 8.5f, body); c.oval(-7f, -3.5f, 19f, 5f, 0xFFA6D65C.toInt())
            c.dot(24f, -5f, 10f, body); c.eye(27f, -7f, 3.8f, false); c.arc(28f, -1f, 5f, 3.6f, 20f, 120f, 1.8f, dark)
            line.color = dark; line.strokeWidth = 1.8f; c.drawLine(24f, -14f, 34f, -28f, line); c.drawLine(21f, -14f, 26f, -30f, line)
        }
    }

    private companion object {
        const val INK = 0xFF20160F.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val CAT = 0xFF2A2230.toInt()
        val GRASS = intArrayOf(0xFF7F8416.toInt(), 0xFF9C9A22.toInt(), 0xFF666E10.toInt())
        val ORDER = intArrayOf(4, 1, 7, 2, 6, 0, 5, 8, 3)
        val RAINBOW = intArrayOf(0xFFEF6A5A.toInt(), 0xFFF6A94A.toInt(), 0xFFF8DE67.toInt(), 0xFF82C66A.toInt(), 0xFF62AEE6.toInt(), 0xFF9A82D6.toInt())
    }
}
