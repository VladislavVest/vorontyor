package com.vladislavvest.netcrow

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime
import java.time.ZoneId

/** Уведомления о починке. Разрешения здесь не просим: окно с вопросом посреди починки только напугает, его дают в «Подготовить телефон». */
object Notes {
    private const val CHANNEL = "crow"
    const val DONE = 2
    const val BACK = 3

    fun done(c: Context) = show(c, DONE, "Готово, интернет есть", "Один раз коротко коснись, и я расскажу, что было.")

    fun back(c: Context) = show(c, BACK, "Проверить, заработал ли твой вайфай?", "Один раз коротко коснись, и я всё сделаю.")

    fun clear(c: Context) = c.getSystemService(NotificationManager::class.java).run { cancel(DONE); cancel(BACK) }

    private fun show(c: Context, id: Int, title: String, text: String) {
        val m = c.getSystemService(NotificationManager::class.java)
        if (!m.areNotificationsEnabled()) return
        m.createNotificationChannel(NotificationChannel(CHANNEL, "Что починил ворон", NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        m.notify(
            id, Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text)
                .setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build(),
        )
    }
}

/** Мы на запасном вайфае: раз в день, не ночью, спрашиваем, не проверить ли свой. Сами без спроса не переключаем. */
class BackHome : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val p = Prefs(c)
        if (i.action == ASK && p.askMain > 0 && System.currentTimeMillis() >= p.askMain) {
            // ушли из дома или вайфай выключен: сейчас проверять нечего
            if (RealPhone(c).look().wifiConnected) { Notes.back(c); p.p.edit().putLong(TOLD, System.currentTimeMillis()).apply() }
        }
        schedule(c)
    }

    companion object {
        private const val ASK = "com.vladislavvest.netcrow.BACK"
        private const val TOLD = "told_main"

        /** Не раньше 10 утра и не позже 9 вечера. */
        fun quiet(t: LocalDateTime): LocalDateTime = when {
            t.hour < 10 -> t.toLocalDate().atTime(10, 0)
            t.hour >= 21 -> t.toLocalDate().plusDays(1).atTime(10, 0)
            else -> t
        }

        fun next(now: LocalDateTime, first: Boolean): LocalDateTime = quiet(if (first) now.plusHours(3) else now.plusDays(1))
        private fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun soon() = ms(next(LocalDateTime.now(), true))
        fun tomorrow() = ms(next(LocalDateTime.now(), false))

        fun schedule(c: Context) {
            val am = c.getSystemService(AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(c, 0, Intent(c, BackHome::class.java).setAction(ASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val p = Prefs(c)
            if (p.askMain == 0L) return am.cancel(pi)
            val now = System.currentTimeMillis()
            // сегодня уже напомнили, а ответа нет: следующий раз завтра; не вышло из-за вайфая: ещё раз через три часа
            val at = when {
                p.askMain > now -> p.askMain
                now - p.p.getLong(TOLD, 0) < 20 * 3_600_000L -> tomorrow()
                else -> soon()
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }
}
