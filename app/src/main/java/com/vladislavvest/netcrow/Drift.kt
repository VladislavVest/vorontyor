package com.vladislavvest.netcrow

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Что летает на фоне. Новая тема = картинка bg_*.webp, строка в Look.of, строка здесь и список Spot с местами пасхалок. */
enum class Air(val spots: List<Spot>, val leaves: IntArray, val lights: Boolean = false, val snow: Boolean = false, val flies: Boolean = false, val sun: Boolean = false, val stars: Boolean = false) {
    DAY(Spot.DAY, intArrayOf(), flies = true, sun = true),
    NIGHT(Spot.NIGHT, intArrayOf(), stars = true),
    WINTER(Spot.WINTER, intArrayOf(), snow = true),
    SPRING(Spot.SPRING, intArrayOf(0xE6F9C9CF.toInt(), 0xE6FBE0E0.toInt(), 0xE6F3AEBB.toInt())),
    SUMMER(Spot.SUMMER, intArrayOf(), flies = true),
    FOREST(Spot.FOREST, intArrayOf(0xE6E8A03A.toInt(), 0xE6D8742C.toInt(), 0xE6B9AE3A.toInt(), 0xE6F0C24E.toInt()), lights = true),
}

/** Позади всего: днём лучи и бабочки, ночью мерцают звёзды и светится окно, в зимней теме идёт снег, весной лепестки, летом бабочки, осенью листья и светлячки. Негусто и медленно, чтобы не мешать читать. Грибы, ёлки, цветы и скворечник отзываются на нажатие. */
@SuppressLint("ViewConstructor")
class Drift(context: Context, air: Air, private val back: ImageView) : View(context) {
    private class Bit(r: Random) {
        val x = r.nextFloat(); val y = r.nextFloat(); val size = r.nextFloat(); val phase = r.nextFloat() * 6.28f; val pace = .7f + r.nextFloat() * .6f
    }

