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
    fun hedgehog(c: Canvas, s: Spot, age: Float, leaf: Boolean = false) {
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
            if (leaf) { c.at(26f, -56f, turn = 58f) { leaf(c, 19f, 0xFFF0A02E.toInt()) }; c.at(4f, -54f, turn = -38f) { leaf(c, 14f, 0xFFD9582A.toInt()) } }
            // земляника на спине
            else c.at(30f, -49f, turn = 14f) {
                path.reset(); path.moveTo(0f, 16f); path.cubicTo(-16f, 4f, -13f, -10f, 0f, -8f); path.cubicTo(13f, -10f, 16f, 4f, 0f, 16f); path.close(); p.color = 0xFFD93A26.toInt(); c.drawPath(path, p)
                for ((x, y) in listOf(-5f to -1f, 4f to -2f, 0f to 5f)) c.oval(x, y, 1f, 1.6f, 0xFFF8D27A.toInt())
                for (a in -1..1) c.at(0f, -8f, turn = a * 48f) { c.oval(0f, -4f, 2.6f, 5.5f, 0xFF5C8A2A.toInt()) }
            }
        }
        c.restoreToCount(n)
        blades(c, s.doorX, s.doorY, up, age, 8, if (leaf) AUTUMN else GRASS)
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

    /** Поднимается из-за края на высоте ground и прячется обратно. */
    private inline fun Canvas.rise(x: Float, ground: Float, tall: Float, up: Float, s: Float, f: () -> Unit) {
        val n = save(); clipRect(x - 130, ground - tall * 1.6f, x + 130, ground)
        translate(x, ground + tall * (1 - up)); scale(s, s); f(); restoreToCount(n)
    }
    private fun up(age: Float) = ease((age - .1f) / .5f) * ease((Spot.VISIT - age) / .5f)

    /** Травинки впереди, чтобы гость выглядывал из травы. */
    private fun blades(c: Canvas, x0: Float, ground: Float, up: Float, age: Float, n: Int, colors: IntArray) {
        for (i in -n..n) {
            val h = (11 + 13 * abs(sin(i * 2.3f))) * minOf(1f, up * 1.6f); val x = x0 + i * 9.5f; val lean = 7 * sin(i * 1.7f) + 1.5f * sin(age * 3 + i)
            val low = ground + 12 + 8 * abs(sin(i * 1.3f))
            path.reset(); path.moveTo(x, low); path.quadTo(x - 6, ground - h * .3f, x + lean, ground - h); path.quadTo(x + 6, ground - h * .2f, x, low); path.close()
            p.color = colors[abs(i) % 3].fade(minOf(1f, up * 2)); c.drawPath(path, p)
        }
    }

    /** Зима: из сугроба выглядывает заяц и шевелит ушами. */
    fun hare(c: Canvas, s: Spot, age: Float) {
        val u = up(age); if (u <= 0) return
        c.rise(s.doorX, s.doorY, 125f, u, 1f) {
            val fur = WHITE; val shade = 0xFFCDBBD0.toInt()
            for (e in intArrayOf(-1, 1)) c.at(e * 12f, -78f, turn = e * 9 + 9 * sin(age * 6 + e) * (if (age in 1.2f..2.4f) 1f else .25f)) {
                c.oval(0f, -24f, 11.5f, 31f, shade); c.oval(0f, -24f, 9.5f, 29f, fur); c.oval(0f, -22f, 4.8f, 20f, 0xFFF3B3BE.toInt())
            }
            c.oval(0f, -4f, 38f, 34f, shade); c.oval(0f, -4f, 36f, 32f, fur)
            c.oval(0f, -56f, 33f, 29f, shade); c.oval(0f, -56f, 31f, 27f, fur)
            for (e in intArrayOf(-1, 1)) { c.eye(e * 12f, -60f, 4.6f, blink(age)); c.oval(e * 20f, -49f, 6f, 4f, 0x88F08FA0.toInt()); c.oval(e * 13f, -13f, 9f, 11f, shade); c.oval(e * 13f, -14f, 7.5f, 9.5f, fur) }
            c.oval(0f, -51f, 4f, 3f, 0xFFE98A9C.toInt()); c.arc(-4f, -48f, 4f, 4f, 10f, 160f, 1.8f, 0xFF8A6A70.toInt()); c.arc(4f, -48f, 4f, 4f, 10f, 160f, 1.8f, 0xFF8A6A70.toInt())
        }
        c.oval(s.doorX, s.doorY + 3, 62f * minOf(1f, u * 2), 11f * minOf(1f, u * 2), SNOW)
    }

    /** Зима: снеговик вырастает, приподнимает ведёрко и машет. */
    fun snowman(c: Canvas, s: Spot, age: Float) {
        val u = up(age); if (u <= 0) return
        c.rise(s.doorX, s.doorY, 165f, u, 1f) {
            val shade = 0xFFCDBBD0.toInt(); val stick = 0xFF7A5238.toInt()
            line.color = stick; line.strokeWidth = 4.4f
            c.drawLine(-28f, -62f, -58f, -78f, line); c.drawLine(-50f, -74f, -56f, -88f, line)
            c.at(28f, -62f, turn = if (age in 1f..2.7f) -18 + 22 * sin(age * 9) else 0f) { line.color = stick; line.strokeWidth = 4.4f; c.drawLine(0f, 0f, 30f, -20f, line); c.drawLine(22f, -15f, 24f, -29f, line) }
            c.dot(0f, -22f, 42f, shade); c.dot(-1f, -24f, 40f, WHITE); c.dot(0f, -69f, 32f, shade); c.dot(-1f, -70f, 30f, WHITE)
            for (y in floatArrayOf(-62f, -45f, -28f)) c.dot(0f, y, 3f, 0xFF4A3A44.toInt())
            c.dot(0f, -108f, 26f, shade); c.dot(-1f, -109f, 24f, WHITE)
            p.color = 0xFFD8493C.toInt(); c.drawRoundRect(-24f, -91f, 24f, -80f, 5f, 5f, p); c.at(14f, -84f, turn = -8 + 4 * sin(age * 4)) { c.drawRoundRect(-6f, 0f, 6f, 28f, 4f, 4f, p) }
            for (e in intArrayOf(-1, 1)) { c.eye(e * 8f, -114f, 3.4f, blink(age)); c.oval(e * 15f, -104f, 4.4f, 3f, 0x88F08FA0.toInt()) }
            path.reset(); path.moveTo(-2f, -110f); path.lineTo(-24f, -103f); path.lineTo(-1f, -103f); path.close(); p.color = 0xFFF0893A.toInt(); c.drawPath(path, p)
            c.arc(1f, -102f, 9f, 6f, 25f, 130f, 2.2f, 0xFF4A3A44.toInt())
            val hat = if (age in 1f..2.2f) sin((age - 1f) / 1.2f * PI.toFloat()) else 0f
            c.at(3f, -128f - 20 * hat, turn = 8 + 14 * hat) { path.reset(); path.moveTo(-19f, 2f); path.lineTo(19f, 2f); path.lineTo(13f, -26f); path.lineTo(-13f, -26f); path.close(); p.color = 0xFF5B7FA8.toInt(); c.drawPath(path, p); p.color = 0xFF46658A.toInt(); c.drawRoundRect(-21f, -2f, 21f, 4f, 3f, 3f, p) }
        }
        c.oval(s.doorX, s.doorY + 3, 66f * minOf(1f, u * 2), 11f * minOf(1f, u * 2), SNOW)
    }

    /** Зима: снегирь прилетает на веточку, кланяется и улетает. */
    fun bullfinch(c: Canvas, s: Spot, age: Float) {
        val a = ease(age / .9f); val b = ease((age - 2.7f) / .85f)
        val x = s.doorX + 210 * (1 - a) - 230 * b; val y = s.doorY - 150 * (1 - a) - 170 * b
        val fly = age < .85f || age > 2.7f
        val nod = if (age in 1.2f..2.4f) 13 * abs(sin((age - 1.2f) * 5.2f)) else 0f
        c.at(x, y, 1.1f * ease(age / .2f) * ease((3.55f - age) / .2f), turn = -nod) {
            val grey = 0xFF77808F.toInt(); val dark = 0xFF2B2A33.toInt()
            if (!fly) { line.color = 0xFF6B4A35.toInt(); line.strokeWidth = 2.6f; c.drawLine(-3f, 0f, -4f, 7f, line); c.drawLine(6f, 0f, 6f, 7f, line) }
            path.reset(); path.moveTo(18f, -20f); path.lineTo(48f, -4f); path.lineTo(40f, 5f); path.lineTo(12f, -6f); path.close(); p.color = dark; c.drawPath(path, p)
            c.oval(2f, -20f, 25f, 21f, grey); c.oval(-7f, -16f, 19f, 18f, 0xFFE5533F.toInt())
            c.at(9f, -24f, 1f, if (fly) sin(age * 30) else 1f, 18f) { c.oval(7f, if (fly) -13f else 5f, 16f, if (fly) 17f else 9f, 0xFF555D6C.toInt()) }
            c.dot(-10f, -39f, 14f, 0xFFE5533F.toInt()); path.reset(); path.addArc(-25f, -55f, 5f, -25f, 165f, 215f); path.close(); p.color = dark; c.drawPath(path, p)
            path.reset(); path.moveTo(-22f, -42f); path.lineTo(-32f, -36f); path.lineTo(-22f, -33f); path.close(); p.color = 0xFF3A3842.toInt(); c.drawPath(path, p)
            c.dot(-14f, -41f, 3.4f, WHITE); c.dot(-14.4f, -41f, 2.3f, INK)
        }
    }

    /** Зима: из облака опускается большая снежинка. */
    fun flake(c: Canvas, s: Spot, age: Float) {
        val v = age / Spot.VISIT; val k = ease(age / .5f) * ease((Spot.VISIT - age) / .8f)
        c.at(s.doorX + 38 * sin(age * 1.8f), s.doorY + 230 * v, .8f + .4f * k, turn = age * 42) {
            line.color = WHITE.fade(.95f * k); line.strokeWidth = 4f
            for (i in 0 until 6) c.at(0f, 0f, turn = i * 60f) { c.drawLine(0f, 0f, 0f, -40f, line); for (e in intArrayOf(-1, 1)) { c.drawLine(0f, -14f, e * 8f, -21f, line); c.drawLine(0f, -26f, e * 10f, -35f, line) } }
        }
    }

    /** Весна: лягушка запрыгивает на камень, надувает щёки и прыгает обратно. */
    fun frog(c: Canvas, s: Spot, age: Float) {
        val a = (age / .55f).coerceIn(0f, 1f); val b = ((age - 2.9f) / .55f).coerceIn(0f, 1f)
        val far = (1 - a) + b; val air = 4 * far * (1 - far)
        val k = ease(age / .15f) * ease((3.5f - age) / .15f); if (k <= 0) return
        val croak = if (age in 1f..2.4f) abs(sin((age - 1f) * 4.5f)) else 0f
        c.at(s.doorX - 120 * far, s.doorY + 45 * far - 75 * air, k, k * (1 + .12f * air)) {
            val g = 0xFF6FA83A.toInt(); val d = 0xFF4E8228.toInt()
            for (e in intArrayOf(-1, 1)) { c.oval(e * 27f, -12f + 8 * air, 14f, 15f, d); c.oval(e * 30f, -1f + 14 * air, 15f, 4.5f, d) }
            c.oval(0f, -19f, 29f, 21f, g); c.oval(0f, -12f, 19f + 3 * croak, 13f + 3 * croak, 0xFFE4E8A4.toInt())
            for (e in intArrayOf(-1, 1)) { c.oval(e * 12f, -1f + 6 * air, 9f, 4f, g); c.dot(e * 15f, -40f, 10.5f, g); c.dot(e * 15f, -41f, 7.6f, WHITE)
                if (blink(age)) c.dot(e * 15f, -41f, 8f, d) else { c.dot(e * 15f, -40f, 4.6f, INK); c.dot(e * 15f + 1.6f, -42f, 1.6f, WHITE) }
                c.oval(e * 21f, -24f, 5f + 3 * croak, 3.4f + 3 * croak, 0x99F2A06A.toInt()) }
            c.arc(0f, -29f, 14f, 7f, 15f, 150f, 2.4f, 0xFF37601B.toInt())
        }
    }

    /** Весна: из ручья выпрыгивает рыбка, по воде идут круги. */
    fun fish(c: Canvas, s: Spot, age: Float) {
        fun ring(x: Float, t0: Float) { for (i in 0..1) { val v = (age - t0 - i * .22f) / 1.1f; if (v in 0f..1f) c.arc(x, s.doorY, 14 + 52 * v, 5 + 15 * v, 0f, 360f, 3f, 0xE6FFF6DC.toInt().fade(1 - v)) } }
        for (j in 0..1) {
            val t0 = .15f + j * 1.35f; val dir = if (j == 0) 1f else -1f
            ring(s.doorX - 60 * dir, t0); ring(s.doorX + 60 * dir, t0 + .9f)
            val u = (age - t0) / .95f
            if (u !in 0f..1f) continue
            val n = c.save(); c.clipRect(s.doorX - 150, s.doorY - 220, s.doorX + 150, s.doorY + 2)
            c.at(s.doorX - 60 * dir + 120 * dir * u, s.doorY + 22 - 135 * 4 * u * (1 - u), dir * 1.15f, 1.15f, 0f) {
                c.at(0f, 0f, turn = -58 + 116 * u) {
                    val o = 0xFFF08A3C.toInt(); val d = 0xFFD9652A.toInt(); val w = 7 * sin(age * 28)
                    path.reset(); path.moveTo(-20f, 0f); path.lineTo(-42f, -14f + w); path.lineTo(-36f, w); path.lineTo(-42f, 14f + w); path.close(); p.color = d; c.drawPath(path, p)
                    path.reset(); path.moveTo(-8f, -11f); path.quadTo(0f, -26f, 12f, -11f); path.close(); c.drawPath(path, p)
                    c.oval(0f, 0f, 27f, 14f, o); c.oval(3f, 5f, 18f, 7f, 0xFFFBD59A.toInt()); c.arc(6f, 0f, 6f, 9f, 110f, 140f, 2f, d)
                    c.dot(16f, -3.5f, 4.6f, WHITE); c.dot(17f, -3.5f, 2.8f, INK); c.oval(-3f, 3f, 7f, 4f, d)
                }
            }
            c.restoreToCount(n)
        }
    }

    /** Весной с ветки сыплются лепестки, осенью кружатся листья. */
    fun shower(c: Canvas, s: Spot, age: Float, leaf: Boolean) {
        for (i in 0 until 11) {
            val v = (age - (i * 7 % 11) * .09f) / 2.6f
            if (v !in 0f..1f) continue
            val k = minOf(1f, v / .1f, (1 - v) / .3f)
            c.at(s.doorX + (i - 5) * 25f + 34 * sin(v * 7 + i), s.doorY + (i * 5 % 4) * 14 + (330 + i * 13) * v, 1f, .45f + .55f * abs(sin(age * 3.4f + i)), age * (60 + i * 7) * (if (i % 2 == 0) 1 else -1)) {
                if (leaf) leaf(c, 15f + i % 3 * 3, FALL[i % 4].fade(k)) else { c.oval(0f, 0f, 9f, 12f, 0xFFF7B9C6.toInt().fade(k)); c.oval(0f, 4f, 4.5f, 6f, 0xFFFFE4E8.toInt().fade(k)) }
            }
        }
    }
    private fun leaf(c: Canvas, r: Float, color: Int) {
        path.reset(); path.moveTo(0f, -r * 1.25f); path.cubicTo(r * .95f, -r * .7f, r * .85f, r * .5f, 0f, r); path.cubicTo(-r * .85f, r * .5f, -r * .95f, -r * .7f, 0f, -r * 1.25f); path.close()
        p.color = color; c.drawPath(path, p); line.color = 0xFF8A4A1A.toInt().fade((color ushr 24) / 255f); line.strokeWidth = r * .11f; c.drawLine(0f, -r * .8f, 0f, r * 1.5f, line)
        for (e in intArrayOf(-1, 1)) { c.drawLine(0f, -r * .1f, e * r * .4f, -r * .45f, line); c.drawLine(0f, r * .45f, e * r * .4f, r * .1f, line) }
    }

    /** Лето: на паутинке спускается гусеница, болтает ножками и поднимается. */
    fun caterpillar(c: Canvas, s: Spot, age: Float) {
        val u = up(age); if (u <= 0) return
        val swing = 7 * sin(age * 2.6f); val y = 135 * u
        c.at(s.doorX, s.doorY, turn = swing) {
            line.color = 0xCCFFF8E4.toInt(); line.strokeWidth = 1.8f; c.drawLine(0f, 0f, 0f, y, line)
            for (i in 5 downTo 1) { val x = 5 * sin(age * 6 + i * .9f); val yy = y + 12 + i * 14; c.dot(x, yy, 11.5f, if (i % 2 == 0) 0xFF8CC63E.toInt() else 0xFFB6DA5A.toInt()); for (e in intArrayOf(-1, 1)) c.dot(x + e * 11, yy + 2, 2.8f, 0xFF4F7A1E.toInt()) }
            line.color = 0xFF4F7A1E.toInt(); line.strokeWidth = 2.4f
            for (e in intArrayOf(-1, 1)) { c.drawLine(e * 7f, y - 6, e * 13f, y - 20, line); c.dot(e * 13f, y - 21, 3.2f, 0xFFE8603C.toInt()) }
            c.dot(0f, y + 7, 17f, 0xFF9CD04A.toInt())
            for (e in intArrayOf(-1, 1)) { c.eye(e * 6.5f, y + 4, 3.8f, blink(age)); c.oval(e * 11f, y + 11, 3.8f, 2.6f, 0x99F0805A.toInt()) }
            c.arc(0f, y + 9, 5f, 5f, 15f, 150f, 2f, 0xFF3D6114.toInt())
        }
    }

    /** Лето: божья коровка ползёт по пеньку, раскрывает крылья и улетает. */
    fun ladybug(c: Canvas, s: Spot, age: Float) {
        val a = (age / 2.1f).coerceAtMost(1f); val f = ((age - 2.4f) / 1.15f).coerceIn(0f, 1f); val open = ease((age - 2.1f) / .3f)
        val k = ease(age / .25f) * ease((3.55f - age) / .3f)
        c.at(s.doorX + 95 * a + 150 * f * f, s.doorY - 24 * a - 210 * f * f + 2 * sin(age * 16) * (1 - open), 1.25f * k, turn = 72f - 20 * f) {
            for (e in intArrayOf(-1, 1)) for (i in -1..1) { line.color = INK; line.strokeWidth = 2.4f; c.drawLine(e * 12f, i * 8f, e * 20f, i * 9f + 2.5f * sin(age * 20 + i * 2 + e), line) }
            c.dot(0f, -17f, 9f, INK); for (e in intArrayOf(-1, 1)) { c.dot(e * 4.5f, -20f, 2.6f, WHITE); c.dot(e * 4.5f, -20.6f, 1.3f, INK); c.drawLine(e * 3f, -24f, e * 7f, -31f, line) }
            if (open > 0) for (e in intArrayOf(-1, 1)) c.at(e * 4f, -6f, turn = -e * (20 + 35 * open + 14 * sin(age * 50))) { c.oval(0f, 16f, 7f, 21f, 0xAAFFFFFF.toInt().fade(open)) }
            for (e in intArrayOf(-1, 1)) c.at(0f, -12f, turn = -e * 42 * open) {
                path.reset(); path.addArc(-17f, -4f, 17f, 32f, if (e > 0) -90f else 90f, 180f); path.close(); p.color = 0xFFE2412E.toInt(); c.drawPath(path, p)
                c.dot(e * 8f, 7f, 3.2f, INK); c.dot(e * 9.5f, 18f, 3.2f, INK); c.dot(e * 4.5f, 25f, 2.4f, INK)
            }
        }
    }

    /** Лето: в траве ползёт улитка и вытягивает рожки. */
    fun snail(c: Canvas, s: Spot, age: Float) {
        val u = up(age); if (u <= 0) return
        val horn = ease((age - .7f) / .5f) * (1 - .6f * (if (age in 2f..2.3f) sin((age - 2f) / .3f * PI.toFloat()) else 0f))
        c.rise(s.doorX - 20 + 14 * age, s.doorY, 85f, u, 1.1f) {
            val skin = 0xFFEBC48C.toInt(); val dark = 0xFFB98650.toInt()
            for (x in floatArrayOf(-34f, -23f)) { line.color = dark; line.strokeWidth = 3f; c.drawLine(x, -38f, x - 7, -38 - 24 * horn, line); c.eye(x - 7, -40 - 24 * horn, 4.4f, blink(age)) }
            p.color = skin; c.drawRoundRect(-42f, -20f, 48f, 6f, 12f, 12f, p); c.oval(-30f, -26f, 14f, 18f, skin)
            c.arc(-34f, -24f, 6f, 5f, 20f, 130f, 2f, 0xFF7A4E28.toInt()); c.oval(-23f, -23f, 4f, 2.8f, 0x99F0805A.toInt())
            c.dot(12f, -32f, 28f, 0xFFB5663A.toInt()); c.dot(12f, -32f, 23f, 0xFFDB8E52.toInt())
            path.reset(); for (i in 0..40) { val t = i / 40f * 4.4f * PI.toFloat(); val r = 1.4f * t + 1; val x = 12 + r * cos(t); val y = -32 + r * sin(t); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            line.color = 0xFF9A5029.toInt(); line.strokeWidth = 4f; c.drawPath(path, line)
        }
        blades(c, s.doorX, s.doorY, u, age, 8, MEADOW)
    }

    /** Осень: белка выбегает с жёлудем и грызёт его. */
    fun squirrel(c: Canvas, s: Spot, age: Float) {
        val u = up(age); if (u <= 0) return
        val bite = if (age in .9f..2.8f) sin(age * 24) else 0f
        c.rise(s.doorX, s.doorY, 125f, u, 1f) {
            val fur = 0xFFC9632B.toInt(); val dark = 0xFFA34A1E.toInt(); val cream = 0xFFF8DDB4.toInt()
            c.at(20f, -8f, turn = 5 * sin(age * 4)) { path.reset(); path.moveTo(0f, 0f); path.cubicTo(52f, 2f, 58f, -48f, 36f, -66f); path.cubicTo(30f, -96f, -8f, -92f, 0f, -66f); path.cubicTo(18f, -64f, 18f, -36f, 0f, -26f); path.close(); p.color = dark; c.drawPath(path, p)
                line.color = 0xFFE08A4A.toInt(); line.strokeWidth = 6f; path.reset(); path.moveTo(22f, -14f); path.cubicTo(44f, -26f, 34f, -56f, 18f, -72f); c.drawPath(path, line) }
            c.oval(0f, -24f, 25f, 31f, fur); c.oval(-6f, -22f, 15f, 24f, cream); c.oval(6f, -3f, 19f, 7f, dark)
            for (x in floatArrayOf(-20f, 6f)) { path.reset(); path.moveTo(x - 8, -78f); path.lineTo(x + (if (x < 0) -5 else 6), -106f); path.lineTo(x + 9, -80f); path.close(); p.color = dark; c.drawPath(path, p) }
            c.oval(-6f, -68f, 25f, 21f, fur); c.oval(-11f, -59f + bite, 15f, 10f, cream)
            c.eye(-17f, -71f, 4.4f, blink(age)); c.eye(3f, -71f, 4.4f, blink(age)); c.oval(-10f, -64f, 3.6f, 2.7f, INK); c.oval(8f, -61f, 5f, 3.2f, 0x99F08A5A.toInt())
            c.at(-12f, -41f + bite * .8f, turn = -14f) { c.oval(0f, 3f, 9f, 12f, 0xFFD69A3E.toInt()); c.oval(3f, 1f, 2.4f, 6f, 0xFFF2C877.toInt()); path.reset(); path.addArc(-11f, -14f, 11f, 4f, 180f, 180f); path.close(); p.color = 0xFF7A4E28.toInt(); c.drawPath(path, p); line.color = 0xFF7A4E28.toInt(); line.strokeWidth = 3f; c.drawLine(0f, -14f, 1f, -19f, line) }
            for (e in intArrayOf(-1, 1)) c.at(-12f + e * 11f, -33f, turn = e * 24f) { c.oval(0f, 0f, 6f, 9f, fur) }
        }
        blades(c, s.doorX, s.doorY, u, age, 7, AUTUMN)
    }

    /** Осень: из-за пенька выглядывает мышка с листиком вместо зонтика. */
    fun mouse(c: Canvas, s: Spot, age: Float) {
        val u = up(age); if (u <= 0) return
        c.rise(s.doorX, s.doorY, 120f, u, .95f) {
            val g = 0xFFA99A92.toInt(); val d = 0xFF85756E.toInt()
            line.color = 0xFFE3A79E.toInt(); line.strokeWidth = 4f; path.reset(); path.moveTo(18f, -6f); path.cubicTo(52f, -2f, 44f, -34f, 58f + 4 * sin(age * 5), -30f); c.drawPath(path, line)
            c.at(-30f, -20f, turn = -6 + 6 * sin(age * 3)) { c.at(0f, -72f, 1.5f, .95f, 90f) { leaf(c, 22f, 0xFFF0A02E.toInt()) }; line.color = 0xFF8A4A1A.toInt(); line.strokeWidth = 3f; c.drawLine(0f, -66f, 0f, 6f, line) }
            c.oval(0f, -18f, 23f, 25f, g); c.oval(0f, -13f, 13f, 17f, 0xFFEADDD2.toInt()); c.at(-20f, -22f, turn = 50f) { c.oval(0f, 0f, 5f, 12f, g) }
            for (e in intArrayOf(-1, 1)) { c.dot(e * 19f, -67f, 14f, d); c.dot(e * 19f, -66f, 9.5f, 0xFFF0B7AE.toInt()) }
            c.oval(0f, -51f, 23f, 19f, g)
            for (e in intArrayOf(-1, 1)) { c.eye(e * 9f, -54f, 4f, blink(age)); c.oval(e * 15f, -46f, 4.4f, 3f, 0x99F08A7A.toInt()); line.color = d; line.strokeWidth = 1.4f; c.drawLine(e * 6f, -43f, e * 27f, -46f, line); c.drawLine(e * 6f, -42f, e * 26f, -39f, line) }
            c.dot(0f, -45f, 3.6f, 0xFFE27B7B.toInt()); c.arc(0f, -42f, 4.5f, 4f, 15f, 150f, 1.8f, 0xFF5E4A44.toInt())
        }
        blades(c, s.doorX, s.doorY, u, age, 6, AUTUMN)
    }

    private companion object {
        const val INK = 0xFF20160F.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val CAT = 0xFF2A2230.toInt()
        val GRASS = intArrayOf(0xFF7F8416.toInt(), 0xFF9C9A22.toInt(), 0xFF666E10.toInt())
        val ORDER = intArrayOf(4, 1, 7, 2, 6, 0, 5, 8, 3)
        val MEADOW = intArrayOf(0xFF74801A.toInt(), 0xFF949A26.toInt(), 0xFF5E6A12.toInt())
        val AUTUMN = intArrayOf(0xFF5F5A18.toInt(), 0xFF7C6F1E.toInt(), 0xFF4A4A14.toInt())
        val FALL = intArrayOf(0xFFF0A02E.toInt(), 0xFFD9582A.toInt(), 0xFFF3C24A.toInt(), 0xFFC97A2A.toInt())
        const val SNOW = 0xFFEAD0C6.toInt()
        val RAINBOW = intArrayOf(0xFFEF6A5A.toInt(), 0xFFF6A94A.toInt(), 0xFFF8DE67.toInt(), 0xFF82C66A.toInt(), 0xFF62AEE6.toInt(), 0xFF9A82D6.toInt())
    }
}
