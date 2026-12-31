package com.vladislavvest.netcrow

/** Что телефон знает о связи. Название сети и место не читаем. */
data class Seen(
    val wifiOn: Boolean = false,
    val wifiConnected: Boolean = false,
    /** Android сам проверил, что через вайфай есть интернет. */
    val wifiChecked: Boolean = false,
    /** Сеть просит войти на своей странице, как в кафе. */
    val portal: Boolean = false,
    /** Номер VPN-подключения или пусто. Сменился, значит, VPN поднялся заново. */
    val vpnId: String = "",
    val airplane: Boolean = false,
    val sim: Boolean = false,
    val roaming: Boolean = false,
    val mobileData: Boolean = false,
    val mobileConnected: Boolean = false,
    /** То же про мобильный: Android проверил, что через него есть интернет. */
    val mobileChecked: Boolean = false,
    /** Личный DNS, вписанный в телефон руками. */
    val ownDns: Boolean = false,
    /** Номер вайфай-подключения или пусто. Сменился, значит, телефон переключился. Имени сети не знаем. */
    val wifiId: String = "",
) {
    val vpn get() = vpnId.isNotEmpty()
    /** Под VPN сам интернет есть, значит, подвёл именно VPN. Отметка бывает старой, поэтому «похоже». */
    val vpnToBlame get() = vpn && (wifiChecked || mobileChecked)
    /** Интернет идёт через мобильный, а вайфай не помогает. */
    val onMobile get() = mobileChecked && !wifiChecked
    /** Что с вайфаем, словами для человека. */
    val wifiWords get() = if (!wifiOn) "Вайфай выключен." else if (wifiConnected) "Вайфай подключён, но интернета в нём нет." else "Вайфай не подключён."
    val anyNetwork get() = wifiConnected || mobileConnected
}

/** LIMITED: российские сайты открываются, а остальные нет. */
enum class Link { FULL, LIMITED, NONE }

/** Что сказать сразу, как открыли приложение. net = проверка сайтов через вайфай или через VPN, null = ещё не знаем. */
data class Hello(val title: String, val body: String, val fine: Boolean = false)

private const val GO1 = "один раз коротко коснись большой кнопки"
private const val GO = "Один раз коротко коснись большой кнопки"
private const val LOOKING = "Проверяю интернет…"

fun hello(s: Seen, net: Boolean?, self: Boolean = true): Hello {
    val dead = s.wifiConnected && !s.vpn && net == false
    val mobile = s.mobileChecked && (dead || !s.wifiConnected)
    val words = s.copy(wifiChecked = !dead && s.wifiChecked).wifiWords
    return when {
        s.vpn && s.anyNetwork && net == true -> Hello("Интернет есть", "VPN включён, сайты открываются.", fine = true)
        s.vpn && s.anyNetwork && net == null -> Hello(LOOKING, "Это несколько секунд. Ждать не обязательно: $GO1, и я займусь этим всерьёз.")
        s.vpn -> Hello(if (s.anyNetwork) "Сайты не открываются" else "Нет интернета?", (if (mobile) "Сейчас интернет мобильный. $words " else "") + (if (s.anyNetwork) "Включён VPN, может, дело в нём. " else "") + "$GO, и я всё проверю.")
        mobile -> Hello("Сейчас интернет мобильный", "$words Если ты дома, могу его починить. $GO.")
        dead -> Hello("Вайфай есть, интернета нет", "$GO, и я найду, что сломалось.")
        s.wifiConnected && net == true -> Hello("Интернет есть", "Вайфай работает, всё в порядке.", fine = true)
        s.wifiConnected -> Hello(LOOKING, "Смотрю, есть ли он в вайфае.")
        // вайфай в режиме полёта работать может, тогда самолётик не беда
        s.airplane -> Hello("Включён режим полёта", "$GO, и я подскажу, что делать.")
        !s.wifiOn -> Hello("Вайфай выключен", if (self) "$GO, и я сам его включу." else "$GO, и я покажу, как его включить.")
        else -> Hello("Вайфай не подключён", "$GO, и я всё проверю.")
    }
}

