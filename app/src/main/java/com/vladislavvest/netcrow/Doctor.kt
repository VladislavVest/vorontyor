package com.vladislavvest.netcrow

/** Картинка сверху: поза ворона или показ шторки по кругу. */
enum class Pic { HELLO, SEARCH, FIX, WAIT, JOY, SAD, ASK, CALL, LIGHT, BOX, LAMP, CABLE, UNPLUG, PLUG, BILL, SHADE_WIFI, SHADE_PLANE, SHADE_MOBILE, PANEL_ON, PANEL_OFF, PANEL_AGAIN }

/** AUTO нажимает не человек: ворон сам увидел, что нужное сделано. */
enum class Act { YES, NO, THIRD, AUTO }

enum class Open { CLOCK, AIRPLANE, WIFI, WIFI_LIST, SAVE_WIFI, SAVE_SPARE, VPN, DNS, PORTAL, MOBILE }

enum class Ask { NEAR, NEAR_BACK, CLOCK, ONE_KIND, ONE_AFTER_VPN, ONE_APP, ONE_SITE, ONE_REBOOT, ONE_AFTER_REBOOT, PLANE, WIFI_ON, WIFI_AGAIN, WIFI_OFF, VPN, VPN_BY_HAND, DNS, PORTAL, AT_HOME, LIGHT, RED_LAMP, CABLES, PLUG, ROUTER, RED_AGAIN, PICK_WIFI, PICK_SPARE, SAVE_WIFI, SAVE_SPARE, MONEY, MOBILE, SLOW_MOBILE, SLOW_NEAR, SLOW_WINDOW }

/** С этой скорости, в мегабитах, видео идёт без остановок, а ниже второй и страницы открываются еле-еле. */
const val FAST = 8.0
const val WEAK = 1.5

/** Настолько, в дБм, сигнал должен отличаться, чтобы считать его другим: меньше он гуляет и сам. */
private const val STEP = 6
private const val CLOSER = "Подойди ближе к коробочке с рожками."

/** «3,4 Мбит» для помощника. */
fun mbit(v: Double) = (if (v < 10) "%.1f".format(java.util.Locale.ROOT, v).replace('.', ',') else "${Math.round(v)}") + " Мбит"

/** Одно действие на один экран. next = надпись на кнопке, которая ведёт к следующему. */
data class Tip(val text: String, val pic: Pic? = null, val next: String = "Готово, дальше")

data class Question(
    val id: Ask,
    val pic: Pic,
    val title: String,
    val body: String,
    val yes: String? = null,
    val no: String? = null,
    val third: String? = null,
    /** Кнопка, которая открывает нужное окно телефона и сама на вопрос не отвечает. */
    val open: Pair<String, Open>? = null,
    /** Если не пусто, показываем по одному, а ответы только под последним. */
    val steps: List<Tip> = emptyList(),
    /** Запасной путь за кнопкой «Не получается». Она стоит там, где надо что-то сделать, а не ответить на вопрос. */
    val help: String? = null,
    /** Каждый шаг кончается вопросом «помогло?»: «да» готово, «нет» ведёт на следующий шаг. */
    val early: Boolean = false,
) {
    /** Всё, что может увидеть человек, для проверки слов. */
    val words get() = (listOf(title, body, yes, no, third, open?.first, help) + steps.flatMap { listOf(it.text, it.next) }).filterNotNull()
}

/** @param helper можно ли предложить позвать помощника; sms влезает в одну СМС, это 70 букв. */
data class Outcome(
    val ok: Boolean,
    val title: String,
    val body: String,
    val sms: String = "",
    val helper: Boolean = !ok,
    /** Похоже на провайдера: предложить ему позвонить. */
    val isp: Boolean = false,
    /** Интернет есть, но помощнику стоит знать: лёг VPN, он может поднять сервер. */
    val tell: Boolean = false,
    /** Интернет идёт через мобильный, можно предложить починить вайфай. */
    val wifi: Boolean = false,
    /** Мобильный работает, ждём именно вайфай: сами по себе сайты ничего не доказывают. */
    val needWifi: Boolean = false,
    /** Интернет в порядке, предложить разобраться с одним сайтом или программой. */
    val one: Boolean = false,
    /** Что сказать провайдеру по телефону. */
    val say: String = "",
    /** Что-то одно так и не открылось: не радуемся и открыть интернет не предлагаем. */
    val still: Boolean = false,
    /** true = сидим на запасном вайфае, false = вернулись на свой, null = про это речи не было. */
    val spare: Boolean? = null,
    /** Что уже исправили, хотя интернета ещё нет: вернётся сам, объясним, что было. */
    val made: String = "",
)

/** Оплата домашнего интернета. Мобильный оплачивается отдельно, сюда не относится. */
interface Bill {
    /** Когда надо было заплатить («10 декабря»), если срок прошёл и «Оплатили» не нажато. Иначе null. */
    fun overdue(): String?
    fun paid()
}

/** Через это ворон разговаривает с человеком. */
interface Face {
    fun work(pic: Pic, title: String, body: String, ms: Long)
    fun ask(q: Question, done: () -> Boolean): Act
    fun consent(): Consent
    fun now(): Long
    fun sleep(ms: Long)
    fun note(s: String)
    /** Запомнить, на чём остановились: после перезагрузки телефона продолжим. Пустое what = забыть. */
    fun beforeReboot(what: String, vpnOff: Boolean) {}
}

/**
 * Порядок починки, от простого к сложному. Каждая починка один раз.
 * Как только интернет заработал, дальше ворон не лезет.
 * Сначала то, что ворон может сам, потом вопросы человеку, роутер почти в конце.
 */
class Doctor(private val phone: Phone, private val face: Face, private val bill: Bill, private val auto: Boolean = Mode.auto) {
    private val notes = ArrayList<String>()
    private var wifiTouched = false
    private var vpnAsked = false
    private var vpnKept = false
    private var noLight = false
    private var home = false
    private var dark = false
    private var red = false
    private var routerDone = false
    private var notPaid: String? = null
    private var portalAsked = false
    private var portalStays = false
    private var planeStays = false
    private var clockStays = false
    private var signalSeen = false
    /** Мобильный работает, чиним только вайфай: открывшиеся сайты сами по себе ничего не доказывают. */
    private var wifiOnly = false
    /** Возвращаемся с запасного вайфая на свой. */
    private var mainOnly = false
    private var spareTried = false
    private var mainPicked = false
    /** Что нашли и исправили: в итоге говорим об этом, даже если интернет пошёл не сразу. */
    private val facts = LinkedHashSet<String>()
    /** Последнее, что сделали: если вайфай потом оживёт сам, дело скорее всего в этом. */
    private var tried: String? = null

    fun run(wifi: Boolean = false): Outcome {
        wifiOnly = wifi
        val s = phone.look()
        face.work(
            Pic.SEARCH, if (wifi) "Смотрю, что с вайфаем…" else "Смотрю, что сломалось…",
            if (s.onMobile) "Сейчас интернет идёт через мобильный. ${s.wifiWords}" else "Это недолго, я быстро.", 9_000,
        )
        signalSeen = s.mobileConnected
        face.note(
            "Вижу: вайфай ${if (!s.wifiOn) "выключен" else if (s.wifiConnected) "подключён" else "включён, не подключён"}, " +
                "VPN ${onOff(s.vpn)}, мобильный ${onOff(s.mobileData)}${if (s.mobileConnected) " и подключён" else ""}" +
                (if (s.airplane) ", режим полёта" else "") + (if (s.roaming) ", роуминг" else "") + (if (s.sim) "" else ", нет сим-карты"),
        )
        if (wifiOnly) {
            face.sleep(2_500) // успеть прочитать
            return planeFirst() ?: wifiOn() ?: portal() ?: plane() ?: wifiRestart() ?: join() ?: spare() ?: portal() ?: atHome() ?: failed()
        }
        val c = check(3_000)
        if (c.link == Link.FULL && c.slow && s.vpn) {
            vpn(slow = true)?.let { return it }
            return working()
        }
        if (c.link == Link.FULL) return working()
        if (c.link == Link.LIMITED && !s.vpn && !phone.look().ownDns) return limited()

        return planeFirst() ?: clock() ?: vpnFirst() ?: wifiOn() ?: vpn() ?: portal() ?: plane() ?: wifiRestart() ?: join() ?: spare() ?: dns() ?: portal() ?: atHome() ?: plane(late = true) ?: mobile() ?: failed()
    }

