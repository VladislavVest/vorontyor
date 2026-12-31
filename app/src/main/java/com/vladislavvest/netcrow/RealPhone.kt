package com.vladislavvest.netcrow

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities as Cap
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Окно самого телефона «Сохранить сеть?»: пароль уже внутри, вводить его не надо. Нет такого окна до Android 11. */
fun saveIntent(name: String, pass: String): Intent? = if (Build.VERSION.SDK_INT < 30 || name.isEmpty()) null else try {
    val net = android.net.wifi.WifiNetworkSuggestion.Builder().setSsid(name).apply { if (pass.isNotEmpty()) setWpa2Passphrase(pass) }.build()
    Intent(Settings.ACTION_WIFI_ADD_NETWORKS).putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(net))
} catch (_: IllegalArgumentException) { null }

/** Окно «Сохранить сеть?» ответило, что такая сеть в телефоне уже есть. */
fun alreadySaved(d: Intent?) = Build.VERSION.SDK_INT >= 30 && d?.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST)?.contains(Settings.ADD_WIFI_RESULT_ALREADY_EXISTS) == true

class RealPhone(private val ctx: Context) : Phone {
    private val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val tel = ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val pool = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }

    @Suppress("DEPRECATION")
    override fun look(): Seen {
        val nets = cm.allNetworks.mapNotNull { n -> cm.getNetworkCapabilities(n)?.let { n to it } }
        val vpn = nets.firstOrNull { it.second.hasTransport(Cap.TRANSPORT_VPN) }
        val plain = nets.filter { !it.second.hasTransport(Cap.TRANSPORT_VPN) }
        val w = plain.filter { it.second.hasTransport(Cap.TRANSPORT_WIFI) }
        return Seen(
            wifiOn = wifi.wifiState == WifiManager.WIFI_STATE_ENABLED,
            wifiConnected = w.isNotEmpty(),
            wifiId = w.firstOrNull()?.first?.toString().orEmpty(),
            wifiChecked = w.any { it.second.hasCapability(Cap.NET_CAPABILITY_VALIDATED) },
            portal = w.any { it.second.hasCapability(Cap.NET_CAPABILITY_CAPTIVE_PORTAL) },
            vpnId = vpn?.first?.toString().orEmpty(),
            airplane = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
            sim = tel.simState == TelephonyManager.SIM_STATE_READY,
            roaming = tel.isNetworkRoaming,
            mobileData = try { tel.isDataEnabled } catch (_: Exception) { false },
            mobileConnected = plain.any {
                it.second.hasTransport(Cap.TRANSPORT_CELLULAR) && it.second.hasCapability(Cap.NET_CAPABILITY_INTERNET)
            },
            mobileChecked = plain.any {
                it.second.hasTransport(Cap.TRANSPORT_CELLULAR) && it.second.hasCapability(Cap.NET_CAPABILITY_VALIDATED)
            },
            ownDns = Build.VERSION.SDK_INT >= 28 && plain.any { cm.getLinkProperties(it.first)?.privateDnsServerName != null },
        )
    }

    @Suppress("DEPRECATION")
    override fun setWifi(on: Boolean): Boolean = try {
        wifi.setWifiEnabled(on)
    } catch (_: SecurityException) {
        false
    }

    /** Программам, собранным под Android 10 и новее, телефон с Android 10 и новее этого не даёт. */
    override fun canSwitch() = Build.VERSION.SDK_INT < 29 || ctx.applicationInfo.targetSdkVersion < 29

    override fun homeWifi(spare: Boolean) = Prefs(ctx).let {
        val (n, p) = if (spare) it.spareName to it.sparePass else it.wifiName to it.wifiPass
        if (n.isEmpty() || spare && n == it.wifiName) null else n to p
    }

    /**
     * Номер сети у телефона, или -1. Работает только при targetSdk 28 и ниже, разрешение на местоположение не нужно.
     * Сеть, которую сохранил сам телефон, чужой программе не отдают, тогда тоже -1.
     */
    @Suppress("DEPRECATION")
    private fun id(spare: Boolean): Int {
        val (name, pass) = homeWifi(spare) ?: return -1
        return try {
            wifi.addNetwork(WifiConfiguration().apply {
                SSID = "\"$name\""
                if (pass.isEmpty()) allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE) else preSharedKey = "\"$pass\""
            })
        } catch (_: Exception) { -1 }
    }

    /**
     * Нужную сеть просим прямо. Другую на это время гасим, чтобы телефон не прыгнул обратно;
     * если нужную он хранит сам, то без второй выберет её тоже сам. Возвращает всё как было settle().
     */
    @Suppress("DEPRECATION")
    override fun join(spare: Boolean): Boolean = try {
        val want = id(spare)
        val other = id(!spare)
        val p = Prefs(ctx).p
        if (other >= 0) { p.edit().putBoolean("wifi_dirty", true).commit(); wifi.disableNetwork(other) }
        if (want >= 0) wifi.enableNetwork(want, true)
        else (other >= 0 || !look().wifiConnected) && wifi.reconnect()
    } catch (_: Exception) { false }

    @Suppress("DEPRECATION")
    override fun settle() {
        val p = Prefs(ctx).p
        if (!p.getBoolean("wifi_dirty", false)) return
        for (x in listOf(false, true)) try { id(x).let { if (it >= 0) wifi.enableNetwork(it, false) } } catch (_: Exception) { }
        p.edit().putBoolean("wifi_dirty", false).apply()
    }

    @Suppress("DEPRECATION")
    override fun mine(spare: Boolean): Boolean? {
        if (!look().wifiOn || homeWifi(spare) == null) return null
        val n = id(spare)
        if (n < 0) return false
        return try { if (look().wifiConnected) wifi.enableNetwork(n, false) else wifi.enableNetwork(n, true); true } catch (_: Exception) { null }
    }

    override fun canSave() = Build.VERSION.SDK_INT >= 30

    @Suppress("DEPRECATION")
    private fun op() = if (!BuildConfig.CAN_COPY) 0 else try { (ctx.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager).checkOpNoThrow("android:change_wifi_state", android.os.Process.myUid(), ctx.packageName) } catch (_: Exception) { 0 }

    /** Модуль вайфая обновляется через Google отдельно от Android, поэтому одной версии Android мало. */
    override fun why(): String {
        val module = if (Build.VERSION.SDK_INT < 29) "" else try {
            ", модуль вайфая ${ctx.packageManager.getPackageInfo("com.google.android.wifi", android.content.pm.PackageManager.MATCH_APEX).longVersionCode}"
        } catch (_: Exception) { "" }
        return "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}$module, разрешение на вайфай ${op()}"
    }

    /** Имя сети без местоположения отдаёт только Android 8.0, а номер ещё и 8.1 с 9. Сверяем с номерами наших двух. */
    @Suppress("DEPRECATION")
    override fun which(): Boolean? = try {
        val i = wifi.connectionInfo
        val (a, b) = homeWifi(false)?.first to homeWifi(true)?.first
        if (wifiNet() == null || i == null || a == null || b == null) null
        else if (i.ssid == "\"$a\"") false
        else if (i.ssid == "\"$b\"") true
        else if (!canSwitch() || i.networkId < 0) null
        else if (i.networkId == id(false)) false
        else if (i.networkId == id(true)) true
        else null
    } catch (_: Exception) { null }

    /** Имя сети без местоположения не дают, а силу сигнала дают. */
    @Suppress("DEPRECATION")
    override fun signal(): Int? = try {
        if (wifiNet() == null) null else wifi.connectionInfo?.rssi?.takeIf { it in -120..-1 }
    } catch (_: Exception) { null }

    override fun ownVpn(): String {
        if (!BuildConfig.OWN_VPN) return "нет в этой сборке"
        OwnVpn.result = null
        return try {
            ctx.startService(Intent(ctx, OwnVpn::class.java))
            val end = System.nanoTime() + 6_000_000_000
            while (OwnVpn.result == null && System.nanoTime() < end) Thread.sleep(100)
            OwnVpn.result ?: "не ответил"
        } catch (e: Exception) {
            "ошибка ${e.javaClass.simpleName}"
        }
    }

    @Suppress("DEPRECATION")
    private fun wifiNet() = cm.allNetworks.firstOrNull { n ->
        cm.getNetworkCapabilities(n)?.let { it.hasTransport(Cap.TRANSPORT_WIFI) && !it.hasTransport(Cap.TRANSPORT_VPN) } == true
    }

    /** Отметка Android про вайфай запаздывает, поэтому спрашиваем сами сайты. Под VPN мимо него не пускают. */
    override fun wifiAlive(): Boolean? {
        val net = wifiNet() ?: return null
        if (look().vpn) return null
        val jobs = listOf("ya.ru", "example.com").map { pool.submit(Callable { open("https://$it/", net, 4_000) }) }
        val end = System.nanoTime() + 5_000_000_000
        while (System.nanoTime() < end) {
            if (jobs.any { it.isDone && it.get() == OK }) return true
            if (jobs.all { it.isDone }) break
            Thread.sleep(50)
        }
        jobs.forEach { it.cancel(true) }
        return if (wifiNet() == net) false else null
    }

    /**
     * Первый файл Selectel выложил именно для проверки скорости. Медленным может быть и он сам, поэтому плохой результат
     * сверяем со вторым источником и верим лучшему.
     */
    override fun speed(): Speed {
        val a = pull("https://speedtest.selectel.ru/10MB")
        val b = if (a != null && a >= FAST) null else pull("https://mirror.yandex.ru/debian/ls-lR.gz", 5_000_000)
        val why = "selectel ${a?.let(::mbit) ?: "нет ответа"}" + if (a != null && a >= FAST) "" else ", yandex ${b?.let(::mbit) ?: "нет ответа"}"
        return Speed(listOfNotNull(a, b).maxOrNull(), why)
    }

    internal fun pull(url: String, max: Int = 10_000_000): Double? {
        var got = 0L; var first = 0L; var mid = 0L; var midAt = 0L
        fun rate(bytes: Long, from: Long) = bytes * 8 / 1e6 / ((System.nanoTime() - from) / 1e9).coerceAtLeast(.05)
        fun result() = if (got < 32_000 && (first == 0L || System.nanoTime() - first < 2_000_000_000)) null
            // начало всегда медленное, поэтому если качали долго, его не считаем
            else if (midAt > 0 && System.nanoTime() - midAt > 1_000_000_000) rate(got - mid, midAt) else rate(got, first)
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 4_000; c.readTimeout = 3_000; c.useCaches = false
            c.setRequestProperty("Accept-Encoding", "identity")
            try {
                if (c.responseCode != 200) return null
                c.inputStream.use { s ->
                    val b = ByteArray(32 * 1024)
                    first = System.nanoTime()
                    while (got < max && System.nanoTime() - first < 5_000_000_000) {
                        val n = s.read(b)
                        if (n < 0) break
                        got += n
                        if (midAt == 0L && System.nanoTime() - first > 700_000_000) { mid = got; midAt = System.nanoTime() }
                    }
                    result()
                }
            } finally { c.disconnect() }
        } catch (_: Exception) { if (first > 0 && got > 0) result() else null }
    }

    /** Точное время минус время с включения телефона: дальше верное время считается само. */
    @Volatile private var real: Long? = null
    /** Сайты, чей сертификат телефон счёл просроченным или ещё не начавшимся. */
    private val dated = java.util.Collections.synchronizedSet(HashSet<String>())

    override fun findClock(): Boolean {
        val jobs = NTP.map { pool.submit(Callable { ntp(it) }) }
        val end = System.nanoTime() + 3_000_000_000
        while (System.nanoTime() < end && real == null && !jobs.all { it.isDone }) {
            jobs.firstOrNull { it.isDone && it.get() != null }?.let { real = it.get() }
            Thread.sleep(40)
        }
        if (real == null) real = jobs.firstNotNullOfOrNull { if (it.isDone) it.get() else null }
        jobs.forEach { it.cancel(true) }
        return clockWrong()
    }

    override fun clockWrong(): Boolean {
        val now = System.currentTimeMillis()
        real?.let { return kotlin.math.abs(now - it - SystemClock.elapsedRealtime()) > 12 * 3_600_000L }
        // раньше дня сборки быть не может; а на просрочку жалуются сразу несколько сайтов только из-за часов
        return now < BuildConfig.BUILT - 86_400_000L || dated.size >= 2 && Settings.Global.getInt(ctx.contentResolver, Settings.Global.AUTO_TIME, 1) == 0
    }

    override fun today() = real?.let { SimpleDateFormat("d MMMM yyyy 'года,' HH:mm", Locale("ru")).format(Date(it + SystemClock.elapsedRealtime())) }.orEmpty()

    /** Один вопрос серверу точного времени (SNTP). Сертификаты ему не нужны, поэтому сбитые часы не мешают. */
    private fun ntp(host: String): Long? = try {
        DatagramSocket().use { s ->
            s.soTimeout = 2_500
            val b = ByteArray(48).also { it[0] = 0x1B }
            s.send(DatagramPacket(b, 48, InetAddress.getByName(host), 123))
            val r = DatagramPacket(ByteArray(48), 48)
            s.receive(r)
            var sec = 0L
            for (i in 40..43) sec = sec shl 8 or (r.data[i].toLong() and 0xFF)
            if (sec == 0L) null else (sec - 2_208_988_800L) * 1000 - SystemClock.elapsedRealtime()
        }
    } catch (_: Exception) { null }

    /** Стучимся в сам роутер мимо VPN. «Отказано» тоже ответ: значит, он жив. */
    override fun router(): Boolean? {
        val net = wifiNet() ?: return null
        val gate = cm.getLinkProperties(net)?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway ?: return null
        return listOf(80, 53, 443).any { port ->
            try {
                net.socketFactory.createSocket().use { it.connect(InetSocketAddress(gate, port), 1500) }
                true
            } catch (e: ConnectException) {
                // «отказано» = роутер ответил; «нет пути» приходит этим же исключением
                e.message.orEmpty().contains("ECONNREFUSED")
            } catch (_: IOException) {
                false
            }
        }
    }

    /** Две группы сайтов: по разнице видно, что интернет ограничили, а не сломали. */
    override fun sites(): Check {
        val t0 = System.nanoTime()
        fun ms() = (System.nanoTime() - t0) / 1_000_000
        val names = RU + WORLD
        val jobs = names.map { pool.submit(Callable { open("https://$it/") }) }
        fun ok(from: List<String>) = from.any { n -> jobs[names.indexOf(n)].let { it.isDone && it.get() == OK } }
        var ru = false
        var world = false
        while (ms() < 8_000 && !(ru && world) && !jobs.all { it.isDone }) {
            Thread.sleep(50)
            ru = ok(RU); world = ok(WORLD)
        }
        ru = ok(RU); world = ok(WORLD)
        val took = ms()
        val why = names.indices.filter { !jobs[it].isDone || jobs[it].get() != OK }
            .joinToString { "${names[it]}: ${if (jobs[it].isDone) jobs[it].get() else "нет ответа"}" }
        jobs.forEach { it.cancel(true) }
        return when {
            world -> Check(Link.FULL, slow = took > 4_000)
            ru -> Check(Link.LIMITED, why = why)
            else -> Check(Link.NONE, why = why)
        }
    }

    private fun open(url: String, net: Network? = null, limit: Int = 7_000): String = try {
        val c = (net?.openConnection(URL(url)) ?: URL(url).openConnection()) as HttpURLConnection
        c.connectTimeout = limit
        c.readTimeout = limit
        c.requestMethod = "HEAD"
        c.instanceFollowRedirects = false
        c.useCaches = false
        try {
            if (c.responseCode > 0) OK.also { dated.clear() } else "пустой ответ"
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        if (generateSequence<Throwable>(e) { it.cause }.take(8).any { it is CertificateExpiredException || it is CertificateNotYetValidException }) dated += url
        e.javaClass.simpleName
    }

    private companion object {
        const val OK = "ok"
        val NTP = listOf("ntp0.vniiftri.ru", "pool.ntp.org", "time.android.com")
        val RU = listOf("ya.ru", "vk.com")
        val WORLD = listOf("www.wikipedia.org", "example.com")
    }
}
