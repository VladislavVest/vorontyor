package com.vladislavvest.netcrow

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import java.util.Locale

/** «Прочитать вслух» голосом самого телефона, без интернета. Нет русского голоса, нет и кнопки. */
@SuppressLint("StaticFieldLeak") // хранит только applicationContext
object Reader {
    private lateinit var ctx: Context
    private var tts: TextToSpeech? = null
    private val ui = Handler(Looper.getMainLooper())
    /** Есть ли русский голос. null = ещё не знаем. */
    var ready: Boolean? = null
        internal set
    var reading = false
        private set
    /** Голос нашёлся, начал или кончил читать: экран меняет надпись на кнопке. */
    var onChange: (() -> Unit)? = null
    /** Что прочитали последним, для тестов. */
    internal var last = ""

    /** again: голос могли поставить только что, спросить заново. */
    fun init(c: Context, again: Boolean = false) {
        ctx = c.applicationContext
        if (tts != null && !again) return
        stop()
        tts?.shutdown()
        tts = try {
            TextToSpeech(ctx) { status -> ui.post { found(status == TextToSpeech.SUCCESS) } }
        } catch (_: Exception) { ready = false; null }
    }

    private fun found(ok: Boolean) {
        val t = tts
        ready = try {
            ok && t != null && t.setLanguage(Locale("ru", "RU")) >= TextToSpeech.LANG_AVAILABLE && offline(t)
        } catch (_: Exception) { false }
        if (ready == true) {
            t!!.setSpeechRate(.85f)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) = end(id)
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = end(id)
            })
        }
        onChange?.invoke()
    }

    /** Голос, которому нужен интернет, как раз когда интернета нет, промолчит. */
    private fun offline(t: TextToSpeech): Boolean {
        fun bad(v: android.speech.tts.Voice) = v.isNetworkConnectionRequired || TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in v.features.orEmpty()
        val now = t.voice ?: return true
        if (!bad(now)) return true
        val v = t.voices.orEmpty().firstOrNull { it.locale.language == "ru" && !bad(it) } ?: return false
        return t.setVoice(v) == TextToSpeech.SUCCESS
    }

    private var turn = 0

    private fun end(id: String?) { ui.post { if (id == "$turn") { reading = false; onChange?.invoke() } } }

    /** asked = человек сам коснулся кнопки: тогда говорим и про выключенную громкость. */
    fun read(text: String, asked: Boolean = true) {
        last = words(text)
        if (asked && ctx.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
            Toast.makeText(ctx, "Прибавь громкость кнопкой сбоку, и меня станет слышно", Toast.LENGTH_LONG).show()
        turn++
        reading = tts?.speak(last, TextToSpeech.QUEUE_FLUSH, null, "$turn") == TextToSpeech.SUCCESS
        onChange?.invoke()
    }

    fun stop() {
        if (!reading) return
        turn++
        reading = false
        try { tts?.stop() } catch (_: Exception) { }
        onChange?.invoke()
    }

    /** Знаки и латиница, которые голос прочитал бы странно. */
    internal fun words(s: String): String {
        var t = s
        for ((a, b) in listOf("VPN" to "ви пи эн", "Wi-Fi" to "вай фай", "SSID" to "эс эс ай ди", "DNS" to "ди эн эс", "Password" to "пассворд", "Key" to "кей", "СМС" to "эс эм эс", "«" to "", "»" to "", "…" to ".")) t = t.replace(a, b)
        val nth = listOf("Первое", "Второе", "Третье", "Четвёртое", "Пятое")
        t = t.replace(Regex("(?m)^([1-5])\\. ")) { nth[it.groupValues[1].toInt() - 1] + ". " }
        // конец строки без точки: голосу нужна пауза
        return t.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ") { if (it.last() in ".!?:,") it else "$it." }
    }
}
