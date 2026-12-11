package com.example.chess

import android.content.Context
import java.util.TimeZone
import kotlin.random.Random

class Goal(val id: String, val title: String, val key: String, val target: Int, val reward: Int)

/** Монеты, рейтинг, статистика, задания и достижения */
class Profile(context: Context) {
    val p = context.getSharedPreferences("profile", Context.MODE_PRIVATE)
    fun get(key: String, default: Int = 0) = p.getInt(key, default)
    fun set(key: String, value: Int) = p.edit().putInt(key, value).apply()
    fun add(key: String, n: Int) = set(key, get(key) + n)

    val achievements = listOf(
        Triple("games", "Сыграйте партий", listOf(1, 5, 10, 25, 50, 100, 250)),
        Triple("wins", "Одержите побед", listOf(1, 3, 10, 25, 50, 100)),
        Triple("draws", "Сыграйте вничью", listOf(1, 5, 20)),
        Triple("moves", "Сделайте ходов", listOf(50, 200, 500, 1000, 5000)),
        Triple("captures", "Возьмите фигур", listOf(10, 50, 200, 500, 1000)),
        Triple("castles", "Сделайте рокировок", listOf(1, 10, 30, 100)),
        Triple("promos", "Превратите пешек", listOf(1, 5, 20)),
        Triple("blackWins", "Победите чёрными", listOf(1, 10, 30)),
        Triple("strong", "Победите движок 1500+", listOf(1, 5, 15)),
        Triple("fast", "Победите за 30 ходов", listOf(1, 5, 15))
    ).flatMap { (key, title, targets) ->
        targets.mapIndexed { n, t -> Goal("$key$t", "$title: $t", key, t, 50 * (n + 1)) }
    }

    private val pool = achievements.map { it.key }.distinct().let {
        listOf("games" to 1, "games" to 3, "wins" to 1, "wins" to 2, "moves" to 30, "moves" to 80,
            "captures" to 5, "captures" to 15, "castles" to 1, "promos" to 1, "blackWins" to 1, "draws" to 1)
    }

    private fun today() = System.currentTimeMillis().let { ((it + TimeZone.getDefault().getOffset(it)) / 86_400_000).toInt() }

    /** Пять новых заданий каждый день */
    fun daily(): List<Goal> {
        val day = today()
        if (get("day") != day) {
            val e = p.edit().putInt("day", day)
            p.all.keys.filter { it.startsWith("d:") }.forEach { e.remove(it) }
            e.apply()
        }
        return pool.shuffled(Random(day)).take(5).map { (key, t) ->
            val title = achievements.first { it.key == key }.title
            Goal("d:done:$key$t", "$title: $t", "d:$key", t, 40 + if (key.endsWith("ins")) t * 40 else 30)
        }
    }

    fun done(g: Goal) = p.getBoolean(g.id, false)

    /** Засчитывает партию и возвращает полученные монеты */
    fun finish(stats: Map<String, Int>, score: Double, opponent: Int): Int {
        val tasks = daily()
        for ((key, n) in stats) { add(key, n); add("d:$key", n) }
        val rating = get("rating", 800)
        val expected = 1 / (1 + Math.pow(10.0, (opponent - rating) / 400.0))
        set("rating", maxOf(100, rating + Math.round(32 * (score - expected)).toInt()))
        var coins = 10 + (score * 60).toInt()
        for (g in tasks + achievements) if (!done(g) && get(g.key) >= g.target) {
            p.edit().putBoolean(g.id, true).apply()
            coins += g.reward
        }
        add("coins", coins)
        return coins
    }
}
