package com.vladislavvest.netcrow

import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout

/** Что впустили в поле из набранного или вставленного и что сказать, если впустили не всё. */
data class Let(val text: String, val why: String = "")

/** Поля, которые заполняет помощник. Не пускаем только явную ерунду, а про странное говорим под полем: вдруг у человека и правда так. */
enum class Kind(val type: Int) {
    NAME(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS),
    PHONE(InputType.TYPE_CLASS_PHONE),
    DAY(InputType.TYPE_CLASS_NUMBER),
    CONTRACT(InputType.TYPE_CLASS_TEXT),
    WIFI(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD),
    PASS(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);

    /** before и after = то, что останется в поле слева и справа от нового. */
    fun let(new: String, before: String, after: String): Let = when (this) {
        DAY -> (before + new + after).let { all ->
            if (Regex("0?[1-9]?|[12][0-9]|3[01]").matches(all)) Let(new)
            else Let("", "Такого числа не бывает, только от 1 до 31." + ((before + after).toIntOrNull()?.takeIf { it in 1..31 }?.let { " Оставил $it-е." } ?: ""))
        }
        PHONE -> phone(new, before, after)
        NAME -> cut(new, 40 - before.length - after.length, "Длиннее не влезет.")
        CONTRACT -> cut(new, 40 - before.length - after.length, "Длиннее не влезет.")
        // предел самого вайфая: 32 байта, русская буква занимает два
        WIFI -> {
            var left = 32 - (before + after).toByteArray().size
            var end = 0
            while (end < new.length) {
                val n = Character.charCount(new.codePointAt(end))
                val size = new.substring(end, end + n).toByteArray().size
                if (size > left) break
                left -= size; end += n
            }
            Let(new.take(end), if (end < new.length) "Длиннее название вайфая не бывает." else "")
        }
        PASS -> cut(new, 64 - before.length - after.length, "Длиннее пароль от вайфая не бывает.")
    }

    private fun cut(new: String, room: Int, why: String) = if (new.length <= room) Let(new) else Let(new.take(maxOf(room, 0)), why)

    private fun phone(new: String, before: String, after: String): Let {
        val s = new.map { if (it in ".\u2010\u2011\u2012\u2013\u2014") '-' else if (it.isWhitespace()) ' ' else it }.joinToString("")
        // вставили «тел. 8 900…» или два номера подряд: берём первый, не склеивая со вторым
        val from = s.dropWhile { it !in '0'..'9' && it != '+' && it != '(' }
        val one = if (s.length == 1) s.filter { it in "0123456789+-() " } else from.takeWhile { it in "0123456789+-() " }
        var digits = (before + after).count(Char::isDigit)
        val had = digits
        var over = false
        val out = StringBuilder()
        for (c in one) {
            if (before.length + after.length + out.length >= 24) { over = true; break }
            if (c == '+' && (before + out).any { it.isDigit() || it == '+' }) continue
            if (c.isDigit() && ++digits > 15) { over = true; break }
            out.append(c)
        }
        return Let(
            out.toString(),
            if (over) "Длиннее телефоны не бывают."
            else if (s.length > 1 && had == 0 && one.length < from.trimEnd().length) "Здесь нужен один номер, остальное убрал."
            else "",
        )
    }

    /** Как ворон понял вписанное. Пусто = сказать нечего. */
    fun say(typed: String): String {
        val s = typed.trim()
        if (s.isEmpty()) return ""
        return when (this) {
            DAY -> if (s == "0") "Допиши вторую цифру." else payWords(s).let { if ((s.toIntOrNull() ?: 0) in 1..31) "Ага! $it" else it }
            PHONE -> {
                val d = s.filter(Char::isDigit)
                val full = s.startsWith("+7") || d.startsWith("8")
                when {
                    full && d.length < 11 -> "Пока цифр: ${d.length}. Обычно их 11."
                    full && d.length == 11 -> "Ага, все 11 цифр на месте."
                    full -> "Цифр: ${d.length}, а обычно 11. Проверь, нет ли лишней."
                    d.startsWith("7") && d.length == 11 -> "Поставь в начале + или замени 7 на 8."
                    d.startsWith("9") && d.length == 10 -> "Похоже, в начале не хватает 8."
                    else -> ""
                }
            }
            NAME -> if (s.none(Char::isLetter) && s.count(Char::isDigit) >= 5) "Похоже на телефон, а здесь нужно имя." else ""
            CONTRACT -> if (s.length > 2 && s.none(Char::isDigit)) "Обычно в номере договора есть цифры. Проверь." else ""
            WIFI -> ""
            PASS -> when {
                s.any { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' } -> "Тут русские буквы, а в пароле от вайфая обычно английские. Проверь."
                s.length < 8 -> "Пока знаков: ${s.length}. В пароле их не меньше 8."
                else -> ""
            }
        }
    }
}

/** Название, поле и строчка под ним: ворон сразу отвечает, как понял. */
fun LinearLayout.field(look: Look, name: String, value: String, kind: Kind): EditText {
    addView(context.label(look, 18f).apply { text = name; gravity = Gravity.START }, context.full(8))
    val edit = context.input(look, name, value, kind.type)
    val answer = context.label(look, 18f, true).apply { gravity = Gravity.START; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    var why = ""
    fun show() {
        val s = why.ifEmpty { kind.say(edit.text.toString()) }
        if (answer.text.toString() != s) answer.text = s
        answer.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
    }
    // свой фильтр добавляем после значения: вписанное раньше не режем
    edit.filters = arrayOf(InputFilter { new, start, end, old, from, to ->
        why = ""
        val add = new.subSequence(start, end).toString()
        val let = if (add.isEmpty()) Let("") else kind.let(add, old.subSequence(0, from).toString(), old.subSequence(to, old.length).toString())
        why = let.why
        // когда не впустили ничего, само поле об изменении не скажет
        edit.post { show() }
        if (let.text == add) null else if (let.text.isEmpty()) old.subSequence(from, to) else let.text
    })
    edit.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun afterTextChanged(s: Editable?) = show()
    })
    addView(edit, context.full(4))
    addView(answer, context.full(6))
    show()
    return edit
}
