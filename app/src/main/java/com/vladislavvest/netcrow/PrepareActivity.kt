package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.concurrent.thread

/** Что уже настроено. Где можно, смотрим на самом деле, а не вспоминаем. */
object Setup {
    enum class State(val word: String) { DONE("готово"), SKIPPED("пропущено"), NONE("не настроено") }

    /** Порядок шагов. alone = нужен и тому, кто ставит себе. */
    enum class Item(val title: String, val alone: Boolean = true) {
        WIFI("Вайфай"), VPN("VPN"), NOTES("Уведомления"), UPDATES("Обновления"), START("Автозапуск"), PASS("Пароль от вайфая"), SPARE("Запасной вайфай"),
        FRIEND("Кого звать на помощь"), HOME("Домашний интернет"), VOICE("Чтение вслух", false), ICON("Ворон на первом экране", false)
    }

    private val xiaomi get() = listOf("xiaomi", "redmi", "poco").any { it in (Build.MANUFACTURER + " " + Build.BRAND).lowercase() }

    fun items() = Item.entries.filter { (it.alone || !Engine.prefs.self) && (it != Item.UPDATES || Update.on) && (it != Item.START || xiaomi) }

    fun mark(i: Item, s: State) = Engine.prefs.p.edit().putString("setup_${i.name}", s.name).apply()

    fun state(c: Context, i: Item): State {
        val p = Engine.prefs
        val said = State.entries.firstOrNull { it.name == p.p.getString("setup_${i.name}", null) } ?: State.NONE
        val real = when (i) {
            Item.NOTES -> c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
            Item.UPDATES -> Update.allowed(c)
            Item.PASS -> p.wifiName.isNotEmpty()
            Item.SPARE -> p.spareName.isNotEmpty()
            Item.FRIEND -> p.helperPhone.isNotEmpty()
            Item.HOME -> p.ispPhone.isNotEmpty() || Engine.payment.day > 0
            Item.VOICE -> Reader.ready == true
            // спросить телефон о них нельзя: VPN от одного вопроса отключается
            Item.WIFI, Item.VPN, Item.START, Item.ICON -> return said
        }
        return if (real) State.DONE else if (said == State.SKIPPED) said else State.NONE
    }
}

/** Знакомство и настройка по шагам, руками того, кто понимает: все окна с вопросами появляются здесь, а не посреди починки. */
class PrepareActivity : Activity() {
    private class Field(val name: String, val value: String, val type: Int)
    /** why = зачем это нужно, одной фразой; how = что сделать. */
    private class Part(val item: Setup.Item, val why: String, val how: String, val button: String, val fields: () -> List<Field> = { emptyList() }, val go: () -> Unit)

    /** -1 = приветствие. */
    private var at = -1
    /** Что вышло на этом шаге, пусто = ещё не пробовали. */
    private var said = ""
    private var good = false
    private var busy = false
    private val edits = ArrayList<EditText>()
    /** Сеть уже хранит сам телефон: просим забыть её. null = такого экрана нет. */
    private var forget: Boolean? = null
    /** Уходили в настройки вайфая: вернёмся и сами проверим. */
    private var went = false
    /** Телефон не даёт ворону сохранять никакие сети: забывать их незачем. */
    private var blocked = false
    /** Вайфай сейчас ни к чему не подключён: первым делом вернуть интернет. */
    private var lost = false
    /** Окно «Сохранить сеть?» не помогло или сеть уже в телефоне: выбирать в списке. */
    private var listed = false

    private val parts get() = Setup.items().map(::part)

