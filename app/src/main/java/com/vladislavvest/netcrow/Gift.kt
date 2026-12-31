package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import org.json.JSONObject
import java.util.Base64

/**
 * Настройки, которые помощник вписал за другого. Едут прямо в ссылке, после решётки: эту часть адреса браузер на сервер не отправляет.
 * Своего сервера нет, сам ворон ничего не посылает.
 */
data class Gift(
    val helper: String = "", val helperPhone: String = "", val wifi: String = "", val wifiPass: String = "", val spare: String = "", val sparePass: String = "",
    val isp: String = "", val contract: String = "", val day: Int = 0,
) {
    val empty get() = this == Gift()

    /** Конец ссылки «e»: видно, что дошла целиком, и последним знаком не бывает чёрточка, которую мессенджер принял бы за конец адреса. */
    fun link(): String = BuildConfig.LINK + TAG + Base64.getUrlEncoder().withoutPadding().encodeToString(json().toByteArray()) + "e"

    fun json(): String = JSONObject().apply {
        for ((k, v) in listOf("h" to helper, "hp" to helperPhone, "w" to wifi, "wp" to wifiPass, "s" to spare, "sp" to sparePass, "i" to isp, "c" to contract)) if (v.isNotEmpty()) put(k, v)
        if (day > 0) put("d", day)
    }.toString()

    companion object {
        const val TAG = "#1"

        /** raw = свой черновик: отдаём как вписали, даже с ошибкой, чтобы было что поправить. */
        fun parse(json: String, raw: Boolean = false): Gift = JSONObject(json).run {
            // чужому тексту не верим: коротко и без переносов, в телефоне только то, что бывает в номере
            fun text(k: String) = optString(k).replace(Regex("\\p{Cntrl}"), " ").trim().take(64)
            fun phone(k: String) = if (raw) text(k) else text(k).filter { it.isDigit() || it in "+-() " }.trim().take(24).takeIf { p -> p.count { it.isDigit() } >= 3 }.orEmpty()
            Gift(text("h"), phone("hp"), text("w"), text("wp"), text("s"), text("sp"), phone("i"), text("c"), optInt("d").takeIf { raw || it in 1..31 } ?: 0)
        }.let { g ->
            if (raw) g else g.copy(wifiPass = if (g.wifi.isEmpty()) "" else g.wifiPass, spare = if (g.spare == g.wifi) "" else g.spare, sparePass = if (g.spare.isEmpty() || g.spare == g.wifi) "" else g.sparePass)
        }

        /** Из ссылки или из целого сообщения со ссылкой. null = ссылка пришла не целиком или не наша. */
        fun read(text: String): Gift? = try {
            Regex("(?:#|/)1([A-Za-z0-9_-]{8,4000})e(?![A-Za-z0-9_-])").find(text)?.let { parse(String(Base64.getUrlDecoder().decode(it.groupValues[1]))) }?.takeIf { !it.empty }
        } catch (_: Exception) { null }

        /** Что вписано на этом телефоне сейчас. */
        fun mine() = Engine.prefs.let { Gift(it.helper, it.helperPhone, it.wifiName, it.wifiPass, it.spareName, it.sparePass, it.ispPhone, it.contract, Engine.payment.day) }
    }
}

/** Одна строка того, что меняется. Название сети и пароль идут вместе: от разных сетей они бесполезны. was пусто = было не вписано. */
class Change(val title: String, val was: String, val will: String, val write: () -> Unit)

fun changes(g: Gift): List<Change> {
    val p = Engine.prefs
    val now = Gift.mine()
    val out = ArrayList<Change>()
    fun wifi(n: String, w: String) = if (n.isEmpty()) "" else n + if (w.isEmpty()) ", без пароля" else ", пароль ••••••••"
    fun add(title: String, was: String, will: String, same: Boolean, write: () -> Unit) { if (will.isNotEmpty() && !same) out += Change(title, was, will, write) }
    fun who(n: String, t: String) = listOf(n, t).filter { it.isNotEmpty() }.joinToString(", ")
    add("Кто поможет", who(now.helper, now.helperPhone), who(g.helper, g.helperPhone), now.helper == g.helper && now.helperPhone == g.helperPhone) { p.helper = g.helper; p.helperPhone = g.helperPhone }
    fun other(n1: String, n2: String) = if (n1 == n2) " (другой пароль)" else ""
    add("Вайфай", wifi(now.wifi, now.wifiPass), wifi(g.wifi, g.wifiPass) + other(now.wifi, g.wifi).takeIf { g.wifi.isNotEmpty() }.orEmpty(), now.wifi == g.wifi && now.wifiPass == g.wifiPass) { p.wifiName = g.wifi; p.wifiPass = g.wifiPass }
    add("Запасной вайфай", wifi(now.spare, now.sparePass), wifi(g.spare, g.sparePass) + other(now.spare, g.spare).takeIf { g.spare.isNotEmpty() }.orEmpty(), now.spare == g.spare && now.sparePass == g.sparePass) { p.spareName = g.spare; p.sparePass = g.sparePass }
    add("Телефон провайдера", now.isp, g.isp, now.isp == g.isp) { p.ispPhone = g.isp }
    add("Номер договора", now.contract, g.contract, now.contract == g.contract) { p.contract = g.contract }
    fun day(d: Int) = if (d == 0) "" else "$d-го числа"
    add("Оплата интернета", day(now.day), day(g.day), now.day == g.day) { Engine.payment.day = g.day }
    return out
}

