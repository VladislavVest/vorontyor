package com.vladislavvest.netcrow

import android.content.Context

/** Что ворон говорит, если на него нажать: две смешные, одна тёплая. Повторов нет, пока не кончится весь список. */
class Talk(private val prefs: android.content.SharedPreferences, private val lists: Map<String, List<String>>) {
    /** hatted = ворон в шляпе Карла: тогда и шутки про «…, Карл!». */
    fun next(hatted: Boolean = false): String {
        if (hatted) return take("carl")
        val n = prefs.getInt("talk_n", 0)
        prefs.edit().putInt("talk_n", (n + 1) % 3).apply()
        return take(if (n % 3 == 2) "warm" else "fun")
    }

    /** Ответ на «Спасибо». helped = ворон правда что-то сделал, иначе заслугу себе не берём. */
    fun welcome(helped: Boolean) = take(if (helped) "helped" else "glad")

    private fun take(kind: String): String {
        val all = lists.getValue(kind)
        val key = "talk_$kind"
        var left = prefs.getString(key, "")!!.split(",").mapNotNull { it.toIntOrNull() }.filter { it in all.indices }
        // в новой версии фраз прибавилось: перемешиваем заново, иначе новые ждали бы, пока не кончатся старые
        if (left.isEmpty() || prefs.getInt("${key}_all", 80) != all.size && kind == "fun") {
            val last = prefs.getInt("${key}_last", -1)
            left = all.indices.shuffled()
            if (left.first() == last && left.size > 1) left = left.drop(1) + last
        }
        val i = left.first()
        prefs.edit().putString(key, left.drop(1).joinToString(",")).putInt("${key}_last", i).putInt("${key}_all", all.size).apply()
        return all[i]
    }

    companion object {
        private val HELPED = listOf(
            "Рад, что помог!", "Обращайся! Чинить интернет моё любимое дело", "Всегда пожалуйста! Мы отлично справились вместе", "Кар! Это лучшее слово за день",
            "Не за что! Зови, если что", "Рад стараться! Пойду почищу каску", "Приятно быть полезным вороном", "Пожалуйста! Ты тоже молодец",
        )
        private val GLAD = listOf("Рад помочь!", "Пожалуйста! Я рядом, если что", "Всегда пожалуйста! Заглядывай", "Кар! Приятно слышать", "Не за что! Хорошего дня")

        fun from(ctx: Context) = Talk(
            ctx.getSharedPreferences("crow", Context.MODE_PRIVATE),
            listOf("fun", "warm").associateWith { k -> ctx.assets.open("$k.txt").bufferedReader().readLines().filter { it.isNotBlank() } }.let { it + ("carl" to it.getValue("fun").filter { s -> "Карл!" in s }) + ("helped" to HELPED) + ("glad" to GLAD) },
        )
    }
}

/** О чём ворон просит после «Спасибо»: в первый раз и потом в каждый четвёртый, по очереди. Человек уже сделал, больше не просим. */
enum class Thanks {
    REVIEW, FRIEND;

    fun done(p: android.content.SharedPreferences) = p.edit().putBoolean("thanks_$name", true).apply()

    companion object {
        fun next(p: android.content.SharedPreferences): Thanks? {
            val n = p.getInt("thanks", 0)
            p.edit().putInt("thanks", n + 1).apply()
            if (n % 4 != 0) return null
            val left = entries.filter { !p.getBoolean("thanks_${it.name}", false) }
            return if (left.isEmpty()) null else left[n / 4 % left.size]
        }
    }
}