    private val snow = air.snow
    private val butterflies = Random(11).let { r -> List(if (air.flies) 4 else 0) { Bit(r) } }
    private val bits = Random(7).let { r -> List(if (snow) 46 else if (air.lights) 15 else 0) { Bit(r) } }
    private val leaves = Random(3).let { r -> List(if (air.leaves.isEmpty()) 0 else 9) { Bit(r) } }
    private val spots = air.spots.onEach { it.start = -100f }
    private val tints = air.leaves
    private val sun = air.sun
    private val guests = Guests()
    private val stars = if (air.stars) STARS else floatArrayOf()
    private val ray = Path().apply { moveTo(0f, 0f); lineTo(1f, -.11f); lineTo(1f, .11f); close() }
    private val warm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(0x00FFF3C0, 0x00FFF3C0, 0x99FFF0B0.toInt(), 0x00FFE9A0), floatArrayOf(0f, .12f, .2f, 1f), Shader.TileMode.CLAMP)
    }
    /** Искры с гриба или снег с ёлки: откуда, куда и когда. */
    private class Crumb(val spot: Spot, val x: Float, val y: Float, val dx: Float, val size: Float, val at: Float, val long: Float)
    private val crumbs = ArrayList<Crumb>()
    private val spare = FloatArray(2)
    private val beak = Path()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val leaf = Path().apply { moveTo(0f, -1f); cubicTo(.62f, -.5f, .6f, .35f, 0f, 1f); cubicTo(-.6f, .35f, -.62f, -.5f, 0f, -1f); close() }
    private val vein = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66502A10; strokeWidth = .09f }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFF2A8.toInt(), 0x88FFD45A.toInt(), 0x00FFC02E), floatArrayOf(0f, .25f, 1f), Shader.TileMode.CLAMP)
    }
    private val next = Runnable { invalidate() }
    private var tapped = -100f
    private val inv = Matrix()
    /** Для снимков в тестах. */
    internal var frozen = -1f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: Canvas) {
        val t = time()
        val d = resources.displayMetrics.density
        (back.drawable as? BitmapDrawable)?.bitmap?.let { pic ->
            val s = c.save()
            c.concat(back.imageMatrix)
            if (sun) rays(c, t)
            if (stars.isNotEmpty()) night(c, t)
            for (s1 in spots) s1.draw(c, pic, t, p)
            for (k in crumbs) crumb(c, k, t)
            for (s1 in spots) (t - s1.start).let { age ->
                if (age in 0f..Spot.VISIT) when (s1.guest) { Spot.Guest.BIRD -> bird(c, s1, age); Spot.Guest.BEE -> bee(c, s1, age); Spot.Guest.COMET -> comet(c, age)
                    Spot.Guest.MOON -> guests.moon(c, age); Spot.Guest.CAT -> guests.window(c, age); Spot.Guest.SMOKE -> guests.smoke(c, s1, age); Spot.Guest.OWL -> guests.owl(c, s1, age)
                    Spot.Guest.SUN -> guests.sun(c, age); Spot.Guest.RAIN -> guests.rain(c, s1, age); Spot.Guest.BUTTERFLY -> guests.butterfly(c, s1, age)
                    Spot.Guest.HEDGEHOG -> guests.hedgehog(c, s1, age); Spot.Guest.HOPPER -> guests.hopper(c, s1, age)
                    Spot.Guest.HARE -> guests.hare(c, s1, age); Spot.Guest.SNOWMAN -> guests.snowman(c, s1, age); Spot.Guest.BULLFINCH -> guests.bullfinch(c, s1, age); Spot.Guest.FLAKE -> guests.flake(c, s1, age)
                    Spot.Guest.FROG -> guests.frog(c, s1, age); Spot.Guest.FISH -> guests.fish(c, s1, age); Spot.Guest.PETALS -> guests.shower(c, s1, age, false)
                    Spot.Guest.CATERPILLAR -> guests.caterpillar(c, s1, age); Spot.Guest.LADYBUG -> guests.ladybug(c, s1, age); Spot.Guest.SNAIL -> guests.snail(c, s1, age)
                    Spot.Guest.SQUIRREL -> guests.squirrel(c, s1, age); Spot.Guest.MOUSE -> guests.mouse(c, s1, age); Spot.Guest.LEAF_HOG -> guests.hedgehog(c, s1, age, true); Spot.Guest.LEAVES -> guests.shower(c, s1, age, true)
                    Spot.Guest.FIREFLIES, null -> {}
                }
            }
            c.restoreToCount(s)
        }
        for (b in leaves) leaf(c, b, t, d)
        for (b in butterflies) butterfly(c, b, t, d)
        for (b in bits) if (snow) flake(c, b, t, d) else firefly(c, b, t, d)
        if (frozen >= 0 || !isShown || !ValueAnimator.areAnimatorsEnabled()) return
        removeCallbacks(next)
        // пока гриб пружинит, рисуем каждый кадр, остальное время ровно через один: так плавно и батарея цела
        if (t - tapped in 0f..4f) postInvalidateOnAnimation() else postOnAnimationDelayed(next, 20)
    }

    private fun time() = if (frozen >= 0) frozen else (SystemClock.uptimeMillis() % 3_600_000) / 1000f

    /** Нажали на фон. true, если попали в гриб или ёлку. */
    fun tap(x: Float, y: Float): Boolean {
        if (!back.imageMatrix.invert(inv)) return false
        val at = floatArrayOf(x, y).also { inv.mapPoints(it) }
        val slack = inv.mapRadius(10 * resources.displayMetrics.density)
        val s = spots.filter { it.hit(at[0], at[1], slack) }.minByOrNull { it.far(at[0], at[1]) } ?: return false
        val t = time()
        // ещё качается: пусть закончит, иначе дёрнется
        if (s.busy(t) || !ValueAnimator.areAnimatorsEnabled()) return true
        s.start = t; tapped = t
        starX = at[0]; starY = at[1]; way = if (at[0] > 330) -1f else 1f
        crumbs.removeAll { t - it.at !in -1f..it.long }
        val r = Random
        repeat(if (snow && !s.still) 26 else if (s.still && s.guest != Spot.Guest.FIREFLIES || s.guest == Spot.Guest.BIRD) 0 else 18) {
            val (cx, cy) = s.from(r.nextFloat(), r.nextFloat())
            crumbs += Crumb(s, cx, cy, r.nextFloat() - .5f, r.nextFloat(), t + r.nextFloat() * if (snow) .5f else .25f, if (snow) 1.6f + r.nextFloat() * .6f else 2f + r.nextFloat() * 1.2f)
        }
        invalidate()
        return true
    }

    /** В точках картинки фона. */
    private fun crumb(c: Canvas, k: Crumb, t: Float) {
        val age = t - k.at
        if (age < 0 || age > k.long) return
        val left = 1 - age / k.long
        val show = minOf(1f, age / .12f, left / .35f)
        if (snow) {
            val y = k.y + 190 * age * age * (.6f + .4f * k.size)
            if (y > k.spot.ground + 6) return
            p.color = 0xFFFFFFFF.toInt(); p.alpha = (235 * show).toInt()
            c.drawCircle(k.x + k.dx * 46 * age, y, 2.2f + 4.2f * k.size, p)
            p.alpha = 255
        } else {
            val up = 1 - left
            val y = k.y - (90 + 110 * k.size) * (1 - (1 - up) * (1 - up))
            glow.alpha = (255 * show).toInt()
            val r = 7f + 9 * k.size
            val s = c.save()
            c.translate(k.x + k.dx * k.spot.size * 1.3f * up + sin(age * 4 + k.size * 6) * 6, y); c.scale(r, r)
            c.drawCircle(0f, 0f, 1f, glow)
            c.restoreToCount(s)
        }
    }

    private companion object {
        /** Где на ночном фоне нарисованы звёзды и какого они размера. */
        val STARS = floatArrayOf(
            274f, 47f, 13f, 154f, 100f, 15f, 112f, 45f, 10f, 54f, 150f, 10f, 90f, 220f, 9f, 502f, 45f, 8f, 571f, 67f, 9f, 606f, 132f, 8f, 331f, 105f, 8f,
            486f, 100f, 8f, 901f, 297f, 10f, 907f, 110f, 8f, 881f, 57f, 8f, 714f, 24f, 8f, 695f, 85f, 7f, 397f, 88f, 7f, 248f, 149f, 7f, 678f, 184f, 6f,
            854f, 217f, 7f, 47f, 30f, 7f, 73f, 76f, 6f, 34f, 337f, 6f, 914f, 200f, 6f, 738f, 225f, 6f, 806f, 261f, 6f, 879f, 380f, 6f,
        )
    }

    private fun ease(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private fun dot(c: Canvas, x: Float, y: Float, r: Float, color: Int) { p.color = color; c.drawCircle(x, y, r, p) }

    /** Птенец высовывается из скворечника, смотрит в одну сторону, в другую, чирикает и прячется. Всё в точках картинки. */
    private fun bird(c: Canvas, s: Spot, age: Float) {
        val out = ease((age - .25f) / .45f) * ease((Spot.VISIT - age) / .45f)
        if (out <= 0f) return
        s.shift(s.doorX, s.doorY, age, spare)
        val side = 1 - 2 * ease((age - 1.4f) / .3f) + 2 * ease((age - 2.4f) / .3f) // вправо, влево, вправо
        val n = c.save()
        c.translate(s.doorX + spare[0], s.doorY + spare[1])
        c.scale(1.25f * out, 1.25f * out)
        val look = side * 4
        dot(c, 0f, 3f, 20.5f, 0xFF3A2718.toInt()) // тонкий тёмный край, как у рисунка
        dot(c, 0f, 3f, 19f, 0xFFF6CF5E.toInt())
        // синица: тёмная шапочка и белые щёки
        p.color = 0xFF34465C.toInt()
        c.drawArc(-19f, -16f, 19f, 22f, 180f, 180f, true, p)
        c.drawOval(-19f, -4f, 19f, 7f, p)
        for (e in intArrayOf(-1, 1)) {
            dot(c, look + e * 9.5f, 5.5f, 7.2f, 0xFFFFF8EA.toInt())
            dot(c, look + e * 8f, 2.6f, 3.3f, 0xFF1F1612.toInt())
            dot(c, look + e * 8f + 1.1f, 1.5f, 1.1f, 0xFFFFFFFF.toInt())
        }
        // чирикает: клювик приоткрывается
        val open = if (age in .9f..1.4f || age in 1.9f..2.4f) 2f * abs(sin(age * 19)) else 0f
        val m = look * 1.4f
        p.color = 0xFF8A4A16.toInt()
        beak.reset(); beak.moveTo(m - 4, 8f); beak.lineTo(m + 4, 8f); beak.lineTo(m + side, 13f + open * 1.6f); beak.close(); c.drawPath(beak, p)
        p.color = 0xFFE8872B.toInt()
        beak.reset(); beak.moveTo(m - 5, 8.5f); beak.lineTo(m, 5f); beak.lineTo(m + 5, 8.5f); beak.lineTo(m + side, 12.5f - open); beak.close(); c.drawPath(beak, p)
        c.restoreToCount(n)
    }

    /** Пчела вылетает из ромашки, делает петлю и возвращается. */
    private fun bee(c: Canvas, s: Spot, age: Float) {
        val u = ease(age / Spot.VISIT) * 2 * PI.toFloat()
        val dir = if (s.doorX < 470) 1f else -1f
        val x = s.doorX + dir * (95 * (1 - cos(u)) + 34 * sin(2 * u))
        val y = s.doorY - 105 * (1 - cos(u)) + 42 * sin(u) + 5 * sin(age * 17)
        // куда летит, туда и смотрит, разворот плавный
        val vx = dir * (95 * sin(u) + 68 * cos(2 * u))
        val size = 1.35f * ease(age / .3f) * ease((Spot.VISIT - age) / .3f)
        val n = c.save()
        c.translate(x, y); c.scale(size * (vx / 40).coerceIn(-1f, 1f).let { if (it in -.25f..0f) -.25f else if (it in 0f..0.25f) .25f else it }, size)
        p.color = 0xB3FFFFFF.toInt()
        val flap = 7 + 5 * sin(age * 90)
        c.drawOval(-9f, -11f - flap, 3f, -5f, p); c.drawOval(-1f, -10f - flap, 10f, -5f, p)
        p.color = 0xFFF2B632.toInt(); c.drawOval(-15f, -9f, 14f, 9f, p)
        p.color = 0xFF3A2718.toInt(); c.drawRoundRect(-8f, -8f, -4f, 8f, 2f, 2f, p); c.drawRoundRect(0f, -8.6f, 4f, 8.6f, 2f, 2f, p)
        dot(c, 9.5f, -2f, 2.1f, 0xFF2B1D14.toInt())
        c.restoreToCount(n)
    }

    /** Как давно коснулись этого гостя, 0..1..0. */
    private fun visit(g: Spot.Guest, t: Float) = spots.firstOrNull { it.guest == g }?.let { t - it.start }?.takeIf { it in 0f..Spot.VISIT }?.let { ease(it / .5f) * ease((Spot.VISIT - it) / 1.2f) } ?: 0f

    private fun halo(c: Canvas, x: Float, y: Float, r: Float, alpha: Float) {
        glow.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        val n = c.save()
        c.translate(x, y); c.scale(r, r); c.drawCircle(0f, 0f, 1f, glow)
        c.restoreToCount(n)
    }

    /** Лучи медленно поворачиваются вокруг нарисованного солнца. Коснулись солнца: разгораются. */
    private fun rays(c: Canvas, t: Float) {
        val more = visit(Spot.Guest.SUN, t)
        for (k in 0 until 12) {
            val n = c.save()
            c.translate(772f, 146f); c.rotate(k * 30f + t * 2)
            val r = (250 + 40 * sin(t * .5f + k * 2.1f)) * (1 + .5f * more)
            c.scale(r, r)
            warm.alpha = ((.42f + .16f * sin(t * .7f + k * 1.7f) + .4f * more) * 255).toInt().coerceIn(0, 255)
            c.drawPath(ray, warm)
            c.restoreToCount(n)
        }
    }

    /** Нарисованные звёзды мерцают вразнобой, окно домика дышит тёплым светом. */
    private fun night(c: Canvas, t: Float) {
        for (i in stars.indices step 3) {
            val k = i / 3
            val v = (.5f + .5f * sin(t * (.9f + .13f * (k % 7)) + k * 2.4f)).let { it * it }
            val x = stars[i]; val y = stars[i + 1]; val r = stars[i + 2]
            halo(c, x, y, r * (1.2f + .8f * v), .1f + .6f * v)
            p.color = 0xFFFFF4CF.toInt(); p.alpha = (210 * v).toInt()
            c.drawOval(x - r * .8f, y - .9f, x + r * .8f, y + .9f, p); c.drawOval(x - .9f, y - r * .8f, x + .9f, y + r * .8f, p)
            p.alpha = 255
        }
        halo(c, 756f, 1428f, 95f, .2f + .1f * sin(t * .8f) + .03f * sin(t * 3.1f))
    }

    /** Коснулись звёзд: одна падает оттуда, где коснулись. */
    private fun comet(c: Canvas, age: Float) {
        val u = age / 1.3f
        if (u !in 0f..1f) return
        val show = minOf(1f, u / .12f, (1 - u) / .4f)
        for (k in 0 until 26) {
            val v = u - k * .009f
            if (v < 0) break
            halo(c, starX + 420 * way * v, starY + 210 * v, 15f * (1 - k / 30f), show * (1 - k / 26f) * if (k == 0) 1f else .45f)
        }
    }
    private var starX = 0f
    private var starY = 0f
    private var way = 1f

    /** Порхает не спеша по краям и внизу, крылья складываются и раскрываются. */
    private fun butterfly(c: Canvas, b: Bit, t: Float, d: Float) {
        val w = t * .32f * b.pace + b.phase
        val x = width * (.5f + .52f * sin(w)) ; val y = height * (.3f + .55f * b.y) + sin(w * 2.3f) * 46 * d + sin(t * 5 + b.phase) * 3 * d
        val r = (7 + 3 * b.size) * d
        val n = c.save()
        c.translate(x, y); c.rotate(26 * cos(w)); c.scale(r, r)
        val open = .35f + .65f * abs(sin(t * 6.5f * b.pace + b.phase))
        val top = if (b.size > .5f) 0xF2F7B23C.toInt() else 0xF2FFF1D6.toInt()
        for (e in intArrayOf(-1, 1)) {
            val k = c.save(); c.scale(e * open, 1f)
            p.color = top; c.drawOval(.06f, -1f, 1.15f, .15f, p)
            p.color = 0xF2E8843A.toInt(); c.drawOval(.05f, 0f, .85f, .85f, p)
            c.restoreToCount(k)
        }
        p.color = 0xFF4A3020.toInt(); c.drawRoundRect(-.09f, -.6f, .09f, .7f, .09f, .09f, p)
        c.restoreToCount(n)
    }

    /** Лист качается из стороны в сторону, кренится туда, куда летит, и поворачивается к нам то плоско, то ребром. */
    private fun leaf(c: Canvas, b: Bit, t: Float, d: Float) {
        val r = (7 + 5 * b.size) * d
        val fall = (b.y + t * (.03f + .02f * b.size)) % 1f
        val w = t * .85f * b.pace + b.phase
        val s = c.save()
        c.translate(b.x * width + sin(w) * 34 * d, fall * (height + 4 * r) - 2 * r)
        c.rotate(b.phase * 57 + 38 * cos(w))
        c.scale(r * cos(t * .7f * b.pace + b.phase * 2), r)
        p.color = tints[(b.phase * 10).toInt() % tints.size]
        c.drawPath(leaf, p)
        if (tints.size > 3) c.drawLine(0f, -.8f, 0f, 1.25f, vein) // у лепестков жилки нет
        c.restoreToCount(s)
    }

    private fun flake(c: Canvas, b: Bit, t: Float, d: Float) {
        // крупные ближе и падают быстрее
        val fall = (b.y + t * (.028f + .03f * b.size)) % 1f
        val r = (1.3f + 2.1f * b.size) * d
        p.color = 0xFFFFFFFF.toInt()
        p.alpha = (120 + 110 * b.size).toInt()
        c.drawCircle(b.x * width + sin(t * .5f * b.pace + b.phase) * 14 * d, fall * (height + 4 * r) - 2 * r, r, p)
    }

    private fun firefly(c: Canvas, b: Bit, t: Float, d: Float) {
        val x = b.x * width + sin(t * .23f * b.pace + b.phase) * 46 * d + sin(t * .61f + b.phase * 2) * 12 * d
        // летают в нижних двух третях, там деревья и трава
        val y = (.32f + .66f * b.y) * height + sin(t * .31f * b.pace + b.phase * 3) * 34 * d
        val light = (.5f + .5f * sin(t * 2 * PI.toFloat() / (3.2f + 2f * b.size) + b.phase)).let { it * it }
        glow.alpha = (40 + 200 * light).toInt()
        val r = (7 + 6 * b.size) * d
        val s = c.save()
        c.translate(x, y); c.scale(r, r)
        c.drawCircle(0f, 0f, 1f, glow)
        c.restoreToCount(s)
    }

    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        removeCallbacks(next)
        if (v == VISIBLE) invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(next)
        super.onDetachedFromWindow()
    }
}
