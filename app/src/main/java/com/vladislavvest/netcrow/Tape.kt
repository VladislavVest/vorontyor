package com.vladislavvest.netcrow

/**
 * Запись одной починки: что ответили телефон, часы и человек. Ради «Шаг назад»: Doctor проходит тот же путь заново по записи,
 * мгновенно и ничего не трогая в телефоне, а на нужном вопросе останавливается и снова ждёт человека.
 * Поэтому отменяются и ответ, и всё, что ворон из него запомнил.
 */
class Tape(private val realPhone: Phone, private val realFace: Face, private val realBill: Bill, old: List<Any?> = emptyList()) {
    private class Said(val act: Act)

    /** Спросить снова нечего: нужное уже сделано. Тогда отступаем ещё на вопрос. */
    class Further : RuntimeException()

    private val log = ArrayList(old)
    private var at = 0
    private var replay = old.isNotEmpty()
    /** Вопрос, к которому вернулись, а не заданный впервые. */
    var returned = replay
        private set
    private var asking = false
    private var reboot: Pair<String, Boolean>? = null
    /** Где в записи «Уже оплатили»: при возврате раньше этого места отметку снимаем. */
    private var paidAt = -1

    @Synchronized private fun <T> take(f: () -> T): T {
        if (asking) return f()
        @Suppress("UNCHECKED_CAST")
        if (at < log.size) return log[at++] as T
        return f().also { log += it; at++ }
    }

    /** Запись до последнего ответа человека, без него самого. null = возвращаться некуда. */
    @Synchronized fun back(): List<Any?>? = log.indexOfLast { it is Said && it.act != Act.AUTO }.let { if (it < 0) null else log.take(it) }

    @Synchronized fun paidAfter(n: Int) = paidAt >= n

    val phone = object : Phone {
        override fun look() = take { realPhone.look() }
        override fun setWifi(on: Boolean) = take { realPhone.setWifi(on) }
        override fun canSwitch() = take { realPhone.canSwitch() }
        override fun homeWifi(spare: Boolean) = take { realPhone.homeWifi(spare) }
        override fun join(spare: Boolean) = take { realPhone.join(spare) }
        override fun which() = take { realPhone.which() }
        override fun signal() = take { realPhone.signal() }
        override fun canSave() = take { realPhone.canSave() }
        override fun sites() = take { realPhone.sites() }
        override fun wifiAlive() = take { realPhone.wifiAlive() }
        override fun speed() = take { realPhone.speed() }
        override fun findClock() = take { realPhone.findClock() }
        override fun clockWrong() = take { realPhone.clockWrong() }
        override fun today() = take { realPhone.today() }
        override fun router() = take { realPhone.router() }
        override fun ownVpn() = take { realPhone.ownVpn() }
    }

    val face = object : Face {
        override fun work(pic: Pic, title: String, body: String, ms: Long) { if (!replay) realFace.work(pic, title, body, ms) }
        override fun now() = take { realFace.now() }
        override fun sleep(ms: Long) { if (!replay) realFace.sleep(ms) }
        override fun note(s: String) { if (!replay) realFace.note(s) }
        override fun consent() = take { realFace.consent() }
        override fun beforeReboot(what: String, vpnOff: Boolean) { if (replay) reboot = what to vpnOff else realFace.beforeReboot(what, vpnOff) }

        override fun ask(q: Question, done: () -> Boolean): Act {
            if (at < log.size) return (log[at++] as Said).act
            asking = true
            try {
                if (replay) {
                    if (done()) throw Further()
                    replay = false
                    reboot?.let { realFace.beforeReboot(it.first, it.second) }
                }
                val a = realFace.ask(q, done)
                synchronized(this@Tape) { log += Said(a); at++ }
                returned = false
                return a
            } finally { asking = false }
        }
    }

    val bill = object : Bill {
        override fun overdue() = take { realBill.overdue() }
        override fun paid() { if (!replay) { paidAt = log.size; realBill.paid() } }
    }
}