    private fun part(i: Setup.Item): Part {
        val p = Engine.prefs
        val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        return when (i) {
            Setup.Item.WIFI -> Part(i, "Чтобы я сам включал вайфай и перезапускал его, когда он завис.", "Сейчас я на пару секунд выключу вайфай и включу обратно. Если телефон спросит, выбери «Разрешить» или «Всегда».", "Проверить вайфай", go = ::wifi)
            Setup.Item.VPN -> Part(
                i, "Чтобы я мог выключить VPN, когда он завис и никуда не пускает.", "Телефон один раз спросит про подключение, коснись «ОК». Через меня ничего не идёт, я только освобождаю место.\n\nЕсли VPN сейчас включён, он отключится. Нужен, включи его потом обратно.",
                "Дать разрешение", go = ::vpn,
            )
            Setup.Item.NOTES -> Part(i, "Чтобы сказать «Готово, интернет есть», когда я свёрнут, и напомнить про оплату.", "Телефон спросит, можно ли показывать уведомления. Коснись «Разрешить».", "Разрешить уведомления", go = ::askNotify)
            Setup.Item.UPDATES -> Part(i, "Чтобы новые версии ставились прямо отсюда, без поиска файлов.", "Включи ползунок «Разрешить установку из этого источника» и вернись сюда.", "Разрешить обновления", go = ::updates)
            Setup.Item.START -> Part(i, "Чтобы напоминания приходили: без этого Xiaomi, Redmi и POCO их не пускают.", "Найди в списке «${getString(R.string.app_name)}» и включи ползунок.", "Открыть автозапуск", go = ::autostart)
            Setup.Item.PASS -> Part(
                i, "Чтобы я сам подключил телефон к дому, если он отключится. Не выйдет, крупно покажу пароль.", "Впиши название сети и пароль точь-в-точь, большие и маленькие буквы важны. Они хранятся только в этом телефоне.",
                "Запомнить", { listOf(Field("Название сети", p.wifiName, plain), Field("Пароль", p.wifiPass, plain)) },
            ) { wifiPass(false) }
            Setup.Item.SPARE -> Part(
                i, "Чтобы перейти на вторую сеть, когда в первой нет интернета. Потом спрошу, не вернуться ли.", "Если дома ловится ещё одна твоя сеть, впиши и её. Второй сети нет? Просто пропусти.",
                "Запомнить", { listOf(Field("Название сети", p.spareName, plain), Field("Пароль", p.sparePass, plain)) },
            ) { wifiPass(true) }
            Setup.Item.FRIEND -> Part(
                i, "Чтобы, если я не справлюсь, осталось коснуться «Написать другу» или «Позвонить другу».", "Сам я ничего не отправляю, только готовлю сообщение и набираю номер.",
                "Запомнить", {
                    listOf(
                        Field("Введите имя", p.helper, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS),
                        Field("Телефон (например, 8 900 000-00-00)", p.helperPhone, InputType.TYPE_CLASS_PHONE),
                    )
                }, ::friend,
            )
            Setup.Item.HOME -> Part(
                i, "Чтобы напомнить про оплату накануне и помочь позвонить провайдеру.", "Всё это есть в квитанции или в договоре. Чего не знаешь, оставь пустым.",
                "Запомнить", {
                    listOf(
                        Field("Телефон провайдера", p.ispPhone, InputType.TYPE_CLASS_PHONE),
                        Field("Какого числа платить (например, 5)", Engine.payment.day.takeIf { it > 0 }?.toString().orEmpty(), InputType.TYPE_CLASS_NUMBER),
                        Field("Номер договора", p.contract, InputType.TYPE_CLASS_TEXT),
                    )
                }, ::home,
            )
            Setup.Item.VOICE -> Part(i, "Чтобы тот, кому трудно читать, коснулся «Прочитать вслух» и слушал.", "Нужен русский голос в самом телефоне. Нет его, тогда откроются настройки речи: выбери там русский язык и скачай голос.", "Проверить голос", go = ::voice)
            Setup.Item.ICON -> Part(
                i, "Чтобы меня не пришлось искать, когда интернет пропадёт.", "Выйди на главный экран и найди значок ворона. Поставь на него палец, подержи и перетащи на первый экран, поближе к телефону и сообщениям. Потом вернись сюда.\n\nРядом есть лишний значок «Починить интернет»? Подержи на нём палец и выбери «Удалить».",
                "Значок на месте",
            ) { done(true, "значок на месте") }
        }
    }

    /** Открыли из настроек поправить что-то одно. null = идём по всем шагам. */
    private val only get() = intent.getStringExtra(ONLY)

