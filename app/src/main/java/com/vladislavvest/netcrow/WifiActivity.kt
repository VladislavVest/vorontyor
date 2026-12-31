package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Сила вайфая словами. bars = сколько палочек из четырёх. */
enum class Signal(val bars: Int, val title: String, val tip: String) {
    GOOD(4, "Сигнал сильный", "Здесь вайфай ловит отлично."),
    FAIR(3, "Сигнал хороший", "Здесь вайфая хватает и на видео."),
    WEAK(2, "Сигнал слабый", "Видео может зависать. Подойди ближе к коробочке с рожками."),
    BAD(1, "Сигнал еле ловит", "Здесь интернет будет тормозить. Подойди ближе к коробочке с рожками.");

    companion object {
        fun of(dbm: Int) = if (dbm >= -60) GOOD else if (dbm >= -70) FAIR else if (dbm >= -80) WEAK else BAD
    }
}

class BarsView(context: Context, private val look: Look) : View(context) {
    var bars = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width / 5.5f
        for (i in 0 until 4) {
            p.color = if (i < bars) (if (look.dark) 0xFFF08A35.toInt() else look.main) else look.quiet
            val x = i * w * 1.5f
            c.drawRoundRect(x, height * (.75f - i * .25f), x + w, height.toFloat(), w / 4, w / 4, p)
        }
    }
}

/** «Мой вайфай»: сигнал прямо сейчас и вписанные сети с паролями. */
class WifiActivity : Activity() {
    private lateinit var bars: BarsView
    private lateinit var title: TextView
    private lateinit var tip: TextView
    private var shown = false
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { signal(); ui.postDelayed(this, 1_000) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
    }

    /** Могли вернуться из правки, поэтому рисуем заново. */
    override fun onResume() { super.onResume(); build(); tick.run() }

    override fun onPause() { ui.removeCallbacks(tick); super.onPause() }

    private fun signal() {
        val ph = Engine.phone!!
        val s = ph.look()
        val dbm = if (s.wifiConnected) ph.signal() else null
        val now = dbm?.let(Signal::of)
        bars.bars = now?.bars ?: 0
        // только когда поменялось: иначе чтение с экрана твердит одно и то же
        fun TextView.put(t: String) { if (text.toString() != t) text = t }
        title.put(now?.title ?: if (s.wifiConnected) "Вайфай подключён" else "Телефон не на вайфае")
        tip.put(
            if (now != null) "${now.tip}\n\nПройдись по дому и постой в каждой комнате несколько секунд: палочки меняются сами.\n\nТочно: $dbm дБм. Чем ближе к нулю, тем лучше."
            else if (s.wifiConnected) "Но силу сигнала телефон не сказал." else if (s.wifiOn) "Вайфай включён, но ни к какой сети не подключён." else "Вайфай выключен.",
        )
    }

    private fun build() {
        val p = Engine.prefs
        val look = Look.of(this, p.theme)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(28)) }
        fun card() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(look.card, 20)
            setPadding(dp(16), dp(16), dp(16), dp(18))
            col.addView(this, full(12))
        }
        card().apply {
            addView(label(look, 28f, true).apply { text = "Мой вайфай" })
            bars = BarsView(this@WifiActivity, look)
            addView(bars, LinearLayout.LayoutParams(dp(150), dp(100)).apply { topMargin = dp(14); gravity = Gravity.CENTER_HORIZONTAL })
            title = label(look, 25f, true).also { addView(it, full(12)) }
            tip = label(look, 19f).also { addView(it, full(6)) }
        }
        fun net(head: String, item: Setup.Item, name: String, pass: String) = card().apply {
            fun line(s: String, size: Float, bold: Boolean = false, top: Int = 2) = addView(label(look, size, bold).apply { text = s; gravity = Gravity.START }, full(top))
            line(head, 20f, true, 0)
            if (name.isEmpty()) line("Не вписано. Впиши название и пароль, и они всегда будут под рукой.", 18f)
            else {
                line("Название", 17f, top = 8); line(name, 25f, true)
                line("Пароль", 17f, top = 8); line(if (pass.isEmpty()) "без пароля" else if (shown) pass else "•".repeat(8), 25f, true)
            }
            addView(button(look, if (name.isEmpty()) "Вписать" else "Поправить", false) { startActivity(Intent(this@WifiActivity, PrepareActivity::class.java).putExtra(PrepareActivity.ONLY, item.name)) }, full(12))
        }
        net("Домашняя сеть", Setup.Item.PASS, p.wifiName, p.wifiPass)
        if (p.spareName.isNotEmpty()) net("Запасная сеть", Setup.Item.SPARE, p.spareName, p.sparePass)
        if (p.wifiName.isNotEmpty() && p.wifiPass.isNotEmpty() || p.spareName.isNotEmpty() && p.sparePass.isNotEmpty())
            col.addView(button(look, if (shown) "Скрыть пароль" else "Показать пароль", true) { shown = !shown; build(); signal() }, full(12))
        card().addView(label(look, 17f).apply { gravity = Gravity.START; text = "Название и пароль здесь те, что вписаны в настройках. К какой сети телефон подключён сейчас, Android мне не говорит." })
        page(look, col, backBar(look) { finish() })
    }
}