    /**
     * С запасного вайфая обратно на свой. fix = false: только посмотреть, ожил ли он, минуту, и вопросов без нужды не задавать.
     * Не ожил: возвращаемся на запасной, чтобы человек не остался без интернета.
     */
    fun main(fix: Boolean): Outcome {
        wifiOnly = true; mainOnly = true; spareTried = true
        face.work(Pic.SEARCH, "Проверяю твой вайфай…", "Интернет пропадёт на минуту, так и надо.", 45_000)
        if (!phone.look().wifiOn && (hands || !switchWifi(true))) askOn()
        val s = phone.look()
        val ok = phone.join()
        face.note("Вернуться на свой вайфай: телефон ${if (ok) "принял" else "отказал"}")
        var on = if (ok) moved(s, 25_000) || phone.look().let { it.wifiConnected && it.wifiId == s.wifiId } else false
        if (!ok && phone.look().wifiOn) on = pick(false)
        if (on && check(15_000).link == Link.FULL) return Outcome(true, "Твой вайфай работает!", "Он снова с интернетом. ${if (ok) "Я вернул тебя" else "Мы вернулись"} на него, теперь всё как раньше.", spare = false)
        // телефон не ушёл с запасного: чинить нечего, мы свой вайфай даже не видели
        if (!ok && !on) {
            mainOnly = false
            return if (check(3_000).link == Link.NONE) run() else Outcome(true, "Интернет работает!", "На твой вайфай вернуться не вышло, остались на запасном.", spare = true)
        }
        if (fix) (portal() ?: wifiRestart() ?: atHome())?.let { return it.copy(spare = false) }
        val o = failed()
        face.work(Pic.FIX, "Возвращаю запасной вайфай…", "Сейчас интернет снова появится.", 40_000)
        val was = phone.look()
        if (phone.join(true)) moved(was, 25_000) else if (on) pick(true)
        if (check(12_000).link == Link.NONE) return o.copy(body = "${o.body}\n\nЗапасной вайфай пока тоже не отвечает.")
        return if (!fix) Outcome(true, "Твой вайфай пока без интернета", "Я вернул запасной, через него всё работает. Завтра спрошу снова.", spare = true)
        else Outcome(
            true, "Интернет работает!", "Он сейчас через запасной вайфай.\n\nА вот про твой. ${o.body}",
            fit("Свой вайфай не работает, сидим на запасном.", if (o.isp && notPaid == null) listOf(CALL) else emptyList()), helper = true, isp = o.isp, say = o.say, spare = true,
        )
    }

    /** Перешли, и теперь ловит хорошо. Нет, значит, предлагать снова не спешим. */
    var better = false
        private set

    /** Что вышло, когда попробовали сеть. */
    private class Try(val spare: Boolean, val dbm: Int?, val net: Boolean)

    /**
     * Интернет есть, но вайфай ловит слабо, а вписаны две сети: пробуем другую. На какой телефон сейчас, он обычно не говорит:
     * дома это бывает мамина, а у мамы своя. Поэтому «твой вайфай» здесь не говорим, а сравниваем силу до и после.
     */
    fun near(): Outcome {
        val s = phone.look()
        if (!s.wifiConnected || phone.homeWifi() == null || phone.homeWifi(true) == null) return run()
        val was = phone.signal()
        val here = phone.which()
        face.note("Вайфай ловит слабо, ${was ?: "?"} дБм, сеть ${if (here == null) "неизвестно какая" else if (here) "запасная" else "первая"}: пробуем другую")
        wifiOnly = true; spareTried = true
        go(here == false)?.let { return best(it, here, was) }

        if (!choose(false)) return if (check(5_000).link == Link.NONE) run() else stay()
        val t = measure(false)
        val worse = t.dbm != null && was != null && t.dbm <= WEAK_DBM && t.dbm <= was - STEP
        if (t.net && !worse) return moved(t, was)
        val back = choose(true, if (t.net) "Этот вайфай ловит ещё слабее." else "В этом вайфае сейчас нет интернета.")
        if (check(if (s.vpn) 25_000 else 12_000).link == Link.NONE) return run()
        return if (!back) Outcome(true, "Интернет работает", "Но этот вайфай ловит слабо. $CLOSER", helper = false, still = true)
        else Outcome(true, "Вернулись на прежний вайфай", if (t.net) "Другой ловит ещё слабее. $CLOSER" else "В другом сейчас нет интернета, а через этот всё работает.", helper = false, still = true)
    }

    /** Телефон переключает сам. null = не даёт. */
    private fun go(spare: Boolean): Try? {
        face.work(Pic.FIX, "Пробую другой вайфай…", "Интернет пропадёт на минуту, так и надо.", 45_000)
        val s = phone.look()
        if (!phone.join(spare)) return null
        if (!moved(s, 15_000)) waitFor(12_000) { phone.look().wifiConnected }
        return if (phone.look().wifiConnected) measure(spare) else Try(spare, null, false)
    }

    private fun measure(spare: Boolean): Try {
        face.work(Pic.WAIT, "Подключился!", "Проверяю интернет.", 25_000)
        // VPN после смены сети просыпается не сразу
        val net = check(if (phone.look().vpn) 25_000 else 15_000).link != Link.NONE
        waitFor(4_000) { phone.signal().let { it == null || it > WEAK_DBM } }
        val now = phone.signal()
        face.note("Другая сеть: ${now ?: "?"} дБм, интернет ${if (net) "есть" else "нет"}")
        return Try(spare, now, net)
    }

    /** Остаёмся там, где ловит лучше. Не знаем, на какой сети были, значит, меряем обе. На сеть слабее прежней не переходим. */
    private fun best(first: Try, here: Boolean?, was: Int?): Outcome {
        fun good(t: Try) = t.net && (t.dbm == null || was == null || t.dbm >= was + STEP)
        val all = arrayListOf(first)
        if (here == null && (!good(first) || first.dbm != null && first.dbm <= WEAK_DBM)) go(!first.spare)?.let { all += it }
        val top = all.filter(::good).maxByOrNull { it.dbm ?: -200 }
        // лучше не нашлось: обратно туда, где были, а если не знаем где, то туда, где есть интернет и ловит сильнее
        val stay = top?.spare ?: here ?: all.filter { it.net }.maxByOrNull { it.dbm ?: -200 }?.spare
        if (stay != null && stay != all.last().spare) {
            face.work(Pic.FIX, "Выбираю, где ловит лучше…", "Сейчас интернет снова появится.", 40_000)
            val t = go(stay)
            if (t?.net != true) return run()
            if (top != null) return moved(t, was)
        } else if (top != null) return moved(top, was)
        return if (check(5_000).link == Link.NONE) run() else stay()
    }

    private fun stay() = Outcome(true, "Ничего страшного", "Интернет есть, пользоваться можно.\n\nХочешь, чтобы вайфай ловил лучше? $CLOSER", helper = false, still = true)

    private fun moved(t: Try, was: Int?): Outcome {
        better = t.dbm == null || t.dbm > WEAK_DBM
        return if (!better) Outcome(true, "Интернет работает", "Но вайфай и сейчас ловит слабо. $CLOSER", helper = false, still = true)
        else if (t.dbm == null) Outcome(true, "Готово! Интернет работает", "Мы попробовали другой вайфай, интернет в нём есть.", helper = false)
        // сигнал гуляет: мог поправиться ещё до перехода, тогда «лучше» было бы неправдой
        else if (was != null && t.dbm <= was) Outcome(true, "Готово! Ловит хорошо", "Вайфай другой, интернет в нём есть.", helper = false)
        else Outcome(true, "Готово! Теперь ловит лучше", "Вайфай другой, интернет в нём есть.", helper = false)
    }

    /** Обе сети телефон уже знает, а на какой он сейчас, видно только человеку: она подписана «Подключено», нужна другая. */
    private fun choose(back: Boolean, why: String = ""): Boolean {
        val was = phone.look()
        val (a, pass1) = phone.homeWifi() ?: return false
        val (b, pass2) = phone.homeWifi(true) ?: return false
        val pass = listOf(a to pass1, b to pass2).filter { it.second.isNotEmpty() }.joinToString("\n") { "«${it.first}»: ${it.second}" }
        return face.ask(
            Question(
                if (back) Ask.NEAR_BACK else Ask.NEAR, Pic.ASK, if (back) "Вернёмся на прежний вайфай" else "Перейдём на другой вайфай",
                (if (why.isEmpty()) "" else "$why\n\n") + "1. $TOUCH большой кнопки ниже. Откроется список.\n2. Найди в нём «$a» и «$b».\n3. Под одним написано «Подключено». $TOUCH другого.\n4. Вернись ко мне, я проверю.",
                no = "Не получается", open = "Открыть список" to Open.WIFI_LIST,
                help = "Есть только одно из этих названий? Значит, другой вайфай здесь не ловит. Ничего не трогай.\n\n" +
                    "«Подключено» нет ни под одним? Коснись того, у которого ярких дужек больше.\n\n" +
                    (if (pass.isEmpty()) "" else "Телефон просит пароль? Впиши точь-в-точь:\n\n$pass\n\n") +
                    "Не вышло? Коснись «Всё равно не получается», ничего не сломается.",
            ),
        ) { moved(was, 0) } == Act.AUTO
    }

    /** Телефон ушёл с прежней сети на другую. */
    private fun moved(was: Seen, ms: Long) = waitFor(ms) { phone.look().let { it.wifiConnected && (!was.wifiConnected || it.wifiId != was.wifiId) } }