data class Check(val link: Link, val slow: Boolean = false, val why: String = "")

/** Скорость в мегабитах, null = измерить не вышло. Человеку цифры не показываем, они для помощника. */
data class Speed(val mbit: Double?, val why: String = "")

enum class Consent { YES, NO, REFUSED_BY_PHONE }

/** Копия для мамы: ворон всё, что может, делает сам и без вопросов, а потом рассказывает. */
object Mode { var auto = BuildConfig.MAMA }

/** Слабее этого вайфай еле тянет: примерно две палочки из четырёх. */
const val WEAK_DBM = -70

/**
 * Держится ли сигнал слабым. Сила скачет каждую секунду, поэтому «слабо» говорим, только когда так уже три секунды,
 * а обратно, только когда стало заметно лучше: надпись на экране не мигает.
 */
class Weak {
    private var from: Long? = null
    var yes = false
        private set
    fun feel(dbm: Int?, now: Long): Boolean {
        if (dbm == null || dbm > WEAK_DBM + 5) { from = null; yes = false }
        else if (dbm <= WEAK_DBM) { val f = from ?: now.also { from = it }; if (now - f >= 3_000) yes = true }
        return yes
    }
}

/** Телефон глазами ворона. В тестах вместо него поддельный. */
interface Phone {
    fun look(): Seen
    /** true = телефон принял просьбу. Что вышло на деле, смотрим через look(). */
    fun setWifi(on: Boolean): Boolean
    /** Даёт ли телефон программе самой включать и выключать вайфай. Нет, значит, это делает человек, а ворон показывает и замечает. */
    fun canSwitch(): Boolean = true
    /** Название и пароль домашнего вайфая или запасного, если их вписали заранее. */
    fun homeWifi(spare: Boolean = false): Pair<String, String>? = null
    /** Подключиться к своему вайфаю или к запасному. true = телефон принял просьбу. */
    fun join(spare: Boolean = false): Boolean = false
    /** На какой из двух вписанных сетей телефон сейчас: false = первая, true = запасная. null = не говорит, так почти всегда на Android 10 и новее. */
    fun which(): Boolean? = null
    /** Кончили переключать: телефон снова может сам выбирать любую из двух сетей. */
    fun settle() {}
    /** Отдаст ли телефон эту сеть ворону. Сеть, которую сохранил сам телефон, чужой программе не дают. null = не понять. */
    fun mine(spare: Boolean): Boolean? = null
    /** Сила вайфая в дБм, обычно от -30 до -95. null = вайфая нет или телефон не сказал. Под VPN тоже видна. */
    fun signal(): Int? = null
    /** Умеет ли телефон сам сохранить сеть по нашей просьбе, со своим вопросом, но без ввода пароля. */
    fun canSave(): Boolean = false
    /** Почему отказ, мелко и для того, кто разбирается. */
    fun why(): String = ""
    /** Одна проверка сайтов, до 8 секунд. */
    fun sites(): Check
    /** Есть ли интернет именно через вайфай, даже если телефон ушёл на мобильный. До 5 секунд, null = не понять. */
    fun wifiAlive(): Boolean? = null
    /** Качаем немного и смотрим, как быстро идёт: до 12 секунд и 10 мегабайт. */
    fun speed(): Speed = Speed(null)
    /** Верны ли часы: спрашиваем точное время, до 3 секунд. true = сбиты. */
    fun findClock(): Boolean = false
    /** То же, но сразу, по уже известному точному времени. */
    fun clockWrong(): Boolean = false
    /** Сегодняшнее число и время словами, если точное время известно. */
    fun today(): String = ""
    /** Отвечает ли сам роутер. null = не понять. */
    fun router(): Boolean?
    /** Включить на секунду свой пустой VPN. "ok" или причина. */
    fun ownVpn(): String
}
