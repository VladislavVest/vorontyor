package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.concurrent.thread

/** Один раз на телефоне мамы, руками того, кто понимает: все окна с вопросами появляются здесь, а не посреди починки. */
class PrepareActivity : Activity() {
    private class Part(val title: String, val text: String, val button: String, val spare: Boolean? = null, val go: () -> Unit)

    private val xiaomi = listOf("xiaomi", "redmi", "poco").any { it in (Build.MANUFACTURER + " " + Build.BRAND).lowercase() }
    private var at = 0
    /** Что вышло на этом шаге, пусто = ещё не пробовали. */
    private var said = ""
    private var busy = false
    private val results = LinkedHashMap<String, String>()

    private val parts by lazy {
        listOfNotNull(
            Part("Вайфай", "Ворон на пару секунд выключит вайфай и включит обратно. Если телефон спросит, выбери «Разрешить» или «Всегда».", "Проверить вайфай", go = ::wifi),
            Part(
                "Пароль от вайфая", "Если телефон отключится от дома, ворон подключит его сам, а не выйдет, крупно покажет пароль. Впиши название сети и пароль точь-в-точь, большие и маленькие буквы важны.\n\nХранятся только в этом телефоне. В записи и сообщения не попадают.",
                "Запомнить", spare = false, go = { wifiPass(false) },
            ),
            Part(
                "Запасной вайфай", "Если дома ловится ещё одна твоя сеть, впиши и её. Когда в первой не будет интернета, ворон перейдёт на эту, даже если она слабее. А потом спросит, не вернуться ли.\n\nВторой сети нет? Просто пропусти.",
                "Запомнить", spare = true, go = { wifiPass(true) },
            ),
            Part(
                "VPN", "Чтобы ворон мог выключить зависший VPN, телефон один раз спросит про подключение. Нажми «ОК». Ничего через ворона не идёт, он только освобождает место.\n\n" +
                    "Если VPN сейчас включён, он отключится. Нужен, включи его потом обратно.",
                "Дать разрешение", go = ::vpn,
            ),
            Part("Уведомления", "Ворон напишет, когда интернет починен, а приложение свёрнуто. И один раз напомнит накануне оплаты, если в настройках вписано число. Телефон спросит, можно ли показывать уведомления.", "Разрешить уведомления", go = ::askNotify),
            Part("Чтение вслух", "На каждом экране ворона есть кнопка «Прочитать вслух». Нужен русский голос в самом телефоне. Нет его, тогда откроются настройки речи: выбери там русский язык и скачай голос.", "Проверить голос", go = ::voice),
            Part(
                "Ворон на главном экране", "Нажми кнопку «Домой» и найди значок ворона. Поставь на него палец, подержи и перетащи на первый экран, поближе к телефону и сообщениям. Так его не придётся искать.\n\nЗначков два? Лишний, «Починить интернет», удали: подержи на нём палец и выбери «Удалить».",
                "Готово, поставил", go = { done("на месте") },
            ),
            if (!Update.on) null else Part(
                "Обновления", "Чтобы новые версии ставились прямо из ворона, включи ползунок «Разрешить установку из этого источника» и вернись сюда.",
                "Разрешить обновления", go = ::updates,
            ),
            if (!xiaomi) null else Part(
                "Автозапуск", "На Xiaomi, Redmi и POCO без этого напоминание не придёт. Найди в списке «${getString(R.string.app_name)}» и включи ползунок. Проверить сам ворон это не может.",
                "Открыть автозапуск", go = ::autostart,
            ),
        )
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        Reader.init(this)
        build()
    }

    override fun onPause() { Reader.onChange = null; super.onPause() }