    /**
     * В своём вайфае интернета нет или к нему не подключиться: пробуем запасной, пусть он и слабее. Один раз за починку.
     * Не помог: возвращаемся на свой, чтобы дальше чинить именно его.
     */
    private fun spare(): Outcome? {
        val s = phone.look()
        if (spareTried || !s.wifiOn || s.vpn && vpnKept || phone.homeWifi() == null || phone.homeWifi(true) == null) return null
        spareTried = true
        face.work(Pic.FIX, "Пробую запасной вайфай…", "Вдруг в нём интернет есть.", 40_000)
        val ok = phone.join(true)
        face.note("Запасной вайфай: телефон ${if (ok) "принял" else "отказал"}")
        // отказал, а сам не подключён: в список сетей зря не гоняем, но окно «Сохранить сеть?» показать стоит
        val on = if (ok) moved(s, 25_000) else if (s.wifiConnected) choose(false, "В этом вайфае нет интернета.") else save(true)
        face.note("Запасной вайфай ${if (on) "подключился" else "не подключился"}")
        if (on) {
            val only = wifiOnly
            wifiOnly = true // мобильный здесь не считается
            val c = check(12_000)
            wifiOnly = only
            val fact = if (!ok && s.wifiConnected) "В прежнем вайфае нет интернета. Мы перешли на другой." else (if (s.wifiConnected) "В твоём вайфае нет интернета. " else "К твоему вайфаю телефон не подключился. ") + if (ok) "Я подключил запасной." else "Мы подключили запасной."
            facts += fact
            if (c.link == Link.LIMITED) return limited().copy(spare = true)
            if (c.link == Link.FULL) return Outcome(
                true, "Готово! Интернет работает", (facts + notes).joinToString("\n\n"),
                if (s.wifiConnected) (if (ok) "В своём вайфае нет интернета, сидим на запасном." else "В одном вайфае нет интернета, сидим на другом.") else "Свой вайфай не подключается, сидим на запасном.",
                helper = false, tell = true, spare = true,
            )
            vpn()?.let { return it.copy(spare = true) }
            facts -= fact
        }
        did += SPARE
        notes += if (ok || !s.wifiConnected) "Запасной вайфай тоже пробовал, не помог." else "Другой вайфай тоже пробовали, не помог."
        val now = phone.look()
        face.work(Pic.FIX, "Чиню дальше…", "Другой вайфай не помог.", 25_000)
        if (!phone.join()) { if (on) { if (s.wifiConnected) choose(true, "В этом вайфае интернета тоже нет.") else pick(false) } } else moved(now, if (s.wifiConnected) 25_000 else 10_000)
        // телефон мог сам сидеть не на той сети: тогда на своей интернет есть
        return if (phone.look().wifiConnected) after("В одном вайфае не было интернета. ${if (ok) "Я переключил на твой" else "Мы перешли на другой"}.") else null
    }

    /**
     * Интернет есть, а что-то одно не открывается. Делаем всё сразу, от простого к долгому, и после каждого шага спрашиваем, помогло ли.
     * Ждать «до завтра» не советуем: причину мы не знаем, а пробовать можно сейчас.
     */
    fun one(): Outcome {
        face.work(Pic.SEARCH, "Проверяю интернет…", "Это недолго, я быстро.", 9_000)
        val c = check(3_000)
        if (c.link == Link.NONE) return run()
        if (c.link == Link.LIMITED && !phone.look().vpn) return limited()
        val site = face.ask(
            Question(
                Ask.ONE_KIND, Pic.ASK, "Что не открывается?", "Программа: у неё свой значок на экране телефона, например банк или «Одноклассники».\n\nСайт: он открывается там, где ты что-то ищешь в интернете, например страница поликлиники.\n\n$TOUCH нужной кнопки.",
                yes = "Программа", third = "Сайт",
            ),
        ) { false } == Act.THIRD

        if (phone.look().vpn && oneVpn()) {
            did += VPN_OFF
            if (opened(Ask.ONE_AFTER_VPN, site, "VPN выключен", "")) return fine("Мешал VPN, ${if (byHand) "мы его выключили" else "я его выключил"}. $NO_VPN")
        }
        did += "Открывали заново."
        if (again(site)) return fine("Нужно было просто открыть заново.")
        val a = face.ask(
            Question(
                Ask.ONE_REBOOT, Pic.FIX, "Перезагрузим телефон", "", no = "Не хочу",
                steps = listOf(
                    Tip("Это быстро и часто помогает. Фотографии и сообщения никуда не денутся.\n\nПосле перезагрузки открой меня снова, я всё помню и продолжу.", next = "Понятно, дальше"),
                    Tip("Найди боковую кнопку, которой гасишь экран. Держи её, пока не появится слово «Перезагрузка» или «Перезапуск». Потом $touch этого слова.\n\nТелефон погаснет и через минуту или две включится сам."),
                ),
            ).also { face.beforeReboot(if (site) "site" else "app", VPN_OFF in did) },
        ) { false }
        face.beforeReboot("", false)
        return if (a == Act.YES) fine("") else sorry(site)
    }

    /** Телефон перезагрузили по нашей просьбе и открыли ворона снова. */
    fun afterReboot(site: Boolean, vpnOff: Boolean): Outcome {
        if (vpnOff && !phone.look().vpn) did += VPN_OFF
        did += "Телефон перезагрузили."
        face.work(Pic.SEARCH, "С возвращением!", "Смотрю, есть ли интернет.", 30_000)
        waitFor(20_000) { phone.look().anyNetwork }
        if (check(12_000).link == Link.NONE) return run()
        return if (opened(Ask.ONE_AFTER_REBOOT, site, "С возвращением!", "Телефон перезагрузился, интернет есть. ")) fine("Помогла перезагрузка.") else sorry(site)
    }

    /** Интернет есть, но еле тянет. Меряем, и если медленно, после каждого шага меряем снова. */
    fun slow(): Outcome {
        face.work(Pic.SEARCH, "Проверяю интернет…", "Это недолго, я быстро.", 9_000)
        if (check(3_000).link == Link.NONE) return run()
        val s = phone.look()
        if (!s.wifiConnected) {
            val a = face.ask(
                Question(
                    Ask.SLOW_MOBILE, Pic.ASK, "Сейчас интернет мобильный", "Чтобы измерить скорость, я потрачу немного гигабайт с телефона: не больше 30 мегабайт, это как одно короткое видео. Можно?",
                    yes = "Да, измерь", no = "Нет, не надо",
                ),
            ) { false }
            if (a == Act.NO) return Outcome(true, "Хорошо, не буду", "Включи вайфай, если он рядом, и спроси меня снова: там это бесплатно.", helper = false, still = true)
        }
        val first = measure() ?: return Outcome(true, "Измерить не вышло", "Интернет есть, но сайты, по которым я меряю скорость, не ответили. Попробуй ещё раз чуть позже.", helper = false, still = true)
        if (first >= FAST) return Outcome(
            true, "Интернет быстрый!", "Видео пойдёт без остановок. Тормозит что-то одно? Тогда дело в самом сайте или программе, коснись кнопки ниже.",
            "Интернет быстрый: ${mbit(first)}.", helper = false, tell = true, one = true,
        )
        var last = first
        var found: String? = null
        /** Измерить после шага. true = теперь быстрый. */
        fun better(why: String): Boolean {
            if (check(12_000).link == Link.NONE) return false
            last = measure() ?: return false
            if (last >= FAST) found = why
            return last >= FAST
        }
        fun done() = Outcome(
            true, "Стало быстрее!", "$found\n\nТеперь видео пойдёт без остановок.",
            fit("Интернет тормозил: было ${mbit(first)}, стало ${mbit(last)}.", emptyList()), helper = false, tell = true,
        )
        if (phone.look().vpn && oneVpn("${verdict(first)} Часто тормозит именно VPN. ")) {
            did += VPN_OFF
            if (better("Тормозил VPN, ${if (byHand) "мы его выключили" else "я его выключил"}. $NO_VPN")) return done()
        }
        if (phone.look().wifiConnected) {
            val a = face.ask(
                Question(
                    Ask.SLOW_NEAR, Pic.BOX, "Подойди к коробочке", "${verdict(last)}\n\nВайфай слабеет за стенами. Возьми телефон, подойди к коробочке с рожками и встань рядом. Я измерю ещё раз.",
                    yes = "Готово, я рядом", no = "Не могу",
                ),
            ) { false }
            if (a == Act.YES) {
                if (better("Рядом с коробочкой интернет быстрый, а дальше он слабеет. Сиди поближе к ней.")) return done()
                if (reboot()) {
                    boot()
                    if (better("Коробочка с рожками устала. Мы её выключили и включили, и помогло.")) return done()
                }
            }
        } else {
            val a = face.ask(
                Question(
                    Ask.SLOW_WINDOW, Pic.ASK, "Подойди к окну", "${verdict(last)}\n\nУ окна телефон лучше ловит сеть. Встань там, и я измерю ещё раз.",
                    yes = "Готово, я у окна", no = "Не могу",
                ),
            ) { false }
            if (a == Act.YES && better("У окна связь лучше, там интернет быстрый.")) return done()
        }
        if (check(3_000).link == Link.NONE) return run()
        val up = last >= first * 1.5
        val isp = routerDone
        return Outcome(
            true, if (up) "Стало быстрее, но не совсем" else "Быстрее пока не стало",
            (listOf(verdict(last)) + (if (!isp) emptyList() else listOf("Похоже, дело в провайдере. Скажи ему так: «$SLOW_SAY».")) + if (VPN_OFF in did) listOf("VPN я оставил выключенным. $NO_VPN") else emptyList()).joinToString("\n\n"),
            fit("Интернет медленный: ${mbit(first)}${if (last == first) "" else ", потом ${mbit(last)}"}.", emptyList()),
            helper = false, tell = true, isp = isp, say = if (isp) SLOW_SAY else "", still = true,
        )
    }

