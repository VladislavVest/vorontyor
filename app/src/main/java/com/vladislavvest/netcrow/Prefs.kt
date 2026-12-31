package com.vladislavvest.netcrow

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

enum class Theme(val title: String) { AUTO("Как на телефоне"), DAY("Дневная"), NIGHT("Ночная"), WINTER("Зимняя"), SPRING("Весенняя"), SUMMER("Летняя"), FOREST("Осенняя") }

class Prefs(val p: SharedPreferences) {
    constructor(c: Context) : this(c.getSharedPreferences("crow", Context.MODE_PRIVATE))

    /** Имя помощника, как его вписали. */
    var helper by text("helper")
    var helperPhone by text("helper_phone")
    var ispPhone by text("isp_phone")
    var contract by text("contract")
    /** Название и пароль домашнего вайфая. Только в телефоне: в записи и сообщения не попадают. */
    var wifiName by text("wifi_name")
    var wifiPass by text("wifi_pass")
    /** Вторая сеть на случай, когда в своей нет интернета. */
    var spareName by text("spare_name")
    var sparePass by text("spare_pass")
    /** Когда спросить, не вернуться ли на свой вайфай. 0 = мы не на запасном. */
    var askMain: Long
        get() = p.getLong("ask_main", 0)
        set(v) = p.edit().putLong("ask_main", v).apply()
    /** До какого времени не предлагать перейти со слабого вайфая на свой. */
    var farLater: Long
        get() = p.getLong("other_later", 0)
        set(v) = p.edit().putLong("other_later", v).apply()
    /** Сколько раз подряд от этого отказались. */
    var farNo: Int
        get() = p.getInt("other_no", 0)
        set(v) = p.edit().putInt("other_no", v).apply()
    var theme: Theme
        get() = Theme.entries.firstOrNull { it.name == p.getString("theme", null) } ?: Theme.AUTO
        set(v) = p.edit().putString("theme", v.name).apply()
    /** Простой фон вместо рисованного. */
    var plain: Boolean
        get() = p.getBoolean("plain", false)
        set(v) = p.edit().putBoolean("plain", v).apply()
    var setupDone: Boolean
        get() = p.getBoolean("setup_done", false)
        set(v) = p.edit().putBoolean("setup_done", v).apply()
    /** Настраивают себе, а не родителям: про помощника не говорим. */
    var self: Boolean
        get() = p.getBoolean("self", false)
        set(v) = p.edit().putBoolean("self", v).apply()
    /** Подготовку телефона прошли до конца. */
    var prepared: Boolean
        get() = p.getBoolean("prepared", false)
        set(v) = p.edit().putBoolean("prepared", v).apply()
    /** До какого времени не предлагать обновление. */
    var updateLater: Long
        get() = p.getLong("update_later", 0)
        set(v) = p.edit().putLong("update_later", v).apply()
    var sounds: Boolean
        get() = p.getBoolean("sounds", true)
        set(v) = p.edit().putBoolean("sounds", v).apply()
    /** Номер в Sounds.LOUD. */
    var loud: Int
        get() = p.getInt("loud", 1).coerceIn(Sounds.LOUD.indices)
        set(v) = p.edit().putInt("loud", v).apply()
    fun sound(s: Snd) = p.getInt("snd_${s.name}", 1).coerceIn(1, 3)
    fun sound(s: Snd, n: Int) = p.edit().putInt("snd_${s.name}", n).apply()

    private fun text(key: String) = object : kotlin.properties.ReadWriteProperty<Prefs, String> {
        override fun getValue(thisRef: Prefs, property: kotlin.reflect.KProperty<*>) = p.getString(key, "")!!
        override fun setValue(thisRef: Prefs, property: kotlin.reflect.KProperty<*>, value: String) = p.edit().putString(key, value.trim()).apply()
    }
}

/** Число оплаты каждый месяц. 31-е в коротком месяце становится последним днём. */
class Payment(private val p: SharedPreferences, private val today: () -> LocalDate = LocalDate::now) : Bill {
    var day: Int
        get() = p.getInt("pay_day", 0)
        set(v) {
            if (v == day) return
            // что было до настройки, считаем оплаченным: иначе ворон сразу обвинит зря
            p.edit().putInt("pay_day", v).putString("pay_done", today().toString()).apply()
        }

    /** Отметка об оплате как есть: чтобы «Шаг назад» мог её вернуть. */
    var mark: String?
        get() = p.getString("pay_done", null)
        set(v) = p.edit().putString("pay_done", v).apply()

    private fun done(): LocalDate = p.getString("pay_done", null)?.let(LocalDate::parse) ?: LocalDate.MIN
    private fun inMonth(d: LocalDate) = d.withDayOfMonth(minOf(day, d.lengthOfMonth()))

    fun last(): LocalDate = inMonth(today()).let { if (it.isAfter(today())) inMonth(today().withDayOfMonth(1).minusMonths(1)) else it }
    fun next(): LocalDate = inMonth(today()).let { if (it.isAfter(today())) it else inMonth(today().withDayOfMonth(1).plusMonths(1)) }

    /** Срок сегодня считается ещё не прошедшим. */
    override fun overdue(): String? = if (day == 0) null else last().takeIf { it.isBefore(today()) && it.isAfter(done()) }?.let(::words)

    /** Сегодня или завтра платить, а «Оплатили» ещё не нажато. */
    fun soon(): String? = when {
        day == 0 -> null
        last() == today() && last().isAfter(done()) -> "Сегодня"
        next() == today().plusDays(1) && next().isAfter(done()) -> "Завтра"
        else -> null
    }

    /** «Оплатили» за неделю до срока и позже относится к этому сроку, раньше к прошлому. */
    override fun paid() {
        if (day == 0) return
        val due = if (!next().isAfter(today().plusDays(7))) next() else last()
        p.edit().putString("pay_done", due.toString()).apply()
    }

    fun isPaid(due: LocalDate) = !due.isAfter(done())

    private fun words(d: LocalDate) = "${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"

    private companion object {
        val MONTHS = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
    }
}
