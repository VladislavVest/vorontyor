package com.vladislavvest.netcrow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Все вопросы, какие задал Doctor: по ним проверяются экраны. */
internal val QUESTIONS: MutableMap<Ask, Question> by lazy { sortedMapOf<Ask, Question>().also { q -> collecting = q; DoctorTest().anyAnswersEndWell() } }
private var collecting: MutableMap<Ask, Question>? = null

/** Поддельный телефон с человеком: время идёт само, сайты открываются по правилу net. */
private class World(var s: Seen, var overdue: String? = null, var net: World.() -> Link) : Phone, Face, Bill {
    var t = 0L
    var slow = false
    var wifiAllowed = true
    var canSwitch = true
    override fun canSwitch() = canSwitch
    var wifiJoins = true
    var consent = Consent.YES
    var vpnDrops = true
    var paid = false
    val asked = ArrayList<Ask>()
    val calls = ArrayList<String>()
    val human = HashMap<Ask, World.() -> Act>()
    private val later = ArrayList<Pair<Long, World.() -> Unit>>()

    fun on(a: Ask, f: World.() -> Act) = apply { human[a] = f }
    fun after(ms: Long, f: World.() -> Unit) { later += (t + ms) to f }
    private fun mom(x: String) = assertFalse("слово «роутер» на экране мамы: $x", x.replace(Regex("«Интернет.*?»"), "").contains("роутер", true))

    override fun look() = s
    override fun setWifi(on: Boolean): Boolean {
        assertTrue("телефон не даёт трогать вайфай, а ворон трогает", canSwitch)
        calls += "wifi $on"
        if (!wifiAllowed) return false
        s = s.copy(wifiOn = on, wifiConnected = false, wifiChecked = false, wifiId = "")
        if (on && wifiJoins) after(3_000) { s = s.copy(wifiConnected = s.wifiOn) }
        return true
    }
    override fun sites(): Check { sleep(1_000); return Check(net(), slow) }
    override fun router() = true
    /** Замеры по очереди, последний повторяется. */
    var speeds = mutableListOf<Double?>(null)
    override fun speed(): Speed { sleep(6_000); return Speed(if (speeds.size > 1) speeds.removeAt(0) else speeds[0]) }
    var saved: Pair<String, String>? = null
    var joins = false
    var canSave = false
    override fun canSave() = canSave
    var spare: Pair<String, String>? = null
    /** Какая сеть сейчас и что с ней будет, если на неё перейти. null = не ловится. */
    var on = false
    var mainNet: Seen? = null
    var spareNet: Seen? = null
    var dbm: Int? = null
    var mainDbm: Int? = null
    var spareDbm: Int? = null
    /** Говорит ли телефон, на какой он сети. */
    var knows = false
    override fun which() = if (knows && s.wifiConnected) on else null
    override fun signal() = if (s.wifiConnected) (if (on) spareDbm else mainDbm) ?: dbm else null
    override fun homeWifi(spare: Boolean) = if (spare) this.spare else saved
    override fun join(spare: Boolean): Boolean {
        calls += if (spare) "join spare" else "join"
        if (!joins) return false
        if (this.spare == null) { after(3_000) { s = home() }; return true }
        if (on == spare && s.wifiConnected) return true
        s = s.copy(wifiConnected = false, wifiChecked = false, wifiId = "")
        val to = if (spare) spareNet else mainNet
        if (to != null) { on = spare; after(3_000) { s = to.copy(vpnId = s.vpnId, wifiId = "${++ids}") } }
        return true
    }
    private var ids = 100
    private fun home() = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true)
    var clockBad = false
    override fun findClock() = clockBad
    override fun clockWrong() = clockBad
    override fun today() = "30 декабря 2026 года, 17:00"
    override fun ownVpn(): String { calls += "own vpn"; return "ok" }
    override fun work(pic: Pic, title: String, body: String, ms: Long) { mom(title + body) }
    override fun ask(q: Question, done: () -> Boolean): Act {
        asked += q.id
        mom(q.words.joinToString(" "))
        for (x in q.words) assertFalse("«нажми» вместо «коротко коснись»: $x", x.contains("ажми"))
        if (q.steps.size > 1) assertTrue(q.steps.all { it.text.length < 330 })
        // на экранах проверяем то, что увидят на новых телефонах
        if (!canSwitch) collecting?.put(q.id, q) else collecting?.putIfAbsent(q.id, q)
        val a = (human[q.id] ?: error("ворон спросил лишнее: ${q.id}")).invoke(this)
        if (a == Act.AUTO) assertTrue("${q.id}: условие не выполнено", done())
        if (a == Act.YES) assertTrue(q.yes != null)
        if (a == Act.NO) assertTrue(q.no != null)
        return a
    }
    override fun consent(): Consent {
        if (consent == Consent.YES && vpnDrops) s = s.copy(vpnId = "")
        return consent
    }
    override fun now() = t
    override fun sleep(ms: Long) {
        t += ms
        val due = later.filter { it.first <= t }
        later.removeAll(due)
        due.forEach { it.second(this) }
    }
    override fun note(s: String) {}
    var remembered = ""
    override fun beforeReboot(what: String, vpnOff: Boolean) { if (what.isNotEmpty()) remembered = what }
    override fun overdue() = overdue
    override fun paid() { paid = true; overdue = null }

    fun run(wifi: Boolean = false, one: Boolean = false, slow: Boolean = false): Outcome {
        val o = Doctor(this, this, this).let { if (slow) it.slow() else if (one) it.one() else it.run(wifi) }
        mom(o.title + o.body)
        assertTrue("СМС длиннее 70: ${o.sms}", o.sms.length <= 70)
        if (!o.ok) assertTrue("нет текста СМС", o.sms.isNotEmpty())
        assertEquals("один вопрос дважды", asked.distinct(), asked)
        assertTrue("слишком долго: ${t / 1000} с", t < if (spare == null) 500_000 else 560_000)
        return o
    }
}