    private fun verdict(v: Double) = if (v >= FAST) "Интернет быстрый, видео пойдёт." else if (v >= WEAK) "Интернет медленный, видео будет зависать." else "Интернет еле живой: даже страницы открываются долго."

    private fun measure(): Double? {
        face.work(Pic.SEARCH, "Меряю скорость…", "Несколько секунд, ничего не трогай.", 9_000)
        val v = phone.speed()
        face.note("Скорость: ${v.mbit?.let(::mbit) ?: "не измерили"} (${v.why})")
        return v.mbit
    }

    private fun oneVpn(why: String = "Некоторые сайты и программы не открываются, пока он включён. "): Boolean {
        vpnAsked = true
        val a = face.ask(
            Question(
                Ask.VPN, Pic.ASK, "Можно выключить VPN?",
                "$why$NO_FEAR\n\n$VPN_WINDOW",
                yes = "Да, выключи", no = "Нет, оставь",
            ),
        ) { !phone.look().vpn }
        if (a == Act.NO) return false
        byHand = a == Act.AUTO
        if (a == Act.YES && !dropVpn(phone.look().vpnId)) { byHand = true; vpnByHand("Сам я его выключить не смог.") }
        return !phone.look().vpn
    }

    private fun opened(id: Ask, site: Boolean, title: String, before: String) = face.ask(
        Question(
            id, Pic.ASK, title,
            before + (if (site) "Открой сайт, который не работал." else "Открой программу, которая не работала.") + " Потом вернись ко мне. Открылось?",
            yes = "Да, открылось", no = "Нет, не открылось",
        ),
    ) { false } == Act.YES

    private fun again(site: Boolean) = face.ask(
        if (site) Question(
            Ask.ONE_SITE, Pic.FIX, "Загрузим сайт заново", "", yes = "Да, открылось", no = "Нет, не открылось", early = true,
            steps = listOf(
                Tip("Открой страницу, которая не работает. Поставь палец на середину экрана, проведи вниз и отпусти. Страница загрузится заново.\n\nПотом вернись ко мне. Открылось?", next = "Нет, не открылось"),
                Tip("Посмотри на адрес сайта в строчке наверху: одна лишняя буква, и сайт уже другой. Поправь, если нужно. Открылось?"),
            ),
        ) else Question(
            Ask.ONE_APP, Pic.FIX, "Закроем и откроем", "", yes = "Да, открылось", no = "Нет, не открылось",
            steps = listOf(
                Tip(
                    "Прочитай до конца, потом делай:\n\n1. Внизу экрана найди квадратик или три чёрточки. $TOUCH этого значка. Появятся картинки открытых программ.\n" +
                        "2. Найди нужную картинку и смахни её пальцем вбок или вверх. Она исчезнет.\n3. Вернись ко мне.",
                ),
                Tip("Теперь открой ту программу снова: найди её значок и $touch. Подожди полминуты и вернись ко мне. Открылось?"),
            ),
            help = "Значит, на твоём телефоне по-другому. Прочитай до конца, потом делай:\n\n1. Поставь палец на самый низ экрана, туда, где тонкая полоска.\n" +
                "2. Веди палец вверх до середины экрана и немного подержи. Появятся картинки открытых программ.\n3. Найди нужную и смахни её пальцем вверх. Она исчезнет.\n4. Вернись ко мне.",
        ),
    ) { false } == Act.YES

    private fun fine(why: String) = Outcome(true, "Вот и славно!", "$why Ты молодец.".trim())

    /** Не утверждаем, что сайт сломан: знаем только, что телефон и связь ни при чём. */
    private fun sorry(site: Boolean) = Outcome(
        true, "Телефон в порядке",
        "И интернет тоже. Похоже, дело в ${if (site) "самом сайте" else "самой программе"}, и починят это без тебя. Попробуй открыть попозже.",
        fit("Интернет есть, ${if (site) "сайт" else "программа"} не открывается.", emptyList()), helper = false, tell = true, still = true,
    )

    /** Что уже сделано, для сообщения помощнику. Только то, что правда было. */
    private val did = LinkedHashSet<String>()

    /** Одна СМС это 70 букв: сначала беда, потом сделанное и что осталось, сколько влезет целыми фразами. */
    private fun fit(what: String, left: List<String>): String {
        val order = listOf("Роутер перезагрузили.", SPARE, "Телефон перезагрузили.", VPN_OFF, "Шнуры проверили.", "Розетку проверили.", "Вайфай перезапустили.", "Открывали заново.")
        val more = order.filter { it in did && (it != VPN_OFF || !phone.look().vpn) }
        var all = what
        // если место есть только на одно, важнее, что осталось сделать
        for (x in left + more) if (all.length + 1 + x.length <= 70) all += " $x"
        return all
    }

    // ---------- шаги ----------

    /** С чужой датой сайты не открываются: телефон считает их пропуска просроченными. */
    private fun clock(): Outcome? {
        if (!phone.findClock()) return null
        face.note("На телефоне сбиты дата и время")
        val today = phone.today()
        val a = face.ask(
            Question(
                Ask.CLOCK, Pic.ASK, "Сбились дата и время",
                "Из-за этого сайты не открываются. Прочитай до конца, потом делай:\n\n" +
                    "1. $TOUCH большой кнопки ниже. Откроются настройки времени.\n" +
                    "2. Найди строчку «Автоматически», «Время сети» или похожую. Справа от неё ползунок.\n" +
                    "3. Если ползунок серый, $touch его, и он станет цветным. Если он уже цветной, коснись его, подожди немного и коснись ещё раз.",
                no = "Не получается", open = "Открыть время" to Open.CLOCK,
                help = "Поставим вручную. ${if (today.isEmpty()) "Посмотри сегодняшнее число на календаре." else "Сейчас на самом деле $today."}\n\n" +
                    "1. $TOUCH большой кнопки ниже.\n" +
                    "2. Ползунок у слова «Автоматически» сделай серым.\n" +
                    "3. Коснись строчки «Дата», выбери нужное число и год, коснись «ОК». Так же поправь время.",
            ),
        ) { !phone.clockWrong() }
        if (a != Act.AUTO) {
            clockStays = true
            return failed()
        }
        face.work(Pic.WAIT, "Время верное!", "Проверяю интернет.", 14_000)
        return after("На телефоне сбились дата и время, из-за этого сайты не открывались. Мы их поправили.", keep = true)
    }

    /** Ни вайфая, ни мобильного: с самолётика и начинаем. А если вайфай подключён, виноват, скорее всего, не он. */
    private fun planeFirst() = if (phone.look().wifiConnected) null else plane()

    private var planeAsked = false

    /** Пока включён режим полёта, вайфай ни включить, ни перезапустить: Android не даёт. */
    private fun plane(late: Boolean = false): Outcome? {
        if (planeAsked || !phone.look().airplane) return null
        val linked = phone.look().wifiConnected
        // вайфай включает и выключает человек, самолётик ему не мешает. Мешает он только мобильному интернету
        if (linked && hands && !(late && phone.look().sim)) return null
        planeAsked = true
        val a = face.ask(
            Question(
                Ask.PLANE, Pic.SHADE_PLANE, "Включён режим полёта",
                (if (linked && hands) "Вайфай починить не вышло, а мобильному интернету мешает этот режим." else if (linked) "Он не даёт мне перезапустить вайфай." else "Из-за него телефон ни с чем не связан.") + " Выключим его:\n\n$SHADE\n3. Найди там самолётик, сейчас он яркий. $TOUCH его. Самолётик станет серым, и я сразу это увижу.",
                no = "Не получается", open = "Открыть настройки" to Open.AIRPLANE,
                help = "1. $TOUCH большой кнопки ниже. Откроются настройки телефона.\n" +
                    "2. Найди строчку «Режим полёта» или «Авиарежим». Справа от неё цветной ползунок.\n" +
                    "3. $TOUCH ползунка. Он станет серым.",
            ),
        ) { !phone.look().airplane }
        if (a != Act.AUTO) {
            if (linked) return null // без самолётика не всё, но кое-что ещё починим
            planeStays = true
            return failed()
        }
        face.work(Pic.WAIT, "Отлично!", "Жду, когда телефон найдёт сеть.", 25_000)
        if (linked) face.sleep(4_000) // телефон переподключается
        waitFor(20_000) { phone.look().anyNetwork }
        return after("Был включён режим полёта" + (if (linked) "" else ", и телефон ни с чем не связывался") + ". Мы его выключили.", keep = true)
    }

