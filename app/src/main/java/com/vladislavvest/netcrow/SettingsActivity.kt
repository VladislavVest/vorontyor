package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

private const val GOLD = 0xFFF2BE45.toInt()

/**
 * Настройки по полкам, каждая на своём экране. Общий экран безобидный, паролей на нём нет;
 * то, что вписывает помощник, за дверкой, чтобы мама туда не попала случайно.
 */
class SettingsActivity : Activity() {
    private lateinit var look: Look
    private lateinit var col: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        build()
    }

    enum class Shelf { ALL, LOOK, HELPER, UPDATES }

    private val shelf get() = Shelf.valueOf(intent.getStringExtra(SHELF) ?: Shelf.ALL.name)
    /** Дверка пройдена: «Я помощник». */
    private var inside = false

    private var stale = false
    /** Пароли от вайфая видно. */
    private var shown = false
    private lateinit var scroll: android.widget.ScrollView

    /** Правка на отдельном экране: вернулись, показываем новое. */
    override fun onResume() {
        super.onResume()
        if (stale) { stale = false; rebuild() }
    }

    private fun go(s: Shelf) { stale = true; startActivity(Intent(this, SettingsActivity::class.java).putExtra(SHELF, s.name)) }

    private fun open(i: Setup.Item?) {
        stale = true
        startActivity(Intent(this, PrepareActivity::class.java).apply { if (i != null) putExtra(PrepareActivity.ONLY, i.name) })
    }

    /** То же место экрана, а не начало. */
    private fun rebuild() { val y = scroll.scrollY; build(); scroll.post { scroll.scrollTo(0, y) } }

    private fun build() {
        val p = Engine.prefs
        look = Look.of(this, p.theme)
        col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        when (shelf) {
            Shelf.ALL -> all()
            Shelf.LOOK -> look(p)
            Shelf.HELPER -> if (p.self || inside) helper(p) else gate()
            Shelf.UPDATES -> updates(p)
        }
        // за дверкой своя кнопка «Вернуться», а рядом с «Обновить» вторая оранжевая сбивала бы
        scroll = page(look, col, backBar(look) { finish() }, if (shelf == Shelf.HELPER && !p.self && !inside) null else done(look, main = shelf != Shelf.UPDATES || Update.fresh == null))
    }

    private fun title(t: String, about: String = "") = col.addView(card().apply {
        addView(label(look, 28f, true).apply { text = t })
        if (about.isNotEmpty()) addView(label(look, 18f).apply { text = about }, full(6))
    })

    /** Крупно название, мелко, что там внутри. */
    private fun shelf(name: String, what: String, go: () -> Unit) = col.addView(
        button(look, SpannableString("$name\n$what").apply { setSpan(RelativeSizeSpan(.8f), name.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }, false) { Sounds.play(Snd.TAP); go() }, full(10),
    )

    private fun all() {
        title("Настройки")
        shelf("Внешний вид", "Темы и фон") { go(Shelf.LOOK) }
        shelf("Звуки", "Громкость и какие") { startActivity(Intent(this, SoundsActivity::class.java)) }
        shelf("Где вайфай ловит лучше", "Сила сигнала в каждой комнате") { startActivity(Intent(this, WifiActivity::class.java)) }
        shelf("Настройки помощника", "Вайфай, телефоны, провайдер и ссылка для мамы") { go(Shelf.HELPER) }
        if (Update.on) shelf("Обновления", if (Update.fresh == null) "Есть ли новая версия" else "Вышла новая версия") { go(Shelf.UPDATES) }
        col.addView(pair(listOf(
            button(look, "О программе", false) { startActivity(Intent(this, AboutActivity::class.java)) },
            button(look, "Написать отзыв", false) { link("https://t.me/vestimo_studio") },
        ).onEach { it.textSize = 17f; it.setPadding(dp(6), dp(8), dp(6), dp(8)) }), full(16))
        col.addView(button(look, "Поддержать автора", false) { link("https://boosty.to/vestimo/donate") }.apply {
            // золотистая, чтобы была заметной, но не спорила с оранжевыми главными кнопками; тёмные буквы читаются на ней в любой теме
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000), rounded(GOLD), null)
            setTextColor(0xFF33261B.toInt())
        }, full(8))
    }

    /** Случайно сюда не попасть и ничего не сбить. */
    private fun gate() {
        title("Это для помощника", "Здесь вайфай, пароли и телефоны. Их вписывает тот, кто помогает тебе с телефоном.\n\nТебе сюда не нужно: я и так всё умею.")
        col.addView(button(look, "Вернуться", true) { finish() }, full(14))
        col.addView(button(look, "Я помощник, открыть", false) { inside = true; build() }, full(10))
    }

    private fun look(p: Prefs) {
        title("Внешний вид")
        col.addView(card().apply {
            fun pick(t: Theme) = button(look, t.title, t == p.theme) { Sounds.play(Snd.TAP); p.theme = t; rebuild() }.apply { textSize = 20f; minHeight = dp(60); minimumHeight = dp(60); setPadding(dp(6), dp(8), dp(6), dp(8)) }
            addView(pick(Theme.AUTO), full(8))
            // по две в ряд, чтобы всё влезло без прокрутки
            for (two in (Theme.entries - Theme.AUTO).chunked(2)) addView(pair(two.map(::pick)), full(8))
            addView(android.widget.CheckBox(this@SettingsActivity).apply {
                text = "Без картинки"
                textSize = 20f
                setTextColor(look.ink)
                buttonTintList = android.content.res.ColorStateList.valueOf(if (look.dark) 0xFFF08A35.toInt() else look.main)
                minHeight = dp(56)
                isChecked = p.plain
                setOnCheckedChangeListener { _, on -> Sounds.play(Snd.TAP); p.plain = on; rebuild() }
            }, full(8))
            hint("Цвета останутся, уйдёт только картинка.")
        }, full(12))
    }

    private fun helper(p: Prefs) {
        title("Настройки помощника", "Всё можно пропустить и заполнить потом.")
        col.addView(card("Что вписано").apply {
            hint("Коснись строчки, чтобы посмотреть или поправить.")
            fun row(name: String, i: Setup.Item, vararg v: String) {
                val all = v.filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { "не вписано" }
                addView(button(look, SpannableString("$name\n$all").apply { setSpan(RelativeSizeSpan(.8f), 0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }, false) { open(i) }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }, full(8))
            }
            fun wifi(n: String, w: String) = if (n.isEmpty()) emptyArray() else arrayOf(n, "Пароль: " + if (w.isEmpty()) "без пароля" else if (shown) w else "•".repeat(8))
            row("Кто поможет", Setup.Item.FRIEND, p.helper, p.helperPhone)
            row("Провайдер", Setup.Item.HOME, p.ispPhone, if (p.contract.isEmpty()) "" else "Договор: ${p.contract}")
            row("Оплата интернета", Setup.Item.HOME, Engine.payment.day.let { if (it > 0) payWords("$it") else "" })
            row("Вайфай", Setup.Item.PASS, *wifi(p.wifiName, p.wifiPass))
            row("Запасной вайфай", Setup.Item.SPARE, *wifi(p.spareName, p.sparePass))
            if (p.wifiPass.isNotEmpty() && p.wifiName.isNotEmpty() || p.sparePass.isNotEmpty() && p.spareName.isNotEmpty())
                addView(button(look, if (shown) "Скрыть пароли" else "Показать пароли", false) { shown = !shown; rebuild() }, full(8))
        }, full(12))

        col.addView(card("Мама далеко?").apply {
            hint("Впиши здесь её вайфай, свой телефон и остальное, и отправь ей ссылку. Мама коснётся ссылки, и её ворон спросит, заполнить ли. Уже вписанное он молча не сотрёт.\n\nЕщё так можно перенести настройки на любой другой телефон, где стоит ворон.")
            addView(button(look, "Сделать ссылку для мамы", false) { stale = true; startActivity(Intent(this@SettingsActivity, SendActivity::class.java)) }, full(10))
        }, full(12))

        col.addView(card("Что настроено").apply {
            val typed = listOf(Setup.Item.FRIEND, Setup.Item.HOME, Setup.Item.PASS, Setup.Item.SPARE)
            val all = Setup.items().filter { it !in typed }.map { it to Setup.state(this@SettingsActivity, it) }
            val left = all.count { it.second != Setup.State.DONE }
            hint(if (left == 0) "Всё настроено." else "Осталось ${count(left.toLong(), "шаг", "шага", "шагов")}. Чинить я буду и без них, но с ними смогу больше.")
            for ((i, st) in all) addView(label(look, 19f, st == Setup.State.DONE).apply { text = "${i.title}: ${st.word}"; gravity = Gravity.START }, full(6))
            addView(button(look, if (p.prepared) "Пройти настройку заново" else "Настроить по шагам", false) { open(null) }, full(12))
        }, full(12))

        col.addView(card("Тебе прислали ссылку?").apply {
            hint("Обычно хватает её коснуться. Не открылась? Скопируй её и вернись сюда.")
            addView(button(look, "Вставить ссылку", false) { paste() }, full(10))
        }, full(12))
    }

    private fun paste() {
        val text = try { getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty() } catch (_: Exception) { "" }
        if (Gift.TAG !in text) return Toast.makeText(this, "Ссылка на ворона не скопирована", Toast.LENGTH_LONG).show()
        stale = true
        startActivity(Intent(this, GetActivity::class.java).putExtra(Intent.EXTRA_TEXT, text))
    }

    private fun updates(p: Prefs) {
        title("Обновления")
        col.addView(card().apply {
            val word = label(look, 18f).apply { gravity = Gravity.START; text = "Ворон сам смотрит, нет ли новой версии, и предлагает её на главном экране." + if (Update.last.isEmpty()) "" else "\n\nПоследний раз искал ${Update.last}" }
            addView(word, full(6))
            val get = button(look, "Обновить", true) { p.updateLater = 0; Update.wanted = true; startActivity(Intent(this@SettingsActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
            get.visibility = if (Update.fresh == null) android.view.View.GONE else android.view.View.VISIBLE
            addView(get, full(8))
            addView(button(look, "Проверить обновления", false) {
                word.text = "Смотрю…"
                Update.check(this@SettingsActivity, now = true) {
                    p.updateLater = 0
                    word.text = when (it) {
                        true -> "Вышла новая версия: ${Update.fresh?.version}."
                        false -> "Стоит самая новая версия."
                        null -> "Не вышло. ${Update.last.substringAfter(": ")}"
                    }
                    get.visibility = if (it == true) android.view.View.VISIBLE else android.view.View.GONE
                }
            }, full(8))
        }, full(12))
    }

    companion object { const val SHELF = "shelf" }

    private fun link(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(this, url, Toast.LENGTH_LONG).show()
    }

    // ---------- кирпичики ----------

    private fun card(head: String? = null) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(look.card, 20)
        setPadding(dp(16), dp(14), dp(16), dp(16))
        if (head != null) addView(label(look, 22f, true).apply { text = head; gravity = Gravity.START })
    }

    private fun pair(two: List<android.view.View>) = LinearLayout(this).apply {
        for ((i, b) in two.withIndex()) addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) leftMargin = dp(8) })
    }

    private fun LinearLayout.hint(s: String) = addView(label(look, 17f).apply { text = s; gravity = Gravity.START; alpha = .85f }, full(8))

}

/** Сразу показываем, как поняли: и «1», и «01» это первое число. */
fun payWords(typed: String): String {
    val day = typed.toIntOrNull()
    return when {
        typed.isEmpty() -> "Пусто: напоминать не буду."
        day == null || day !in 1..31 -> "Нужно число от 1 до 31."
        day > 28 -> "Каждый месяц $day-го числа, в коротком месяце в последний день."
        else -> "Каждый месяц $day-го числа."
    }
}