class DoctorTest {
    private val home = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true)
    private val dead = home.copy(wifiChecked = false)
    private fun full(b: Boolean) = if (b) Link.FULL else Link.NONE

    @Test fun nothingBroken() {
        val w = World(home) { Link.FULL }
        val o = w.run()
        assertTrue(o.ok && o.one)
        assertTrue(w.asked.isEmpty() && w.calls.isEmpty())
    }

    /** Роутер выдернут, а телефон сам ушёл на мобильный: не прячем это, а предлагаем починить вайфай. */
    @Test fun mobileHidesDeadWifi() {
        fun w() = World(Seen(wifiOn = true, sim = true, mobileData = true, mobileConnected = true, mobileChecked = true)) { Link.FULL }
        assertTrue(w().run().let { it.ok && it.wifi && it.body.contains("через мобильный") })
        val fixed = w().on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }.on(Ask.RED_LAMP) { Act.THIRD }
            .on(Ask.PLUG) { s = s.copy(wifiConnected = true, wifiChecked = true); Act.AUTO }
        fixed.wifiJoins = false
        assertTrue(fixed.run(true).let { it.ok && it.body.contains("без питания") })
        val broken = w().on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.YES }
        val o = broken.run(true)
        assertTrue("сайты через мобильный не считаются", !o.ok && o.isp && o.body.contains("Провайдеру скажи так"))
        val out = w().on(Ask.AT_HOME) { Act.NO }
        out.wifiJoins = false
        assertTrue(out.run(true).body.contains("Будешь дома"))
    }

    @Test fun wifiWasOff() {
        val w = World(Seen()) { full(s.wifiConnected) }
        assertTrue(w.run().body.contains("Вайфай был выключен. Я его включил."))
        assertTrue(w.asked.isEmpty())
    }

    @Test fun phoneForbidsWifiSoHumanDoes() {
        val w = World(Seen()) { full(s.wifiConnected) }.on(Ask.WIFI_ON) { s = home; Act.AUTO }
        w.wifiAllowed = false
        assertTrue(w.run().ok)
    }

    /** Телефон вайфай трогать не даёт: включает, перезапускает и выключает человек, а ворон это замечает. */
    @Test fun newAndroid() {
        fun w(s: Seen, net: World.() -> Link) = World(s, net = net).apply { canSwitch = false }
        val off = w(Seen()) { full(s.wifiConnected) }.on(Ask.WIFI_ON) { s = s.copy(wifiOn = true); after(3_000) { s = home }; Act.AUTO }
        assertTrue(off.run().let { it.ok && it.body.contains("Вайфай был выключен. Мы его включили.") }); assertEquals(listOf(Ask.WIFI_ON), off.asked)
        // завис: выключили и включили
        val hung = w(dead.copy(wifiId = "1")) { full(s.wifiId == "2") }.on(Ask.WIFI_AGAIN) { s = home.copy(wifiId = "2"); Act.AUTO }
        assertTrue(hung.run().let { it.ok && it.body.contains("Мы его перезапустили") }); assertEquals(listOf(Ask.WIFI_AGAIN), hung.asked)
        // выключил, а включить не смог: просим включить, выключенным не бросаем
        val half = w(dead) { full(s.wifiChecked) }.on(Ask.WIFI_AGAIN) { s = Seen(); Act.NO }.on(Ask.WIFI_ON) { s = home; Act.AUTO }
        half.on(Ask.LIGHT) { Act.YES }.on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.NO }
        half.run(); assertEquals(listOf(Ask.WIFI_AGAIN, Ask.WIFI_ON), half.asked.take(2))
        // самолётик вайфаю не мешает, про него спрашиваем в конце, ради мобильного
        val fly = w(dead.copy(airplane = true, sim = true)) { full(s.mobileData) }.on(Ask.WIFI_AGAIN) { Act.NO }.on(Ask.LIGHT) { Act.YES }.on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.NO }
            .on(Ask.PLANE) { s = s.copy(airplane = false); Act.AUTO }.on(Ask.MOBILE) { s = s.copy(mobileData = true, mobileConnected = true); Act.AUTO }
        assertTrue(fly.run().ok); assertEquals(listOf(Ask.PLANE, Ask.MOBILE), fly.asked.takeLast(2))
        // телефон держится за мёртвый вайфай: просим выключить и говорим об этом в конце
        val stuck = w(dead.copy(sim = true, mobileData = true)) { full(s.mobileConnected) }.on(Ask.WIFI_AGAIN) { Act.NO }.on(Ask.LIGHT) { Act.YES }.on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.NO }
            .on(Ask.WIFI_OFF) { s = Seen(sim = true, mobileData = true); after(3_000) { s = s.copy(mobileConnected = true) }; Act.AUTO }
        assertTrue(stuck.run().let { it.ok && it.body.contains("Вайфай пока выключен") })
        assertTrue(listOf(off, hung, half, fly, stuck).all { it.calls.none { c -> c.startsWith("wifi") } })
    }

    @Test fun airplane() {
        val w = World(Seen(airplane = true, wifiOn = true)) { full(s.wifiConnected) }.on(Ask.PLANE) { s = home; Act.AUTO }
        assertTrue(w.run().body.contains("режим полёта"))
        val stays = World(Seen(airplane = true)) { Link.NONE }.on(Ask.PLANE) { Act.NO }
        assertFalse(stays.run().ok)
        assertEquals(listOf(Ask.PLANE), stays.asked)
        // вайфай в самолётном режиме работает: не трогаем и не спрашиваем
        val fine = World(home.copy(airplane = true)) { full(true) }
        assertTrue(fine.run().ok); assertTrue(fine.asked.isEmpty())
        // вайфай есть, интернета нет: мешает перезапустить. Выключить не вышло, чиним дальше, но перезапуском не хвастаем
        val x = World(dead.copy(airplane = true)) { Link.NONE }.on(Ask.PLANE) { Act.NO }.on(Ask.LIGHT) { Act.YES }.on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.NO }
        val o = x.run()
        assertEquals(Ask.PLANE, x.asked.first()); assertTrue(x.asked.size > 1); assertFalse((o.body + o.sms).contains("ерезапус"))
        // не дал выключить вайфай: тоже не говорим, что перезапустили
        val y = World(dead) { Link.NONE }.on(Ask.LIGHT) { Act.YES }.on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.NO }
        y.wifiAllowed = false
        assertFalse(y.run().let { it.body + it.sms }.contains("ерезапус"))
    }

    /** Настоящий случай: вайфай выключен, мобильный включён, палочки есть, VPN не пускает. */
    @Test fun vpnOverMobile() {
        val w = World(Seen(sim = true, mobileData = true, mobileConnected = true, vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.YES }
        w.wifiJoins = false
        val o = w.run()
        assertTrue(o.ok && o.tell && o.body.contains("Сломался VPN"))
        assertEquals(listOf(Ask.VPN), w.asked)
    }

    /** Мама звонит «не работает инет», а у VPN лёг сервер. */
    @Test fun vpnServerDied() {
        val w = World(home.copy(vpnId = "7", sim = true)) { full(!s.vpn) }.on(Ask.VPN) { Act.YES }
        val o = w.run()
        assertTrue(o.ok && o.tell && o.title == "Обычный интернет работает" && o.body.contains("работает и без него"))
        assertTrue("вайфай не трогаем", w.calls.none { it.startsWith("wifi") })
        val mobile = World(Seen(sim = true, mobileData = true, mobileConnected = true, mobileChecked = true, vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.YES }
        assertTrue(mobile.run().tell && mobile.calls.isEmpty())
        val no = World(home.copy(vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.NO }
        val kept = no.run()
        assertTrue(!kept.ok && kept.body.contains("сломался VPN"))
        assertEquals(listOf(Ask.VPN), no.asked)
    }

    /** Отметка Android оказалась старой: VPN ни при чём, чиним дальше и не врём. */
    @Test fun vpnWasNotGuilty() {
        val w = World(home.copy(vpnId = "7")) { Link.NONE }.on(Ask.VPN) { s = s.copy(wifiChecked = false); Act.YES }.on(Ask.AT_HOME) { Act.NO }
        val o = w.run()
        assertTrue(!o.ok && !o.tell && o.body.contains("VPN я выключил") && !o.body.contains("Сломался"))
    }

    @Test fun vpnNotTouchedWithoutYes() {
        val w = World(dead.copy(vpnId = "7")) { full(!s.vpn) }.on(Ask.VPN) { Act.NO }.on(Ask.AT_HOME) { Act.NO }
        val o = w.run()
        assertTrue(w.s.vpn)
        assertTrue(o.body.contains("мешает VPN"))
        assertFalse("own vpn" in w.calls)
    }

    @Test fun vpnByHandWhenPhoneRefuses() {
        val w = World(dead.copy(vpnId = "7")) { full(!s.vpn) }
            .on(Ask.VPN) { Act.YES }.on(Ask.VPN_BY_HAND) { s = s.copy(vpnId = ""); Act.AUTO }
        w.consent = Consent.REFUSED_BY_PHONE
        assertTrue(w.run().ok)
    }

    @Test fun vpnComesBack() {
        val w = World(home.copy(vpnId = "7")) { full(!s.vpn) }
            .on(Ask.VPN) { after(300) { s = s.copy(vpnId = "8") }; Act.YES }
            .on(Ask.VPN_BY_HAND) { s = s.copy(vpnId = ""); Act.AUTO }
        assertTrue(w.run().ok)
        assertTrue(Ask.VPN_BY_HAND in w.asked)
    }

    @Test fun slowVpn() {
        val w = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { slow = false; Act.YES }
        w.slow = true
        assertTrue(w.run().body.contains("медленно"))
    }

    @Test fun wifiHung() {
        val w = World(dead) { full("wifi false" in calls && s.wifiConnected) }
        assertTrue(w.run().body.contains("завис"))
        assertTrue(w.asked.isEmpty())
        assertTrue(w.s.wifiOn)
    }

    @Test fun whiteList() {
        val w = World(Seen(sim = true, mobileData = true, mobileConnected = true)) { Link.LIMITED }
        val o = w.run()
        assertTrue(!o.ok && o.body.contains("ограничили") && o.title == "Телефон исправен")
        assertTrue(w.asked.isEmpty() && w.calls.isEmpty())
    }

    @Test fun noLightAtHome() {
        val w = World(Seen(wifiOn = true)) { Link.NONE }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.NO }
        w.wifiJoins = false
        val o = w.run()
        assertTrue(o.body.contains("нет света"))
        assertFalse(o.isp)
    }

    private fun broken(red: Act, overdue: String? = null) = World(dead, overdue) { Link.NONE }
        .on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { red }.on(Ask.CABLES) { Act.YES }
        .on(Ask.ROUTER) { Act.YES }.on(Ask.RED_AGAIN) { Act.YES }.on(Ask.MONEY) { Act.NO }

    @Test fun approvedOrder() {
        val w = broken(Act.YES, "10 декабря")
        val o = w.run()
        assertEquals(listOf(Ask.AT_HOME, Ask.RED_LAMP, Ask.CABLES, Ask.ROUTER, Ask.RED_AGAIN, Ask.MONEY), w.asked)
        assertTrue(o.isp && o.body.contains("10 декабря"))
    }

    @Test fun redLampStays() {
        val o = broken(Act.YES).run()
        assertTrue(o.isp && o.body.contains("роутер перезагружали, горит красная лампочка"))
        assertEquals("Нет интернета, горит красная лампочка. Надо звонить провайдеру.", o.sms)
    }

    @Test fun paidSoItIsProvider() {
        val w = broken(Act.NO, "10 декабря").on(Ask.MONEY) { Act.YES }
        val o = w.run()
        assertTrue(w.paid && o.isp && o.body.contains("авария у провайдера"))
    }

    @Test fun noCallBeforeReboot() {
        val o = broken(Act.NO).on(Ask.ROUTER) { Act.NO }.run()
        assertFalse(o.isp)
    }

    @Test fun looseCable() {
        val w = broken(Act.YES).on(Ask.CABLES) { after(5_000) { s = home }; Act.YES }
        w.net = { full(s.wifiChecked) }
        assertTrue(w.run().body.contains("отошёл шнур"))
        assertFalse(Ask.ROUTER in w.asked)
    }

    @Test fun nothingGlows() {
        val on = World(Seen(wifiOn = true)) { full(s.wifiChecked) }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }
            .on(Ask.RED_LAMP) { Act.THIRD }.on(Ask.PLUG) { after(90_000) { s = home }; Act.YES }
        on.wifiJoins = false
        assertTrue(on.run().body.contains("без питания"))
        val off = World(Seen(wifiOn = true)) { Link.NONE }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }
            .on(Ask.RED_LAMP) { Act.THIRD }.on(Ask.PLUG) { Act.NO }
        off.wifiJoins = false
        val o = off.run()
        assertTrue(o.body.contains("не включается") && !o.isp)
    }

    @Test fun rebootHelps() {
        val w = broken(Act.NO).on(Ask.ROUTER) { s = Seen(wifiOn = true); after(100_000) { s = home }; Act.YES }
        w.net = { full(s.wifiChecked) }
        val o = w.run()
        assertTrue(o.ok && o.body.contains("выключили и включили"))
        assertTrue(w.t < 170_000)
    }

    @Test fun forgottenNetwork() {
        val w = World(Seen(wifiOn = true)) { full(s.wifiChecked) }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }
            .on(Ask.RED_LAMP) { Act.NO }.on(Ask.PICK_WIFI) { s = home; Act.AUTO }
        w.wifiJoins = false
        assertTrue(w.run().ok)
    }

    /** Вайфай включён, а к своей сети не подключается: название и пароль вписаны заранее, вопросов нет. */
    @Test fun joinsHomeWifiItself() {
        val w = World(Seen(wifiOn = true)) { full(s.wifiChecked) }.apply { wifiJoins = false; joins = true; saved = "Dom" to "Pass12345" }
        assertTrue(w.run().ok); assertTrue(w.asked.isEmpty())
        // телефон не дал: показываем пароль и ведём в список, а потом всё равно перезагружаем коробочку
        val x = World(Seen(wifiOn = true)) { full(s.wifiChecked) }.on(Ask.AT_HOME) { Act.YES }.on(Ask.LIGHT) { Act.YES }
            .on(Ask.SAVE_WIFI) { Act.NO }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.PICK_WIFI) { Act.NO }.on(Ask.ROUTER) { Act.YES }
        x.wifiJoins = false; x.saved = "Dom" to "Pass12345"
        val o = x.run()
        assertEquals(1, x.calls.count { it == "join" }); assertTrue(Ask.ROUTER in x.asked); assertEquals("сначала одна кнопка «Подключить»", Ask.SAVE_WIFI, x.asked.first())
        assertFalse("пароль не уходит", (o.sms + o.body + o.say).contains("Pass") || o.sms.contains("Dom"))
    }

    private fun two(main: Seen?, spare: Seen?, f: World.() -> Unit = {}) = World(main ?: Seen(wifiOn = true)) { full(s.wifiChecked) }.apply {
        saved = "Dom" to "Pass12345"; this.spare = "Dva" to "Word12345"; joins = true; wifiJoins = false; wifiAllowed = false
        mainNet = main; spareNet = spare; f()
    }

    @Test fun spareWifi() {
        val a = two(dead, home)
        val o = a.run()
        assertEquals("В твоём вайфае нет интернета. Я подключил запасной.", o.body); assertEquals(true, o.spare); assertTrue(a.on && a.asked.isEmpty())
        assertTrue("сначала запасной, а не просьба оплатить", two(dead.copy(portal = true), home).run().spare == true)
        assertTrue(two(null, home).run().body.contains("К твоему вайфаю телефон не подключился"))
        // и в запасном пусто: вернулись на свой и чиним его обычным порядком
        val b = two(dead, dead) { on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.YES } }
        val x = b.run()
        assertTrue(!x.ok && x.isp && !b.on && x.body.contains("Запасной вайфай тоже пробовал")); assertEquals(1, b.calls.count { it == "join spare" })
        // телефон не даёт переключать: выбирает человек
        val c = two(dead, home) { joins = false; on(Ask.NEAR) { s = home.copy(wifiId = "9"); Act.AUTO } }
        assertEquals("В прежнем вайфае нет интернета. Мы перешли на другой.", c.run().body)
        // сохранять сети ворону не дают, вайфай отвалился: просим сам телефон, пароль вводить не надо
        val f = two(null, home) { joins = false; canSave = true; on(Ask.SAVE_WIFI) { Act.NO }.on(Ask.SAVE_SPARE) { s = home.copy(wifiId = "9"); Act.AUTO } }
        assertTrue(f.run().body.contains("Мы подключили запасной")); assertEquals(listOf(Ask.SAVE_WIFI, Ask.SAVE_SPARE), f.asked)
        val g = two(null, home) { joins = false; canSave = true; on(Ask.SAVE_WIFI) { s = home.copy(wifiId = "9"); Act.AUTO } }
        assertTrue(g.run().body.contains("Мы подключили его обратно"))
        // мобильный не должен сойти за запасной вайфай
        val d = two(dead, dead) { on(Ask.AT_HOME) { Act.NO }; net = { full("join spare" in calls) } }
        assertTrue(d.run().spare == null)
        // нет второй сети: всё как раньше
        assertFalse(two(dead, null) { this.spare = null; on(Ask.AT_HOME) { Act.NO } }.also { it.run() }.calls.any { it.startsWith("join") })
    }

    @Test fun backToMainWifi() {
        fun go(w: World, fix: Boolean) = Doctor(w, w, w).main(fix)
        fun w(main: Seen?) = two(main, home) { on = true; s = home.copy(wifiId = "50") }
        val a = w(home)
        assertTrue(go(a, false).let { it.ok && it.spare == false && it.title == "Твой вайфай работает!" }); assertFalse(a.on)
        for (m in listOf(dead, null)) {
            val b = w(m)
            val o = go(b, false)
            assertTrue(o.ok && o.spare == true && o.body.contains("Завтра спрошу снова")); assertTrue(b.on && b.asked.isEmpty() && b.s.wifiChecked)
        }
        val c = w(dead).on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { after(60_000) { s = home }; Act.YES }
        assertTrue(go(c, true).let { it.ok && it.spare == false && it.body.contains("зависла") })
        val d = w(dead).on(Ask.AT_HOME) { Act.YES }.on(Ask.RED_LAMP) { Act.NO }.on(Ask.ROUTER) { Act.YES }
        val o = go(d, true)
        assertTrue(o.ok && o.isp && o.spare == true && d.on && d.s.wifiChecked); assertTrue(o.sms.length <= 70 && o.sms.contains("запасном"))
        val e = w(home) .apply { joins = false }.on(Ask.PICK_WIFI) { Act.NO }
        assertTrue(go(e, false).let { it.ok && it.spare == true })
    }

    /** Дома телефон остался на маминой сети, у мамы на своей: слова одни и те же и верны в обе стороны, выбирает человек. */
    @Test fun leavesWeakWifi() {
        fun w(vpn: String = "", net: World.() -> Link = { full(s.wifiConnected) }) = World(home.copy(wifiId = "50", vpnId = vpn), net = net).apply { canSwitch = false; canSave = true; saved = "Dom" to "Pass12345"; spare = "Dva" to "Word12345"; dbm = -78 }
        fun World.go() = Doctor(this, this, this).let { d -> d.near() to d.better }
        fun Outcome.fair() = also { assertFalse("какая сеть, мы не знаем: ${it.title} ${it.body}", Regex("[Тт]во|[Сс]во[йё]|домашн|запасн|Dom|Dva").containsMatchIn(it.title + it.body)); assertEquals(null, it.spare) }
        collecting = HashMap()
        for (vpn in listOf("", "7")) {
            val a = w(vpn).on(Ask.NEAR) { s = s.copy(wifiId = "51"); dbm = -45; Act.AUTO }
            a.go().let { (o, rest) -> assertEquals("Готово! Теперь ловит лучше", o.fair().title); assertTrue(rest) }
            assertEquals("VPN не трогали", vpn, a.s.vpnId); assertEquals(listOf(Ask.NEAR), a.asked)
        }
        val q = collecting!!.getValue(Ask.NEAR); collecting = null
        assertTrue("обе сети поровну: ${q.body}", "«Dom» и «Dva»" in q.body && "Подключено" in q.body && "твой" !in q.title + q.body && "домашн" !in q.title + q.body)
        w().on(Ask.NEAR) { Act.NO }.go().let { (o, rest) -> assertTrue(o.fair().still && o.body.contains("ближе к коробочке")); assertFalse(rest) }
        w().on(Ask.NEAR) { s = s.copy(wifiId = "51"); Act.AUTO }.go().let { (o, rest) -> assertTrue(o.fair().body.contains("и сейчас ловит слабо") && !rest) }
        w().apply { dbm = -66 }.on(Ask.NEAR) { s = s.copy(wifiId = "51"); dbm = -67; Act.AUTO }.go().let { (o, rest) -> assertEquals("не слабо, но и не лучше", "Готово! Ловит хорошо", o.fair().title); assertTrue(rest) }
        // в другом интернета нет или он ловит ещё хуже: возвращаемся
        val b = w { full(s.wifiId != "51") }.on(Ask.NEAR) { s = s.copy(wifiId = "51", wifiChecked = false); dbm = -40; Act.AUTO }.on(Ask.NEAR_BACK) { s = s.copy(wifiId = "52", wifiChecked = true); dbm = -78; Act.AUTO }
        b.go().let { (o, rest) -> assertTrue(o.fair().title == "Вернулись на прежний вайфай" && "нет интернета" in o.body && !rest) }
        val e = w().on(Ask.NEAR) { s = s.copy(wifiId = "51"); dbm = -88; Act.AUTO }.on(Ask.NEAR_BACK) { s = s.copy(wifiId = "52"); dbm = -78; Act.AUTO }
        e.go().let { (o, rest) -> assertTrue("ещё слабее" in o.fair().body && !rest) }
        val f = w().on(Ask.NEAR) { s = s.copy(wifiId = "51"); dbm = -88; Act.AUTO }.on(Ask.NEAR_BACK) { Act.NO }
        f.go().let { (o, rest) -> assertTrue(o.fair().ok && "ловит слабо" in o.body && !rest) }
    }

    /** Телефон даёт переключать: знает ворон, где он, или нет, дома он или у мамы, в конце всегда там, где ловит сильнее и есть интернет. */
    @Test fun picksStrongerItself() {
        for (auto in listOf(true, false)) for (knows in listOf(true, false)) for (on in listOf(true, false)) {
            fun w(mine: Int, mum: Int, m: Seen? = home, x: Seen? = home) = two(m, x) { this.on = on; this.knows = knows; s = home.copy(wifiId = "50"); mainDbm = mine; spareDbm = mum }
            fun World.go() = Doctor(this, this, this, auto).let { d -> d.near().also { assertTrue(asked.isEmpty() && s.wifiConnected && it.ok) } to d.better }
            val why = "auto $auto, знает $knows, на запасной $on"
            val far = -78; val close = -45
            // рядом другая
            (if (on) w(close, far) else w(far, close)).let { val (o, rest) = it.go(); assertEquals(why, "Готово! Теперь ловит лучше", o.title); assertTrue(rest); assertEquals(why, !on, it.on) }
            // другая ещё хуже
            (if (on) w(-90, far) else w(far, -90)).let { val (o, rest) = it.go(); assertEquals(why, "Ничего страшного", o.title); assertFalse(rest); assertEquals(why, on, it.on) }
            // другая рядом, но без интернета, или её тут нет вовсе
            (if (on) w(close, far, m = dead) else w(far, close, x = dead)).let { val (o, _) = it.go(); assertEquals(why, "Ничего страшного", o.title); assertEquals(why, on, it.on) }
            (if (on) w(close, far, m = null) else w(far, close, x = null)).let { val (o, _) = it.go(); assertEquals(why, "Ничего страшного", o.title); assertEquals(why, on, it.on) }
        }
    }

    /** Мамина копия: сломанный VPN выключает без вопроса и говорит об этом, медленный без спроса не трогает. */
    @Test fun mamaCopyDoesItItself() {
        val a = World(home.copy(vpnId = "7")) { full(!s.vpn) }
        Doctor(a, a, a, auto = true).run().let { assertTrue(it.ok && it.body.contains("я его выключил")) }; assertTrue(a.asked.isEmpty() && !a.s.vpn)
        val b = World(home.copy(vpnId = "7")) { Link.FULL }.apply { slow = true }.on(Ask.VPN) { Act.NO }
        assertTrue(Doctor(b, b, b, auto = true).run().ok); assertEquals(listOf(Ask.VPN), b.asked); assertTrue(b.s.vpn)
        // пошли на свой, а его здесь нет: возвращает прежний и чинить не бросается
        val c = two(null, home) { on = true; s = home.copy(wifiId = "50"); dbm = -80 }
        Doctor(c, c, c, auto = true).near().let { assertTrue(it.ok && it.title == "Ничего страшного") }; assertTrue(c.on && c.s.wifiConnected && c.asked.isEmpty())
    }

    @Test fun weakDoesNotBlink() {
        val w = Weak()
        assertFalse(w.feel(-80, 0)); assertFalse(w.feel(-80, 2_000)); assertTrue(w.feel(-75, 3_000)); assertTrue("чуть лучше, но ещё слабо", w.feel(-68, 4_000))
        assertFalse(w.feel(-60, 5_000)); assertFalse(w.feel(-80, 6_000)); assertFalse(w.feel(null, 9_500)); assertFalse(w.feel(-69, 20_000))
    }

    /** Подключился сам, а интернет пошёл не сразу: в итоге всё равно говорим, что было. */
    @Test fun saysWhatWasWrong() {
        val w = World(Seen(wifiOn = true)) { full(s.wifiChecked) }.on(Ask.AT_HOME) { s = home; Act.AUTO }
        w.wifiJoins = false; w.saved = "Dom" to "Pass12345"
        w.net = { full(Ask.AT_HOME in asked) }
        w.joins = true; w.after(0) {}
        val slow = object : Phone by w { override fun join(spare: Boolean): Boolean { w.after(3_000) { w.s = dead }; return true } }
        assertEquals("Телефон отключился от вайфая. Я подключил его обратно.", Doctor(slow, w, w).run().body)
    }

    @Test fun askTimes() {
        fun t(h: Int) = java.time.LocalDateTime.of(2026, 12, 30, h, 30)
        assertEquals(15, BackHome.next(t(12), true).hour)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 31, 10, 0), BackHome.next(t(19), true))
        assertEquals(java.time.LocalDateTime.of(2026, 12, 30, 10, 0), BackHome.next(t(2), true))
        assertEquals(31, BackHome.next(t(12), false).dayOfMonth)
    }

    @Test fun slowInternet() {
        fun w(vararg v: Double?, s: Seen = home) = World(s) { Link.FULL }.apply { speeds = v.toMutableList() }
        assertTrue(w(54.4).run(slow = true).let { it.title == "Интернет быстрый!" && it.sms == "Интернет быстрый: 54 Мбит." })
        assertTrue("не ответили, значит, не «медленный»", w(null).run(slow = true).let { it.title == "Измерить не вышло" && !it.tell })
        val vpn = w(0.8, 30.0, s = home.copy(vpnId = "7")).on(Ask.VPN) { Act.YES }
        assertTrue(vpn.run(slow = true).let { it.body.contains("Тормозил VPN, я его выключил") && it.sms.startsWith("Интернет тормозил: было 0,8 Мбит, стало 30 Мбит.") })
        val near = w(3.0, 20.0).on(Ask.SLOW_NEAR) { Act.YES }
        assertTrue(near.run(slow = true).body.contains("Рядом с коробочкой"))
        val box = w(3.0, 3.1, 60.0).on(Ask.SLOW_NEAR) { Act.YES }.on(Ask.ROUTER) { Act.YES }
        assertTrue(box.run(slow = true).let { it.title == "Стало быстрее!" && it.body.contains("помогло") })
        val bad = w(3.0, 3.1, 2.9).on(Ask.SLOW_NEAR) { Act.YES }.on(Ask.ROUTER) { Act.YES }.run(slow = true)
        assertTrue(bad.isp && bad.still && bad.ok && bad.body.contains("провайдер")); assertEquals("Интернет медленный: 3,0 Мбит, потом 2,9 Мбит. Роутер перезагрузили.", bad.sms)
        val m = Seen(sim = true, mobileData = true, mobileConnected = true, mobileChecked = true)
        val no = w(3.0, s = m).on(Ask.SLOW_MOBILE) { Act.NO }; no.run(slow = true); assertEquals("без спроса не тратим", 1, no.speeds.size); assertTrue(no.t < 6_000)
        assertTrue(w(3.0, 9.0, s = m).on(Ask.SLOW_MOBILE) { Act.YES }.on(Ask.SLOW_WINDOW) { Act.YES }.run(slow = true).body.contains("У окна"))
        assertTrue("интернета нет совсем: чиним", World(Seen()) { full(s.wifiConnected) }.run(slow = true).body.contains("Вайфай был выключен"))
    }

    @Test fun payPage() {
        val w = World(dead.copy(portal = true)) { full(s.wifiChecked) }.on(Ask.PORTAL) { s = home; Act.AUTO }
        w.wifiAllowed = false // чтобы перезапуск вайфая не сбросил страницу
        assertTrue(w.run().body.contains("оплатить или войти"))
    }

    @Test fun mobileHelpsWhileHomeIsBroken() {
        val w = broken(Act.YES).on(Ask.MOBILE) { s = s.copy(mobileData = true); Act.AUTO }
        w.s = w.s.copy(sim = true)
        w.net = { if (s.mobileData && !s.wifiOn) { s = s.copy(mobileConnected = true); Link.FULL } else Link.NONE }
        val o = w.run()
        assertTrue(o.ok && o.isp && o.body.contains("А вот дома"))
        assertFalse(w.s.wifiOn)
        assertTrue(o.body.contains("Вайфай я пока выключил"))
    }

    @Test fun wifiReturnedIfMobileIsNoGood() {
        val w = broken(Act.NO)
        w.s = w.s.copy(sim = true, mobileData = true)
        w.run()
        assertTrue(w.s.wifiOn)
    }

    @Test fun roamingIsNotOffered() {
        val w = World(Seen(wifiOn = true, sim = true, roaming = true)) { Link.NONE }.on(Ask.AT_HOME) { Act.NO }
        w.wifiJoins = false
        w.run()
        assertFalse(Ask.MOBILE in w.asked)
    }

    @Test fun personalDns() {
        val w = World(dead.copy(ownDns = true)) { full(!s.ownDns) }.on(Ask.DNS) { s = s.copy(ownDns = false); Act.AUTO }
        assertTrue(w.run().body.contains("DNS"))
    }

    @Test fun wrongDate() {
        val w = World(home) { full(!clockBad) }.on(Ask.CLOCK) { clockBad = false; Act.AUTO }
        w.clockBad = true
        assertTrue(w.run().let { it.ok && it.body.contains("дата и время") })
        val no = World(home.copy(vpnId = "7")) { Link.NONE }.on(Ask.CLOCK) { Act.NO }
        no.clockBad = true
        assertTrue(no.run().let { !it.ok && it.body.contains("дата и время") && !it.isp })
    }

    @Test fun onlyOneThingIsBroken() {
        fun w() = World(home) { Link.FULL }
        assertTrue(w().run().one)
        assertTrue(w().on(Ask.ONE_KIND) { Act.YES }.on(Ask.ONE_APP) { Act.YES }.run(one = true).let { it.ok && !it.tell })
        assertTrue(w().on(Ask.ONE_KIND) { Act.THIRD }.on(Ask.ONE_SITE) { Act.NO }.on(Ask.ONE_REBOOT) { Act.NO }.run(one = true).let { it.tell && it.still && it.sms == "Интернет есть, сайт не открывается. Открывали заново." })
        val vpn = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { Act.YES }.on(Ask.ONE_KIND) { Act.THIRD }
            .on(Ask.ONE_AFTER_VPN) { Act.NO }.on(Ask.ONE_SITE) { Act.NO }.on(Ask.ONE_REBOOT) { Act.NO }
        assertTrue(vpn.run(one = true).sms.contains("VPN выключили")); assertFalse(vpn.s.vpn); assertEquals("site", vpn.remembered)
        val helped = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { Act.YES }.on(Ask.ONE_KIND) { Act.YES }.on(Ask.ONE_AFTER_VPN) { Act.YES }
        assertTrue(helped.run(one = true).body.contains("Мешал VPN"))
        val back = w().on(Ask.ONE_AFTER_REBOOT) { Act.NO }
        assertEquals("Интернет есть, сайт не открывается. Телефон перезагрузили.", Doctor(back, back, back).afterReboot(true, false).sms)
        val kept = World(home.copy(vpnId = "7")) { Link.FULL }.on(Ask.VPN) { Act.NO }.on(Ask.ONE_KIND) { Act.YES }.on(Ask.ONE_APP) { Act.NO }.on(Ask.ONE_REBOOT) { Act.NO }
        assertFalse("чего не делали, о том не пишем", kept.run(one = true).sms.contains("VPN"))
        val off = World(Seen()) { full(s.wifiConnected) }
        assertTrue("интернета на деле нет: чиним", off.run(one = true).body.contains("вайфай", true))
    }

    /** Любые ответы в любом сочетании: всегда есть итог, без повторов вопросов и лишних минут. */
    @Test fun anyAnswersEndWell() {
        val r = java.util.Random(7)
        repeat(20_000) {
            val b = { r.nextBoolean() }
            val on = b(); val con = on && b()
            val w = World(
                Seen(on, con, con && b(), con && b(), if (b()) "7" else "", r.nextInt(5) == 0, b(), r.nextInt(5) == 0, b(), b(), b(), r.nextInt(5) == 0),
                if (b()) "10 декабря" else null,
            ) { if (r.nextInt(12) == 0) Link.entries[r.nextInt(3)] else Link.NONE }
            w.canSwitch = b(); if (!w.canSwitch) w.joins = false
            w.wifiAllowed = b(); w.wifiJoins = b(); w.vpnDrops = b(); w.slow = b()
            w.consent = Consent.entries[r.nextInt(3)]; w.clockBad = r.nextInt(6) == 0; if (r.nextInt(3) == 0) w.saved = "Dom" to "Pass12345"; w.joins = w.canSwitch && b(); w.canSave = b()
            if (w.saved != null && b()) { w.spare = "Dva" to "Word12345"; w.on = b(); if (con) w.s = w.s.copy(wifiId = "1"); w.mainNet = if (b()) dead else null; w.spareNet = if (b()) dead else if (b()) home else null }
            val slow = r.nextInt(6) == 0; if (slow) { if (b()) w.net = { Link.FULL }; w.speeds = MutableList(4) { listOf(null, .5, 3.0, 30.0)[r.nextInt(4)] } }
            val one = r.nextInt(5) == 0; if (one && b()) w.net = { Link.FULL }
            for (a in Ask.entries) w.on(a) {
                when (a) {
                    Ask.ONE_KIND -> if (b()) Act.YES else Act.THIRD
                    Ask.RED_LAMP -> listOf(Act.YES, Act.NO, Act.THIRD)[r.nextInt(3)]
                    Ask.CLOCK, Ask.PLANE, Ask.WIFI_ON, Ask.WIFI_AGAIN, Ask.WIFI_OFF, Ask.VPN_BY_HAND, Ask.DNS, Ask.PORTAL, Ask.NEAR, Ask.NEAR_BACK, Ask.PICK_WIFI, Ask.PICK_SPARE, Ask.SAVE_WIFI, Ask.SAVE_SPARE, Ask.MOBILE -> if (b()) Act.NO else {
                        s = when (a) {
                            Ask.CLOCK -> { clockBad = false; s }
                            Ask.PLANE -> s.copy(airplane = false)
                            Ask.WIFI_ON -> s.copy(wifiOn = true)
                            Ask.WIFI_AGAIN -> s.copy(wifiConnected = true, wifiId = "again")
                            Ask.WIFI_OFF -> s.copy(wifiOn = false, wifiConnected = false, wifiChecked = false, wifiId = "")
                            Ask.VPN_BY_HAND -> s.copy(vpnId = "")
                            Ask.DNS -> s.copy(ownDns = false)
                            Ask.PORTAL -> s.copy(portal = false, wifiChecked = true)
                            Ask.NEAR, Ask.NEAR_BACK, Ask.PICK_WIFI, Ask.PICK_SPARE, Ask.SAVE_WIFI, Ask.SAVE_SPARE -> s.copy(wifiConnected = true, wifiId = "p$a")
                            else -> s.copy(mobileData = true)
                        }
                        Act.AUTO
                    }
                    Ask.ONE_REBOOT -> Act.NO
                    else -> if (b()) Act.YES else Act.NO
                }
            }
            val before = w.s.wifiOn
            val o = try { if (w.spare != null && r.nextInt(3) == 0) Doctor(w, w, w, auto = b()).let { d -> w.dbm = listOf(null, -80, -50)[r.nextInt(3)]; if (b()) d.near() else d.main(b()) }.also { assertTrue(w.asked.distinct() == w.asked && w.t < 560_000 && it.sms.length <= 70) } else if (one && r.nextInt(6) == 0) Doctor(w, w, w).afterReboot(b(), b()) else w.run(one = one, slow = slow) } catch (e: Throwable) { throw AssertionError("прогон $it, спросил ${w.asked}: ${e.message}", e) }
            if (o.isp) assertTrue(Ask.ROUTER in w.asked)
            // сами выключили вайфай и не вернули: только если мобильный от этого заработал
            if (before && !w.s.wifiOn && w.wifiAllowed && w.canSwitch) assertTrue(o.body.contains("Вайфай я пока выключил"))
            if (before && !w.s.wifiOn && !w.canSwitch) assertTrue("прогон $it: ${o.body}", o.body.contains("Вайфай пока выключен"))
            if (!w.canSwitch) assertFalse(o.body + o.made, Regex("Я (его включил|перезапускал|подключил)").containsMatchIn(o.body + o.made))
        }
    }
}