    private fun wifiOn(): Outcome? {
        if (phone.look().wifiOn) return null
        if (!hands) face.work(Pic.FIX, "Включаю вайфай…", "Если появится окошко с вопросом, $touch слова «Разрешить».", 8_000)
        wifiTouched = true
        var who = "Я его включил."
        if (hands || !switchWifi(true)) {
            who = "Мы его включили."
            if (!askOn("Телефон не даёт мне самому, поможешь?\n\n")) return null
        }
        val fact = "Вайфай был выключен. $who"
        face.work(Pic.WAIT, "Вайфай включён!", "Жду, когда он подключится.", 25_000)
        if (!waitFor(20_000) { phone.look().wifiConnected }) {
            face.note("Вайфай к сети не подключился")
            facts += fact
            return null
        }
        return after(fact, keep = true)
    }

    /** Новый Android программам вайфай трогать не даёт: включает человек, а ворон открывает нужное место и видит, что вышло. */
    private val hands by lazy { !phone.canSwitch() }

    private var onAsked = false

    private fun askOn(why: String = ""): Boolean = if (onAsked) phone.look().wifiOn else face.ask(
        if (hands) Question(
            Ask.WIFI_ON, Pic.PANEL_ON, "Включи вайфай",
            "Он выключен. Это два касания:\n\n1. $TOUCH большой кнопки ниже. Откроется вайфай.\n2. Справа от слова Wi-Fi серый ползунок. $TOUCH его. Он станет цветным, и я сразу это увижу.",
            no = "Не получается", open = "Открыть вайфай" to Open.WIFI, help = "Попробуем через шторку:\n\n$WIFI_SHADE",
        ) else Question(
            Ask.WIFI_ON, Pic.SHADE_WIFI, "Включи вайфай", why + WIFI_SHADE,
            no = "Не получается", open = "Открыть вайфай" to Open.WIFI, help = WIFI_HELP,
        ),
    ) { phone.look().wifiOn }.also { onAsked = true; wifiTouched = true } == Act.AUTO

    /** То же, что wifiRestart, но руками человека. */
    private fun again(): Boolean {
        val was = phone.look()
        var off = false
        val a = face.ask(
            Question(
                Ask.WIFI_AGAIN, Pic.PANEL_AGAIN, "Вайфай завис?",
                "Выключим его и включим.\n\n1. $TOUCH большой кнопки ниже.\n2. Коснись цветного ползунка справа, он станет серым.\n3. Сосчитай до трёх и коснись его снова.",
                no = "Не получается", open = "Открыть вайфай" to Open.WIFI,
            ),
        ) { phone.look().let { if (!it.wifiOn) off = true; it.wifiOn && (off || it.wifiConnected && (!was.wifiConnected || it.wifiId != was.wifiId)) } }
        if (a == Act.AUTO) return true
        if (!phone.look().wifiOn) askOn() // выключить вышло, а включить обратно нет: так не оставляем
        return false
    }

    /** Самый частый случай: интернет есть, а сервер VPN лёг. Тогда с него и начинаем, остальное трогать незачем. */
    private fun vpnFirst(): Outcome? {
        if (!phone.look().vpnToBlame) return null
        vpn()?.let { return it }
        return if (vpnKept && phone.look().vpnToBlame) failed() else null
    }

    private fun vpn(slow: Boolean = false): Outcome? {
        val s = phone.look()
        // без самой сети толку от отключения VPN нет, вернёмся к нему, когда сеть появится
        if (vpnAsked || !s.vpn || !s.anyNetwork) return null
        vpnAsked = true
        // медленный, но живой VPN не трогаем без спроса и в маминой копии
        val a = if (auto && !slow) Act.YES.also { face.note("VPN не пускает: выключаю сам, такая сборка") } else face.ask(
            Question(
                Ask.VPN, Pic.ASK, if (s.vpnToBlame && !slow) "Интернет есть, сломался VPN" else "Можно выключить VPN?",
                (if (slow) "С ним интернет очень медленный. " else if (s.vpnToBlame) "Похоже, VPN не отвечает и никуда не пускает. Выключить его? "
                else "Похоже, он мешает интернету. ") +
                    "$NO_FEAR\n\n$VPN_WINDOW",
                yes = "Да, выключи", no = "Нет, оставь",
            ),
        ) { !phone.look().vpn }
        if (a == Act.NO) {
            vpnKept = true
            face.note("VPN трогать не разрешили")
            return null
        }
        byHand = a == Act.AUTO
        if (a == Act.YES && !dropVpn(s.vpnId)) {
            byHand = true
            if (!vpnByHand("Сам я его выключить не смог.")) {
                vpnKept = true
                return null
            }
        }
        face.work(Pic.WAIT, "VPN выключен", "Смотрю, заработал ли интернет.", 14_000)
        val c = check(10_000)
        if (phone.look().vpn) {
            face.note("VPN включился снова сам")
            if (!vpnByHand("Я его выключил, но он включается снова.")) {
                vpnKept = true
                return null
            }
            byHand = true
            return vpnResult(check(12_000), slow)
        }
        return vpnResult(c, slow)
    }

    /** VPN выключал человек, а не ворон. */
    private var byHand = false

    /** Виноват VPN или нет, видно только после отключения. */
    private fun vpnResult(c: Check, slow: Boolean): Outcome? {
        if (c.link == Link.NONE) {
            notes += (if (byHand) "VPN мы выключили." else "VPN я выключил.") + " Дело было не только в нём."
            did += VPN_OFF
            return null
        }
        val what = (if (slow) "VPN работал слишком медленно, " else "Сломался VPN, ") + if (byHand) "мы его выключили." else "я его выключил."
        val sms = if (slow) "VPN работал очень медленно, отключили. Обычный интернет есть." else "VPN не отвечает, отключили. Обычный интернет есть."
        if (c.link == Link.LIMITED) return limited().let { it.copy(body = "$what $NO_VPN\n\n${it.body}") }
        return Outcome(
            true, "Обычный интернет работает", (facts + "$what $NO_VPN" + notes).joinToString("\n\n"),
            sms, helper = false, tell = true,
        )
    }

    private fun dropVpn(id: String): Boolean {
        face.work(Pic.FIX, "Выключаю VPN…", VPN_WINDOW, 8_000)
        val c = face.consent()
        face.note("Разрешение на VPN: $c")
        if (c != Consent.YES) return false
        if (waitFor(5_000) { phone.look().vpnId != id }) return true
        val own = phone.ownVpn()
        face.note("Свой пустой VPN: $own")
        return waitFor(5_000) { phone.look().vpnId != id }.also { if (!it) face.note("VPN не отключился") }
    }

    private fun vpnByHand(why: String): Boolean = face.ask(
        Question(
            Ask.VPN_BY_HAND, Pic.ASK, "Выключи VPN",
            "$why Прочитай до конца, потом делай:\n\n" +
                "1. $TOUCH большой кнопки ниже. Откроется список VPN.\n" +
                "2. Там будет название и цветной ползунок справа. $TOUCH ползунка, он станет серым.\n" +
                "3. Ползунка нет? Тогда коснись самого названия, а потом слова «Отключить».",
            no = "Не получается", open = "Открыть VPN" to Open.VPN,
            help = "Можно выключить и в самой программе VPN. Найди её значок среди других программ и открой. Обычно там одна большая круглая кнопка. $TOUCH её, и появится слово «Отключено». Потом вернись ко мне.",
        ),
    ) { !phone.look().vpn } == Act.AUTO

    private fun wifiRestart(): Outcome? {
        if (wifiTouched || phone.look().let { !it.wifiOn || it.airplane && !hands }) return null
        wifiTouched = true
        if (hands) {
            if (!again()) return null
            did += "Вайфай перезапустили."
            tried = HUNG_WE
            face.work(Pic.WAIT, "Вайфай включён!", "Жду, когда он подключится.", 25_000)
            if (!waitFor(20_000) { phone.look().wifiConnected }) return null
            return after(HUNG_WE)
        }
        face.work(Pic.FIX, "Перезапускаю вайфай…", "Иногда он просто зависает. Если появится окошко с вопросом, $touch слова «Разрешить».", 25_000)
        if (!switchWifi(false)) return null // не выключил, значит, и не перезапускали
        face.sleep(1_500)
        if (!switchWifi(true)) {
            // выключили сами, значит, обязаны включить обратно
            if (!askOn()) return null
        }
        did += "Вайфай перезапустили."
        tried = HUNG
        if (!waitFor(20_000) { phone.look().wifiConnected }) return null
        return after(HUNG)
    }

    /** Вайфай включён, а к своей сети телефон не подключился: пробуем сами, если название и пароль вписали заранее. */
    private fun join(): Outcome? {
        if (!phone.look().wifiOn || phone.look().wifiConnected || phone.homeWifi() == null) return null
        face.work(Pic.FIX, "Подключаюсь к вайфаю…", "Прошу телефон найти твой домашний вайфай.", 25_000)
        val ok = phone.join()
        face.note("Подключить свой вайфай: телефон ${if (ok) "принял" else "отказал"}")
        if (!waitFor(if (ok || !wifiTouched) 20_000 else 5_000) { phone.look().wifiConnected }) return if (!ok && save(false)) after("Телефон отключился от вайфая. Мы подключили его обратно.", keep = true) else null
        return after("Телефон отключился от вайфая. Я подключил его обратно.", keep = true)
    }

