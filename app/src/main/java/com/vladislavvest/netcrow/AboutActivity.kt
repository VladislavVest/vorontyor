package com.vladislavvest.netcrow

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout

/** «О программе»: из настроек сюда ведёт одна кнопка. */
class AboutActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Engine.start(this)
        Sounds.init(this)
        val look = Look.of(this, Engine.prefs.theme)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(look.card, 20)
            setPadding(dp(16), dp(16), dp(16), dp(18))
            addView(label(look, 24f, true).apply { text = "О программе" })
            val v = packageManager.getPackageInfo(packageName, 0).versionName
            addView(label(look, 19f).apply { text = "${getString(R.string.app_name)} $v\nVestimo Studio" }, full(4))
            fun part(s: String, bold: Boolean = false, top: Int = 6) = addView(label(look, 18f, bold).apply { text = s; gravity = Gravity.START }, full(top))
            part("${getString(R.string.app_name)} помогает, когда пропал интернет. Он для тех, кто далёк от айти и не хочет разбираться в настройках.\n\nКнопка одна: ворон сам ищет причину и чинит, что может, а остальное показывает по шагам.", top = 12)
            part("Что умеет", true, 14)
            for (s in listOf(
                "замечает, что вайфай выключен, и помогает его включить", "помогает вернуться на твой вайфай или перейти на запасной", if (Mode.auto) "сам выключает VPN, если он сломался, и говорит об этом" else "выключает VPN, если дело в нём, но сначала спрашивает",
                "помогает перезагрузить роутер и подсказывает, что сказать провайдеру", "проверяет, не тормозит ли интернет, и ищет почему", "разбирается, когда не открывается один сайт или программа",
                "показывает, где дома вайфай ловит лучше", "готовит сообщение тому, кто поможет, а отправляешь его ты", "напоминает про оплату интернета", "заполняет настройки по ссылке, которую пришлёт помощник",
            )) part("•  $s")
            part("Бесплатно и без рекламы. Всё, что ты вписал, хранится только в телефоне.", top = 14)
            addView(label(look, 14f).apply { text = Engine.phone!!.why(); gravity = Gravity.START; alpha = .7f }, full(10))
        }
        val col = LinearLayout(this).apply {
            setPadding(dp(16), dp(16), dp(16), dp(28))
            addView(card, full(0))
        }
        page(look, col, backBar(look) { finish() }, done(look))
    }
}
