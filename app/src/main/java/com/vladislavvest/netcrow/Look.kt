package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.AudioManager
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Краски темы. picture = рисованный фон, тогда текст лежит на полупрозрачной подложке. */
class Look(val dark: Boolean, val back: Int, val picture: Int, val ink: Int, val card: Int, val quiet: Int, val glow: Int, val air: Air? = null) {
    val main = 0xFFB84E08.toInt()

    companion object {
        /** «Без картинки»: убираем только картинку. Буквы, карточки и кнопки остаются тех же цветов, под ними ровный фон. */
        fun of(c: Context, t: Theme): Look = paint(c, t).let {
            if (it.picture == 0 || !Prefs(c).plain) it
            else Look(it.dark, when (it.air) { Air.NIGHT -> 0xFF0A1428.toInt(); Air.FOREST -> 0xFF19130D.toInt(); else -> 0xFFF1E4CC.toInt() }, 0, it.ink, it.card or SOLID, it.quiet or SOLID, it.glow)
        }

        private const val SOLID = 0xFF000000.toInt()

        private fun paint(c: Context, t: Theme): Look = when (t) {
            Theme.AUTO -> paint(
                c,
                if (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) Theme.NIGHT else Theme.DAY,
            )
            Theme.DAY -> Look(false, 0xFF93C5EE.toInt(), R.drawable.bg_day, 0xFF33261B.toInt(), 0xE6FFF6E6.toInt(), 0xF5F0D9B0.toInt(), 0, Air.DAY)
            Theme.NIGHT -> Look(true, 0xFF050D1E.toInt(), R.drawable.bg_night, 0xFFF6EAD2.toInt(), 0xD9142038.toInt(), 0xF22B3C5E.toInt(), 0xFF6F8CC4.toInt(), Air.NIGHT)
            Theme.WINTER -> Look(false, 0xFFE9B79A.toInt(), R.drawable.bg_winter, 0xFF33261B.toInt(), 0xE6FFF4E6.toInt(), 0xF2EBCFAF.toInt(), 0, Air.WINTER)
            Theme.SPRING -> Look(false, 0xFFDDB9A6.toInt(), R.drawable.bg_spring, 0xFF33261B.toInt(), 0xEBFFF6E6.toInt(), 0xF5F0D5AE.toInt(), 0, Air.SPRING)
            Theme.SUMMER -> Look(false, 0xFFE0AC97.toInt(), R.drawable.bg_summer, 0xFF33261B.toInt(), 0xEBFFF6E6.toInt(), 0xF5F0D5AE.toInt(), 0, Air.SUMMER)
            Theme.FOREST -> Look(true, 0xFF24362F.toInt(), R.drawable.bg_forest, 0xFFFBEBD0.toInt(), 0xD9231A12.toInt(), 0xF24D3A26.toInt(), 0xFFB9803F.toInt(), Air.FOREST)
        }
    }
}

/** Крупный шрифт на узком экране рвёт слова посередине. Тогда чуть уменьшаем, чтобы самое длинное слово влезло в строку. */
private fun TextView.fitWords(spec: Int, base: Float): Float {
    if (View.MeasureSpec.getMode(spec) == View.MeasureSpec.UNSPECIFIED || base <= 0) return paint.textSize
    val was = paint.textSize
    paint.textSize = base
    val room = View.MeasureSpec.getSize(spec) - totalPaddingLeft - totalPaddingRight - 2
    val word = text.split(' ', '\n').maxOf { paint.measureText(it) }
    paint.textSize = was
    return if (room > 0 && word > room) base * room / word else base
}

@SuppressLint("AppCompatCustomView")
private class WordText(c: Context) : TextView(c) {
    private var base = 0f
    override fun setTextSize(unit: Int, size: Float) { super.setTextSize(unit, size); base = paint.textSize }
    override fun onTextChanged(t: CharSequence?, a: Int, b: Int, n: Int) { super.onTextChanged(t, a, b, n); requestLayout() }
    override fun onMeasure(w: Int, h: Int) {
        fitWords(w, base).let { if (it != paint.textSize) super.setTextSize(TypedValue.COMPLEX_UNIT_PX, it) }
        super.onMeasure(w, h)
    }
}

@SuppressLint("AppCompatCustomView")
private class WordButton(c: Context) : Button(c) {
    private var base = 0f
    override fun setTextSize(unit: Int, size: Float) { super.setTextSize(unit, size); base = paint.textSize }
    override fun onTextChanged(t: CharSequence?, a: Int, b: Int, n: Int) { super.onTextChanged(t, a, b, n); requestLayout() }
    override fun onMeasure(w: Int, h: Int) {
        fitWords(w, base).let { if (it != paint.textSize) super.setTextSize(TypedValue.COMPLEX_UNIT_PX, it) }
        super.onMeasure(w, h)
    }
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(look: Look, size: Float, bold: Boolean = false): TextView = WordText(this).apply {
    textSize = size
    setTextColor(look.ink)
    gravity = Gravity.CENTER
    if (bold) typeface = Typeface.DEFAULT_BOLD
}

fun Context.rounded(color: Int, radius: Int = 22) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

fun Context.button(look: Look, text: CharSequence, main: Boolean, press: () -> Unit): Button = WordButton(this).apply {
    this.text = text
    isAllCaps = false
    textSize = if (main) 24f else 20f
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setTextColor(if (main) Color.WHITE else look.ink)
    minHeight = dp(if (main) 72 else 60)
    setPadding(dp(12), dp(8), dp(12), dp(8))
    stateListAnimator = null
    background = RippleDrawable(ColorStateList.valueOf(0x33000000), rounded(if (main) look.main else look.quiet), null)
    setOnClickListener { press() }
}

fun Context.full(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

/** Нажатие мимо кнопок и подложек достаётся фону. Прокрутке не мешает: сами касания не забираем. */
@SuppressLint("ClickableViewAccessibility") // украшение, ничего важного за ним нет
private fun touchBack(scroll: ScrollView, box: View, drift: Drift) {
    fun covered(v: View, x: Float, y: Float): Boolean {
        if (v.visibility != View.VISIBLE || x < 0 || y < 0 || x >= v.width || y >= v.height) return false
        if (v.isClickable || v.background is GradientDrawable && (v.background as GradientDrawable).gradientType != GradientDrawable.RADIAL_GRADIENT) return true
        return v is ViewGroup && (0 until v.childCount).any { i -> v.getChildAt(i).let { covered(it, x - it.left, y - it.top) } }
    }
    val taps = GestureDetector(scroll.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val inside = scroll.getChildAt(0)
            if (!covered(inside, e.x, e.y + scroll.scrollY) && drift.tap(e.x, e.y + box.top)) Sounds.play(Snd.TAP)
            return false
        }
    })
    scroll.setOnTouchListener { _, e -> taps.onTouchEvent(e); false }
}