    private fun dns(): Outcome? {
        val s = phone.look()
        if (!s.ownDns || !s.anyNetwork) return null
        val a = face.ask(
            Question(
                Ask.DNS, Pic.ASK, "Мешает личный DNS",
                "Это настройка телефона, из-за неё не открываются сайты. Прочитай до конца, потом делай:\n\n" +
                    "1. $TOUCH большой кнопки ниже. Откроются настройки связи.\n" +
                    "2. Найди строчку «Личный DNS» или «Частный DNS» и $touch её.\n" +
                    "3. В окошке коснись слова «Автоматически», потом «Сохранить».",
                no = "Не получается", open = "Открыть настройки" to Open.DNS,
                help = "Строчка бывает спрятана. $TOUCH большой кнопки ниже и проведи пальцем снизу вверх, чтобы увидеть конец списка. Если есть строчка «Дополнительно» или «Ещё», коснись её: «Личный DNS» там.",
            ),
        ) { !phone.look().ownDns }
        if (a != Act.AUTO) return null
        face.work(Pic.WAIT, "Готово!", "Проверяю интернет.", 10_000)
        return after("Сайтам мешал личный DNS в настройках телефона. Мы его выключили.", keep = true)
    }

    private fun portal(): Outcome? {
        if (portalAsked || !phone.look().portal) return null
        // просят денег, а рядом есть запасной вайфай: сначала он
        spare()?.let { return it }
        if (!phone.look().portal) return null
        portalAsked = true
        val a = face.ask(
            Question(
                Ask.PORTAL, Pic.ASK, "Сеть просит оплатить или войти",
                "1. $TOUCH большой кнопки ниже. Откроется страница.\n" +
                    "2. Прочитай, что там написано. В кафе или поликлинике найди слово «Войти» или «Подключиться» и $touch его. Дома это обычно просьба оплатить интернет.\n" +
                    "3. Потом вернись ко мне.\n\nНомер карты не вписывай, сначала позвони другу.",
                no = "Не помогло", open = "Открыть страницу" to Open.PORTAL,
            ),
        ) { phone.look().let { !it.portal && it.wifiChecked } }
        if (a != Act.AUTO) {
            portalStays = true
            return null
        }
        face.work(Pic.WAIT, "Отлично!", "Проверяю интернет.", 10_000)
        return after("Сеть просила оплатить или войти. Мы это сделали, и она пустила.")
    }

    /**
     * Дальше нужны руки человека, и только если он дома, у своей коробочки.
     * Порядок утверждён автором: свет, красная лампочка и шнуры, перезагрузка, оплата, и только потом звонок провайдеру.
     * Для мамы роутер здесь «коробочка с рожками», медиаконвертер «коробочка с лампочками».
     */
    private fun atHome(): Outcome? {
        if (!phone.look().wifiOn) return null
        val a = face.ask(
            Question(Ask.AT_HOME, Pic.BOX, "Мы сейчас дома?", "Дома стоит коробочка с рожками, от неё идёт вайфай. Надо будет к ней подойти.", yes = "Да", no = "Нет"),
        ) { alive() }
        if (a == Act.AUTO) return after(null)
        if (a == Act.NO) return null
        home = true

        // вайфай ловится, значит, роутер под током и про свет спрашивать незачем
        if (!phone.look().wifiConnected) {
            val light = face.ask(
                Question(Ask.LIGHT, Pic.LIGHT, "Свет дома есть?", "Подойди к выключателю на стене и щёлкни им. Лампа загорелась?", yes = "Да, горит", no = "Нет, темно"),
            ) { phone.look().wifiConnected }
            if (light == Act.NO) {
                noLight = true
                return null
            }
        } else face.note("Роутер ${when (phone.router()) { true -> "отвечает"; false -> "не отвечает"; null -> "не понять" }}")

        lamp()?.let { return it }
        if (dark) return null
        // коробочка горит, а телефон к ней не подключён: это быстрее, чем перезагружать
        pickWifi()?.let { return it }
        router()?.let { return it }
        money()
        return null
    }

    /** Проверить шнуры быстрее, чем перезагружать. */
    private fun lamp(): Outcome? {
        val a = face.ask(
            Question(
                Ask.RED_LAMP, Pic.LAMP, "Горит красная лампочка?",
                "Подойди к коробочке с рожками и посмотри на её маленькие лампочки. Зелёные, синие и белые это хорошо. Мы ищем красную.\n\nЕсли рядом стоит вторая коробочка с лампочками, посмотри и на неё.",
                yes = "Да, красная", no = "Нет, красной нет", third = "Вообще ничего не горит",
            ),
        ) { alive() }
        if (a == Act.AUTO) return after(null)
        if (a == Act.NO) return null
        if (a == Act.YES) {
            red = true
            val c = face.ask(
                Question(
                    Ask.CABLES, Pic.CABLE, "Проверь шнуры",
                    "", yes = "Готово", no = "Не могу",
                    steps = listOf(
                        Tip("Подойди к коробочке, где горит красная лампочка. Посмотри, куда в неё воткнуты провода, обычно это сзади. Ничего пока не выдёргивай.", next = "Вижу провода, дальше"),
                        Tip("Возьми толстый провод за его кончик у самой коробочки. Мягко надави внутрь, пока не щёлкнет или не упрётся. Так же проверь остальные толстые провода."),
                        Tip("Может быть ещё один провод, совсем тонкий, как леска. Он хрупкий. Не дёргай его и не сгибай, только посмотри, не выпал ли он."),
                    ),
                ),
            ) { alive() }
            if (c == Act.NO) return null
            did += "Шнуры проверили."
            face.work(Pic.WAIT, "Спасибо!", "Смотрю, не ожил ли интернет.", 30_000)
            waitFor(20_000) { alive() }
            return after("Похоже, отошёл шнур. Мы его поправили.")?.also { red = false }
        }
        val p = face.ask(
            Question(
                Ask.PLUG, Pic.PLUG, "Проверь розетку",
                "", yes = "Да, загорелась", no = "Нет, не горит", early = true,
                steps = listOf(
                    Tip("От коробочки с рожками идёт провод к розетке. Найди вилку на его конце. Вынь её и воткни обратно, до самого конца.\n\nПогас телевизор? Не та вилка, верни её на место и ищи другую.\n\nПодожди немного. Лампочка на коробочке загорелась?", next = "Нет, не горит"),
                    Tip("Теперь посмотри, где этот же провод входит в саму коробочку. Там круглый кончик. Надави на него, чтобы вошёл до конца. Лампочка загорелась?", next = "Нет, не горит"),
                    Tip("Иногда на коробочке сзади есть кнопка включения, размером с ноготь. Если она есть, надави на неё один раз. Совсем крошечную дырочку с кнопкой внутри не трогай! Лампочка загорелась?", next = "Нет, не горит"),
                    Tip("Последнее. Воткни вилку в другую розетку, где точно есть ток, например где стоит лампа или чайник. Подожди минуту. Лампочка загорелась?"),
                ),
            ),
        ) { alive() }
        did += "Розетку проверили."
        if (p == Act.NO) {
            dark = true
            return null
        }
        boot()
        return after("Коробочка с рожками была без питания. Мы её включили.", keep = true)
    }

    private fun router(): Outcome? {
        if (routerDone || !reboot()) return null
        boot()
        after(REBOOT)?.let { return it }
        if (red) {
            red = face.ask(
                Question(Ask.RED_AGAIN, Pic.LAMP, "Красная лампочка ещё горит?", "Подойди к коробочке и посмотри ещё раз. Это важно для мастера.", yes = "Да, горит", no = "Нет, не горит"),
            ) { alive() } == Act.YES
            if (alive()) return after(REBOOT)
        }
        return null
    }

    private var routerAsked = false

    private fun reboot(): Boolean {
        if (routerAsked) return false
        routerAsked = true
        val a = face.ask(
            Question(
                Ask.ROUTER, Pic.UNPLUG, "Выключим и включим",
                "", yes = "Готово, всё включено", no = "Не могу",
                steps = listOf(
                    Tip("Коробочка могла зависнуть. Дадим ей отдохнуть, это безопасно.\n\nПодойди к коробочке с рожками. Найди провод, который идёт от неё к розетке. На его конце вилка.", Pic.BOX, "Вижу вилку, дальше"),
                    Tip("Вынь эту вилку из розетки. Держись за вилку, а не за провод. Лампочки на коробочке погаснут.\n\nПогас телевизор или что-то ещё? Ничего страшного, это не та вилка. Верни её на место и ищи другую."),
                    Tip("Рядом есть вторая коробочка с лампочками? Вынь из розетки и её вилку. Если второй коробочки нет, просто иди дальше."),
                    Tip("Теперь медленно сосчитай вслух до десяти: один, два, три… Спешить не надо.", Pic.WAIT, "Десять! Дальше"),
                    Tip("Если вторая коробочка есть, сначала воткни обратно её вилку. Если нет, просто иди дальше.", Pic.PLUG),
                    Tip("Воткни обратно вилку от коробочки с рожками, до самого конца. На коробочке загорятся лампочки.", Pic.PLUG),
                ),
            ),
        ) { false }
        if (a != Act.YES) return false
        routerDone = true
        did += "Роутер перезагрузили."
        return true
    }

