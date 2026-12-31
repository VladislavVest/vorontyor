package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Одна фраза и одна большая кнопка. Окно только показывает то, что решил Engine. */
class MainActivity : Activity() {
    private lateinit var look: Look
    private lateinit var shownTheme: Pair<Theme, Boolean>
    private lateinit var stage: FrameLayout
    private lateinit var crow: CrowView
    private lateinit var bubble: TextView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var step: TextView
    private lateinit var bar: ProgressBar
    private lateinit var rest: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var gear: ImageView
    private lateinit var back: View
    private lateinit var hints: View
    private lateinit var scroll: ScrollView
    private lateinit var more: TextView
    private var shown: Stage? = null
    private var greeting: Hello? = null
    /** На главном экране вопрос про свой вайфай. */
    private var offered = false
    private var wifiNet: Boolean? = null
    private var lastSeen: Seen? = null
    private var asking = false
    /** Поверх итога открыта подсказка: как звонить или как отправить сообщение. */
    private var aside = false
    private var updating = false
    private var askAt = 0L
    private var ticks = 0
    private var soundAt = 0L
    private var lostAt = 0L
    internal var demo: ShadeDemo? = null
    private val talk by lazy { Talk.from(this) }

    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            time()
            // пока идут к коробочке, экран не гаснет, но и всю ночь не горит
            if (Engine.screen is Stage.Asking && Engine.now() - turnedAt > 10 * 60_000) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // сеть на главном экране сменилась, значит, и слова должны смениться
            if (ticks % 20 == 0) Update.check(this@MainActivity) // сама решает, не рано ли
            if (ticks % 2 == 0) Engine.feel()
            if (ticks++ % 2 == 0) when (val s = Engine.screen) { is Stage.Home -> watch(); is Stage.Done -> guard(s); else -> {} }
            ui.postDelayed(this, 500)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        // тест 15 ставил второй значок, и ворон на экране двоился; убрать его за человека Android не даёт, только погасить
        try {
            getSystemService(android.content.pm.ShortcutManager::class.java)?.run {
                if (pinnedShortcuts.any { it.id == "fix" && it.isEnabled }) disableShortcuts(listOf("fix"), "Этот значок лишний, его можно удалить. Открой ворона рядом")
            }
        } catch (_: Exception) { }
        build()
        if (!Engine.prefs.setupDone && state == null) {
            startActivity(Intent(this, PrepareActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        Engine.awaySince = 0
        selfDone = false; brokenAt = 0
        Notes.clear(this)
        if (Engine.prefs.let { it.theme to it.plain } != shownTheme) build()
        shown = null
        val back = updating || Update.wanted && Update.fresh != null
        Update.wanted = false
        Engine.dropStale()
        // итог давно прочитан, а мы на запасном: пора спросить про свой вайфай
        if ((Engine.screen as? Stage.Done)?.o?.ok == true && Engine.askMain()) Engine.home()
        Engine.onChange = ::draw
        Update.onChange = { if (updating) updatePage() else if ((Engine.screen is Stage.Home || Engine.screen is Stage.Done) && !aside) { shown = null; draw() } }
        Update.check(this)
        Engine.askSystem = {
            @Suppress("DEPRECATION")
            startActivityForResult(it, ASK_VPN)
        }
        draw()
        if (back && (Engine.screen is Stage.Home || Engine.screen is Stage.Done)) updatePage()
        tick.run()
        // ответ из окна Android приходит раньше onResume; если его всё ещё нет, он потерялся
        if (Engine.consentPending) ui.postDelayed({ if (Engine.consentPending) Engine.consentAnswer(false) }, 1500)
    }

    override fun onPause() {
        ui.removeCallbacksAndMessages(null)
        Engine.onChange = null
        Update.onChange = null
        Engine.askSystem = null
        super.onPause()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == ASK_VPN) Engine.consentAnswer(result == RESULT_OK)
        // эту сеть телефон уже хранит, второй раз не подключит: сразу открываем список, коснуться её там
        val id = (Engine.screen as? Stage.Asking)?.q?.id
        if (request == ASK_SAVE && alreadySaved(data) && (id == Ask.SAVE_WIFI || id == Ask.SAVE_SPARE)) {
            Toast.makeText(this, "Коснись «${if (id == Ask.SAVE_SPARE) Engine.prefs.spareName else Engine.prefs.wifiName}»", Toast.LENGTH_LONG).show()
            open(Open.WIFI_LIST)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goBack()

    /** Кнопка «Шаг назад» и системная «назад» делают одно и то же. */
    private fun goBack() {
        when (Engine.screen) {
            is Stage.Asking -> if (Engine.page != 0) turn(if (Engine.page == Engine.HELP) 0 else Engine.page - 1) else Engine.back()
            is Stage.Done -> if (aside) { aside = false; shown = null; draw() } else Engine.back()
            is Stage.Work -> moveTaskToBack(true)
            is Stage.Home -> if (aside) { shown = null; draw() } else @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------- вид ----------

    private fun build() {
        shownTheme = Engine.prefs.let { it.theme to it.plain }
        look = Look.of(this, shownTheme.first)
        shown = null
        demo = null
        crow = CrowView(this).apply {
            contentDescription = "Ворон"
            setOnClickListener { stroke() } // не poke(): так звался бы метод самого CrowView, и ворон молчал бы
        }
        stage = FrameLayout(this).apply {
            if (look.glow != 0) background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(112).toFloat()
                colors = intArrayOf(look.glow, look.glow and 0xFFFFFF)
            }
            clipChildren = false
            addView(crow, FrameLayout.LayoutParams(dp(200), dp(200), Gravity.CENTER))
        }
        bubble = label(look, 20f).apply {
            background = rounded(look.card or 0xFF000000.toInt(), 20)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            visibility = View.GONE
            setOnClickListener { visibility = View.GONE }
        }
        title = label(look, 30f, true)
        body = label(look, 21f)
        step = label(look, 19f, true).apply { alpha = .8f }
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (look.picture != 0) {
                background = rounded(look.card)
                setPadding(dp(14), dp(12), dp(14), dp(14))
            }
            addView(title)
            addView(step, full(4))
            addView(body, full(8))
        }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(if (look.dark) 0xFFF08A35.toInt() else look.main)
            progressBackgroundTintList = ColorStateList.valueOf(look.ink)
        }
        rest = label(look, 20f, true)
        val wait = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(24)))
            addView(rest)
        }
        text.addView(wait, full(10))
        buttons = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        gear = ImageView(this).apply {
            setImageResource(R.drawable.ic_gear)
            imageTintList = ColorStateList.valueOf(look.ink)
            // на рисованном фоне шестерёнка терялась бы среди веток
            if (look.picture != 0) background = rounded(look.card, 26)
            contentDescription = "Настройки"
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { if (Engine.now() - turnedAt > 600) { Sounds.play(Snd.TAP); startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) } }
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            setPadding(dp(20), 0, dp(20), dp(24))
            addView(bubble, full(0))
            addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, dp(230)))
            addView(text, full(8))
            addView(buttons, full(10))
        }
        back = barButton(look, "Шаг назад", R.drawable.ic_back) { if (Engine.now() - turnedAt > 600) { Sounds.play(Snd.TAP); goBack() } }
        hints = barButton(look, "Подсказки", R.drawable.ic_book) { Sounds.play(Snd.TAP); openHints() }
        // на главном экране назад некуда, на этом месте шестерёнка
        val left = FrameLayout(this).apply {
            addView(back, MATCH_PARENT, WRAP_CONTENT)
            addView(gear, FrameLayout.LayoutParams(dp(50), dp(50), Gravity.START or Gravity.CENTER_VERTICAL))
        }
        scroll = page(look, col, bar(left, hints))
        scroll.viewTreeObserver.addOnPreDrawListener { !fit() }
        more = label(look, 18f, true).apply {
            this.text = "Ниже есть ещё. Проведи пальцем снизу вверх"
            background = rounded(look.card or 0xFF000000.toInt(), 0)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = View.GONE
            setOnClickListener { scroll.smoothScrollTo(0, col.height) }
        }
        (scroll.parent as FrameLayout).addView(more, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> peek() }
        col.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scroll.post { fit(); peek() } }
    }

    private fun draw() {
        val s = Engine.screen
        if (s === shown) return
        shown?.let { sound(it, s) }
        shown = s
        // главный экран перерисовался, потому что сеть проверилась: сказанное не прячем
        if (spoken !== s) bubble.visibility = View.GONE
        buttons.removeAllViews()
        step.visibility = View.GONE
        aside = false
        updating = false
        val busy = s is Stage.Work
        if (busy || s is Stage.Asking) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        when (s) {
            is Stage.Home -> home()
            is Stage.Work -> { pic(s.pic); say(s.title, s.body) }
            is Stage.Asking -> ask(s.q)
            is Stage.Done -> done(s.o)
        }
        time()
        top()
        scroll.scrollTo(0, 0)
    }

    /** Один шаг на экран. У запасного пути свой экран, на него ведёт «Не получается». */
    private fun ask(q: Question) {
        val cant = "Не получается"
        if (Engine.page == Engine.HELP && q.help != null) {
            pic(Pic.ASK)
            say("Попробуем по-другому", q.help)
            q.open?.let { (name, what) -> add(name, true) { open(what) } }
            if (q.open == null) add(q.steps[0].next, true) { turn(1) }
            add("Всё равно не получается", false) { Engine.answer(Act.NO) }
            return
        }
        val n = q.steps.size
        val page = Engine.page.coerceIn(0, maxOf(n - 1, 0))
        val now = q.steps.getOrNull(page)
        val last = page >= n - 1
        pic(now?.pic ?: q.pic)
        say(q.title, now?.text ?: q.body)
        if (n > 1) { step.text = "Шаг ${page + 1} из $n"; step.visibility = View.VISIBLE }
        val shade = q.pic == Pic.SHADE_WIFI || q.pic == Pic.SHADE_PLANE || q.pic == Pic.SHADE_MOBILE
        // на вопрос «помогло?» ровно два ответа, и «нет» само ведёт дальше
        if (!last && q.early) add(q.yes!!, true) { Engine.answer(Act.YES) }
        if (!last) add(now!!.next, !q.early) { turn(page + 1) }
        // под шторкой кнопка настроек только путает: она ждёт на запасном экране
        if (last && !shade) q.open?.let { (name, what) -> add(name, true) { open(what) } }
        if (last) q.yes?.let { add(it, q.open == null) { Engine.answer(Act.YES) } }
        if (q.help != null && last == (q.yes == null)) add(cant, false) { turn(Engine.HELP) }
        // «Не могу» и «Не хочу» нужны на каждом шаге, а «Нет, не открылось» только под самим вопросом
        if (q.no != null && (last && q.no != cant || q.help == null && !q.early)) add(q.no, false) { Engine.answer(Act.NO) }
        if (last) q.third?.let { add(it, false) { Engine.answer(Act.THIRD) } }
    }

    /** Что наверху: на главном шестерёнка, дальше «Шаг назад». Пока ворон работает сам, полоска пустая. */
    private fun top() {
        val s = Engine.screen
        val home = s is Stage.Home && !aside
        turnedAt = Engine.now()
        gear.visibility = if (home) View.VISIBLE else View.GONE
        back.visibility = if (home) View.GONE else if (s is Stage.Work) View.INVISIBLE else View.VISIBLE
        hints.visibility = if (s is Stage.Work) View.INVISIBLE else View.VISIBLE
    }

    /** Мамина копия: открыли ворона, а интернета нет, значит, чинить уже пора. Один раз за открытие, чтобы не ходить по кругу. */
    private var selfDone = false
    private var brokenAt = 0L
    private fun byItself(s: Seen): Boolean {
        if (offeredNear) { selfDone = true; Engine.near(); return true }
        // мобильный работает, а вайфай выключен: может, человек на улице, решает он
        val broken = !s.anyNetwork || wifiNet == false && !s.mobileChecked
        if (!broken) brokenAt = 0
        else if (brokenAt == 0L) brokenAt = Engine.now()
        // телефон мог как раз подключаться сам
        else if (Engine.now() - brokenAt >= 5_000) { selfDone = true; Engine.repair(); return true }
        return false
    }

    private var turnedAt = 0L
    private var offeredNear = false
    private var nearShown = false
    /** Про запасной здесь ещё не говорили, а вайфай ловит слабо. */
    private fun weakHere(o: Outcome) = o.ok && !o.needWifi && o.spare == null && Engine.far()
    /** Открываются поверх, шаг не теряется. Слово с этого экрана показываем сразу. */
    private fun openHints() = WordsActivity.open(
        this, when (val s = Engine.screen) {
            is Stage.Asking -> Word.of(s.q.id)
            is Stage.Done -> if (s.o.isp) listOf(Word.PROVIDER, Word.ROUTER) else emptyList()
            else -> emptyList()
        },
    )

    private fun turn(page: Int) { Engine.page = page; shown = null; draw() }

    /** После возврата в окно shown пустой, и старый экран второй раз не звучит. */
    private fun sound(was: Stage, s: Stage) {
        val now = Engine.now()
        val what = when (s) {
            is Stage.Home -> return
            is Stage.Asking -> Snd.ASK
            is Stage.Done -> if (was is Stage.Home) return else if (s.o.ok) Snd.FIXED else Snd.FAIL
            is Stage.Work -> if (was is Stage.Home || was is Stage.Done) Snd.START else if (now - soundAt < 2_000) return else Snd.STEP
        }
        soundAt = now
        // чуть позже, чтобы не слиться со звуком нажатия
        ui.postDelayed({ Sounds.play(what) }, 160)
    }

    /** Пока открыт главный экран, раз в секунду смотрим на сеть, а через вайфай ещё и пробуем сайты. */
    private fun watch() {
        val phone = Engine.phone!!
        val s = phone.look()
        if (s != lastSeen) { if (s.wifiConnected != lastSeen?.wifiConnected || s.vpn != lastSeen?.vpn) wifiNet = null; lastSeen = s; askAt = 0 }
        if (!aside && (hello(s, wifiNet, Engine.phone!!.canSwitch()) != greeting || Engine.askMain() != offered || (greeting?.fine == true && Engine.far()) != offeredNear)) { shown = null; draw() }
        if (Mode.auto && !aside && !selfDone && byItself(s)) return
        if (asking || !(if (s.vpn) s.anyNetwork else s.wifiConnected) || Engine.now() < askAt) return
        asking = true
        thread(name = "wifi") {
            // под VPN мимо него не пускают, поэтому смотрим, открываются ли сайты через него
            val ok = if (s.vpn) phone.sites().link == Link.FULL else phone.wifiAlive()
            runOnUiThread { asking = false; askAt = Engine.now() + if (s.vpn) 20_000 else 8_000; if (ok != null) wifiNet = ok }
        }
    }

    /** Итог уже на экране, а интернет вернулся: говорим об этом сами, без «Проверить ещё раз». */
    private fun guard(s: Stage.Done) {
        if (!aside && !nearShown && weakHere(s.o)) { shown = null; return draw() }
        // хвалились, что интернет есть, а сеть пропала: три секунды подряд, чтобы не дёргаться, пока телефон переключается
        if (!s.o.ok || aside || Engine.phone!!.look().anyNetwork) lostAt = 0
        else if (lostAt == 0L) lostAt = Engine.now()
        else if (Engine.now() - lostAt >= 3_000) { lostAt = 0; return Engine.home() }
        if (s.o.ok && !s.o.needWifi || asking || Engine.now() < maxOf(askAt, s.at + 3_000)) return
        asking = true
        val phone = Engine.phone!!
        thread(name = "guard") {
            val back = try { if (s.o.needWifi) phone.wifiAlive() == true else phone.sites().link == Link.FULL } catch (_: Exception) { false }
            runOnUiThread { asking = false; askAt = Engine.now() + 5_000; if (back) Engine.cameBack(s) }
        }
    }

    private fun home() {
        pic(Pic.HELLO)
        val s = Engine.phone!!.look()
        val h = hello(s, wifiNet, Engine.phone!!.canSwitch()).also { greeting = it }
        offered = Engine.askMain()
        offeredNear = h.fine && Engine.far()
        if (offered) {
            say("Проверить, заработал ли твой вайфай?", "Я подключал тебя к запасному. Могу посмотреть, не ожил ли твой.\n\nИнтернет пропадёт на минуту. Не заработал твой, я сам верну запасной.")
            add("Да, проверить", true) { Engine.main(false) }
            add("Не сейчас", false) { Engine.notNow(); shown = null; draw() }
            return update()
        }
        if (offeredNear) {
say("Вайфай тут ловит слабо", "Попробуем твой домашний, «${Engine.prefs.wifiName}»?")
            add(NEAR, true) { Engine.near() }
            add("Не надо", false) { Engine.farNotNow(); shown = null; draw() }
            return update()
        }
        val soon = Engine.payment.soon()
        if (soon != null) {
            say(h.title, "${h.body}\n\n$soon платить за домашний интернет.")
            press(h)
            add("Уже оплатили", false) { Engine.payment.paid(); PayReminder.schedule(this); shown = null; draw() }
            return update()
        }
        say(h.title, h.body + if (h.fine) "\n\nЕсли что-то всё-таки мешает, один раз коротко коснись кнопки ниже." else "\n\nНичего не сломаешь, и это бесплатно.")
        press(h)
        update()
    }

    /** Интернет работает: чинить нечего, спокойно спрашиваем, что мешает. Иначе большая «Починить». */
    private fun press(h: Hello) = if (h.fine) add("Что-то не так?", false) { Engine.wrong() } else add("Починить", true) { Engine.repair() }

    /** На главном одна кнопка, остальное после проверки. Обновление видно, только когда оно есть. */
    private fun update() { if (Update.offer(Engine.prefs)) add("Обновить ворона", false) { updatePage() } }

    private fun done(o: Outcome) {
        val p = Engine.prefs
        pic(if (o.still) Pic.HELLO else if (o.ok) Pic.JOY else if (o.helper && p.helperPhone.isNotEmpty()) Pic.CALL else Pic.SAD)
        val contract = if (o.isp && p.contract.isNotEmpty()) "\n\nНомер договора: ${p.contract}" else ""
        // всё открывается, но сигнал слабый: предлагаем перейти на свой
        nearShown = weakHere(o)
        val try1 = if (nearShown) "\n\nВайфай тут ловит слабо. Попробуем твой домашний, «${p.wifiName}»?"
        else if (o.ok && !o.one && !o.tell) "\n\nХочешь убедиться? Один раз коротко коснись кнопки «Открыть интернет»." else ""
        say(o.title, o.body + try1 + contract + if (o.ok || o.isp) "" else "\n\nПока я открыт, я слежу: появится интернет, сразу скажу.")

        // всё проверили, интернет есть: теперь спрашиваем, что мешает
        val what = o.ok && o.one && !o.tell
        if (nearShown) add(NEAR, true) { Engine.near() }
        if (what) {
            if (o.wifi) add("Починить вайфай", true) { Engine.repair(wifi = true) }
            add(SLOW, false) { Engine.slow() }
            add(ONE, false) { Engine.one() }
            if (p.askMain > 0) add(OWN, false) { Engine.main(true) }
            add("Всё хорошо", !o.wifi && !nearShown) { Engine.home() }
            update()
        } else if (o.ok) {
            // чтобы человек сам убедился; эта страница открывается и без VPN
            if (!o.still) add("Открыть интернет", !nearShown) { internet() }
            if (o.still) add("Понятно", !nearShown) { Engine.home() } else add("Спасибо", false) { welcome(o) }
            if (o.spare == true) add(OWN, false) { Engine.main(true) }
            if (o.one) add(ONE, false) { Engine.one() }
            // медленно и по вайфаю: пусть найдёт место, где ловит лучше
            if (o.still && o.tell && Engine.phone!!.look().wifiConnected) add("Где вайфай ловит лучше", false) { startActivity(Intent(this, WifiActivity::class.java)) }
            if (o.wifi) add("Починить вайфай", false) { Engine.repair(wifi = true) }
            if (o.tell) add(callName(), false) { writeTo(o.sms) }
            update()
        }
        if (o.isp && p.ispPhone.isNotEmpty()) add("Позвонить провайдеру", !o.ok) { callTo("Звоним провайдеру", p.ispPhone, o.say) }
        if (o.helper && o.sms.isNotEmpty()) {
            val who = callName()
            val main = !o.ok && buttons.childCount == 0
            if (o.ok) add("Всё равно не работает", false) { help(o) }
            else {
                add(who, main) { writeTo(o.sms) }
                if (p.helperPhone.isNotEmpty()) add(dialName(), false) { callTo("Звоним другу", p.helperPhone, "") }
            }
        }
        if (!o.ok) {
            add("Проверить ещё раз", false) { Engine.repair() }
            add("Закрыть", false) { Engine.home() }
        }
    }

    /** Имя мелко второй строкой, как вписали: склонять его не умеем. */
    private fun callName() = named("Написать другу")

    private fun dialName() = named("Позвонить другу")

    private fun named(what: String): CharSequence = Engine.prefs.helper.trim().let { n ->
        if (n.isEmpty()) what
        else SpannableString("$what\n$n").apply { setSpan(RelativeSizeSpan(.8f), what.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    /** На «Спасибо» ворон каждый раз отвечает по-новому. Про отзыв и совет другу иногда, чтобы не надоесть. */
    private fun welcome(o: Outcome) {
        val word = talk.welcome(o.made.isNotEmpty() || o.tell)
        when (Thanks.next(Engine.prefs.p)) {
            Thanks.REVIEW -> favour(word, "Если не трудно, напиши отзыв: что понравилось, а что было непонятно. Так я стану лучше.\n\nОткроется чат, где отвечает мой автор.", "Написать отзыв", Thanks.REVIEW) {
                go(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/vestimo_studio")))
            }
            Thanks.FRIEND -> favour(word, "Есть друг, у которого тоже пропадает интернет? Посоветуй ему меня, я бесплатный.\n\nТелефон спросит, кому отправить ссылку.", "Посоветовать другу", Thanks.FRIEND) {
                go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Это ворон ${getString(R.string.app_name)}. Когда пропадает интернет, он помогает его вернуть. Бесплатно и без рекламы:\nhttps://github.com/VladislavVest/vorontyor/releases/latest"), "Кому отправить"))
            }
            null -> { Engine.home(); speak(word); crow.poke() }
        }
    }

    private fun favour(word: String, ask: String, name: String, what: Thanks, act: () -> Boolean) {
        clean()
        pic(Pic.JOY)
        say(word, ask)
        add(name, true) { if (act()) { what.done(Engine.prefs.p); Engine.home() } }
        add("Не сейчас", false) { Engine.home() }
    }

    private var spoken: Stage? = null
    private fun speak(s: String) { spoken = Engine.screen; bubble.text = s; bubble.visibility = View.VISIBLE }

    private fun internet() { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://ya.ru"))) }

    /** Интернет есть, но человек недоволен: просто даём позвать помощника. */
    private fun help(o: Outcome) {
        pic(Pic.CALL)
        say("Позовём помощь?", "Сайты у меня открываются, а что не так, лучше посмотреть вдвоём.")
        clean()
        add(callName(), true) { writeTo(o.sms) }
        if (Engine.prefs.helperPhone.isNotEmpty()) add(dialName(), false) { callTo("Звоним другу", Engine.prefs.helperPhone, "") }
        add("Закрыть", false) { Engine.home() }
    }

    /** Обновление предлагаем только тогда, когда интернет есть, и тоже по шагам. */
    private fun updatePage() {
        val f = Update.fresh ?: return
        val again = updating
        clean()
        updating = true
        if (!again) pic(Pic.FIX)
        if (Update.loading >= 0) {
            say("Скачиваю новую версию", "Готово ${Update.loading} из 100. Ничего не трогай, это недолго.")
            return
        }
        val can = Update.allowed(this)
        say(
            if (BuildConfig.TEST_BUILD) "Вышел ${f.version}" else "Вышла версия ${f.version}", (if (f.news.isEmpty() || Update.failed) "" else "Что нового:\n${f.news}\n\n") +
                (if (Engine.phone!!.look().wifiConnected) "" else "Сейчас интернет мобильный, а скачать надо ${if (f.mb > 0) count(f.mb.toLong(), "мегабайт", "мегабайта", "мегабайт") else "новую версию"}. По вайфаю это бесплатно.\n\n") +
                (if (Update.failed) "Скачать не вышло. Включён VPN? Выключи его, и попробуем снова.\n\n" else "Настройки и записи останутся на месте.\n\n") +
                if (can) "1. Один раз коротко коснись большой кнопки ниже. Подожди, пока я скачаю.\n2. Телефон спросит, обновить ли приложение. Один раз коротко коснись слова «Обновить» или «Установить»."
                else "1. Один раз коротко коснись большой кнопки ниже. Откроются настройки.\n2. Там серый ползунок. Один раз коротко коснись его, он станет цветным. Так телефон разрешит мне обновляться.\n3. Потом вернись ко мне.",
        )
        if (can) add("Обновить", true) { Update.load(this) } else add("Открыть настройки", true) { go(Update.permission(this)) }
        add("Потом", false) { Engine.prefs.updateLater = System.currentTimeMillis() + 3 * 86_400_000L; shown = null; draw() }
    }

    private fun clean() { aside = true; top(); bubble.visibility = View.GONE; buttons.removeAllViews(); scroll.scrollTo(0, 0) }

    /** Сначала рассказываем, что будет на экране телефона, потому что там нас уже не видно. */
    private fun callTo(name: String, number: String, words: String) {
        clean()
        pic(Pic.CALL)
        say(
            name, "1. Один раз коротко коснись большой кнопки ниже. Откроется телефон, номер уже будет набран.\n" +
                "2. Коснись зелёной трубки внизу и поднеси телефон к уху.\n" +
                if (words.isEmpty()) "3. Расскажи, что не работает интернет." else "3. Ответит робот? Скажи ему: «Оператор».\n4. Когда ответит человек, скажи: «$words».",
        )
        add("Набрать номер", true) { dial(number) }
    }

    private fun writeTo(text: String) {
        clean()
        pic(Pic.CALL)
        say(
            "Отправим сообщение", (if (Engine.prefs.helperPhone.isEmpty()) "1. Один раз коротко коснись большой кнопки ниже. Откроется сообщение, текст уже написан.\n2. Наверху впиши номер или имя того, кто поможет.\n3. "
            else "1. Один раз коротко коснись большой кнопки ниже. Откроется сообщение, оно уже написано.\n2. ") +
                "Справа от текста найди стрелку или самолётик. Один раз коротко коснись, и сообщение уйдёт. Второй раз отправлять не нужно.\n\nСтоит оно как обычная СМС.",
        )
        add("Открыть сообщение", true) { message(text) }
    }

    private fun say(t: String, b: String) {
        title.text = t
        body.text = steps(b)
        // пункты по порядку удобнее читать от левого края
        val list = "1. " in b
        body.gravity = if (list) Gravity.START else Gravity.CENTER
        scroll.post(::peek)
    }

    /** Не влезает: ворон уступает место тексту и кнопкам, чтобы не прокручивать. true, если размер поменяли. */
    private fun fit(): Boolean {
        if (scroll.height == 0 || buttons.height == 0 && buttons.childCount > 0 || bubble.visibility == View.VISIBLE) return false
        val rest = buttons.bottom + dp(24) - stage.height
        val h = (scroll.height - rest).coerceIn(dp(if (demo != null) 150 else 110), dp(230))
        if (h == stage.layoutParams.height) return false
        stage.layoutParams = stage.layoutParams.apply { height = h }
        crow.layoutParams = crow.layoutParams.apply { height = h * 200 / 230; width = height }
        stage.background?.alpha = if (h < dp(200)) 0 else 255
        return true
    }

    /** Не все догадаются, что экран прокручивается: пока внизу спрятана кнопка, говорим об этом. */
    private fun peek() {
        val hidden = scroll.getChildAt(0).height - scroll.height - scroll.scrollY
        more.visibility = if (hidden > dp(44)) View.VISIBLE else View.GONE
    }

    /** Между пунктами воздух, чтобы не слипались в стену. */
    private fun steps(b: String) = b.replace(Regex("\n(?=\\d\\. )")) { if (it.range.first > 0 && b[it.range.first - 1] == '\n') "\n" else "\n\n" }

    private fun add(name: CharSequence, main: Boolean, press: () -> Unit) {
        val since = Engine.now()
        // экран только что сменился под пальцем: это нажатие было не ему
        buttons.addView(button(look, name, main) { if (Engine.now() - since > 600) { Sounds.play(Snd.TAP); press() } }, full(10))
    }

    private fun pic(p: Pic) {
        demo?.let { stage.removeView(it) }
        demo = null
        val shade = p == Pic.SHADE_WIFI || p == Pic.SHADE_PLANE || p == Pic.SHADE_MOBILE || p.name.startsWith("PANEL")
        crow.visibility = if (shade) View.GONE else View.VISIBLE
        if (shade) {
            demo = ShadeDemo(this, p, look)
            stage.addView(demo, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
            return
        }
        crow.show(
            when (p) {
                Pic.HELLO -> Scene.HELLO
                Pic.SEARCH -> Scene.SEARCH
                Pic.FIX -> Scene.FIX
                Pic.WAIT -> Scene.WAIT
                Pic.JOY -> Scene.JOY
                Pic.SAD -> Scene.SAD
                Pic.CALL -> Scene.CALL
                Pic.BOX -> Scene.BOX
                Pic.LIGHT -> Scene.LIGHT
                Pic.LAMP -> Scene.LAMP
                Pic.CABLE -> Scene.CABLE
                Pic.BILL -> Scene.BILL
                Pic.PLUG -> Scene.PLUG
                Pic.UNPLUG -> Scene.UNPLUG
                else -> Scene.ASK
            },
        )
    }

    /** Погладили ворона. Пока чинит, он не отвлекается. */
    private fun stroke() {
        val s = Engine.screen
        if (s !is Stage.Home && s !is Stage.Done) return
        Sounds.play(Snd.CROW)
        speak(talk.next(crow.poke()))
    }

    private fun time() {
        val s = Engine.screen as? Stage.Work
        (bar.parent as View).visibility = if (s == null) View.GONE else View.VISIBLE
        if (s == null) return
        val ms = s.until - Engine.now()
        bar.progress = (1000 - ms * 1000 / (s.until - s.at).coerceAtLeast(1)).toInt().coerceIn(30, 960)
        val sec = (ms + 999) / 1000
        rest.text = when {
            ms <= 1500 -> "Почти готово…"
            sec >= 60 -> "Подожди ещё ${count((sec + 20) / 60, "минуту", "минуты", "минут")}"
            else -> "Подожди ещё ${count(sec, "секунду", "секунды", "секунд")}"
        }
    }

    // ---------- наружу ----------

    private fun open(what: Open) {
        val panel = Build.VERSION.SDK_INT >= 29
        Engine.awaySince = Engine.now()
        if (what == Open.SAVE_WIFI || what == Open.SAVE_SPARE || what == Open.WIFI_LIST) (Engine.screen as? Stage.Asking)?.q?.id.let { if (it == Ask.SAVE_SPARE || it == Ask.PICK_SPARE || it == Ask.NEAR_BACK) Engine.prefs.sparePass else Engine.prefs.wifiPass }.let { w ->
            if (BuildConfig.CAN_COPY && w.isNotEmpty()) getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Пароль", w).apply {
                // чтобы телефон не показывал пароль во всплывающей подсказке
                description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            })
        }
        if (what == Open.SAVE_WIFI || what == Open.SAVE_SPARE) Engine.prefs.let { if (what == Open.SAVE_WIFI) saveIntent(it.wifiName, it.wifiPass) else saveIntent(it.spareName, it.sparePass) }?.let {
            try { @Suppress("DEPRECATION") startActivityForResult(it, ASK_SAVE); return } catch (_: Exception) { }
        }
        go(
            when (what) {
                Open.CLOCK -> Intent(Settings.ACTION_DATE_SETTINGS)
                Open.AIRPLANE -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                Open.WIFI -> Intent(if (panel) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
                Open.SAVE_WIFI, Open.SAVE_SPARE, Open.WIFI_LIST -> Intent(Settings.ACTION_WIFI_SETTINGS)
                Open.VPN -> Intent(Settings.ACTION_VPN_SETTINGS)
                Open.DNS -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
                Open.MOBILE -> Intent(if (panel) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS)
                // обычный http-адрес: сеть сама подменит его своей страницей
                Open.PORTAL -> Intent(Intent.ACTION_VIEW, Uri.parse("http://connectivitycheck.gstatic.com/generate_204"))
            },
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    /** Только готовит сообщение. Отправляет человек сам, поэтому лишних СМС не бывает. */
    private fun message(text: String) {
        val to = Engine.prefs.helperPhone
        if (go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(to))).putExtra("sms_body", text), share(text))) Engine.note("Открыли готовое сообщение")
    }

    private fun share(text: String) =
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Кому отправить")

    /** Только набирает номер, вызов человек нажимает сам. */
    private fun dial(number: String) { go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))) }

    private fun go(vararg tries: Intent): Boolean {
        for (i in tries) try { startActivity(i); return true } catch (_: Exception) { }
        Toast.makeText(this, "Телефон не смог это открыть", Toast.LENGTH_LONG).show()
        return false
    }

    private companion object {
        const val ASK_VPN = 7
        const val ASK_SAVE = 8
        const val SLOW = "Интернет тормозит"
        const val OWN = "Починить свой вайфай"
        const val NEAR = "Перейти на мой вайфай"
        const val ONE = "Не открывается что-то одно"
    }
}