/** Помощник вписывает всё за маму и отправляет ссылку через обычное окно «Поделиться». */
class SendActivity : Activity() {
    private val edits = LinkedHashMap<String, EditText>()
    private var gift: Gift? = null
    private var bad = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        build()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (gift != null) { gift = null; build() } else { save(); finish() } }

    /** Вписанное не теряем: ушли посмотреть пароль и вернулись, или захотели отправить ещё раз. */
    override fun onPause() { save(); super.onPause() }

    private fun draft(): Gift = Engine.prefs.p.getString("gift", null)?.let { try { Gift.parse(it, raw = true) } catch (_: Exception) { null } } ?: Gift()

    private fun typed(k: String) = edits.getValue(k).text.toString().trim()

    private fun form() = Gift(typed("h"), typed("hp"), typed("w"), typed("wp"), typed("s"), typed("sp"), typed("i"), typed("c"), typed("d").toIntOrNull() ?: 0)

    private fun save() { if (gift == null) Engine.prefs.p.edit().putString("gift", form().json()).apply() }

    private fun check(): String {
        val g = form()
        fun short(s: String) = s.isNotEmpty() && s.count { it.isDigit() } < 3
        return when {
            g.empty && typed("d").isEmpty() -> "Впиши хоть что-нибудь."
            g.helper.isNotEmpty() && g.helperPhone.isEmpty() || short(g.helperPhone) -> "Проверь свой телефон."
            g.wifi.isEmpty() && g.wifiPass.isNotEmpty() || g.spare.isEmpty() && g.sparePass.isNotEmpty() -> "Пароль есть, а названия вайфая нет."
            g.wifiPass.length in 1..7 || g.sparePass.length in 1..7 -> "Пароль от вайфая короче 8 знаков, проверь его."
            g.spare.isNotEmpty() && g.spare == g.wifi -> "Запасной вайфай тот же, что и первый."
            short(g.isp) -> "Проверь телефон провайдера."
            typed("d").isNotEmpty() && g.day !in 1..31 -> "Число оплаты бывает от 1 до 31."
            else -> ""
        }
    }

    private fun build() {
        val look = Look.of(this, Engine.prefs.theme)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(28)) }
        fun card() = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(look.card, 20)
            setPadding(dp(16), dp(16), dp(16), dp(18))
            col.addView(this, full(12))
        }
        fun LinearLayout.text(s: String, size: Float = 19f, bold: Boolean = false, top: Int = 8) = addView(label(look, size, bold).apply { text = s; gravity = Gravity.START }, full(top))
        val g = gift
        if (g != null) {
            card().apply {
                text("Ссылка готова", 28f, true, 0)
                if (g.wifiPass.isNotEmpty() || g.sparePass.isNotEmpty()) text("Внутри пароль от вайфая. Его увидит любой, у кого есть ссылка, поэтому отправляй её только маме, не в общий чат.", 21f, true)
                text("Сейчас телефон спросит, чем отправить. Выбери Телеграм или другой мессенджер, где вы переписываетесь. В СМС ссылка не влезет в одно сообщение и выйдет дороже.")
                text("Мама коснётся ссылки, её ворон всё покажет и спросит, заполнить ли. Потом сообщение со ссылкой лучше удалить у обоих.")
            }
            col.addView(button(look, "Отправить", true) { Sounds.play(Snd.TAP); share(g) }, full(14))
            col.addView(button(look, "Поправить", false) { Sounds.play(Snd.TAP); gift = null; build() }, full(10))
        } else {
            val d = draft()
            edits.clear()
            card().apply {
                text("Ссылка для мамы", 28f, true, 0)
                text("Впиши за маму то, что знаешь, остальное оставь пустым. На мамином телефоне уже должен стоять ворон ${getString(R.string.app_name)}.")
                text("Это её настройки, твои собственные не изменятся.")
            }
            val words = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            val exact = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            fun part(head: String, vararg f: Triple<String, Pair<String, String>, Int>) = card().apply {
                text(head, 23f, true, 0)
                for ((k, v, t) in f) { text(v.first, 18f); edits[k] = input(look, v.first, v.second, t).also { addView(it, full(4)) } }
            }
            part("Кому маме звонить", Triple("h", "Введите имя" to d.helper, words), Triple("hp", "Телефон (например, 8 900 000-00-00)" to d.helperPhone, InputType.TYPE_CLASS_PHONE))
            part("Мамин вайфай", Triple("w", "Название сети, точь-в-точь" to d.wifi, exact), Triple("wp", "Пароль" to d.wifiPass, exact))
            part("Запасной вайфай, если есть", Triple("s", "Название сети, точь-в-точь" to d.spare, exact), Triple("sp", "Пароль" to d.sparePass, exact))
            part(
                "Мамин провайдер", Triple("i", "Телефон провайдера" to d.isp, InputType.TYPE_CLASS_PHONE), Triple("d", "Какого числа платить (например, 5)" to (if (d.day > 0) "${d.day}" else ""), InputType.TYPE_CLASS_NUMBER),
                Triple("c", "Номер договора" to d.contract, InputType.TYPE_CLASS_TEXT),
            )
            if (bad.isNotEmpty()) card().text(bad, 20f, true, 0)
            col.addView(button(look, "Сделать ссылку", true) {
                Sounds.play(Snd.TAP)
                bad = check(); save()
                if (bad.isEmpty()) gift = form()
                build()
            }, full(14))
        }
        @Suppress("DEPRECATION")
        val scroll = page(look, col, backBar(look) { onBackPressed() }, if (g == null) null else done(look, main = false))
        if (bad.isNotEmpty() && gift == null) scroll.post { scroll.fullScroll(android.view.View.FOCUS_DOWN) }
    }

    /** Отправляет человек сам, в обычном окне телефона. */
    private fun share(g: Gift) = startActivity(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Это настройки для твоего ворона ${getString(R.string.app_name)}. Коснись ссылки один раз:\n${g.link()}"), "Кому отправить"),
    )
}