    private fun boot() {
        face.work(Pic.WAIT, "Коробочка просыпается…", "Это до трёх минут. Лампочки будут мигать, так и надо. Ничего не трогай, можно пока попить чаю.", 180_000)
        // сразу после «Готово» телефон ещё может показывать старую сеть
        face.sleep(10_000)
        waitFor(165_000) { phone.look().let { it.wifiConnected && (it.wifiChecked || it.vpn) } }
    }

    private fun pickWifi(): Outcome? {
        if (phone.look().wifiConnected || !pick(false)) return null
        face.work(Pic.WAIT, "Подключился!", "Проверяю интернет.", 12_000)
        return after("Телефон отключился от вайфая. Мы подключили его обратно.", keep = true)
    }

    /** Сеть выбирает человек, а ворон показывает название и пароль. true = телефон на неё перешёл. */
    private fun pick(spare: Boolean): Boolean {
        if (!spare && mainPicked) return false
        if (!spare) mainPicked = true
        if (phone.canSave() && save(spare)) return true
        val was = phone.look()
        val (name, pass) = phone.homeWifi(spare) ?: ("" to "")
        val list = "Прочитай до конца, потом делай:\n\n" +
            "1. $TOUCH большой кнопки ниже. Откроется список названий.\n" +
            (if (name.isEmpty()) "2. Найди там своё. Оно написано на наклейке снизу коробочки с рожками, рядом со словом SSID или Wi-Fi.\n"
            else "2. Найди там «$name».\n") +
            "3. $TOUCH этого названия.\n" +
            if (pass.isEmpty()) "4. Телефон спросит пароль? Он на той же наклейке, рядом со словом «Пароль», Password или Key."
            else "4. Телефон спросит пароль? Я его скопировал: подержи палец в пустой строке и коснись «Вставить». Потом коснись «Подключиться»."
        val a = face.ask(
            Question(
                if (spare) Ask.PICK_SPARE else Ask.PICK_WIFI, Pic.ASK, if (spare) "Выбери запасной вайфай" else "Выбери свой вайфай", list,
                no = "Не получается", open = "Открыть список" to Open.WIFI_LIST,
                help = (if (pass.isEmpty()) "" else "Пароль не вставился? Вот он, впиши точь-в-точь:\n\n$pass\n\n") + "Пишет «Неверный пароль»? Впиши ещё раз, не спеша: большие буквы большими, маленькие маленькими.\n\n" +
                    "Названия нет в списке? Подойди ближе к коробочке и подожди минуту.\n\n" +
                    "Не вышло? Коснись «Всё равно не получается», я знаю, что делать дальше.",
            ),
        ) { moved(was, 0) }
        return a == Act.AUTO
    }

    private val saved = HashSet<Boolean>()

    /** Пусть сеть сохранит сам телефон: он только спросит, а пароль подставляем мы. Один раз на каждую сеть. */
    private fun save(spare: Boolean): Boolean {
        val (name, _) = phone.homeWifi(spare) ?: return false
        if (!saved.add(spare)) return false
        val list = "Коснись в нём «$name». Спросит пароль? Я его скопировал: подержи палец в пустой строке и коснись «Вставить»."
        val was = phone.look()
        val a = face.ask(
            Question(
                if (spare) Ask.SAVE_SPARE else Ask.SAVE_WIFI, Pic.ASK, if (spare) "Подключим запасной вайфай" else "Подключим твой вайфай",
if (phone.canSave()) "1. $TOUCH большой кнопки ниже. Телефон спросит, сохранить ли сеть «$name».\n2. $TOUCH слова «Сохранить» или «Да». Пароль вводить не надо, я его уже подставил.\n3. Открылся список сетей? $list"
                else "1. $TOUCH большой кнопки ниже. Откроется список сетей.\n2. $list",
                no = "Не получается", open = "Подключить" to if (spare) Open.SAVE_SPARE else Open.SAVE_WIFI,
            ),
        ) { moved(was, 0) }
        face.note("Сохранить сеть окном телефона: ${if (a == Act.AUTO) "подключился" else "не вышло"}")
        return a == Act.AUTO
    }

    private fun money() {
        if (portalStays || !phone.look().wifiConnected) return
        val day = bill.overdue() ?: return
        val a = face.ask(
            Question(
                Ask.MONEY, Pic.BILL, "Интернет оплачен?",
                "Платить надо было $day. Найди последнюю квитанцию или спроси того, кто платит.",
                yes = "Да, оплачен", no = "Нет, не оплачен",
            ),
        ) { false }
        if (a == Act.YES) bill.paid()
        if (a == Act.NO) notPaid = day
    }

    /** Через вайфай пошёл интернет. Под VPN отметке Android верить нельзя, она может быть старой. */
    private fun alive() = phone.look().let { it.wifiChecked && !it.vpn }

    private fun mobile(): Outcome? {
        val s = phone.look()
        if (!s.sim || s.airplane) return null
        if (s.roaming) {
            face.note("Роуминг: мобильный интернет не предлагаю, это дорого")
            return null
        }
        val atHome = if (home) failed() else null
        if (!s.mobileData) {
            val a = face.ask(
                Question(
                    Ask.MOBILE, Pic.SHADE_MOBILE, "Выручит мобильный интернет",
                    "Вайфай починить не вышло. Пока можно посидеть на мобильном. Он может тратить гигабайты или деньги по твоему тарифу, поэтому видео лучше не смотреть.\n\n$SHADE\n3. Найди там две стрелки, вверх и вниз. $TOUCH их. Значок станет ярким, и я сразу это увижу.",
                    no = "Обойдусь без него", open = "Открыть настройки" to Open.MOBILE,
                    help = "1. $TOUCH большой кнопки ниже. Откроется окошко или настройки.\n" +
                        "2. Найди строчку «Мобильный интернет» или «Передача данных». Справа от неё серый ползунок.\n" +
                        "3. $TOUCH ползунка. Он станет цветным.",
                ),
            ) { phone.look().mobileData }
            if (a != Act.AUTO) return null
        } else if (!s.wifiConnected) return null // он и так включён и уже не помог
        face.work(Pic.WAIT, "Пробую мобильный", "Проверяю, пойдёт ли интернет через него.", 25_000)
        waitFor(10_000) { phone.look().mobileConnected }
        var c = check(6_000)
        if (c.link == Link.NONE && phone.look().wifiConnected) {
            // телефон может держаться за вайфай без интернета
            if (if (hands) askOff() else switchWifi(false)) {
                if (hands) face.work(Pic.WAIT, "Пробую мобильный", "Проверяю, пойдёт ли интернет через него.", 20_000)
                waitFor(10_000) { phone.look().mobileConnected }
                c = check(8_000)
                if (hands) notes += WIFI_OFF
                else if (c.link == Link.NONE) switchWifi(true)
                else notes += "Вайфай я пока выключил. Когда он оживёт, коснись кнопки «Починить», и я включу его снова."
            }
        }
        // вайфай выключил человек, поэтому итог берём тот, что был при включённом
        if (c.link == Link.NONE) return vpn() ?: if (WIFI_OFF in notes) atHome?.let { it.copy(body = "${it.body}\n\n$WIFI_OFF") } else null
        facts.clear() // чинили вайфай, а помог мобильный: про вайфай скажем отдельно
        val o = result(c, "Интернет сейчас мобильный." + if (atHome == null) " Вайфай не работает." else "\n\nА вот дома: " + atHome.body.replaceFirstChar { it.lowercase() })
        return if (o == null) null else if (atHome == null) o.copy(needWifi = true) else o.copy(needWifi = true, sms = atHome.sms, helper = true, isp = atHome.isp, say = atHome.say)
    }

    /** Телефон держится за вайфай без интернета и не идёт на мобильный. */
    private fun askOff(): Boolean = face.ask(
        Question(
            Ask.WIFI_OFF, Pic.PANEL_OFF, "Выключи вайфай",
            "Он без интернета и мешает мобильному.\n\n1. $TOUCH большой кнопки ниже.\n2. Справа от слова Wi-Fi цветной ползунок. Коснись его, он станет серым.",
            no = "Не получается", open = "Открыть вайфай" to Open.WIFI,
        ),
    ) { !phone.look().wifiOn } == Act.AUTO

    // ---------- итоги ----------

    /** Что-то починили: проверяем, помогло ли. */
    private fun after(cause: String?, keep: Boolean = false): Outcome? {
        val c = check(12_000)
        val why = cause ?: tried ?: facts.lastOrNull() ?: "Сначала вайфай не работал, а потом ожил сам."
        if (keep) { facts += why; tried = null } else tried = why
        // сеть появилась, но мог мешать ещё и VPN, до которого раньше не дошли
        return result(c, why) ?: vpn()
    }