    private val now get() = Setup.items().getOrNull(at)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        Reader.init(this)
        at = state?.getInt("at", -1) ?: Setup.items().indexOfFirst { it.name == only }
        build()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("at", at) }

    override fun onPause() { Reader.onChange = null; super.onPause() }

    /** Вернулись из настроек телефона: смотрим, что вышло на самом деле. */
    override fun onResume() {
        super.onResume()
        if (went) { went = false; forget?.let(::keep); return }
        if (said.isEmpty() || good) return
        when (now) {
            Setup.Item.UPDATES -> done(Update.allowed(this), if (Update.allowed(this)) "обновления разрешены" else "пока не разрешено")
            Setup.Item.NOTES -> done(allowed(), if (allowed()) "уведомления разрешены" else "пока не разрешено")
            Setup.Item.VOICE -> { Reader.onChange = { if (Reader.ready == true) done(true, "русский голос есть") }; Reader.init(this, again = true) }
            else -> {}
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goBack()

    private fun goBack() { if (busy) return; if (forget != null) { forget = null; said = ""; build() } else if (only != null) finish() else if (at < 0) later() else turn(at - 1) }

    private fun turn(to: Int) { at = to; said = ""; good = false; build() }

    private fun choose(self: Boolean) { Engine.prefs.self = self; Engine.prefs.setupDone = true; turn(0) }

    /** «Потом»: больше сами не спрашиваем, напоминание лежит в настройках. */
    private fun later() { Engine.prefs.setupDone = true; finish() }

    private fun build() {
        val look = Look.of(this, Engine.prefs.theme)
        edits.clear()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(28))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(look.card, 20)
            setPadding(dp(16), dp(16), dp(16), dp(18))
        }
        fun text(s: String, size: Float = 20f, bold: Boolean = false, top: Int = 8, middle: Boolean = false) =
            card.addView(label(look, size, bold).apply { text = s; if (!middle) gravity = Gravity.START }, full(top))
        /** Под названием мелко, что будет, если выбрать. */
        fun two(name: String, what: String) = SpannableString("$name\n$what").apply { setSpan(RelativeSizeSpan(.72f), name.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        fun add(s: CharSequence, main: Boolean, press: () -> Unit) = col.addView(button(look, s, main) { if (!busy) { Sounds.play(Snd.TAP); press() } }, full(if (main) 14 else 10))
        fun crow(s: Scene) = col.addView(CrowView(this).apply { show(s) }, LinearLayout.LayoutParams(dp(180), dp(180)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(8) })
        val all = parts
        val part = all.getOrNull(at)
        if (at < 0) {
            crow(Scene.HELLO)
            col.addView(card)
            text("Привет! Я ${getString(R.string.app_name)}, чиню интернет", 28f, true, 0, true)
            text("Кто меня настраивает?", 24f, true, 12, true)
            text("Это пара минут. Любой шаг можно пропустить, чинить я всё равно буду.", middle = true)
            add(two("Ставлю маме или папе", "Спрячу настройки от случайных касаний, предложу чтение вслух"), true) { choose(false) }
            add(two("Себе", "На два шага короче, настройки открыты сразу"), false) { choose(true) }
            add(two("Потом", "Чинить буду и так, настройка в шестерёнке"), false, ::later)
        } else if (forget != null && (blocked || lost)) {
            // сети в телефоне уже нет или трогать её нам не дают: пусть сохранит сам телефон, пароль подставим
            val spare = forget == true
            val (n, w) = names(spare)
            val ask = if (listed) null else saveIntent(n, w)
            col.addView(card)
            text(if (lost) "Вернём вайфай" else "Телефон не разрешает", 28f, true, 0)
            text(if (!lost) "Сохранять сети этот телефон мне не даёт. Забывать ничего не нужно, вайфай и так работает." else if (ask != null) "Включить эту сеть сам я не могу: телефон не даёт. Зато он сохранит её сам, и вайфай заработает." else "Включить эту сеть сам я не могу: телефон не даёт. Зато это можешь сделать ты, я подскажу.", 21f)
            if (lost && ask != null) text("Коснись большой кнопки ниже. Телефон спросит, сохранить ли сеть «$n». Коснись «Сохранить» или «Да». Пароль вводить не надо, я его подставил.", top = 14)
            else if (lost) text("Коснись большой кнопки ниже и выбери в списке «$n». Спросит пароль? Я его скопировал: подержи палец в пустой строке и коснись «Вставить».", top = 14)
            if (blocked) text("Хочешь, чтобы сети включал я? Открой разрешения, найди строчку про Wi-Fi и выбери «Разрешить» или «Всегда». Потом вернись сюда.", top = 14)
            if (said.isNotEmpty()) text(said, 20f, true, 12)
            if (lost) add("Подключить", true) {
                if (ask != null) try { @Suppress("DEPRECATION") startActivityForResult(ask, 3); return@add } catch (_: Exception) { }
                getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Пароль", w))
                went = open(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
            if (blocked) add("Открыть разрешения", !lost) { went = permissions() }
            add(two("Оставить так", "Тогда буду просить тебя подключать её руками"), false) { leave() }
            text(Engine.phone!!.why(), 15f, top = 14)
        } else if (forget != null) {
            val spare = forget == true
            val p = Engine.prefs
            col.addView(card)
            text("Остался один шаг", 28f, true, 0)
            text("Ничего не сломано. Сеть «${if (spare) p.spareName else p.wifiName}» телефон сохранил сам, и Android не даёт мне её включать. Пусть он один раз её забудет, а я сохраню её заново и смогу подключать.", 21f)
            val w = if (spare) p.sparePass else p.wifiPass
            if (w.isNotEmpty()) text("Сначала проверь, верный ли пароль: «$w». Из телефона он сотрётся.", 19f, true, 14)
            text("1. Коснись большой кнопки ниже. Откроется список сетей.\n\n2. Найди там «${if (spare) p.spareName else p.wifiName}» и коснись стрелочки или шестерёнки рядом с ней.\n\n3. Коснись «Удалить сеть» или «Забыть».\n\n4. Вернись сюда. Остальное я сделаю сам.", top = 14)
            if (said.isNotEmpty()) text(said, 20f, true, 12)
            add("Открыть вайфай", true) { went = open(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            add(two("Оставить так", "Тогда буду просить тебя подключать её руками"), false) { leave() }
        } else if (part == null) {
            Engine.prefs.prepared = true
            val self = Engine.prefs.self
            crow(Scene.JOY)
            col.addView(card)
            text(if (self) "Готово!" else "Готово! Отдавай телефон", 28f, true, 0, true)
            text(if (self) "Пропадёт интернет, открой меня и коснись «Починить». Остальное я сделаю сам." else "Маме или папе нужна одна кнопка: «Починить». Один раз коснитесь её вместе, чтобы было не страшно.", middle = true)
            for (i in Setup.items()) Setup.state(this, i).let { text("${i.title}: ${it.word}", 19f, it == Setup.State.DONE) }
            text("Пропущенное можно настроить потом: шестерёнка на главном экране.", 18f)
            add("К ворону", true) { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish() }
        } else {
            col.addView(card)
            if (only == null) text("Шаг ${at + 1} из ${all.size}", 18f, true, 0)
            text(part.item.title, 28f, true, 2)
            text(part.why, 21f, true)
            text(part.how)
            for (f in part.fields()) {
                text(f.name, 18f)
                edits += input(look, f.name, f.value, f.type).also { card.addView(it, full(4)) }
            }
            if (said.isNotEmpty()) text(if (busy) said else (if (good) "Готово: " else "Пока нет: ") + said, 20f, true, 12)
            add(part.button, !good, part.go)
            if (only != null) add(if (good) "Готово" else "Не менять", good, ::finish)
            else add(if (good) "Дальше" else "Пропустить", good) {
                if (!good && Setup.state(this, part.item) != Setup.State.DONE) Setup.mark(part.item, Setup.State.SKIPPED)
                turn(at + 1)
            }
        }
        page(look, col, backBar(look, back = ::goBack))
    }

    private fun done(ok: Boolean, s: String) {
        val i = now ?: return
        busy = false
        said = s; good = ok
        Setup.mark(i, if (ok) Setup.State.DONE else Setup.State.NONE)
        Engine.note("Настройка, ${i.title}: ${if (ok) "готово" else "пока нет"}")
        if (!isDestroyed) build()
    }

    /** Ждём ответа телефона или другой программы. */
    private fun waiting(s: String) { said = s; good = false }

    private fun wifi() {
        busy = true
        waiting("проверяю…"); build()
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
            runOnUiThread { done(ok, if (ok) "вайфай я включаю сам" else "телефон не дал. Когда понадобится, попрошу включить вайфай руками и покажу как") }
        }
    }

    companion object { const val ONLY = "only" }

    private fun typed(n: Int) = edits[n].text.toString().trim()

    private fun wifiPass(spare: Boolean) {
        val p = Engine.prefs
        val n = typed(0); val w = typed(1)
        if (spare) { p.spareName = n; p.sparePass = w } else { p.wifiName = n; p.wifiPass = w }
        if (n.isEmpty()) return done(false, "впиши название сети")
        if (spare && p.wifiName.isEmpty()) return done(false, "сначала нужна и первая сеть. Вернись на шаг назад и впиши её")
        if (spare && n == p.wifiName) return done(false, "это та же сеть, что и первая")
        if (w.isNotEmpty() && w.length < 8) return done(false, "пароль короче 8 знаков, проверь его")
        keep(spare)
    }

    private fun names(spare: Boolean) = Engine.prefs.let { if (spare) it.spareName to it.sparePass else it.wifiName to it.wifiPass }

    private fun leave() { forget = null; done(true, "запомнил. Подключать эту сеть попрошу тебя") }

    private fun joined(ph: Phone, ms: Long): Boolean {
        val end = Engine.now() + ms
        while (!ph.look().wifiConnected && Engine.now() < end && !isDestroyed) Thread.sleep(200)
        return ph.look().wifiConnected
    }

    /** Просим телефон отдать сеть. По возвращении из настроек «Запомнить» нажимать уже не надо. */
    private fun keep(spare: Boolean) {
        busy = true
        val again = forget != null
        if (!again) listed = false
        said = if (again) "Проверяю и подключаю, это до минуты…" else "запоминаю…"; good = false; build()
        thread {
            val ph = Engine.phone!!
            val off = !ph.look().wifiConnected
            var mine = ph.mine(spare)
            // забытая сеть исчезает из телефона не в ту же секунду
            var n = 0
            while (again && mine == false && n++ < 4) { Thread.sleep(1_000); mine = ph.mine(spare) }
            val s = ph.look()
            val no = mine == false && ph.saves() == false
            val on = if (off && mine == true) joined(ph, 25_000) else if (off && again && s.wifiOn) joined(ph, 10_000) else s.wifiConnected
            val may = ph.allowed()
            // новую сеть телефон мог сразу и занять, а жить надо на домашней
            if (spare && mine == true) home(ph)
            Engine.note("Настройка, сеть ${if (spare) "запасная" else "домашняя"}: " + (if (mine == true) "храню сам" else if (no) "телефон не даёт сохранять сети" else if (mine == false) "хранит сам телефон" else "не понять") + if (on) "" else ", вайфай не подключён")
            runOnUiThread {
                busy = false
                blocked = no && !may
                lost = s.wifiOn && !on && (again || no) && mine != true
                if (no && may && (on || !s.wifiOn)) {
                    // разрешение ни при чём: Android больше не даёт программам включать сети, и пугать этим незачем
                    forget = null
                    done(true, "запомнил. Сети этот телефон включает только сам. Понадобится эта, я открою нужное окно, а ты подтвердишь")
                } else if (mine == true || mine == null && !again) {
                    forget = null
                    if (on || !s.wifiOn) done(true, if (again) "эту сеть теперь подключу сам" else "запомнил")
                    else done(false, "запомнил, но подключиться не вышло. Проверь название и пароль, подойди ближе к коробочке с рожками и коснись «Запомнить» ещё раз")
                } else {
                    forget = spare
                    said = if (!again) "" else if (!s.wifiOn) "Вайфай выключен. Включи его, и я проверю снова." else if (blocked) "Разрешения пока нет." else if (lost) "" else "Сеть пока ещё в телефоне. Попробуй шаги 2 и 3 ещё раз."
                    if (!isDestroyed) build()
                }
            }
        }
    }

    /** Окно «Сохранить сеть?» закрыли. Верим не ответу, а тому, подключился ли телефон. */
    private fun savedByPhone() {
        busy = true; said = "Жду, пока телефон подключится…"; build()
        thread {
            val on = joined(Engine.phone!!, 20_000)
            runOnUiThread {
                busy = false
                if (on) { forget = null; done(true, "вайфай подключён, сеть хранит телефон. Когда понадобится её включить, попрошу тебя") }
                else { listed = true; said = "Пока не подключился. Попробуем через список сетей."; if (!isDestroyed) build() }
            }
        }
    }

    /** У Xiaomi разрешения живут в своей программе, у остальных на странице приложения. */
    private fun permissions() = open(
        Intent("miui.intent.action.APP_PERM_EDITOR").setPackage("com.miui.securitycenter").putExtra("extra_pkgname", packageName),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
    )

    /** Запасную сохранили, возвращаемся на домашнюю. Имя сети не видно, поэтому ждём смены подключения; не сменилось, значит, уже на ней. */
    private fun home(ph: Phone) {
        val was = ph.look()
        val ok = ph.join(false)
        if (ok) {
            val from = Engine.now()
            while (Engine.now() - from < 15_000) {
                val s = ph.look()
                if (s.wifiConnected && (s.wifiId != was.wifiId || Engine.now() - from > 6_000)) break
                Thread.sleep(200)
            }
        }
        ph.settle()
        Engine.note("Запасную запомнили, вернуться на домашнюю: телефон ${if (ok) "принял" else "отказал"}")
    }

    private fun friend() {
        val p = Engine.prefs
        p.helper = typed(0); p.helperPhone = typed(1)
        if (p.helperPhone.count { it.isDigit() } < 3) done(false, "впиши телефон, без него писать и звонить некому") else done(true, "запомнил")
    }

    private fun home() {
        val p = Engine.prefs
        p.ispPhone = typed(0); p.contract = typed(2)
        val day = typed(1).toIntOrNull()?.takeIf { it in 1..31 } ?: 0
        if (day != Engine.payment.day) {
            Engine.payment.day = day
            PayReminder.schedule(this)
        }
        when {
            typed(1).isNotEmpty() && day == 0 -> done(false, "число оплаты бывает от 1 до 31")
            day == 0 && p.ispPhone.isEmpty() -> done(false, "впиши телефон провайдера или число оплаты")
            else -> done(true, "запомнил" + if (day > 0) ". " + payWords("$day") else "")
        }
    }

    private fun voice() {
        if (Reader.ready == true) { Reader.read("Кар! Я умею читать вслух."); return done(true, "русский голос есть") }
        waiting("русского голоса нет")
        open(Intent("com.android.settings.TTS_SETTINGS"), Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA), Intent(Settings.ACTION_SETTINGS))
        build()
    }

    private fun vpn() = try {
        val ask = VpnService.prepare(this)
        if (ask == null) done(true, "VPN я выключаю сам") else @Suppress("DEPRECATION") startActivityForResult(ask, 1)
    } catch (_: Exception) {
        done(false, "телефон не дал")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == 3 && forget != null) return if (alreadySaved(data)) { listed = true; said = "Эта сеть в телефоне уже есть, осталось её выбрать."; build() } else savedByPhone()
        if (request == 1 && now == Setup.Item.VPN) done(result == RESULT_OK, if (result == RESULT_OK) "VPN я выключаю сам" else "разрешения нет. Если окошка не было, в настройках телефона включена «Постоянная VPN»")
    }

    private fun allowed() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** На Android 13 окно с вопросом показывает сам телефон, когда появляется первый канал. */
    private fun askNotify() {
        PayReminder.channel(this)
        if (allowed()) return done(true, "уведомления разрешены")
        waiting("пока не разрешено")
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2) else notifySettings()
    }

    private fun notifySettings() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, got: IntArray) {
        if (code != 2 || now != Setup.Item.NOTES) return
        // окно могло и не показаться: тогда ведём в настройки
        if (allowed()) done(true, "уведомления разрешены") else { waiting("пока не разрешено"); notifySettings() }
    }

    private fun updates() {
        if (Update.allowed(this)) return done(true, "обновления разрешены")
        waiting("пока не разрешено")
        open(Update.permission(this))
    }

    @SuppressLint("BatteryLife")
    private fun autostart() {
        val ok = open(
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
        )
        done(ok, if (ok) "настройку открыли. Включён ли ползунок, проверить я не могу" else "телефон не открыл эту настройку")
    }

    private fun open(vararg tries: Intent): Boolean {
        for (i in tries) try { startActivity(i); return true } catch (_: Exception) { }
        Toast.makeText(this, "Телефон не смог это открыть", Toast.LENGTH_LONG).show()
        return false
    }
}