/** Мама коснулась ссылки. Показываем, что пришло, и ничего не меняем без «Да». */
class GetActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        ask(Gift.read(intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.dataString.orEmpty()))
    }

    private fun screen(scene: Scene, title: String, vararg buttons: Pair<String, () -> Unit>, fill: LinearLayout.(Look) -> Unit) {
        val look = Look.of(this, Engine.prefs.theme)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(6), dp(16), dp(28)) }
        col.addView(CrowView(this).apply { show(scene) }, LinearLayout.LayoutParams(dp(150), dp(150)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(6) })
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(look.card, 20)
            setPadding(dp(16), dp(16), dp(16), dp(18))
            addView(label(look, 28f, true).apply { text = title })
            fill(look)
        })
        val since = Engine.now()
        for ((i, b) in buttons.withIndex()) col.addView(button(look, b.first, i == 0) { if (i > 0 || Engine.now() - since > 600) { Sounds.play(Snd.TAP); b.second() } }, full(if (i == 0) 14 else 10))
        page(look, col, backBar(look) { finish() })
    }

    private fun LinearLayout.text(look: Look, s: String, size: Float = 20f, bold: Boolean = false, top: Int = 8) =
        addView(label(look, size, bold).apply { text = s; gravity = Gravity.START }, full(top))

    private fun ask(g: Gift?) {
        if (g == null) return screen(Scene.SAD, "Ссылка не прочиталась", "Понятно" to ::crow) { text(it, "Наверное, она пришла не целиком. Попроси прислать её ещё раз.") }
        val all = changes(g)
        if (all.isEmpty()) return screen(Scene.JOY, "Всё уже вписано", "К ворону" to ::crow) { text(it, "В ссылке то же самое, что у меня уже есть. Делать ничего не надо.") }
        val clash = all.filter { it.was.isNotEmpty() }
        val fresh = all - clash.toSet()
        val trust = "Ссылку прислал свой человек? Тогда смело соглашайся. Прислал незнакомый? Ничего не меняй."
        if (clash.isEmpty()) return screen(Scene.HELLO, "Тебе прислали настройки", "Да, заполнить" to { write(all) }, "Нет, не надо" to ::crow) { l ->
            text(l, "Впишу вот что:")
            for (x in fresh) { text(l, x.title, 17f, top = 12); text(l, x.will, 21f, true, 0) }
            text(l, trust, top = 14)
        }
        screen(Scene.ASK, "Здесь уже вписано другое", "Заменить" to { write(all) }, "Оставить как есть" to { if (fresh.isEmpty()) crow() else write(fresh) }) { l ->
            for (x in clash) { text(l, x.title, 17f, top = 12); text(l, "Сейчас: ${x.was}", 20f, top = 0); text(l, "Станет: ${x.will}", 21f, true, 2) }
            if (fresh.isNotEmpty()) {
                text(l, "А это пустое, впишу в любом случае:", top = 14)
                for (x in fresh) { text(l, x.title, 17f, top = 10); text(l, x.will, 21f, true, 0) }
            }
            text(l, trust + if (fresh.isEmpty()) "" else " Для этого коснись «Шаг назад».", top = 14)
        }
    }

    private fun write(what: List<Change>) {
        what.forEach { it.write() }
        PayReminder.schedule(this)
        // настраивал помощник, так что знакомство маме уже не нужно
        Engine.prefs.setupDone = true
        Engine.note("Заполнили по ссылке: ${what.joinToString { it.title }}")
        screen(Scene.JOY, "Готово!", "К ворону" to ::crow) { l ->
            text(l, "Вписал: ${what.joinToString(", ") { it.title.lowercase() }}.")
            text(l, "Пропадёт интернет, открой меня, а дальше я подскажу.")
        }
    }

    private fun crow() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
