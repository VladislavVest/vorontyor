package com.vladislavvest.netcrow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * Гриб, ёлка, цветок или скворечник на рисованном фоне. По нажатию этот кусочек самого фона мягко гнётся сеткой, края стоят на месте,
 * поэтому ничего не двоится и не просвечивает. Все числа в точках картинки фона.
 */
class Spot(private val kind: Kind, private val left: Float, internal val top: Float, private val right: Float, internal val base: Float, val guest: Guest? = null, val doorX: Float = 0f, val doorY: Float = 0f) {
    /** Гриб пружинит, ёлка и цветы гнутся от земли, скворечник и ягоды качаются на весу. */
    enum class Kind { MUSHROOM, GROWS, HANGS, STILL }
    enum class Guest { BIRD, BEE, SUN, RAIN, BUTTERFLY, HEDGEHOG, HOPPER, MOON, COMET, CAT, SMOKE, OWL, FIREFLIES, HARE, SNOWMAN, BULLFINCH, FLAKE, FROG, FISH, PETALS, CATERPILLAR, LADYBUG, SNAIL, SQUIRREL, MOUSE, LEAF_HOG, LEAVES }

    /** Солнце, облака, месяц и домик не гнутся, у них своё представление. */
    val still get() = kind == Kind.STILL

    private val high = base - top
    private val wide = right - left
    val midX = (left + right) / 2
    /** Кусок фона с запасом вокруг, в этом запасе изгиб сходит на нет. */
    private val area = RectF(
        (left - wide * .45f).coerceAtLeast(0f), top - high * if (kind == Kind.HANGS) .02f else .3f, (right + wide * .45f).coerceAtMost(941f), (base + high * if (kind == Kind.HANGS) .3f else .08f).coerceAtMost(1672f),
    ).let { RectF(floor(it.left), floor(it.top), floor(it.right), floor(it.bottom)) }
    private var piece: Bitmap? = null
    private val mesh = FloatArray((N + 1) * (N + 1) * 2)
    var start = -100f

    fun hit(x: Float, y: Float, slack: Float) = x > left - slack && x < right + slack && y > top - slack && y < base + slack
    /** Из нескольких подходящих выбираем того, к кому ближе: у мелких преимущество. */
    fun far(x: Float, y: Float) = abs(x - midX) / wide + abs(y - (top + base) / 2) / high + wide / 4000
    fun busy(t: Float) = t - start in 0f..if (guest != null) VISIT else LONG
    /** Точка на шляпке или на ветках, откуда сыплется. */
    fun from(a: Float, b: Float): Pair<Float, Float> =
        if (kind == Kind.GROWS) (.12f + .8f * b).let { h -> midX + (a - .5f) * wide * h to top + high * h } else midX + (a - .5f) * wide * .9f to top + high * (.12f + .3f * abs(a - .5f))
    val ground get() = base
    val size get() = wide

    /** На сколько сдвинута точка фона через age секунд после нажатия. */
    fun shift(x: Float, y: Float, age: Float, out: FloatArray) {
        val h = if (kind == Kind.HANGS) (y - top) / high else (base - y) / high
        val side = if (x < midX) (x - area.left) / (left - area.left).coerceAtLeast(1f) else (area.right - x) / (area.right - right).coerceAtLeast(1f)
        val up = if (kind == Kind.HANGS) { if (y > base) (area.bottom - y) / (area.bottom - base).coerceAtLeast(1f) else 1f } else if (y < top) (y - area.top) / (top - area.top) else 1f
        val w = ease(side) * ease(up)
        out[0] = 0f; out[1] = 0f
        if (still || h <= 0 || age < 0 || age > LONG) return
        // последняя треть секунды доводит ровно до нуля
        val fade = exp(-2.6f * age) * ease((LONG - age) / .35f)
        if (kind == Kind.GROWS) out[0] = w * .085f * high * h.coerceAtMost(1f).pow(1.4f) * sin(age * 13f) * fade
        else if (kind == Kind.HANGS) out[0] = w * .1f * high * h.coerceAtMost(1f) * sin(age * 11f) * fade
        else {
            val s = sin(age * 15f) * fade * .24f
            out[1] = w * s * high * h.coerceAtMost(1f)
            out[0] = w * s * .7f * (x - midX) * h.coerceAtMost(1f)
        }
    }

    fun draw(c: Canvas, back: Bitmap, t: Float, p: Paint) {
        if (still || t - start !in 0f..LONG) return
        val b = piece ?: Bitmap.createBitmap(back, area.left.toInt(), area.top.toInt(), area.width().toInt(), area.height().toInt()).also { piece = it }
        val o = FloatArray(2)
        var i = 0
        for (r in 0..N) for (k in 0..N) {
            val x = area.left + area.width() * k / N; val y = area.top + area.height() * r / N
            shift(x, y, t - start, o)
            mesh[i++] = x + o[0]; mesh[i++] = y + o[1]
        }
        c.drawBitmapMesh(b, N, N, mesh, 0, null, 0, p)
    }