    override fun onResume() {
        super.onResume()
        if (parts.getOrNull(at)?.title == "Обновления" && said.isNotEmpty()) done(if (Update.allowed(this)) "можно" else "пока нельзя")
        if (parts.getOrNull(at)?.title == "Чтение вслух" && said.isNotEmpty()) { Reader.onChange = { if (Reader.ready == true) done("русский голос есть") }; Reader.init(this, again = true) }
        if (parts.getOrNull(at)?.title == "Уведомления" && said.isNotEmpty()) done(if (allowed()) "можно" else "пока нельзя")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goBack()

    private fun goBack() {
        if (busy) return
        if (at == 0) finish() else { at--; said = ""; build() }
    }

    private fun build() {
        val look = Look.of(this, Engine.prefs.theme)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(28))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(look.card, 20)
            setPadding(dp(16), dp(16), dp(16), dp(18))
        }
        col.addView(card)
        fun text(s: String, size: Float = 20f, bold: Boolean = false, top: Int = 8) =
            card.addView(label(look, size, bold).apply { text = s; gravity = Gravity.START }, full(top))
        val part = parts.getOrNull(at)
        if (part == null) {
            Engine.prefs.prepared = true
            text("Телефон готов", 28f, true, 0)
            for ((k, v) in results) text("$k: $v")
            val p = Engine.prefs
            if (p.helperPhone.isEmpty()) text("Не вписан телефон друга, который поможет. Это в настройках, раздел «Кого звать на помощь».")
            if (p.ispPhone.isEmpty()) text("Не вписан телефон провайдера, это раздел «Домашний интернет».")
            text("Один раз вместе коснитесь «Починить», чтобы было не страшно.")
            col.addView(button(look, "Готово", true) { finish() }, full(14))
            col.addView(button(look, "Пройти ещё раз", false) { at = 0; said = ""; results.clear(); build() }, full(10))
        } else {
            text("Шаг ${at + 1} из ${parts.size}", 18f, true, 0)
            text(part.title, 28f, true, 2)
            text(part.text)
            if (part.spare != null) {
                val p = Engine.prefs
                val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                text("Название сети", 18f)
                name = input(look, "Название сети", if (part.spare) p.spareName else p.wifiName, plain).also { card.addView(it, full(4)) }
                text("Пароль", 18f)
                pass = input(look, "Пароль", if (part.spare) p.sparePass else p.wifiPass, plain).also { card.addView(it, full(4)) }
            }
            if (said.isNotEmpty()) text("Ответ: $said", 20f, true, 12)
            col.addView(button(look, part.button, said.isEmpty()) { if (!busy) part.go() }, full(14))
            col.addView(button(look, if (said.isEmpty()) "Пропустить" else "Дальше", said.isNotEmpty()) {
                if (!busy) { results.getOrPut(part.title) { "пропустили" }; at++; said = ""; build() }
            }, full(10))
        }
        page(look, col, backBar(look, back = ::goBack))
    }

    private fun done(s: String) {
        val part = parts.getOrNull(at) ?: return
        busy = false
        said = s
        results[part.title] = s
        Engine.note("Подготовка, ${part.title}: $s")
        if (!isDestroyed) build()
    }

    private fun wifi() {
        busy = true
        said = "проверяю…"; build()
        thread {
            val ph = Engine.phone!!
            val was = ph.look().wifiOn
            fun turn(on: Boolean): Boolean {
                val ok = ph.setWifi(on)
                val end = Engine.now() + if (ok) 25_000 else 3_000
                while (ph.look().wifiOn != on && Engine.now() < end) Thread.sleep(200)
                return ph.look().wifiOn == on
            }
            val ok = turn(!was)
            Thread.sleep(500)
            turn(was)
            runOnUiThread { done(if (ok) "можно" else "телефон не дал. Ворон попросит включить вайфай руками и покажет как") }
        }
    }

    private lateinit var name: EditText
    private lateinit var pass: EditText

    private fun wifiPass(spare: Boolean) {
        val p = Engine.prefs
        val n = name.text.toString().trim(); val w = pass.text.toString().trim()
        if (spare) { p.spareName = n; p.sparePass = w } else { p.wifiName = n; p.wifiPass = w }
        if (n.isEmpty()) return done("названия нет, подключать не буду")
        if (spare && p.wifiName.isEmpty()) return done("запомнил, но сначала нужна и первая сеть: вернись на шаг назад и впиши её")
        if (spare && n == p.wifiName) return done("это та же сеть, что и первая")
        if (w.isNotEmpty() && w.length < 8) return done("запомнил, но пароль короче 8 знаков, проверь его")
        busy = true
        thread {
            val mine = Engine.phone!!.mine(spare)
            runOnUiThread {
                done(
                    if (mine == false) "запомнил, но эту сеть уже хранит сам телефон, и переключать её он мне не даёт. Открой настройки вайфая, коснись этой сети и слова «Забыть» или «Удалить». Потом вернись и ещё раз коснись «Запомнить», и телефон подключу я"
                    else "запомнил",
                )
            }
        }
    }

    private fun voice() {
        if (Reader.ready == true) { Reader.read("Кар! Я умею читать вслух."); return done("русский голос есть") }
        said = "русского голоса нет"
        open(Intent("com.android.settings.TTS_SETTINGS"), Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA), Intent(Settings.ACTION_SETTINGS))
    }

    private fun vpn() = try {
        val ask = VpnService.prepare(this)
        if (ask == null) done("можно") else @Suppress("DEPRECATION") startActivityForResult(ask, 1)
    } catch (_: Exception) {
        done("телефон не дал")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == 1) done(if (result == RESULT_OK) "можно" else "отказ. Если окошка не было, в настройках телефона включена «Постоянная VPN»")
    }

    private fun allowed() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** На Android 13 окно с вопросом показывает сам телефон, когда появляется первый канал. */
    private fun askNotify() {
        PayReminder.channel(this)
        if (allowed()) return done("можно")
        said = "спрашиваю…"
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2) else notifySettings()
    }

    private fun notifySettings() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, got: IntArray) {
        if (code != 2) return
        // окно могло и не показаться: тогда ведём в настройки
        if (allowed()) done("можно") else { said = "пока нельзя"; notifySettings() }
    }

    private fun updates() {
        if (Update.allowed(this)) return done("можно")
        said = "пока нельзя"
        open(Update.permission(this))
    }

    @SuppressLint("BatteryLife")
    private fun autostart() {
        val ok = open(
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
        )
        done(if (ok) "открывали настройку" else "телефон не открыл настройку")
    }

    private fun open(vararg tries: Intent): Boolean {
        for (i in tries) try { startActivity(i); return true } catch (_: Exception) { }
        Toast.makeText(this, "Телефон не смог это открыть", Toast.LENGTH_LONG).show()
        return false
    }
}