/** Кнопка в верхней полоске: значок и слово. */
fun Context.barButton(look: Look, text: String, icon: Int, press: () -> Unit): Button = button(look, text, false, press).apply {
    textSize = 17f
    minHeight = dp(50); minimumHeight = dp(50)
    setPadding(dp(12), dp(4), dp(10), dp(4))
    compoundDrawablePadding = dp(6)
    setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
    compoundDrawableTintList = ColorStateList.valueOf(if (look.dark) 0xFFF08A35.toInt() else look.main)
}

/** Верхняя полоска стоит на месте, когда экран прокручивают: слева «Шаг назад», справа «Подсказки», всегда там же. */
fun Context.bar(left: View?, right: View?) = LinearLayout(this).apply {
    setPadding(dp(16), dp(6), dp(16), dp(6))
    gravity = Gravity.CENTER_VERTICAL
    for ((i, v) in listOf(left, right).withIndex()) addView(
        FrameLayout(context).apply { if (v != null) addView(v, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) },
        LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i == 1) leftMargin = dp(12) },
    )
}

fun Activity.backBar(look: Look, right: View? = null, back: () -> Unit) =
    bar(barButton(look, "Шаг назад", R.drawable.ic_back) { Sounds.play(Snd.TAP); back() }, right)

/** Кнопка внизу экрана, стоит на месте при прокрутке: человек поменял, что хотел, и видит, чем закончить. */
fun Activity.done(look: Look, word: String = "Готово", main: Boolean = true) = FrameLayout(this).apply {
    setPadding(dp(16), dp(8), dp(16), dp(10))
    addView(button(look, word, main) { Sounds.play(Snd.TAP); finish() }.apply { textSize = 22f; minHeight = dp(60); minimumHeight = dp(60) }, MATCH_PARENT, WRAP_CONTENT)
}

/** Фон темы на весь экран, полоска наверху, прокрутка под ней и, если нужна, кнопка внизу. */
fun Activity.page(look: Look, content: View, top: View, bottom: View? = null): ScrollView {
    // кнопки громкости сразу крутят наш звук, а не звонок
    volumeControlStream = AudioManager.STREAM_MUSIC
    window.statusBarColor = look.back
    window.navigationBarColor = look.back
    // на новом Android полоски с часами и кнопками прозрачные, и под ними виден фон окна: он тоже цвета темы
    window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(look.back))
    if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    var flags = 0
    if (!look.dark) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility = flags
    // собранным под Android 15 и новее телефон рисует экран под часами и кнопками: отступаем сами
    if (android.os.Build.VERSION.SDK_INT >= 35 && applicationInfo.targetSdkVersion >= 35) findViewById<View>(android.R.id.content).setOnApplyWindowInsetsListener { v, i ->
        val b = i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.ime())
        v.setPadding(b.left, b.top, b.right, b.bottom)
        android.view.WindowInsets.CONSUMED
    }
    val scroll = ScrollView(this).apply {
        isFillViewport = true
        addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    val box = FrameLayout(this).apply { addView(scroll, MATCH_PARENT, MATCH_PARENT) }
    setContentView(
        FrameLayout(this).apply {
            setBackgroundColor(look.back)
            if (look.air != null) {
                val back = ImageView(context).apply { setImageResource(look.picture); scaleType = ImageView.ScaleType.CENTER_CROP }
                val drift = Drift(context, look.air, back)
                addView(back, MATCH_PARENT, MATCH_PARENT)
                addView(drift, MATCH_PARENT, MATCH_PARENT)
                touchBack(scroll, box, drift)
            }
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(top, MATCH_PARENT, WRAP_CONTENT)
                addView(box, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
                if (bottom != null) addView(bottom, MATCH_PARENT, WRAP_CONTENT)
            }, MATCH_PARENT, MATCH_PARENT)
        },
    )
    return scroll
}

/** «1 минуту», «2 минуты», «5 минут». */
fun count(n: Long, one: String, few: String, many: String) = "$n " + when {
    n % 100 in 11..14 -> many
    n % 10 == 1L -> one
    n % 10 in 2..4 -> few
    else -> many
}

fun Context.input(look: Look, name: String, value: String, type: Int, empty: String = ""): EditText = EditText(this).apply {
    setText(value)
    inputType = type
    hint = empty
    setHintTextColor(look.ink and 0xFFFFFF or 0x99000000.toInt())
    textSize = 21f
    setTextColor(look.ink)
    background = rounded(look.quiet or 0xFF000000.toInt(), 12)
    setPadding(dp(12), dp(10), dp(12), dp(10))
    contentDescription = name
}
