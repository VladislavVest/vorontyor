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

/** Для того, кто ставит приложение родителям. Всё необязательно. */
class SettingsActivity : Activity() {
    private lateinit var look: Look
    private lateinit var col: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        build()
    }

    private var stale = false
    /** Пароли от вайфая видно. */
    private var shown = false
    private lateinit var scroll: android.widget.ScrollView

    /** Правка на отдельном экране: вернулись, показываем новое. */
    override fun onResume() {
        super.onResume()
        if (stale) { stale = false; rebuild() }
    }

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
        col.addView(card().apply {
            addView(label(look, 28f, true).apply { text = "Настройки" })
            addView(label(look, 18f).apply {
                text = if (p.self) "Всё можно пропустить и заполнить потом." else "Этот экран для того, кто помогает с телефоном. Всё можно пропустить и заполнить потом."
            }, full(6))
        })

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

        col.addView(button(look, "Мой вайфай: пароль и сигнал", false) { stale = true; startActivity(Intent(this, WifiActivity::class.java)) }, full(12))

        col.addView(card("Что настроено").apply {
            val typed = listOf(Setup.Item.FRIEND, Setup.Item.HOME, Setup.Item.PASS, Setup.Item.SPARE)
            val all = Setup.items().filter { it !in typed }.map { it to Setup.state(this@SettingsActivity, it) }
            val left = all.count { it.second != Setup.State.DONE }
            hint(if (left == 0) "Всё настроено." else "Осталось ${count(left.toLong(), "шаг", "шага", "шагов")}. Чинить я буду и без них, но с ними смогу больше.")
            for ((i, st) in all) addView(label(look, 19f, st == Setup.State.DONE).apply { text = "${i.title}: ${st.word}"; gravity = Gravity.START }, full(6))
            addView(button(look, if (p.prepared) "Пройти настройку заново" else "Настроить по шагам", false) { open(null) }, full(12))
        }, full(12))

        col.addView(card("Как выглядит").apply {
            for (t in Theme.entries) addView(
                button(look, t.title, t == p.theme) {
                    p.theme = t
                    rebuild()
                },
                full(8),
            )
        }, full(12))

        col.addView(card("Звуки").apply {
            lateinit var b: android.widget.Button
            fun name() = if (p.sounds) "Включены" else "Выключены"
            b = button(look, name(), false) { p.sounds = !p.sounds; b.text = name(); Sounds.play(Snd.TAP) }
            addView(b, full(8))
            addView(button(look, "Выбрать звуки", false) { startActivity(Intent(this@SettingsActivity, SoundsActivity::class.java)) }, full(8))
            hint("Они тихие. Когда телефон в беззвучном режиме, ворон молчит.")
        }, full(12))

        col.addView(card("Чтение вслух").apply {
            lateinit var b: android.widget.Button
            fun name() = if (p.readAll) "Читать всё само: да" else "Читать всё само: нет"
            b = button(look, name(), false) { p.readAll = !p.readAll; b.text = name() }
            addView(b, full(8))
            hint(if (Reader.ready == false) "На этом телефоне нет русского голоса. Поставить его помогут шаги настройки." else "Для тех, кому трудно читать: ворон сам прочитает каждый экран. Иначе читает, только если коснуться «Прочитать вслух».")
        }, full(12))

        col.addView(button(look, "Готово", true) { finish() }, full(16))
        if (Update.on) col.addView(card("Обновления").apply {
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

        col.addView(card("О программе").apply {
            val v = packageManager.getPackageInfo(packageName, 0).versionName
            addView(label(look, 19f).apply { text = "${getString(R.string.app_name)} $v\nVestimo Studio" }, full(4))
            fun part(s: String, bold: Boolean = false, top: Int = 6) = addView(label(look, 18f, bold).apply { text = s; gravity = Gravity.START }, full(top))
            part("${getString(R.string.app_name)} помогает, когда пропал интернет. Он для тех, кто далёк от айти и не хочет разбираться в настройках.\n\nКнопка одна: ворон сам ищет причину и чинит, что может, а остальное показывает по шагам.", top = 12)
            part("Что умеет", true, 14)
            for (s in listOf(
                "включает вайфай и подключает к твоей сети", "переходит на запасной вайфай, если в основном нет интернета", "выключает VPN, если дело в нём, но сначала спрашивает",
                "помогает перезагрузить роутер и подсказывает, что сказать провайдеру", "проверяет, не тормозит ли интернет, и ищет почему", "разбирается, когда не открывается один сайт или программа",
                "показывает, где дома вайфай ловит лучше", "готовит сообщение тому, кто поможет, а отправляешь его ты", "напоминает про оплату интернета", "читает экран вслух, если в телефоне есть русский голос",
            )) part("•  $s")
            part("Бесплатно и без рекламы. Всё, что ты вписал, хранится только в телефоне.", top = 14)
            addView(label(look, 14f).apply { text = Engine.phone!!.why(); gravity = Gravity.START; alpha = .7f }, full(10))
            addView(button(look, "Поддержать автора", false) { link("https://boosty.to/vestimo/donate") }, full(10))
            addView(button(look, "Написать отзыв", false) { link("https://t.me/vestimo_studio") }, full(8))
        }, full(20))
        scroll = page(look, col, backBar(look) { finish() })
    }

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