    companion object {
        const val N = 14
        const val LONG = 1.8f
        const val VISIT = 3.6f
        private fun ease(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val DAY get() = listOf(
            Spot(Kind.STILL, 700f, 74f, 844f, 218f, Guest.SUN),
            Spot(Kind.STILL, 0f, 24f, 370f, 166f, Guest.RAIN, 190f, 160f), Spot(Kind.STILL, 0f, 198f, 190f, 276f, Guest.RAIN, 180f, 262f), Spot(Kind.STILL, 748f, 225f, 941f, 318f, Guest.RAIN, 775f, 306f),
            Spot(Kind.GROWS, 22f, 1375f, 168f, 1640f, Guest.BUTTERFLY, 105f, 1518f), Spot(Kind.HANGS, 200f, 1438f, 272f, 1582f, Guest.HEDGEHOG, 340f, 1610f),
            Spot(Kind.GROWS, 765f, 1340f, 918f, 1500f, Guest.BUTTERFLY, 807f, 1426f), Spot(Kind.HANGS, 735f, 1498f, 812f, 1568f, Guest.HEDGEHOG, 640f, 1625f),
            Spot(Kind.STILL, 300f, 1400f, 660f, 1660f, Guest.HOPPER, 460f, 1590f),
        )
        val NIGHT get() = listOf(
            Spot(Kind.STILL, 750f, 78f, 845f, 180f, Guest.MOON), Spot(Kind.STILL, 15f, 15f, 725f, 300f, Guest.COMET),
            Spot(Kind.STILL, 715f, 1390f, 800f, 1470f, Guest.CAT), Spot(Kind.STILL, 812f, 1315f, 866f, 1385f, Guest.SMOKE, 838f, 1328f),
            Spot(Kind.STILL, 590f, 1340f, 665f, 1450f, Guest.OWL, 628f, 1408f), Spot(Kind.STILL, 10f, 1235f, 180f, 1450f, Guest.OWL, 122f, 1375f),
            Spot(Kind.GROWS, 44f, 1515f, 182f, 1655f), Spot(Kind.GROWS, 728f, 1525f, 852f, 1650f), Spot(Kind.STILL, 200f, 1490f, 690f, 1660f, Guest.FIREFLIES),
        )
        val FOREST get() = listOf(
            Spot(Kind.MUSHROOM, 86f, 1488f, 206f, 1594f), Spot(Kind.MUSHROOM, 180f, 1546f, 235f, 1600f),
            Spot(Kind.MUSHROOM, 801f, 1506f, 889f, 1594f), Spot(Kind.MUSHROOM, 775f, 1556f, 822f, 1603f),
            Spot(Kind.STILL, 20f, 1385f, 250f, 1485f, Guest.SQUIRREL, 300f, 1575f), Spot(Kind.STILL, 715f, 1445f, 900f, 1505f, Guest.MOUSE, 690f, 1580f),
            Spot(Kind.STILL, 340f, 1470f, 640f, 1672f, Guest.LEAF_HOG, 490f, 1625f),
            Spot(Kind.STILL, 60f, 0f, 390f, 270f, Guest.LEAVES, 190f, 130f), Spot(Kind.STILL, 590f, 0f, 941f, 270f, Guest.LEAVES, 760f, 140f),
        )
        val SPRING get() = listOf(
            Spot(Kind.HANGS, 22f, 180f, 202f, 368f, Guest.BIRD, 136f, 267f),
            Spot(Kind.GROWS, 20f, 1340f, 228f, 1560f), Spot(Kind.GROWS, 760f, 1235f, 905f, 1460f),
            Spot(Kind.STILL, 660f, 1520f, 941f, 1650f, Guest.FROG, 757f, 1560f), Spot(Kind.STILL, 290f, 1470f, 600f, 1672f, Guest.FISH, 440f, 1590f),
            Spot(Kind.STILL, 215f, 0f, 560f, 215f, Guest.PETALS, 300f, 120f), Spot(Kind.STILL, 600f, 0f, 941f, 380f, Guest.PETALS, 790f, 150f),
        )
        val SUMMER get() = listOf(
            Spot(Kind.GROWS, 24f, 1325f, 199f, 1650f, Guest.BEE, 125f, 1495f), Spot(Kind.HANGS, 246f, 1405f, 324f, 1565f),
            Spot(Kind.GROWS, 727f, 1215f, 905f, 1560f, Guest.BEE, 774f, 1332f), Spot(Kind.HANGS, 709f, 1450f, 799f, 1530f),
            Spot(Kind.STILL, 90f, 280f, 250f, 440f, Guest.CATERPILLAR, 152f, 415f), Spot(Kind.STILL, 630f, 60f, 941f, 330f, Guest.CATERPILLAR, 775f, 310f),
            Spot(Kind.STILL, 20f, 1170f, 330f, 1400f, Guest.LADYBUG, 95f, 1345f), Spot(Kind.STILL, 380f, 1430f, 660f, 1660f, Guest.SNAIL, 500f, 1600f),
        )
        val WINTER get() = listOf(
            Spot(Kind.GROWS, 12f, 1282f, 228f, 1522f), Spot(Kind.GROWS, 785f, 1409f, 908f, 1532f),
            Spot(Kind.STILL, 235f, 1440f, 330f, 1545f, Guest.BULLFINCH, 272f, 1468f), Spot(Kind.STILL, 350f, 1400f, 560f, 1672f, Guest.HARE, 440f, 1590f),
            Spot(Kind.STILL, 565f, 1430f, 775f, 1672f, Guest.SNOWMAN, 660f, 1625f),
            Spot(Kind.STILL, 0f, 80f, 340f, 260f, Guest.FLAKE, 150f, 180f), Spot(Kind.STILL, 620f, 120f, 941f, 430f, Guest.FLAKE, 800f, 230f),
        )
    }
}
