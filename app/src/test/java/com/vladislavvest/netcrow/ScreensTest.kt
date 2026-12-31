package com.vladislavvest.netcrow

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowVpnService
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/** Окно и движок вместе. Поломки по одной проверяет DoctorTest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w360dp-h760dp-xhdpi")
class ScreensTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private lateinit var c: ActivityController<MainActivity>
    private var seen = Seen()
    private var known = false
    private var speeds = mutableListOf<Double?>(null)
    private var joined: Boolean? = null
    /** Каким станет сигнал, когда перейдём. */
    private var better: Int? = null
    private var net: () -> Link = { Link.NONE }

    private var dbm: Int? = null
    private var own: Boolean? = null
    private var reaches = true
    private val fake = object : Phone {
        override fun signal() = dbm
        override fun mine(spare: Boolean): Boolean? { if (own == true && !seen.wifiConnected && reaches) seen = seen.copy(wifiConnected = true, wifiId = "m"); return own }
        override fun canSave() = true
        override fun why() = "Телефон, Android 15"
        override fun look() = seen
        override fun setWifi(on: Boolean): Boolean { seen = seen.copy(wifiOn = on, wifiConnected = on); return true }
        override fun sites() = Check(net())
        override fun router() = true
        override fun wifiAlive() = if (seen.wifiConnected) net() == Link.FULL else null
        override fun ownVpn() = "ok"
        override fun speed() = Speed(if (speeds.size > 1) speeds.removeAt(0) else speeds[0])
        override fun homeWifi(spare: Boolean) = if (known) (if (spare) "Dva" else "Dom") to "Pass12345" else null
        override fun join(spare: Boolean): Boolean { joined = spare; better?.let { dbm = it }; seen = seen.copy(wifiConnected = true, wifiChecked = net() == Link.FULL, wifiId = "j$spare"); return true }
    }

    @Before fun clean() {
        ctx.getSharedPreferences("crow", 0).edit().clear().putBoolean("setup_done", true).commit()
        Engine.phone = fake
        Engine.load(ctx)
        Update.fresh = null; Update.quiet = true
        ShadowVpnService.setPrepareResult(null)
    }

    private fun launch() { c = Robolectric.buildActivity(MainActivity::class.java).setup(); idle() }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun views(v: View): List<View> =
        listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { views(g.getChildAt(it)) } } ?: emptyList())
    private fun texts(a: Activity = c.get()) = views(a.window.decorView).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    private fun has(t: String) = texts().any { it.contains(t) }
    private fun press(t: String) {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        views(c.get().window.decorView).filterIsInstance<Button>().first { it.text.toString() == t }.performClick()
        idle()
    }
    /** С главного: «Что-то не так?», интернет в порядке, выбираем, что не так. */
    private fun fixed() { await("Что-то не так?"); press("Что-то не так?"); await("Что не так?") }
    private fun await(t: String, sec: Int = 20) {
        val end = System.currentTimeMillis() + sec * 1000
        while (System.currentTimeMillis() < end) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(300)); idle()
            if (has(t)) return
            Thread.sleep(30)
        }
        throw AssertionError("нет «$t», есть ${texts()}")
    }
    private fun shot(name: String, a: Activity = c.get(), whole: Boolean = false) {
        val dir = File(System.getenv("SHOTS") ?: return)
        idle()
        val v = if (whole) views(a.window.decorView).filterIsInstance<android.widget.ScrollView>().first().getChildAt(0) else a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        if (whole) cv.drawColor(0xFFF1E4CC.toInt())
        v.draw(cv)
        FileOutputStream(File(dir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun settings(s: SettingsActivity.Shelf) = Robolectric.buildActivity(SettingsActivity::class.java, Intent().putExtra(SettingsActivity.SHELF, s.name)).setup().also { idle() }
    private fun hit(a: Activity, t: String) { ShadowSystemClock.advanceBy(Duration.ofSeconds(1)); views(a.window.decorView).filterIsInstance<Button>().first { it.text.lines()[0] == t }.performClick(); idle() }
    /** Настройки помощника, дверка уже пройдена. */
    private fun helperShelf() = settings(SettingsActivity.Shelf.HELPER).also { if (!Engine.prefs.self) hit(it.get(), "Я помощник, открыть") }

    @Test fun wholeRepairWithVpn() {
        seen = Seen(wifiOn = false, vpnId = "7")
        net = { if (seen.wifiConnected && !seen.vpn) Link.FULL else Link.NONE }
        val ask = Intent("consent"); ShadowVpnService.setPrepareResult(ask)
        launch(); press("Починить")
        await("Можно выключить VPN?")
        press("Да, выключи")
        val end = System.currentTimeMillis() + 5_000
        while (!Engine.consentPending && System.currentTimeMillis() < end) { idle(); Thread.sleep(20) }
        assertTrue(Engine.consentPending)
        seen = seen.copy(vpnId = "")
        shadowOf(c.get()).receiveResult(ask, Activity.RESULT_OK, null)
        await("Обычный интернет работает")
        assertTrue(has("Сломался VPN"))
        assertTrue(texts().contains("Написать другу")); shot("51_vpn")
        press("Открыть интернет")
        assertEquals("https://ya.ru", shadowOf(c.get()).nextStartedActivity.dataString)
        // итог переживает и закрытое окно, и выгрузку
        c.pause().stop().destroy()
        Engine.load(ctx); launch()
        assertTrue(has("Сломался VPN"))
        press("Спасибо"); assertTrue(texts().containsAll(listOf("Написать отзыв", "Не сейчас"))); shot("f_review"); press("Не сейчас")
        assertTrue(texts().contains("Починить"))
        assertTrue(Engine.report().contains("Разрешение на VPN: YES"))
    }

    /** Вчерашнее «Интернет работает» не должно встречать человека, у которого интернета сегодня нет. */
    @Test fun oldResultGivesWay() {
        fun open(ok: Boolean, minutes: Int) {
            Engine.prefs.p.edit().putString("result", """{"ok":$ok,"title":"Итог","body":"","sms":"","helper":false,"isp":false}""").putLong("result_at", System.currentTimeMillis() - minutes * 60_000L).commit()
            Engine.load(ctx); launch()
        }
        seen = Seen(wifiOn = true, wifiConnected = true)
        open(true, 5); assertTrue(has("Итог"))
        open(true, 11); assertTrue("час назад было хорошо, а теперь смотрим заново", !has("Итог") && texts().contains("Починить"))
        open(false, 60); assertTrue("неудачу помним дольше", has("Итог"))
        open(false, 600); assertTrue(!has("Итог"))
        seen = Seen(); open(true, 1); assertTrue("сети уже нет", !has("Итог") && texts().contains("Починить"))
    }

    /** Интернет пропал, пока висел выбор «Что не так?»: снова «Починить». */
    @Test fun netGoesAwayWhileChoosing() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        launch(); await("Интернет есть"); fixed()
        seen = Seen(wifiOn = true); net = { Link.NONE }
        await("Вайфай не подключён"); assertTrue(texts().contains("Починить"))
    }

    @Test fun backStopsAndNothingLeaks() {
        seen = Seen(wifiOn = true, wifiConnected = true, vpnId = "7")
        launch(); press("Починить"); await("Можно выключить VPN?")
        @Suppress("DEPRECATION") c.get().onBackPressed()
        idle(); Thread.sleep(700); idle()
        assertTrue(texts().contains("Починить"))
    }

    @Test fun killedInTheMiddle() {
        seen = Seen(wifiOn = true, wifiConnected = true, vpnId = "7")
        launch(); press("Починить"); await("Можно выключить VPN?")
        Engine.load(ctx); launch()
        assertTrue(has("Меня прервали"))
    }

    @Test fun helperAndProvider() {
        Engine.prefs.helper = "Ира"; Engine.prefs.helperPhone = "+70000000000"
        Engine.prefs.ispPhone = "88000000000"; Engine.prefs.contract = "12345"
        launch()
        Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Выключили и включили, но красная лампочка горит. Похоже, авария у провайдера или повреждён провод.\n\nПровайдеру скажи так: «Интернета нет, роутер перезагружали, горит красная лампочка».", "Нет интернета. Роутер перезагружали, горит красная лампочка.", isp = true, say = "Интернета нет, роутер перезагружали, горит красная лампочка"), Engine.now()))
        shot("20_fail")
        press("Позвонить провайдеру"); assertTrue(has("зелёной трубки") && has("Оператор")); shot("24_call")
        press("Набрать номер")
        assertEquals(Intent.ACTION_DIAL, shadowOf(c.get()).nextStartedActivity.action)
        press("Шаг назад"); press("Написать другу\nИра"); shot("25_sms"); press("Открыть сообщение")
        val sms = shadowOf(c.get()).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("Нет интернета. Роутер перезагружали, горит красная лампочка.", sms.getStringExtra("sms_body"))
        press("Шаг назад"); press("Позвонить другу\nИра"); press("Набрать номер")
        assertEquals("tel:%2B70000000000", shadowOf(c.get()).nextStartedActivity.dataString)
        c.pause().resume(); idle()
        assertTrue("кнопка никуда не девается", texts().contains("Написать другу\nИра"))
    }

    @Test fun soundsFollowEventsAndSilence() {
        seen = Seen(wifiOn = true, wifiConnected = true); launch(); Sounds.last = null
        fun heard(s: Stage): Snd? { Sounds.last = null; ShadowSystemClock.advanceBy(Duration.ofSeconds(3)); Engine.show(s); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); return Sounds.last?.first }
        val work = { Stage.Work(Pic.WAIT, "t", "b", 0, 0) }
        assertEquals(Snd.START, heard(work())); assertEquals(Snd.STEP, heard(work()))
        assertEquals(Snd.FIXED, heard(Stage.Done(Outcome(true, "t", "b"), 0)))
        c.pause().resume(); assertEquals("вернулись в окно: второй раз не звучит", Snd.FIXED, Sounds.last?.first)
        assertEquals(Snd.FAIL, heard(Stage.Done(Outcome(false, "t", "b"), 0)))
        ctx.getSystemService(android.media.AudioManager::class.java).ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
        assertNull(heard(Stage.Done(Outcome(true, "t", "b"), 0)))
        ctx.getSystemService(android.media.AudioManager::class.java).ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
        Engine.prefs.sounds = false
        assertNull(heard(Stage.Done(Outcome(true, "t", "b"), 0)))
    }

    @Test fun soundPicker() {
        val s = Robolectric.buildActivity(SoundsActivity::class.java).setup()
        idle()
        views(s.get().window.decorView).filterIsInstance<Button>().filter { it.text == "3" }[3].performClick()
        assertEquals(Snd.FIXED to 3, Sounds.last)
        assertEquals(3, Engine.prefs.sound(Snd.FIXED))
        idle(); shot("50_sounds", s.get(), whole = true)
    }

    /** Состояние вайфая видно сразу и меняется само, без нажатий. */
    @Test fun wifiStateIsSaidAtOnce() {
        val on = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true, sim = true)
        val lte = Seen(wifiOn = true, sim = true, mobileData = true, mobileConnected = true, mobileChecked = true)
        seen = on; net = { Link.FULL }
        launch(); await("Интернет есть")
        net = { Link.NONE } // выдернули шнур, а отметка Android ещё старая
        await("Вайфай есть, интернета нет", 30); shot("61_dead")
        seen = lte
        await("Сейчас интернет мобильный"); assertTrue(has("Вайфай не подключён")); shot("60_mobile")
        seen = lte.copy(wifiConnected = true)
        await("Вайфай подключён, но интернета в нём нет")
        seen = Seen(sim = true); await("Вайфай выключен")
        seen = lte; await("Сейчас интернет мобильный")
        press("Починить"); await("Мы сейчас дома?", 90)
        Engine.home()
    }

    /** Роутер включили, пока на экране висел итог: ворон замечает сам. */
    @Test fun noticesInternetIsBack() {
        seen = Seen(wifiOn = true, wifiConnected = true)
        launch()
        Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Не помогло.", "Нет интернета."), Engine.now()))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(9)); idle(); Thread.sleep(100); idle()
        assertTrue("интернета ещё нет", has("Сам не справился"))
        net = { Link.FULL }
        await("Готово! Интернет работает", 30)
        assertEquals("Открыть интернет", views(c.get().window.decorView).filterIsInstance<Button>().first { it.isShown && it.text.toString() !in listOf("Шаг назад", "Подсказки") }.text)
        shot("62_back")
        // чиним вайфай, а сайты и так открываются через мобильный: рано радоваться
        seen = Seen(wifiOn = true, sim = true, mobileConnected = true, mobileChecked = true)
        Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Не помогло.", "Нет интернета.", needWifi = true), Engine.now()))
        repeat(40) { ShadowSystemClock.advanceBy(Duration.ofMillis(500)); idle(); Thread.sleep(10) }
        assertTrue(has("Сам не справился"))
        seen = seen.copy(wifiConnected = true)
        await("Готово! Вайфай работает", 30)
    }

    /** Гриб и ёлка отзываются, а кнопка и подложка поверх них нет. */
    @Test fun mushroomAndFirReact() {
        for ((t, y) in listOf(Theme.FOREST to 695, Theme.WINTER to 640, Theme.SPRING to 121, Theme.SUMMER to 680, Theme.DAY to 690, Theme.NIGHT to 700)) {
            Engine.prefs.theme = t; Engine.show(Stage.Done(Outcome(true, "Готово", "Да.", still = true, helper = false), Engine.now())); launch()
            val d = views(c.get().window.decorView).filterIsInstance<Drift>().first()
            fun touch(px: Int, py: Int) {
                val at = android.os.SystemClock.uptimeMillis()
                for (a in listOf(0, 1)) c.get().window.decorView.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at + a * 60, a, px * 2f, py * 2f, 0))
                idle()
            }
            d.frozen = 5f; Sounds.last = null
            touch(180, 590); assertNull("пустое место молчит", Sounds.last)
            // шляпка гриба: сверху экрана вычтена полоска состояния
            touch(when (t) { Theme.FOREST -> 33; Theme.WINTER -> 20; Theme.SPRING -> 28; else -> 23 }, y); assertEquals(Snd.TAP, Sounds.last?.first)
            for ((i, f) in listOf(5.1f, 5.4f, 6f, 6.9f, 7.8f).withIndex()) { d.frozen = f; d.invalidate(); shot("7${t.ordinal}_$i") }
        }
    }

    /** Мелких рывков нет: за кадр точка фона сдвигается чуть-чуть, а края куска и конец движения стоят на месте. */
    @Test fun springIsSmooth() {
        for (s in Air.entries.flatMap { it.spots }) {
            val o = FloatArray(2); val top = s.from(.5f, .1f)
            var px = 0f; var py = 0f; var k = 0f
            while (k <= Spot.LONG + .1f) {
                s.shift(top.first, top.second, k, o)
                assertTrue("рывок ${o[0] - px} ${o[1] - py} на $k", Math.hypot((o[0] - px).toDouble(), (o[1] - py).toDouble()) < 9)
                px = o[0]; py = o[1]; k += .016f
            }
            assertEquals(0f, px, .01f); assertEquals(0f, py, .01f)
        }
    }

    /** Маленький экран и самый крупный шрифт: слова не рвутся, до каждой кнопки можно докрутить. */
    @Config(qualifiers = "w320dp-h533dp-xhdpi", sdk = [33])
    @Test fun hugeFontSmallScreen() {
        val bad = ArrayList<String>()
        fun check(name: String) {
            if (!name.startsWith("83_")) shot(name, whole = true)
            for (v in views(c.get().window.decorView).filterIsInstance<TextView>().filter { it.isShown }) {
                val l = v.layout ?: continue
                for (i in 0 until l.lineCount - 1) { val e = l.getLineEnd(i); if (!v.text[e - 1].isWhitespace() && v.text[e - 1] != '-') bad += "$name: «${v.text}» рвётся" }
                if (l.height > v.height - v.totalPaddingTop - v.totalPaddingBottom + 1) bad += "$name: «${v.text}» обрезано"
            }
        }
        for (f in listOf(1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(f)
            Engine.prefs.theme = Theme.FOREST
            Engine.prefs.ispPhone = "88000000000"; Engine.prefs.helperPhone = "1"
            Engine.show(Stage.Home(Engine.now())); launch(); check("80_home_$f")
            Engine.show(Stage.Done(Outcome(false, "Сам не справился", "Выключили и включили, но красная лампочка горит.", "Нет интернета.", isp = true), Engine.now())); idle(); check("81_fail_$f")
            Engine.show(Stage.Done(Outcome(true, "Обычный интернет работает", "Сломался VPN.", "Сломался VPN.", tell = true, wifi = true), Engine.now())); idle(); check("82_ok_$f")
            for ((id, q) in QUESTIONS) for (n in (if (q.help != null) listOf(Engine.HELP) else emptyList()) + (0 until maxOf(1, q.steps.size))) {
                Engine.show(Stage.Asking(q, Engine.now())); Engine.page = n; c.pause().resume(); idle(); check("83_${id}_$n")
            }
            Engine.show(Stage.Asking(Question(Ask.RED_LAMP, Pic.LAMP, "Горит красная лампочка?", "Посмотри на коробочку с рожками.", yes = "Да, красная", no = "Нет", third = "Вообще ничего не горит"), Engine.now())); idle(); check("83_ask_$f")
        }
        for (w in listOf(null) + Word.entries) {
            val a = Robolectric.buildActivity(WordsActivity::class.java).setup(); idle()
            if (w != null) { views(a.get().window.decorView).first { it.isClickable && it.contentDescription == w.title }.performClick(); idle() }
            for (v in views(a.get().window.decorView).filterIsInstance<TextView>()) v.layout?.let { l ->
                for (i in 0 until l.lineCount - 1) if (l.getLineEnd(i).let { !v.text[it - 1].isWhitespace() && v.text[it - 1] != '-' }) bad += "$w: «${v.text}» рвётся"
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** Все настоящие вопросы Doctor, все шаги и запасные пути: видно кнопку, шаги листаются, на узком экране ничего не рвётся. */
    @Test fun everyQuestionStepByStep() {
        val all = QUESTIONS
        assertTrue("собрали не все: ${Ask.entries - all.keys}", all.size >= Ask.entries.size)
        launch()
        for ((id, q) in all) {
            Engine.show(Stage.Asking(q, Engine.now())); idle()
            val last = maxOf(q.steps.size - 1, 0)
            for (i in 0..last) {
                if (last > 0) assertTrue(has("Шаг ${i + 1} из ${q.steps.size}"))
                shot("90_${id.ordinal}_$i"); answersFit("$id, шаг ${i + 1}", q.steps.getOrNull(i)?.text ?: q.body)
                if (i < last) press(q.steps[i].next)
            }
            if (last > 0) { press("Шаг назад"); assertTrue(has("Шаг $last из")); if (q.yes == null) press(q.steps[last - 1].next) else while (Engine.page > 0) press("Шаг назад") }
            if (q.help != null) {
                press("Не получается"); assertTrue(has(q.help!!.take(20))); shot("90_${id.ordinal}_help")
                q.open?.let { assertTrue(texts().contains(it.first)) }; press("Шаг назад"); assertTrue(has(q.title))
            }
        }
    }

    /** Экран кончается вопросом, значит, под ним «Да…» и «Нет…», по одному. А двух отказов рядом не бывает нигде. */
    private fun answersFit(where: String, text: String) {
        val names = views(c.get().window.decorView).filterIsInstance<Button>().filter { it.isShown }.map { it.text.toString() } - setOf("Шаг назад", "Подсказки")
        assertEquals("$where: $names", names.distinct(), names)
        val no = names.filter { it.startsWith("Не") }
        assertTrue("$where: похожие кнопки $no", no.size <= 1)
        if (text.trim().endsWith("?")) {
            assertEquals("$where: $names", 1, names.count { it.startsWith("Да") }); assertEquals("$where: $names", 1, no.size)
            assertTrue("$where: лишнее в $names", names.size <= if ("Вообще ничего не горит" in names) 3 else 2)
        }
    }

    private fun until(a: Activity, t: String) {
        val end = System.currentTimeMillis() + 8_000
        while (texts(a).none { it.contains(t) } && System.currentTimeMillis() < end) { Thread.sleep(30); idle() }
        assertTrue(texts(a).any { it.contains(t) })
    }

    /** Мы на запасном вайфае: пришло время, и на главном экране вопрос. «Не сейчас» откладывает на завтра. */
    @Test fun asksToGoBack() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        Engine.prefs.wifiName = "Dom"; Engine.prefs.spareName = "Dva"; known = true
        Engine.prefs.askMain = System.currentTimeMillis() + 3_600_000; launch(); await("Интернет есть"); fixed(); assertTrue(has("Починить свой вайфай")); shot("97_on_spare"); press("Всё хорошо")
        Engine.prefs.askMain = System.currentTimeMillis() - 1; await("Проверить, заработал ли"); shot("97_ask_main"); press("Не сейчас"); assertTrue(!has("Проверить, заработал ли"))
        assertTrue(Engine.prefs.askMain > System.currentTimeMillis() + 12 * 3_600_000L)
        Engine.prefs.askMain = System.currentTimeMillis() - 1; await("Проверить, заработал ли"); press("Да, проверить"); await("Твой вайфай работает!", 40); assertEquals(0L, Engine.prefs.askMain); shot("97_back")
    }

    /** Слабый сигнал: предлагаем свой вайфай, и под VPN тоже, но только когда вписаны оба. */
    @Test fun offersOwnWifi() {
        val ask = "Выбрать другой"
        fun calm(sec: Int) { repeat(sec * 4) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); idle(); Thread.sleep(5) } }
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true, vpnId = "7"); net = { Link.FULL }; dbm = -78; speeds = mutableListOf(30.0)
        launch(); await("Интернет есть"); calm(6); assertTrue("вайфай один, ничего нового", !has(ask) && !has("ловит слабо"))
        Engine.prefs.wifiName = "Dom"; Engine.prefs.spareName = "Dva"; known = true
        await(ask); assertTrue(has("Попробуем другой?") && !has("«Dom»") && !has("домашн") && !has("запасн") && !has("Что-то не так?")); shot("g_home")
        press("Не надо"); calm(6); assertTrue(!has(ask)); fixed(); calm(6); assertTrue("сегодня уже спрашивали", !has(ask))
        fun days() = (Engine.prefs.farLater - System.currentTimeMillis()) / 86_400_000.0
        assertTrue(days() < 1); Engine.farNotNow(); assertTrue(days() in 2.9..3.1); Engine.farNotNow(); assertTrue(days() in 13.9..14.1)
        Engine.prefs.farLater = 0; await(ask); shot("g_what"); press("Интернет тормозит"); await("Интернет быстрый!"); assertTrue(has(ask)); shot("g_fast")
        better = -40; press(ask); await("Теперь ловит лучше", 40).let { assertEquals(false, joined); assertEquals("7", seen.vpnId) }; assertEquals("перешли удачно: счёт отказов сначала", 0, Engine.prefs.farNo)
        press("Всё хорошо".takeIf { has(it) } ?: "Спасибо"); if (has("Не сейчас")) press("Не сейчас"); calm(4); assertTrue(!has(ask))
    }

    /** Экран выбора из двух сетей: как его увидит человек, и запасная подсказка под ним. */
    @Test fun choiceOfTwo() {
        launch(); val q = QUESTIONS.getValue(Ask.NEAR); Engine.show(Stage.Asking(q, Engine.now())); idle(); shot("g_choose", whole = true)
        press("Не получается"); shot("g_choose_help", whole = true)
    }

    /** Мамина копия: открыла ворона без интернета, и он чинит сам, без касаний. Обычный ждёт. */
    @Test fun mamaCopyStartsItself() {
        seen = Seen(); net = { full(seen.wifiConnected) }
        launch(); repeat(40) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); idle() }; assertTrue("обычный ждёт касания", has("Починить"))
        Mode.auto = true
        try {
            c.pause(); launch(); await("Готово! Интернет работает", 40)
            c.pause(); Engine.home(); seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); known = true; dbm = -80
            Engine.prefs.wifiName = "Dom"; Engine.prefs.spareName = "Dva"; launch(); joined = null
            val end = System.currentTimeMillis() + 40_000; while (joined == null && System.currentTimeMillis() < end) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); idle(); Thread.sleep(20) }
            assertEquals(false, joined)
        } finally { Mode.auto = false }
    }

    @Test fun spareResultAndNote() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiId = "1"); known = true; net = { full(joined == true) }
        launch(); await("интернета нет"); press("Починить"); await("Смотрю"); c.pause()
        val nm = shadowOf(ctx.getSystemService(android.app.NotificationManager::class.java)); val end = System.currentTimeMillis() + 60_000
        while (nm.size() == 0 && System.currentTimeMillis() < end) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); idle(); Thread.sleep(30) }
        assertEquals(1, nm.size()); assertTrue(Engine.prefs.askMain > System.currentTimeMillis())
        c.resume(); idle(); assertEquals(0, nm.size()); assertTrue(has("Я подключил запасной")); assertTrue(has("Починить свой вайфай")); shot("97_spare_done", whole = true)
    }
    private fun full(b: Boolean) = if (b) Link.FULL else Link.NONE

    /** Настоящий замер на сервере с известной скоростью: 3 мегабита, быстрый и мёртвый. */
    @Test fun measuresSpeed() {
        val srv = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val x = try { srv.accept() } catch (_: Exception) { return@thread }
                kotlin.concurrent.thread(isDaemon = true) {
                    try {
                        x.use {
                            val r = x.getInputStream().bufferedReader(); val path = r.readLine(); while (r.readLine().isNotEmpty()) Unit
                            val o = x.getOutputStream()
                            o.write("HTTP/1.1 ${if ("/no" in path) "403 No" else "200 OK"}\r\nConnection: close\r\n\r\n".toByteArray())
                            if ("/slow" in path) repeat(400) { o.write(ByteArray(18_750)); o.flush(); Thread.sleep(50) } else if ("/fast" in path) repeat(400) { o.write(ByteArray(100_000)) }
                        }
                    } catch (_: Exception) { }
                }
            }
        }
        srv.use {
            val p = RealPhone(ctx); val u = "http://127.0.0.1:${srv.localPort}"
            assertEquals(2.9, p.pull("$u/slow")!!, .4); assertTrue(p.pull("$u/fast")!! > 50); assertNull(p.pull("$u/no")); assertNull(p.pull("http://127.0.0.1:1/x"))
        }
    }

    /** «Спасибо»: каждый раз другой ответ, а просьба только в первый раз и в каждый четвёртый. */
    @Test fun thanksIsAnswered() {
        val words = HashSet<String>(); val asked = ArrayList<Int>()
        for (n in 0..8) {
            seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
            Engine.show(Stage.Done(Outcome(true, "Готово! Интернет работает", "", made = "Мы его включили."), Engine.now())); launch(); press("Спасибо")
            if (has("Не сейчас")) {
                asked += n; shot("f_ask_$n")
                if (n == 0) press("Не сейчас") else if (n == 4) {
                    press("Посоветовать другу"); val i = shadowOf(c.get()).nextStartedActivity; assertEquals(Intent.ACTION_CHOOSER, i.action)
                    assertTrue(i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!!.endsWith("releases/latest"))
                } else { press("Написать отзыв"); assertEquals("https://t.me/vestimo_studio", shadowOf(c.get()).nextStartedActivity.dataString) }
            } else {
                await("Интернет есть"); val b = texts().first { t -> listOf("Рад", "Обращайся", "пожалуйста", "Кар!", "Не за что", "Приятно", "Пожалуйста").any { it in t } }
                words += b; shot("f_thanks_$n")
            }
            assertTrue(Engine.screen is Stage.Home)
        }
        assertEquals(listOf(0, 4, 8), asked); assertEquals("без повторов", 6, words.size)
        assertEquals(null, List(8) { Thanks.next(Engine.prefs.p) }.firstOrNull { it != null })
    }

    @Test fun slowOnScreen() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }; speeds = mutableListOf(1.0, 30.0)
        launch(); await("Интернет есть"); shot("96_home_buttons"); fixed(); press("Интернет тормозит"); await("Подойди к коробочке"); shot("96_slow_near"); press("Готово, я рядом"); await("Стало быстрее!"); shot("96_slow_done")
        press("Спасибо"); press("Не сейчас"); await("Интернет есть"); speeds = mutableListOf(1.0, 1.0); fixed(); press("Интернет тормозит"); await("Подойди к коробочке"); press("Готово, я рядом"); await("Выключим и включим"); press("Не могу"); await("Быстрее пока не стало"); shot("96_slow_bad"); assertTrue(!has("Открыть интернет"))
        press("Где вайфай ловит лучше"); assertEquals(WifiActivity::class.java.name, shadowOf(c.get()).nextStartedActivity.component!!.className)
    }

    /** «Читать всё само»: каждый новый экран один раз, без касаний. */
    @Test fun readsByItself() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        launch(); await("Интернет есть"); fixed(); press("Не открывается что-то одно"); await("Что не открывается?")
    }

    /** Первый запуск: приветствие, все шаги по порядку, честный итог, и больше само не выскакивает. */
    @Test fun firstRun() {
        shadowOf(ctx.packageManager).setCanRequestPackageInstalls(false)
        Engine.prefs.setupDone = false
        launch(); assertEquals(PrepareActivity::class.java.name, shadowOf(c.get()).nextStartedActivity.component?.className)
        seen = Seen(wifiOn = true, wifiConnected = true)
        val a = Robolectric.buildActivity(PrepareActivity::class.java).setup()
        fun tap(t: String) { views(a.get().window.decorView).filterIsInstance<Button>().first { it.text.lines()[0] == t }.performClick(); idle() }
        fun type(vararg x: String) = views(a.get().window.decorView).filterIsInstance<EditText>().let { e -> x.forEachIndexed { i, v -> e[i].setText(v) } }
        fun title(t: String) = assertTrue("$t: ${texts(a.get())}", texts(a.get()).contains(t))
        idle(); title("Кто меня настраивает?"); assertEquals("обещанный один шаг", 1, Setup.items().size.let { n -> Engine.prefs.self = true; (n - Setup.items().size).also { Engine.prefs.self = false } }); shot("95_hello", a.get()); tap("Ставлю маме или папе"); assertTrue(Engine.prefs.setupDone)
        title("Вайфай"); shot("95_wifi", a.get()); tap("Проверить вайфай")
        val end = System.currentTimeMillis() + 8_000
        while (texts(a.get()).none { it.startsWith("Готово: ") } && System.currentTimeMillis() < end) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); Thread.sleep(30); idle() }
        assertTrue(seen.wifiOn); shot("95_wifi_ok", a.get()); tap("Дальше")
        title("VPN"); tap("Дать разрешение"); title("Готово: VPN я выключаю сам"); tap("Дальше")
        title("Уведомления"); tap("Разрешить уведомления"); tap("Дальше")
        title("Обновления"); tap("Пропустить")
        title("Пароль от вайфая"); type("Dom", "123"); tap("Запомнить"); assertTrue(texts(a.get()).any { it.startsWith("Пока нет: пароль короче") })
        type("Dom", "Pass12345"); shot("95_pass", a.get(), whole = true); tap("Запомнить")
        until(a.get(), "Готово: запомнил"); assertEquals("Dom", Engine.prefs.wifiName); Engine.note("сеть Dom, Pass12345"); assertTrue("Pass12345" !in Engine.report()); tap("Дальше")
        title("Запасной вайфай"); type("Dva", "Word12345"); shot("95_spare", a.get(), whole = true); tap("Запомнить")
        until(a.get(), "Готово: запомнил"); assertEquals("Dva", Engine.prefs.spareName); Engine.note("сеть Dva, Word12345"); assertTrue(Engine.report().let { "Word12345" !in it && "Dva" !in it }); tap("Дальше")
        title("Кого звать на помощь"); type("Ира", ""); tap("Запомнить"); assertTrue(texts(a.get()).any { it.startsWith("Пока нет: впиши телефон") }); type("Ира", "+70000000000"); shot("95_friend", a.get(), whole = true); tap("Запомнить"); tap("Дальше")
        title("Домашний интернет"); type("88000000000", "0"); tap("Запомнить"); assertTrue(texts(a.get()).any { it.contains("от 1 до 31") }); type("88000000000", "5", "12345"); tap("Запомнить"); shot("95_home", a.get(), whole = true); assertEquals(5, Engine.payment.day); tap("Дальше")
        title("Ворон на первом экране"); shot("95_icon", a.get()); tap("Пропустить")
        title("Готово! Отдавай телефон"); title("Вайфай: готово"); title("Обновления: пропущено"); title("Ворон на первом экране: пропущено"); shot("96_ready", a.get(), whole = true)
        tap("К ворону"); assertTrue(a.get().isFinishing)
        val st = helperShelf(); assertTrue(texts(st.get()).contains("Осталось 2 шага. Чинить я буду и без них, но с ними смогу больше.")); shot("96_settings", st.get(), whole = true)
        fun row(t: String) = views(st.get().window.decorView).filterIsInstance<Button>().first { it.text.startsWith(t) }
        assertEquals("Кто поможет\nИра\n+70000000000", row("Кто поможет").text.toString()); assertEquals("Провайдер\n88000000000\nДоговор: 12345", row("Провайдер").text.toString())
        assertTrue("пароль под точками", texts(st.get()).none { "Pass12345" in it || "Word12345" in it }); assertTrue(row("Вайфай").text.contains("Dom\nПароль: ••••"))
        row("Показать пароли").performClick(); idle(); assertTrue(row("Вайфай").text.contains("Pass12345") && row("Запасной").text.contains("Word12345"))
        // касание строки: сразу её правка, поля уже заполнены, а потом обратно
        while (shadowOf(ctx).nextStartedActivity != null) Unit
        row("Кто поможет").performClick(); val go = shadowOf(st.get()).nextStartedActivity; st.pause()
        val e = Robolectric.buildActivity(PrepareActivity::class.java, go).setup(); idle()
        val f = views(e.get().window.decorView).filterIsInstance<EditText>(); assertEquals(listOf("Ира", "+70000000000"), f.map { it.text.toString() }); shot("96_only", e.get()); f[1].setText("+71111111111")
        fun hit(t: String) { views(e.get().window.decorView).filterIsInstance<Button>().first { it.text.toString() == t }.performClick(); idle() }
        hit("Запомнить"); hit("Готово"); assertTrue(e.get().isFinishing); st.resume(); idle(); assertTrue(row("Кто поможет").text.contains("+71111111111")); shot("96_settings2", st.get(), whole = true)
        while (shadowOf(ctx).nextStartedActivity != null) Unit
        launch(); assertNull("само больше не выскакивает", shadowOf(c.get()).nextStartedActivity)
    }

    @Test fun setupForMyselfOrLater() {
        Engine.prefs.setupDone = false
        fun open() = Robolectric.buildActivity(PrepareActivity::class.java).setup().also { idle() }
        fun tap(a: Activity, t: String) { views(a.window.decorView).filterIsInstance<Button>().first { it.text.lines()[0] == t }.performClick(); idle() }
        val l = open().get(); tap(l, "Потом"); assertTrue(l.isFinishing && Engine.prefs.setupDone); launch(); assertNull(shadowOf(c.get()).nextStartedActivity)
        val a = open().get(); tap(a, "Себе")
        while (texts(a).none { it == "Готово!" }) { assertTrue(texts(a).none { it.contains("мам", true) || it.contains("помощник", true) }); tap(a, "Пропустить") }
        shot("96_self", a, whole = true); assertTrue(texts(a).none { it.contains("Отдавай") })
        c.pause().resume(); idle(); ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        views(c.get().window.decorView).first { it.contentDescription == "Настройки" }.performClick(); assertEquals(SettingsActivity::class.java.name, shadowOf(c.get()).nextStartedActivity.component?.className)
        assertTrue("себе: без дверки", texts(settings(SettingsActivity.Shelf.HELPER).get()).any { it == "Что вписано" })
    }

    /** Перезагрузили телефон по просьбе ворона: он продолжает, а не говорит «Меня прервали». */
    @Test fun continuesAfterReboot() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        fun boots(n: Int) = android.provider.Settings.Global.putInt(ctx.contentResolver, "boot_count", n)
        boots(4); launch(); await("Интернет есть"); fixed(); press("Не открывается что-то одно"); await("Что не открывается?")
        press("Сайт"); await("Загрузим сайт заново"); press("Нет, не открылось"); press("Нет, не открылось"); await("Перезагрузим телефон"); shot("99_reboot")
        boots(5); Engine.load(ctx); launch(); await("С возвращением!"); await("Телефон перезагрузился"); Thread.sleep(700) // прошлая починка успевает заметить, что её остановили
        press("Нет, не открылось"); await("Телефон в порядке"); shot("99_sorry"); press("Написать другу"); press("Открыть сообщение")
        assertTrue(shadowOf(c.get()).nextStartedActivity.let { it.getStringExtra("sms_body") ?: "" }.contains("Телефон перезагрузили"))
    }

    /** Подсказка посреди починки показывает только нужные слова и возвращает на тот же шаг. */
    @Test fun wordsKeepTheStep() {
        launch(); Engine.show(Stage.Asking(QUESTIONS[Ask.ROUTER]!!, Engine.now())); idle(); press("Вижу вилку, дальше"); assertTrue(has("Шаг 2 из"))
        press("Подсказки")
        val go = shadowOf(c.get()).nextStartedActivity
        val a = Robolectric.buildActivity(WordsActivity::class.java, go).setup(); idle()
        assertEquals(listOf("Шаг назад", "Роутер", Word.ROUTER.text, "Вернуться к починке", "Коробочка с лампочками", "Перезагрузка", "Все подсказки"), texts(a.get()))
        c.pause().resume(); idle(); assertTrue(has("Шаг 2 из"))
        Engine.home()
    }

    /** «Шаг назад» отменяет ответ и возвращает прошлый вопрос, а в телефоне второй раз ничего не трогает. */
    @Test fun stepBackCancelsTheAnswer() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        launch(); await("Интернет есть"); fixed(); press("Не открывается что-то одно"); await("Что не открывается?"); shot("98_back")
        press("Сайт"); await("Загрузим сайт заново"); press("Шаг назад"); await("Что не открывается?")
        press("Программа"); await("Закроем и откроем"); press("Готово, дальше"); press("Нет, не открылось"); await("Перезагрузим телефон")
        press("Шаг назад"); await("Закроем и откроем"); assertTrue("вернулись на последний шаг", has("Шаг 2 из 2"))
        assertEquals("перезагрузки не ждём", null, Engine.prefs.p.getString("reboot", null))
        press("Нет, не открылось"); await("Перезагрузим телефон"); press("Не хочу"); await("Телефон в порядке")
        press("Шаг назад"); await("Перезагрузим телефон"); press("Шаг назад"); await("Шаг 1 из 2"); press("Шаг назад"); await("Закроем и откроем")
        press("Шаг назад"); press("Шаг назад"); await("Что не открывается?"); press("Шаг назад"); await("Интернет есть")
        // вайфай ворон перезапустил один раз, сколько ни возвращайся
        seen = Seen(wifiOn = true, wifiConnected = true); net = { Link.NONE }
        var wifi = 0
        Engine.phone = object : Phone by fake { override fun setWifi(on: Boolean): Boolean { wifi++; return fake.setWifi(on) } }
        await("интернета нет"); press("Починить"); await("Мы сейчас дома?", 90); assertEquals(2, wifi)
        press("Да"); await("Горит красная лампочка?"); press("Шаг назад"); await("Мы сейчас дома?"); assertEquals(2, wifi)
        press("Да"); await("Горит красная лампочка?"); press("Нет, красной нет"); await("Выключим и включим")
        @Suppress("DEPRECATION") c.get().onBackPressed(); await("Горит красная лампочка?")
        Engine.home()
    }

    /** До настроек два осознанных касания, а два ответа подряд не проскакивают на следующий вопрос. */
    @Test fun gateAndDoubleTap() {
        launch(); ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        views(c.get().window.decorView).first { it.contentDescription == "Настройки" }.performClick(); idle()
        assertEquals(SettingsActivity::class.java.name, shadowOf(c.get()).nextStartedActivity.component?.className)
        // на общем экране паролей и телефонов нет, а к ним ведёт дверка
        Engine.prefs.wifiName = "Dom"; Engine.prefs.wifiPass = "Pass12345"; Engine.prefs.helperPhone = "+70000000000"
        val s = settings(SettingsActivity.Shelf.ALL).get(); shot("c0_all", s); assertTrue(texts(s).none { "Dom" in it || "Pass" in it || "+7" in it || "••" in it })
        hit(s, "Настройки помощника"); assertEquals("HELPER", shadowOf(s).nextStartedActivity.getStringExtra(SettingsActivity.SHELF))
        val h = settings(SettingsActivity.Shelf.HELPER).get(); assertTrue(texts(h).any { it == "Это для помощника" } && texts(h).none { "Dom" in it || "+7" in it }); shot("97_gate", h)
        hit(h, "Я помощник, открыть"); assertTrue(texts(h).any { "Dom" in it } && texts(h).none { "Pass12345" in it }); shot("c1_helper", h, whole = true)
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        Engine.one(); await("Что не открывается?"); Engine.answer(Act.THIRD); Engine.answer(Act.YES); await("Загрузим сайт заново")
        Thread.sleep(700); idle(); assertTrue(has("Загрузим сайт заново")); Engine.home()
    }

    /** «Уже оплатили» по ошибке: шаг назад снимает и отметку. */
    @Test fun stepBackReturnsPayment() {
        var paid = 0
        val f = object : Face {
            val say = ArrayDeque(listOf(Act.YES, Act.NO)); var t = 0L
            override fun work(pic: Pic, title: String, body: String, ms: Long) {}
            override fun ask(q: Question, done: () -> Boolean) = say.removeFirst()
            override fun consent() = Consent.YES
            override fun now() = t++
            override fun sleep(ms: Long) {}
            override fun note(s: String) {}
        }
        val b = object : Bill { override fun overdue() = "10 декабря"; override fun paid() { paid++ } }
        val q = Question(Ask.MONEY, Pic.BILL, "", "")
        fun job(t: Tape): Long { val n = t.face.now(); t.bill.overdue(); if (t.face.ask(q) { false } == Act.YES) t.bill.paid(); return n }
        val a = Tape(fake, f, b); job(a); val old = a.back()!!
        assertTrue(a.paidAfter(old.size)); assertEquals(2, old.size)
        val z = Tape(fake, f, b, old); assertEquals("прошлое не меняется", 0L, job(z)); assertEquals(1, paid)
        assertEquals("нужное уже сделано", true, runCatching { Tape(fake, f, b, old).let { it.face.now(); it.bill.overdue(); it.face.ask(q) { true } } }.exceptionOrNull() is Tape.Further)
    }

    @Test fun wordsAreClear() {
        for ((n, t) in listOf(Theme.DAY, Theme.NIGHT, Theme.WINTER, Theme.SPRING, Theme.SUMMER, Theme.FOREST).withIndex()) {
            Engine.prefs.theme = t
            val a = Robolectric.buildActivity(WordsActivity::class.java).setup(); idle()
            shot("85_${t.name}", a.get(), whole = true)
            val w = Word.entries[n]
            views(a.get().window.decorView).first { it.isClickable && it.contentDescription == w.title }.performClick(); idle()
            assertTrue(texts(a.get()).contains(w.text)); shot("86_$n", a.get())
            views(a.get().window.decorView).filterIsInstance<Button>().first { it.text == "Понятно" }.performClick(); idle()
            assertTrue(texts(a.get()).contains("Подсказки"))
            for (x in Word.entries.drop(6)) if (n == 0) { views(a.get().window.decorView).first { it.isClickable && it.contentDescription == x.title }.performClick(); idle(); shot("86_${x.ordinal}", a.get()); a.get().onBackPressed(); idle() }
        }
        assertEquals("1 минуту, 2 минуты, 11 минут, 21 секунду", listOf(count(1, "минуту", "минуты", "минут"), count(2, "минуту", "минуты", "минут"), count(11, "минуту", "минуты", "минут"), count(21, "секунду", "секунды", "секунд")).joinToString())
    }

    @Test fun recordsArePrivateAndShort() {
        Engine.prefs.helper = "Ира"; Engine.prefs.contract = "1234567"
        Engine.note("звонили Ира +7 900 123-45-67, договор 1234567, платить надо было 10 декабря")
        val r = Engine.report()
        assertTrue(r, listOf("Ира", "900", "1234567", "10 декабря").none { it in r })
        ctx.getSharedPreferences("crow", 0).edit().putString("log", """["${System.currentTimeMillis() - 31L * 86_400_000}|старое","${System.currentTimeMillis()}|новое"]""").commit()
        Engine.load(ctx)
        assertTrue(Engine.report().let { "новое" in it && "старое" !in it })
        repeat(60) { Engine.note("--- Починка. $it") }
        assertTrue(Engine.report().let { "Починка. 59" in it && "Починка. 5\n" !in it && it.lines().size == 50 })
        Engine.prefs.helper = "Друга"; Engine.load(ctx); assertEquals("", Engine.prefs.helper)
    }

    @Test fun tapOnCrowCaws() {
        launch(); Sounds.last = null
        views(c.get().window.decorView).first { it.contentDescription == "Ворон" }.performClick()
        assertEquals(Snd.CROW, Sounds.last?.first)
        assertEquals("и говорит фразу", 1, views(c.get().window.decorView).filterIsInstance<TextView>().count { it.isShown && it.text.toString() !in listOf("Вайфай выключен", "Починить", "Подсказки", "Шаг назад") && !it.text.startsWith("Один раз") })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
    }

    @Test fun updates() {
        assertTrue(Update.newer("0.2.0", "0.1.9") && Update.newer("0.1.10", "0.1.9") && !Update.newer("0.1.0", "0.1.0") && !Update.newer("test", "0.1.0"))
        val j = """{"tag_name":"v0.2.0","assets":[{"browser_download_url":"https://github.com/VladislavVest/vorontyor/releases/download/v0.2.0/a.apk"}]}"""
        assertEquals("0.2.0", Update.parse(j, "0.1.0 (тест 5)")?.version); assertNull(Update.parse(j, "0.2.0"))
        assertNull(Update.parse(j.replace("VladislavVest", "someone"), "0.1.0"))
        val u = "https://github.com/VladislavVest/vorontyor/releases/download"
        val list = """[{"tag_name":"v9.0.0","assets":[{"browser_download_url":"$u/v9.0.0/a.apk"}]},{"tag_name":"test-18","assets":[]},
            {"tag_name":"test-9","assets":[{"browser_download_url":"$u/test-9/a.apk"}]},{"tag_name":"test-17","body":"Тест\r\n## 🆕 Что нового\r\n- 🐦 **Раз** и два\r\n- Три.\r\n- Четыре\r\n## Как поставить\r\n- Пять","assets":[{"browser_download_url":"$u/test-17/a.apk","size":6400000}]}]"""
        assertEquals(Update.Fresh("тест 17", "$u/test-17/a.apk", "Раз и два.\nТри.", 7), Update.parseTests(list, 16)); assertNull(Update.parseTests(list, 17))
        // запасной путь: лента выпусков без api.github.com
        val feed = listOf("test-9", "test-20", "test-19", "v0.2.0", "v0.10.0", "v0.1.0").joinToString("") { """<entry><link rel="alternate" type="text/html" href="https://github.com/VladislavVest/vorontyor/releases/tag/$it"/></entry>""" }
        assertEquals(Update.Fresh("тест 20", "$u/test-20/vorontyor-test-20.apk"), Update.parseFeed(feed, "0.1.0 (тест 19)", 19)); assertNull(Update.parseFeed(feed, "", 20))
        assertEquals("обычная тестовых не видит", Update.Fresh("0.10.0", "$u/v0.10.0/KAR-L-0.10.0.apk"), Update.parseFeed(feed, "0.1.0", null)); assertNull(Update.parseFeed(feed, "0.10.0", null))
        // один источник висит, другой отвечает; висят все, и всё равно вовремя говорим, что не вышло
        val f = Update.Fresh("тест 20", "x"); val hang = { Thread.sleep(60_000); null }
        val t0 = System.nanoTime(); assertEquals(f, Update.race(listOf(hang, { f }), 5_000).getOrThrow()); assertTrue(Update.race(listOf(hang, hang), 700).isFailure)
        var n = 0; assertEquals("со второго раза", f, Update.race(listOf({ if (n++ == 0) throw java.io.IOException() else f }), 5_000).getOrThrow())
        assertTrue(System.nanoTime() - t0 < 4_000_000_000)
        assertNull("выпуск есть, а APK ещё собирается", Update.parse("""{"tag_name":"v0.2.0","assets":[]}""", "0.1.0"))
    }

    /** На главном только «Починить» и обновление, при любой сети. */
    @Test fun buttonsAreAlwaysThere() {
        Update.fresh = Update.Fresh("9.9.9", "https://github.com/x")
        val wifi = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true)
        for ((i, s) in listOf(Seen(), wifi, wifi.copy(vpnId = "7"), wifi.copy(wifiChecked = false), Seen(airplane = true), Seen(sim = true, mobileConnected = true, mobileChecked = true)).withIndex()) {
            seen = s; net = { Link.NONE }; launch(); assertTrue("$i: ${texts()}", has("Починить") && has("Обновить ворона") && !has("тормозит") && !has("что-то одно")); shot("93_$i"); c.pause()
        }
        seen = wifi.copy(vpnId = "7"); net = { Link.FULL }; launch(); await("VPN включён, сайты"); assertTrue(!has("Починить") && has("Что-то не так?") && has("Обновить ворона")); shot("93_vpn")
        // интернет пропал и вернулся, а экран открыт: кнопка меняется сама
        seen = Seen(); await("Вайфай выключен"); assertTrue(has("Починить") && !has("Что-то не так?")); seen = wifi.copy(vpnId = "7"); await("VPN включён, сайты"); assertTrue(!has("Починить")); fixed(); shot("93_what"); press("Всё хорошо"); await("Интернет есть"); c.pause()
        assertEquals("Проверяю интернет…", hello(seen, null).title); assertEquals("Сайты не открываются", hello(seen, false).title)
        // итог прошлой починки висит вместо главного экрана: и там кнопка появляется сразу, как только нашли
        Update.fresh = null; Engine.show(Stage.Done(Outcome(true, "Интернет работает!", "Да."), Engine.now())); launch(); assertTrue(!has("Обновить ворона")); Update.fresh = Update.Fresh("9.9.9", "https://github.com/x"); Update.onChange!!(); idle(); press("Обновить ворона"); assertTrue(has("Вышла версия 9.9.9")); press("Потом"); assertTrue(has("Интернет работает!")); Engine.prefs.updateLater = 0; c.pause()
        val s = settings(SettingsActivity.Shelf.UPDATES); shot("c2_updates", s.get())
        views(s.get().window.decorView).filterIsInstance<Button>().first { it.text == "Обновить" && it.isShown }.performClick(); launch(); assertTrue(has("Вышла версия 9.9.9"))
        Update.fresh = null
    }

    @Test fun updateIsOfferedAndExplained() {
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        Update.fresh = Update.Fresh("9.9.9", "https://github.com/x", "Запасной вайфай: в своём нет интернета, ворон перейдёт на второй.\nВ конце ворон говорит, что было сломано и что он сделал.", 6)
        launch(); await("Интернет есть"); press("Обновить ворона")
        assertTrue(has("Вышла версия 9.9.9") && has("вернись ко мне")); shot("97_update")
        press("Потом"); assertTrue(!has("Обновить ворона")); assertTrue(has("Интернет есть"))
        shadowOf(ctx.packageManager).setCanRequestPackageInstalls(true)
        Engine.prefs.updateLater = 0; c.pause().resume(); idle(); press("Обновить ворона"); assertTrue(texts().contains("Обновить")); assertTrue(!has("Сейчас интернет мобильный")); shot("98_update")
        seen = Seen(sim = true, mobileConnected = true, mobileData = true, mobileChecked = true); press("Потом"); Engine.prefs.updateLater = 0; await("Сейчас интернет мобильный"); c.pause().resume(); idle(); press("Обновить ворона"); assertTrue(has("6 мегабайт")); shot("98_update_mobile", whole = true)
        // установщик может прочитать только сам файл обновления
        Update.file(ctx).writeText("apk")
        val uri = android.net.Uri.parse("content://${ctx.packageName}.update/../../shared_prefs/crow.xml")
        assertEquals("apk", ctx.contentResolver.openInputStream(uri)!!.reader().readText())
        Update.fresh = null; Update.quiet = true
    }

    @Test fun tellsWhySilent() {
        launch()
        val a = ctx.getSystemService(android.media.AudioManager::class.java)
        a.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 5, 0); assertNull(Sounds.why())
        a.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0); assertTrue(Sounds.why()!!.contains("на нуле"))
        a.ringerMode = android.media.AudioManager.RINGER_MODE_SILENT; assertTrue(Sounds.why()!!.contains("беззвучном"))
        a.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
    }

    @Test fun crowNeverRepeatsItself() {
        launch()
        var before = 0
        repeat(40) { Sounds.play(Snd.CROW); val n = Sounds.last!!.second; assertTrue(n != before); before = n }
    }

    @Test fun talkWithoutRepeats() {
        val t = Talk.from(ctx)
        val first = List(120) { t.next() }
        assertEquals("тёплых 40 на 80 смешных, все разные", 120, first.toSet().size)
        // после обновления со старой очередью новые шутки не ждут конца старых
        ctx.getSharedPreferences("crow", 0).edit().putString("talk_fun", "0,1,2").remove("talk_fun_all").commit()
        assertTrue(List(150) { t.next() }.any { "Карл" in it }); assertTrue(ctx.assets.open("fun.txt").bufferedReader().readLines().count { "Карл" in it || "Клар" in it || "KAR-L" in it } >= 25)
        repeat(30) { assertTrue("в шляпе шутки про «Карл!»", "Карл!" in t.next(true)) }
        assertEquals(240, (first + List(120) { t.next() }).size)
    }

    @Test fun hatOnMain() {
        Engine.phone = object : Phone by fake { override fun canSwitch() = false }; Engine.prefs.theme = Theme.NIGHT
        seen = Seen(); launch(); val v = views(c.get().window.decorView).filterIsInstance<CrowView>().first { it.isShown }
        v.hatted = true; v.performClick(); idle(); assertTrue(texts(c.get()).any { "Карл!" in it }); shot("d0_hat")
    }

    @Test fun settingsShowWhatIsTyped() {
        val s = helperShelf()
        assertEquals("пусто, так и сказано", 5, texts(s.get()).count { it.endsWith("\nне вписано") }); assertTrue(texts(s.get()).none { it.contains("Показать пароли") || it.contains("ошибся") }); shot("30_settings", s.get(), whole = true)
        val e = Robolectric.buildActivity(PrepareActivity::class.java, Intent().putExtra(PrepareActivity.ONLY, "HOME")).setup(); idle()
        views(e.get().window.decorView).filterIsInstance<EditText>()[1].setText("01"); views(e.get().window.decorView).filterIsInstance<Button>().first { it.text.toString() == "Запомнить" }.performClick(); idle()
        assertEquals(1, Engine.payment.day); assertTrue(texts(e.get()).any { it.contains("Каждый месяц 1-го числа.") })
        assertTrue(shadowOf(ctx.getSystemService(android.app.AlarmManager::class.java)).nextScheduledAlarm != null)
    }

    /** Набираем по знаку, как пальцем: ерунда не вводится, ответ сразу под полем, настоящее проходит целиком. */
    @Test fun fieldsAnswerAtOnce() {
        val a = Robolectric.buildActivity(PrepareActivity::class.java, Intent().putExtra(PrepareActivity.ONLY, "HOME")).setup().also { idle() }.get()
        val (tel, day, deal) = views(a.window.decorView).filterIsInstance<EditText>()
        fun slow(e: EditText, s: String): String { e.text.clear(); for (c in s) e.append(c.toString()); idle(); return e.text.toString() }
        fun paste(e: EditText, s: String): String { e.text.clear(); e.append(s); idle(); return e.text.toString() }
        fun see(s: String) = assertTrue("$s: ${texts(a)}", texts(a).any { it == s })
        assertEquals("5", slow(day, "555555")); see("Такого числа не бывает, только от 1 до 31. Оставил 5-е."); shot("e0_day_bad", a, whole = true)
        assertEquals("1", slow(day, "1")); see("Ага! Каждый месяц 1-го числа."); shot("e1_day", a, whole = true)
        assertEquals("01", slow(day, "01")); see("Ага! Каждый месяц 1-го числа.")
        assertEquals("31", slow(day, "31")); see("Ага! Каждый месяц 31-го числа, в коротком месяце в последний день.")
        assertEquals("3", slow(day, "32")); assertEquals("0", slow(day, "00")); assertEquals("", paste(day, "555555")); see("Такого числа не бывает, только от 1 до 31.")
        for (d in 1..31) assertEquals("$d", slow(day, "$d"))
        day.text.clear(); idle(); assertTrue(texts(a).none { "числа" in it && "Ага" in it || "не бывает" in it })
        assertEquals("8 (800) 000-00-00", slow(tel, "8 (800) 000-00-00")); see("Ага, все 11 цифр на месте.")
        assertEquals("+7 900 000-00-00", paste(tel, "тел.: +7 900 000-00-00, 8 900 111-11-11")); see("Здесь нужен один номер, остальное убрал.")
        assertEquals("0611", slow(tel, "0611")); assertEquals("8", slow(tel, "8абв")); assertEquals(15, slow(tel, "9".repeat(40)).length)
        slow(tel, "89000"); see("Пока цифр: 5. Обычно их 11."); slow(tel, "9000000000"); see("Похоже, в начале не хватает 8."); slow(tel, "79000000000"); see("Поставь в начале + или замени 7 на 8.")
        assertEquals("А-12/345 №7", slow(deal, "А-12/345 №7"))
        assertEquals("чужое не режем", "Дом у моря_-é", Kind.WIFI.let("Дом у моря_-é", "", "").text); assertEquals(16, Kind.WIFI.let("я".repeat(40), "", "").text.length)
        assertEquals("Pass 12\"#", Kind.PASS.let("Pass 12\"#", "", "").text); assertEquals("", Kind.PASS.say("Pass 12\"#")); assertTrue("русские" in Kind.PASS.say("Пароль12")); assertTrue("не меньше 8" in Kind.PASS.say("1234"))
        assertEquals("", Kind.NAME.say("Ира")); assertTrue("нужно имя" in Kind.NAME.say("89000000000"))
    }

    /** Новый Android: сам ворон вайфай не трогает, кнопка открывает окно вайфая, а дальше он всё видит сам. */
    @Test fun newAndroidButtons() {
        Engine.phone = object : Phone by fake { override fun canSwitch() = false; override fun setWifi(on: Boolean): Boolean = error("вайфай трогать нельзя") }
        seen = Seen(); launch(); assertTrue(has("и я покажу, как его включить")); shot("a0_home")
        assertTrue(!Setup.items().contains(Setup.Item.WIFI))
        press("Починить"); await("Включи вайфай"); c.get().demo!!.frozen = .75f; shot("a1_on")
        press("Открыть вайфай"); assertEquals(android.provider.Settings.Panel.ACTION_WIFI, shadowOf(c.get()).nextStartedActivity.action)
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); net = { Link.FULL }
        await("Готово! Интернет работает", 30); assertTrue(has("Мы его включили"))
        for ((i, t) in listOf(Theme.DAY, Theme.NIGHT, Theme.WINTER, Theme.FOREST).withIndex()) {
            Engine.prefs.theme = t; launch(); val again = i % 2 == 0
            Engine.show(Stage.Asking(QUESTIONS[if (again) Ask.WIFI_AGAIN else Ask.WIFI_OFF]!!, Engine.now())); idle()
            c.get().demo!!.frozen = listOf(.36f, .5f, .55f, .7f)[i]; shot("a${i + 2}_${if (again) "again" else "off"}")
        }
    }

    /** С каждого экрана за шестерёнкой есть чем закончить: «Готово» внизу, видно без прокрутки и при крупном шрифте. */
    @Test fun everySettingsScreenHasDone() {
        val p = Engine.prefs
        fun check(n: String, a: Activity, word: String = "Готово") {
            idle(); shot("e_$n", a)
            val b = views(a.window.decorView).filterIsInstance<Button>().filter { it.isShown && it.text.toString() == word }
            assertEquals("$n: «$word»", 1, b.size)
            var up = b[0].parent; while (up is View) { assertTrue("$n: «$word» уезжает с прокруткой", up !is android.widget.ScrollView); up = up.parent }
            val at = IntArray(2).also(b[0]::getLocationInWindow); assertTrue("$n: «$word» за краем", at[1] > 0 && at[1] + b[0].height <= a.window.decorView.height)
            b[0].performClick(); assertTrue("$n: закрылось", a.isFinishing)
        }
        for (big in listOf(1f, 1.3f, 2f)) {
            org.robolectric.RuntimeEnvironment.setFontScale(big)
            p.self = false
            check("helper_$big", helperShelf().get())
            for (s in listOf(SettingsActivity.Shelf.ALL, SettingsActivity.Shelf.LOOK, SettingsActivity.Shelf.UPDATES)) check("${s}_$big", settings(s).get())
            for (c in listOf(SoundsActivity::class.java, WifiActivity::class.java, AboutActivity::class.java, WordsActivity::class.java)) check("${c.simpleName}_$big", Robolectric.buildActivity(c).setup().get())
        }
        org.robolectric.RuntimeEnvironment.setFontScale(1f)
    }

    /** В настройках одна кнопка «О программе», а весь рассказ на своём экране. «Поддержать автора» видно в любой теме. */
    @Test fun aboutHasItsOwnScreen() {
        for (t in Theme.entries) for (plain in listOf(false, true)) {
            Engine.prefs.theme = t; Engine.prefs.plain = plain
            val s = Robolectric.buildActivity(SettingsActivity::class.java).setup(); idle()
            val all = views(s.get().window.decorView)
            assertTrue(all.filterIsInstance<TextView>().none { it.text.contains("Что умеет") })
            val sc = all.filterIsInstance<android.widget.ScrollView>().first(); sc.scrollTo(0, 99_999); idle(); shot("b0_${t.name}_$plain", s.get())
            all.filterIsInstance<Button>().first { it.text == "Поддержать автора" }.performClick(); assertEquals("https://boosty.to/vestimo/donate", shadowOf(s.get()).nextStartedActivity.dataString)
            all.filterIsInstance<Button>().first { it.text == "О программе" }.performClick(); assertEquals(AboutActivity::class.java.name, shadowOf(s.get()).nextStartedActivity.component?.className)
            val a = Robolectric.buildActivity(AboutActivity::class.java).setup(); idle()
            assertTrue(texts(a.get()).any { it.contains("Что умеет") } && texts(a.get()).any { it.contains("далёк от айти") } && texts(a.get()).any { it.contains("Vestimo Studio") }); shot("b1_${t.name}_$plain", a.get()); a.pause(); s.pause()
        }
    }

    /** Режим полёта в настройке: просим выключить и сами продолжаем; а если вайфай работает, не просим. */
    @Test fun setupInAirplane() {
        seen = Seen(airplane = true, wifiOn = true, wifiConnected = true, wifiChecked = true)
        val a = Robolectric.buildActivity(PrepareActivity::class.java, Intent().putExtra(PrepareActivity.ONLY, "WIFI")).setup(); idle()
        fun see(t: String) { val end = System.currentTimeMillis() + 9_000; while (texts(a.get()).none { it.contains(t) } && System.currentTimeMillis() < end) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); Thread.sleep(20); idle() }; assertTrue("$t: ${texts(a.get())}", texts(a.get()).any { it.contains(t) }) }
        fun tap(t: String) { views(a.get().window.decorView).filterIsInstance<Button>().first { it.text.startsWith(t) }.performClick(); idle() }
        tap("Проверить вайфай"); see("ничего не выключай"); assertTrue(seen.wifiOn)
        seen = Seen(airplane = true); tap("Проверить вайфай"); see("Включён режим полёта"); shot("99_plane", a.get(), whole = true)
        tap("Шаг назад"); assertTrue(!a.get().isFinishing); tap("Проверить вайфай"); see("Включён режим полёта")
        while (shadowOf(a.get()).nextStartedActivity != null) Unit
        tap("Открыть настройки"); assertEquals(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS, shadowOf(a.get()).nextStartedActivity.action)
        a.pause(); seen = Seen(wifiOn = true); a.resume(); see("Готово: вайфай я включаю сам"); assertTrue(seen.wifiOn); a.pause()
    }

    /** В настройке только название и пароль. Не дал телефон сохранить сеть, молчим, и никаких «забудь» и «открой разрешения». */
    @Test fun wifiSetupIsSilent() {
        for ((i, name) in listOf("PASS", "SPARE").withIndex()) for (ours in listOf(false, true, null)) for (s in listOf(Seen(), Seen(wifiOn = true), Seen(wifiOn = true, wifiConnected = true))) {
            if (ours == true && !s.wifiConnected) continue
            seen = s; own = ours; joined = null; Engine.prefs.wifiName = "Dom"; Engine.prefs.wifiPass = "Pass12345"; Engine.prefs.spareName = "Dva"; Engine.prefs.sparePass = "Word12345"
            val a = Robolectric.buildActivity(PrepareActivity::class.java, Intent().putExtra(PrepareActivity.ONLY, name)).setup(); idle()
            fun see(t: String) { val end = System.currentTimeMillis() + 9_000; while (texts(a.get()).none { it.contains(t) } && System.currentTimeMillis() < end) { ShadowSystemClock.advanceBy(Duration.ofMillis(300)); Thread.sleep(20); idle() }; assertTrue("$t: ${texts(a.get())}", texts(a.get()).any { it.contains(t) }) }
            fun tap(t: String) { views(a.get().window.decorView).filterIsInstance<Button>().first { it.text.startsWith(t) }.performClick(); idle() }
            tap("Запомнить"); see("Готово: запомнил"); assertTrue(texts(a.get()).none { it.contains("Забы") || it.contains("азреш") })
            assertEquals("после запасной возвращаемся на домашнюю", if (i == 1 && ours == true) false else null, joined); shot("99_kept$i", a.get(), whole = true)
            if (ours == true) { reaches = false; seen = Seen(wifiOn = true); tap("Запомнить"); see("подключиться не вышло"); reaches = true }
            a.pause()
        }
    }

    /** Одна кнопка «Подключить»: окно «Сохранить сеть?» с паролем, а сеть уже есть, тогда сразу список и скопированный пароль. */
    @Test @Config(sdk = [33]) fun connectButton() {
        Engine.prefs.wifiName = "Dom"; Engine.prefs.wifiPass = "Pass12345"; Engine.prefs.spareName = "Dva"; Engine.prefs.sparePass = "Word12345"
        for (ask in listOf(Ask.SAVE_WIFI, Ask.SAVE_SPARE)) {
            Engine.show(Stage.Asking(QUESTIONS[ask]!!, Engine.now())); launch(); shot("99_$ask", whole = true)
            while (shadowOf(c.get()).nextStartedActivity != null) Unit
            press("Подключить"); val go = shadowOf(c.get()).nextStartedActivityForResult.intent
            assertEquals(android.provider.Settings.ACTION_WIFI_ADD_NETWORKS, go.action); assertEquals(1, go.getParcelableArrayListExtra<android.os.Parcelable>(android.provider.Settings.EXTRA_WIFI_NETWORK_LIST)!!.size)
            while (shadowOf(c.get()).nextStartedActivity != null) Unit
            shadowOf(c.get()).receiveResult(go, Activity.RESULT_OK, Intent().putIntegerArrayListExtra(android.provider.Settings.EXTRA_WIFI_NETWORK_RESULT_LIST, arrayListOf(2)))
            assertEquals(android.provider.Settings.ACTION_WIFI_SETTINGS, shadowOf(c.get()).nextStartedActivity.action)
            assertEquals(if (ask == Ask.SAVE_WIFI) "Pass12345" else "Word12345", ctx.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString())
        }
        Engine.home()
    }

    /** «Мой вайфай»: сигнал меняется на ходу, без вайфая говорим честно, сетей и паролей тут нет. */
    @Test fun myWifi() {
        fun wait1() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        seen = Seen(wifiOn = true, wifiConnected = true, wifiChecked = true); dbm = -52
        val a = Robolectric.buildActivity(WifiActivity::class.java).setup(); wait1()
        fun see(t: String) = assertTrue("$t: ${texts(a.get())}", texts(a.get()).any { it.contains(t) })
        Engine.prefs.wifiName = "Dom"; see("Сигнал сильный"); assertTrue(texts(a.get()).none { "Dom" in it || "арол" in it })
        dbm = -78; wait1(); see("Сигнал слабый"); see("-78 дБм"); dbm = -88; wait1(); see("еле ловит"); dbm = null; wait1(); see("телефон не сказал")
        dbm = -65; wait1(); see("Сигнал хороший"); shot("98_wifi", a.get(), whole = true)
        seen = Seen(wifiOn = true); wait1(); see("Телефон не на вайфае"); shot("98_nowifi", a.get(), whole = true)
        assertEquals(listOf(4, 4, 3, 3, 2, 2, 1), listOf(-30, -60, -61, -70, -71, -80, -81).map { Signal.of(it).bars })
    }

    /** Ссылка для мамы: помощник вписал, отправил, у мамы заполнилось ровно то же. */
    @Test fun linkForMum() {
        Engine.prefs.wifiName = "Svoya"; Engine.prefs.wifiPass = "MyOwn12345"
        val a = Robolectric.buildActivity(SendActivity::class.java).setup().also { idle() }.get()
        fun put(vararg t: String) = views(a.window.decorView).filterIsInstance<EditText>().forEachIndexed { i, e -> e.setText(t.getOrElse(i) { "" }) }
        assertTrue("своё за мамино не выдаём", views(a.window.decorView).filterIsInstance<EditText>().all { it.text.isEmpty() })
        hit(a, "Сделать ссылку"); assertTrue(texts(a).any { "хоть что-нибудь" in it })
        put("Ира", "+70000000000", "", "Pass12345"); hit(a, "Сделать ссылку"); assertTrue(texts(a).any { "названия вайфая нет" in it } && texts(a).any { it == "Pass12345" })
        put("Ира", "+70000000000", "Дом у моря_-é", "Pass 12345\"#", "Dva", "Word12345", "88000000000", "5", "A-12"); shot("c3_send", a, whole = true)
        hit(a, "Сделать ссылку"); assertTrue(texts(a).any { "только маме" in it }); shot("c4_ready", a)
        hit(a, "Отправить")
        @Suppress("DEPRECATION") val msg = shadowOf(a).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!!
        val url = msg.substringAfter("https").let { "https$it" }
        assertTrue(url, url.startsWith(BuildConfig.LINK + "#1") && url.matches(Regex("[\\x21-\\x7e]+")) && url.last() == 'e' && "Pass" !in url)
        assertEquals("свои настройки целы", "Svoya", Engine.prefs.wifiName)

        // у мамы пусто
        clean(); Engine.prefs.setupDone = false
        fun mum(u: String) = Robolectric.buildActivity(GetActivity::class.java, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u))).setup().also { idle() }.get()
        val m = mum(url); assertTrue(texts(m).none { "Pass 12345" in it } && texts(m).any { it == "Ира, +70000000000" }); shot("c5_get", m, whole = true)
        assertEquals("без «Да» ничего не меняем", Gift(), Gift.mine())
        hit(m, "Да, заполнить"); assertTrue(texts(m).contains("Готово!")); shot("c6_done", m)
        assertEquals(Gift("Ира", "+70000000000", "Дом у моря_-é", "Pass 12345\"#", "Dva", "Word12345", "88000000000", "A-12", 5), Gift.mine()); assertTrue(Engine.prefs.setupDone)
        assertTrue(texts(mum(url)).contains("Всё уже вписано"))
        // кнопка на странице приходит другим адресом, а вставляют и целое сообщение
        val data = url.substringAfter("#"); assertTrue(texts(mum("voron://fill/$data")).contains("Всё уже вписано")); assertEquals(Gift.mine(), Gift.read(msg))
        for (x in listOf(url.dropLast(1), url.dropLast(20), BuildConfig.LINK, "voron://fill/1AAAAAAAAAAAAe")) assertTrue(x, texts(mum(x)).contains("Ссылка не прочиталась"))
    }

    /** Уже вписано другое: показываем, что было и что станет; «Оставить» не трогает вписанное, но заполняет пустое. */
    @Test fun linkDoesNotOverwriteSilently() {
        fun before() { clean(); Engine.prefs.wifiName = "Dom"; Engine.prefs.wifiPass = "Old123456"; Engine.prefs.helper = "Ира"; Engine.prefs.helperPhone = "+71111111111" }
        val url = Gift(helper = "Ира", helperPhone = "+72222222222", wifi = "Dom", wifiPass = "New123456", contract = "77").link()
        fun open() = Robolectric.buildActivity(GetActivity::class.java, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))).setup().also { idle() }.get()
        before(); val a = open(); shot("c7_clash", a, whole = true)
        assertTrue(texts(a).any { it == "Сейчас: Ира, +71111111111" } && texts(a).any { it == "Станет: Ира, +72222222222" } && texts(a).any { "другой пароль" in it } && texts(a).none { "Old123456" in it || "New123456" in it })
        hit(a, "Оставить как есть"); assertEquals(Gift("Ира", "+71111111111", "Dom", "Old123456", contract = "77"), Gift.mine())
        before(); hit(open(), "Заменить"); assertEquals(Gift("Ира", "+72222222222", "Dom", "New123456", contract = "77"), Gift.mine())
        // чужое в телефон не пропускаем
        assertEquals(Gift(helper = "x", helperPhone = "123"), Gift.parse("""{"h":"x\n","hp":"tel:123;ext","d":99,"i":"*#"}"""))
    }

    /** «Без картинки» сразу меняет вид, а на главном экране фон простой. */
    @Test fun plainBackground() {
        fun drift(a: Activity) = views(a.window.decorView).count { it is Drift }
        for (t in Theme.entries) {
            Engine.prefs.theme = t; Engine.prefs.plain = false
            // прозрачность не в счёт: без картинки просвечивать нечему
            fun tints() = Look.of(ctx, t).let { l -> listOf(l.ink, l.card, l.quiet, l.main).map { it or 0xFF000000.toInt() } to l.dark }
            val ink = tints()
            val a = settings(SettingsActivity.Shelf.LOOK); assertEquals(1, drift(a.get()))
            shot("87_${t.name}", a.get(), whole = true)
            views(a.get().window.decorView).filterIsInstance<android.widget.CheckBox>().single().performClick(); idle()
            assertTrue(Engine.prefs.plain); assertEquals(0, drift(a.get())); assertEquals("цвета темы на месте", ink, tints()); assertEquals(t, Engine.prefs.theme); shot("88_${t.name}", a.get(), whole = true)
            Engine.show(Stage.Home(Engine.now())); launch(); assertEquals(0, drift(c.get()))
        }
        Engine.prefs.plain = false; c.pause().resume(); idle(); assertEquals("вернулись из настроек", 1, drift(c.get()))
    }

    /** Все гости дневной и ночной темы выглядывают и прячутся. */
    @Test fun guestsComeOut() {
        for ((t, spots) in listOf(Theme.DAY to Spot.DAY, Theme.NIGHT to Spot.NIGHT, Theme.WINTER to Spot.WINTER, Theme.SPRING to Spot.SPRING, Theme.SUMMER to Spot.SUMMER, Theme.FOREST to Spot.FOREST)) {
            Engine.prefs.theme = t; Engine.show(Stage.Home(Engine.now())); launch()
            val d = views(c.get().window.decorView).filterIsInstance<Drift>().first()
            val m = ((d.parent as android.view.ViewGroup).getChildAt(0) as android.widget.ImageView).imageMatrix
            for (s in spots) {
                val o = floatArrayOf(s.midX, (s.top + s.base) / 2); m.mapPoints(o)
                val from = 5f + 10 * (s.guest?.ordinal ?: 40) + s.midX / 500
                d.frozen = from; assertTrue("$t ${s.guest}", d.tap(o[0], o[1]))
                if (System.getenv("SHOTS") != null) for (f in listOf(.35f, 1f, 1.9f, 2.8f)) {
                    d.frozen = from + f
                    val b = android.graphics.Bitmap.createBitmap(d.width, d.height, android.graphics.Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(b)
                    (d.parent as android.view.ViewGroup).getChildAt(0).draw(cv); d.draw(cv)
                    val p = floatArrayOf(s.midX, (s.top + s.base) / 2 + if (s.guest == Spot.Guest.CATERPILLAR) 150 else 0); m.mapPoints(p)
                    val w = 340; val x = (p[0].toInt() - w / 2).coerceIn(0, b.width - w); val y = (p[1].toInt() - w / 2).coerceIn(0, b.height - w)
                    java.io.File(System.getenv("SHOTS"), "guest_${t.name}_${s.guest}_${s.midX.toInt()}_$f.png").outputStream().use { android.graphics.Bitmap.createBitmap(b, x, y, w, w).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
    }

    @Test fun pictures() {
        for ((i, t) in listOf(Theme.DAY, Theme.NIGHT, Theme.WINTER, Theme.FOREST, Theme.SPRING, Theme.SUMMER).withIndex()) {
            Engine.prefs.theme = t
            Engine.show(Stage.Home(Engine.now()))
            launch()
            views(c.get().window.decorView).filterIsInstance<Drift>().forEach { it.frozen = 5f }
            shot("0${i}_home")
            Engine.show(Stage.Asking(Question(Ask.WIFI_ON, Pic.SHADE_WIFI, "Включи вайфай", "Телефон не даёт мне самому. Проведи пальцем с самого верха экрана вниз и нажми на значок вайфая.", no = "Не получается", open = "Открыть вайфай" to Open.WIFI), Engine.now()))
            c.get().demo!!.frozen = listOf(.3f, .45f, .75f, .62f, .3f, .75f)[i]
            shot("1${i}_shade")
        }
        Engine.prefs.theme = Theme.DAY
        launch()
        Engine.show(Stage.Asking(Question(Ask.RED_LAMP, Pic.LAMP, "Горит красная лампочка?", "Посмотри на коробочку с рожками. И на вторую коробочку с лампочками, если она есть.", yes = "Да, красная", no = "Нет", third = "Вообще ничего не горит"), Engine.now()))
        shot("21_lamp")
        for ((n, p) in listOf(Pic.BOX, Pic.LIGHT, Pic.CABLE, Pic.PLUG, Pic.UNPLUG, Pic.BILL).withIndex()) {
            Engine.prefs.theme = Theme.entries[1 + n % 4]; Engine.prefs.plain = n > 3
            launch()
            Engine.show(Stage.Asking(Question(Ask.ROUTER, p, "Выключим и включим", "Выдерни из розетки коробочку с рожками. И вторую, с лампочками, если она есть. Сосчитай до десяти. Включи сначала ту, что с лампочками, потом с рожками.", yes = "Готово", no = "Не могу"), Engine.now()))
            shot("4$n")
        }
        Engine.prefs.theme = Theme.DAY; launch()
        Engine.show(Stage.Work(Pic.WAIT, "Коробочка просыпается…", "Это до трёх минут. Можно пока попить чаю.", Engine.now() + 131_000, Engine.now() - 49_000))
        shot("22_wait")
        Engine.show(Stage.Home(Engine.now())); idle()
        views(c.get().window.decorView).first { it.contentDescription == "Ворон" }.performClick()
        shot("23_talk")
    }
}