    private fun result(c: Check, cause: String): Outcome? = when (c.link) {
        Link.FULL -> Outcome(true, if (wifiOnly) "Готово! Вайфай работает" else "Готово! Интернет работает", (facts + cause + notes).joinToString("\n\n"))
        Link.LIMITED -> if (phone.look().vpn && !vpnAsked) null else limited()
        Link.NONE -> null
    }

    private fun working(): Outcome {
        val s = phone.look()
        val mobile = !s.vpn && s.mobileConnected && !s.wifiChecked
        return Outcome(
            true, "Интернет работает. Что не так?",
            if (mobile) "Он идёт через мобильный. ${s.wifiWords} Если ты дома, могу починить и вайфай."
            else "Я проверил, сайты открываются. Если что-то мешает, выбери ниже, и разберёмся.",
            "", helper = false, wifi = mobile, needWifi = mobile, one = true,
        )
    }

    private fun limited(): Outcome {
        val mobile = !phone.look().wifiConnected
        return Outcome(
            false, "Телефон исправен",
            (listOf(
                if (mobile) "Часть сайтов открывается, а часть нет. Похоже, мобильный интернет сейчас ограничили. Ничего не трогай, а если рядом есть вайфай, подключись к нему."
                else "Часть сайтов открывается, а часть нет. Похоже, дело в самих сайтах или в провайдере. Ничего не трогай.",
            ) + notes).joinToString("\n\n"),
            fit("Интернет работает не весь: часть сайтов не открывается.", emptyList()),
        )
    }

    /** Только то, что правда делали: помогло ли именно это, утверждать не берёмся. */
    private fun made() = (facts + listOfNotNull(
        if (routerDone) "Мы выключали и включали коробочку с рожками." else null,
        if (!routerDone && "Шнуры проверили." in did) "Мы поправляли шнуры." else null,
        if (!routerDone && "Вайфай перезапустили." in did) (if (hands) "Мы перезапускали вайфай." else "Я перезапускал вайфай.") else null,
    )).joinToString(" ")

    private fun failed(): Outcome {
        val s = phone.look()
        // звонок провайдеру только после перезагрузки: он первым делом о ней и спросит
        val isp = home && routerDone && (s.wifiConnected || red)
        val (body, sms) = when {
            planeStays -> "Включён режим полёта, без него никак." to "Нет интернета: не могу выключить режим полёта."
            clockStays -> "На телефоне сбиты дата и время, поэтому сайты не открываются." to "Нет интернета: на телефоне сбиты дата и время."
            mainOnly && !home -> "Твой вайфай пока не ожил. Будешь дома, попробуем ещё раз." to "Свой вайфай не работает."
            wifiOnly && !home -> "Вайфай здесь не ожил, но интернет идёт через мобильный. Будешь дома, попробуем ещё раз." to "Вайфай не работает, сижу через мобильный."
            noLight -> "Дома нет света, поэтому молчит и вайфай. Дадут свет, и он вернётся сам." to "Нет интернета: дома нет света."
            dark -> "Коробочка с рожками не включается: ни одна лампочка не горит. Похоже, сломалась она или её шнур." to "Нет интернета: роутер не включается."
            notPaid != null -> "Похоже, интернет отключили за неуплату: платить надо было $notPaid." to "Нет интернета. Похоже, не оплачен, срок был $notPaid."
            red && routerDone -> "Выключили и включили, но красная лампочка горит. Похоже, авария у провайдера или повреждён провод." to "Нет интернета, горит красная лампочка."
            portalStays && s.wifiConnected -> "Сеть показывает свою страницу вместо интернета. Похоже, просит оплатить или войти." to "Нет интернета: сеть просит оплатить или войти."
            vpnKept && s.vpnToBlame -> "Похоже, интернет есть, а сломался VPN. Но он остался включённым, поэтому ничего не открывается." to "Не работает VPN, а выключить не вышло."
            vpnKept && s.vpn -> "Возможно, мешает VPN, но он остался включённым." to "Нет интернета, включён VPN. Может, из-за него."
            routerDone && s.wifiConnected -> "Выключили и включили, не помогло. Похоже, авария у провайдера." to "Вайфай есть, интернета нет."
            routerDone -> "Выключили и включили, но вайфай так и не появился." to "Нет интернета, вайфай пропал."
            s.wifiConnected -> "Вайфай есть, а интернета в нём нет." to "Вайфай есть, интернета нет."
            s.mobileData && (s.mobileConnected || signalSeen) ->
                "Мобильный интернет включён, но не идёт. Связь слабая, её ограничили или кончились деньги на счёте." to "Мобильный интернет включён, но не работает."
            else -> "Телефон не нашёл ни вайфая, ни мобильного интернета." to "Нет интернета: ни вайфая, ни мобильного."
        }
        val words = if (!isp) "" else if (notPaid != null) "Интернета нет. Проверьте, пожалуйста, оплату" else "Интернета нет, роутер перезагружали${if (red) ", горит красная лампочка" else ""}"
        val tell = if (!isp || notPaid != null) emptyList() else listOf("Провайдеру скажи так: «$words».")
        val left = when {
            isp && notPaid == null -> listOf(CALL)
            home && !routerDone && !noLight && !dark -> listOf("Роутер не трогали.")
            else -> emptyList()
        }
        return Outcome(false, "Сам не справился", (listOf(body) + tell + notes).joinToString("\n\n"), fit(sms, left), isp = isp, needWifi = wifiOnly, say = words, made = made())
    }

    // ---------- мелочи ----------

    /** Сразу после смены сети сайты часто ещё не открываются, поэтому пробуем, пока не выйдет время. */
    private fun check(ms: Long): Check {
        val end = face.now() + ms
        fun look() = phone.sites().let { if (wifiOnly && it.link != Link.NONE && !viaWifi()) Check(Link.NONE) else it }
        var best = look()
        while (best.link != Link.FULL && face.now() < end) {
            face.sleep(1_000)
            val c = look()
            if (c.link < best.link || c.link == Link.FULL) best = c
        }
        face.note("Сайты: ${words(best)}")
        return best
    }

    /** Сайты открылись именно через вайфай. Отметка Android запаздывает, поэтому без VPN спрашиваем ещё и сами. */
    private fun viaWifi() = phone.look().let { it.wifiConnected && (it.wifiChecked || !it.vpn && phone.wifiAlive() == true) }

    private fun words(c: Check) = when (c.link) {
        Link.FULL -> if (c.slow) "открываются, но очень медленно" else "открываются"
        Link.LIMITED -> "открываются только российские"
        Link.NONE -> "не открываются"
    } + if (c.why.isEmpty()) "" else " (${c.why})"

    private fun switchWifi(on: Boolean): Boolean {
        val accepted = phone.setWifi(on)
        val done = waitFor(if (accepted) 25_000 else 3_000) { phone.look().wifiOn == on }
        face.note("Вайфай ${if (on) "включить" else "выключить"}: телефон ${if (accepted) "принял" else "отказал"}, ${if (done) "вышло" else "не вышло"}")
        return done
    }

    private fun waitFor(ms: Long, ready: () -> Boolean): Boolean {
        val end = face.now() + ms
        while (true) {
            if (ready()) return true
            if (face.now() >= end) return false
            face.sleep(200)
        }
    }

    private fun onOff(b: Boolean) = if (b) "включён" else "выключен"

    internal companion object {
        /** Как именно трогать экран, одними и теми же словами везде. */
        const val TOUCH = "Один раз коротко коснись"
        const val touch = "один раз коротко коснись"
        const val SHADE = "1. Поставь палец на самый верх экрана, туда, где часы.\n2. Не отрывая палец, проведи вниз. Выедет шторка со значками."
        const val WIFI_SHADE = "$SHADE\n3. Найди там значок вайфая, это три дужки веером. $TOUCH его. Значок станет ярким, и я сразу это увижу."
        const val WIFI_HELP = "1. $TOUCH большой кнопки ниже. Откроется вайфай.\n" +
            "2. Наверху будет слово Wi-Fi, а справа от него серый ползунок.\n" +
            "3. $TOUCH ползунка. Он станет цветным."
        const val NO_FEAR = "Фотографии и сообщения никуда не денутся."
        const val VPN_WINDOW = "Если появится окошко про подключение, не пугайся, это я прошу. $TOUCH слова «ОК»."
        const val VPN_OFF = "VPN выключили."
        const val REBOOT = "Коробочка с рожками зависла. Мы её выключили и включили, и помогло."
        const val HUNG_WE = "Вайфай завис. Мы его перезапустили."
        const val WIFI_OFF = "Вайфай пока выключен. Когда он оживёт, коснись кнопки «Починить», и мы включим его снова."
        const val HUNG = "Вайфай завис. Я его перезапустил."
        const val SLOW_SAY = "Интернет очень медленный, роутер перезагружали"
        const val SPARE = "Запасной не помог."
        const val CALL = "Надо звонить провайдеру."
        const val NO_VPN = "Интернет работает и без него."
    }
}
