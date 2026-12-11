package com.example.chess

import android.app.Activity
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var engine: Engine
    private lateinit var board: BoardView
    private lateinit var status: TextView
    private lateinit var root: FrameLayout
    private val moves = mutableListOf<String>()
    private val notation = mutableListOf<String>()
    private val history = mutableListOf<String>() // позиции для троекратного повторения
    private var position: Position? = null
    private var selected = -1
    private var playerWhite = true
    private var busy = true
    private var canMove = false
    private var inGame = false
    private var overlay: View? = null
    private var elo = 400 // 3200 = максимум
    private var game = 0
    private var friend = false
    private var counted = false
    private lateinit var lastMove: TextView
    private lateinit var profile: Profile
    private val gold = 0xFFC9A36A.toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        profile = Profile(this)
        elo = profile.get("elo", 400)
        board = BoardView(this) { tap(it) }
        status = label("", 17f)
        lastMove = label("", 15f)
        root = FrameLayout(this).apply {
            background = android.graphics.drawable.BitmapDrawable(resources, art("bg.jpg"))
        }
        setContentView(root)
        showMenu()
        io.execute {
            try {
                engine = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
            } catch (e: Exception) {
                runOnUiThread { toast("Не удалось запустить Stockfish: ${e.message}") }
            }
        }
    }

    private fun art(path: String) = assets.open("art/$path").use { BitmapFactory.decodeStream(it) }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        @Suppress("DEPRECATION")
        if (focus) window.decorView.systemUiVisibility = 0x1006 // полный экран
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun frame(color: Int) = GradientDrawable().apply {
        setColor(color); setStroke(dp(1), gold); cornerRadius = dp(6).toFloat()
    }

    private fun label(value: String, size: Float) = TextView(this).apply {
        text = value; textSize = size; gravity = Gravity.CENTER; setTextColor(gold)
        setPadding(dp(8), dp(6), dp(8), dp(6))
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }

    private fun LinearLayout.button(title: String, active: Boolean = false, action: () -> Unit) {
        val button = Button(context).apply {
            text = title
            isAllCaps = false
            setTextColor(if (active) 0xFF15120F.toInt() else 0xFFF0E2C4.toInt())
            background = frame(if (active) gold else 0xFF231E1B.toInt())
            setOnClickListener { action() }
        }
        addView(button, LinearLayout.LayoutParams(-1, dp(44)).apply { setMargins(dp(6), dp(4), dp(6), dp(4)) })
    }

    private fun avatar(id: Int, size: Int) = ImageView(this).apply {
        val colors = intArrayOf(0xFF3A2F28.toInt(), 0xFF5B1F27.toInt(), 0xFF1F3A5B.toInt(), 0xFF1F4D38.toInt(), 0xFF45285C.toInt())
        val code = "KQRBNP"[id / 5 % 6]
        setImageBitmap(art("3d/" + (if (id < 30) "w" else "b") + code + ".png"))
        background = frame(colors[id % 5]).apply { shape = GradientDrawable.OVAL }
        setPadding(dp(size / 8), dp(size / 8), dp(size / 8), dp(size / 8))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.card(title: String, action: () -> Unit) = button(title, false, action)

    private fun showMenu() {
        inGame = false
        game++
        overlay = null
        root.removeAllViews()
        profile.daily()
        val left = column()
        val head = row()
        head.addView(avatar(profile.get("avatar"), 48))
        head.addView(label("${profile.p.getString("name", "Игрок")}\nРейтинг: ${profile.get("rating", 800)}", 13f))
        left.addView(head)
        left.card("Профиль и аватарки") { showAvatars() }
        left.card("Статистика") { showStats() }
        left.card("Задания дня") { showGoals("Задания дня", profile.daily()) }
        left.card("Достижения") { showGoals("Достижения", profile.achievements) }
        left.card("Настройки") { showSettings() }
        left.card("Выход") { finish() }

        val preview = BoardView(this) {}
        preview.is3d = true
        val start = "RNBQKBNRPPPPPPPP" + " ".repeat(32) + "pppppppprnbqkbnr"
        preview.scene = Scene(start.toCharArray(), false, -1, emptySet(), emptySet(), -1)
        val middle = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        middle.addView(label("Amichess", 30f))
        middle.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))

        val right = column()
        right.addView(label("◉ ${profile.get("coins")} монет", 18f))
        right.card("Игра с ИИ\nВыберите уровень") { showSetup() }
        right.card("Игра с другом\nНа одном телефоне") { friend = true; newGame(true) }

        root.addView(row().apply {
            addView(ScrollView(context).apply { addView(left) }, dp(200), -1)
            addView(middle, LinearLayout.LayoutParams(0, -1, 1f))
            addView(ScrollView(context).apply { addView(right) }, dp(200), -2)
        })
    }

    private fun showWindow(title: String, fill: LinearLayout.() -> Unit) {
        closePanel()
        val list = column()
        list.addView(label(title, 20f))
        list.fill()
        list.button("Закрыть") { closePanel() }
        val scrim = FrameLayout(this).apply { setBackgroundColor(0xB0000000.toInt()); isClickable = true }
        scrim.addView(ScrollView(this).apply { background = frame(0xF2191513.toInt()); addView(list) },
            FrameLayout.LayoutParams(dp(380), -2, Gravity.CENTER).apply { setMargins(0, dp(12), 0, dp(12)) })
        overlay = scrim
        root.addView(scrim)
    }

    private fun showSetup(): Unit = showWindow("Игра с ИИ") {
        val text = label("", 18f)
        fun show() { text.text = "Сила: " + if (elo > 3100) "максимум" else "$elo Эло" }
        show()
        addView(text)
        addView(SeekBar(context).apply {
            max = 31
            progress = elo / 100 - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, n: Int, user: Boolean) {
                    elo = (n + 1) * 100
                    profile.set("elo", elo)
                    show()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        })
        fun start(white: Boolean) { friend = false; newGame(white) }
        button("Играть белыми", true) { start(true) }
        button("Играть чёрными") { start(false) }
        button("Случайный цвет") { start(Math.random() < .5) }
    }

    private fun showGoals(title: String, goals: List<Goal>) = showWindow(title) {
        for (g in goals) {
            val progress = if (profile.done(g)) "✓ получено" else "${minOf(profile.get(g.key), g.target)}/${g.target}"
            addView(label("${g.title}\n$progress  ·  ◉ ${g.reward}", 14f))
        }
    }

    private fun showStats() = showWindow("Статистика") {
        for ((key, name) in listOf("games" to "Партий", "wins" to "Побед", "draws" to "Ничьих",
            "moves" to "Ходов", "captures" to "Взято фигур")) addView(label("$name: ${profile.get(key)}", 16f))
    }

    private fun showAvatars(): Unit = showWindow("Аватарки · ◉ ${profile.get("coins")}") {
        for (ids in (0 until 60).chunked(4)) {
            val line = row()
            for (id in ids) {
                val price = if (id == 0) 0 else 80 + id * 20
                val owned = id == 0 || profile.p.getBoolean("own$id", false)
                val cell = column().apply { gravity = Gravity.CENTER }
                cell.addView(avatar(id, 60))
                cell.addView(label(if (id == profile.get("avatar")) "✓" else if (owned) "выбрать" else "◉ $price", 12f))
                cell.setOnClickListener {
                    if (!owned && profile.get("coins") < price) toast("Не хватает монет")
                    else {
                        if (!owned) {
                            profile.add("coins", -price)
                            profile.p.edit().putBoolean("own$id", true).apply()
                        }
                        profile.set("avatar", id)
                        showMenu()
                        showAvatars()
                    }
                }
                line.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            }
            addView(line)
        }
    }

    private fun showSettings() = showWindow("Настройки") {
        val input = EditText(context).apply { setText(profile.p.getString("name", "Игрок")); setTextColor(gold); maxLines = 1; inputType = 1 }
        addView(input)
        button("Сохранить имя", true) { profile.p.edit().putString("name", input.text.toString().take(16)).apply(); showMenu() }
    }

    private fun newGame(white: Boolean) {
        if (!::engine.isInitialized) { toast("Движок ещё запускается"); return }
        playerWhite = white
        counted = false
        moves.clear(); notation.clear(); history.clear()
        position = null
        board.scene = null
        board.is3d = profile.get("view3d") == 1
        inGame = true
        overlay = null
        root.removeAllViews()
        val pawn = ImageView(this).apply {
            setImageBitmap(art("3d/wP.png"))
            contentDescription = "Меню"
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { showPanel(false) }
        }
        val left = column()
        left.addView(pawn, dp(64), dp(96))
        listOf(status, lastMove).forEach { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        (board.parent as? android.view.ViewGroup)?.removeView(board)
        val right = column().apply { gravity = Gravity.CENTER }
        if (!friend) right.addView(avatar(profile.get("avatar"), 56))
        right.addView(status)
        right.addView(lastMove)
        root.addView(row().apply {
            addView(left, dp(88), -1)
            addView(board, LinearLayout.LayoutParams(0, -1, 1f))
            addView(right, dp(130), -1)
        })
        update()
    }

    private fun closePanel() { overlay?.let { root.removeView(it) }; overlay = null }

    private fun showPanel(past: Boolean): Unit = showWindow(if (past) "Ходы партии" else "Меню") {
        if (past) {
            if (notation.isEmpty()) addView(label("Ходов пока нет", 15f))
            notation.chunked(2).forEachIndexed { n, pair -> addView(label("${n + 1}.  ${pair.joinToString("    ")}", 16f)) }
            button("Назад") { showPanel(false) }
        } else {
            button("Отменить ход") { closePanel(); undo() }
            button("Прошлые ходы") { showPanel(true) }
            button(if (board.is3d) "Вид 2D" else "Вид 3D") {
                board.is3d = !board.is3d
                profile.set("view3d", if (board.is3d) 1 else 0)
                closePanel()
            }
            button("Главное меню") { showMenu() }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (overlay != null) closePanel() else if (inGame) showMenu() else finish()
    }

    private fun name(i: Int) = "${'a' + i % 8}${i / 8 + 1}"
    private fun squareOf(move: String, at: Int) = (move[at] - 'a') + (move[at + 1] - '1') * 8

    private fun render() {
        val p = position ?: return
        val targets = if (selected < 0) emptySet() else
            p.legal.filter { it.startsWith(name(selected)) }.map { squareOf(it, 2) }.toSet()
        val last = moves.lastOrNull()?.let { setOf(squareOf(it, 0), squareOf(it, 2)) } ?: emptySet()
        val king = if (p.fen.contains(" w ")) 'K' else 'k'
        board.scene = Scene(p.board, !playerWhite, selected, targets, last, if (p.check) p.board.indexOf(king) else -1)
    }

    private fun tap(i: Int) {
        if (overlay != null) { closePanel(); return }
        val p = position ?: return
        if (!canMove) return
        val options = if (selected < 0) emptyList() else p.legal.filter { it.startsWith(name(selected) + name(i)) }
        if (options.size == 1) play(options[0])
        else if (options.isNotEmpty()) AlertDialog.Builder(this).setTitle("Превращение")
            .setItems(arrayOf("Ферзь", "Ладья", "Слон", "Конь")) { _, n ->
                play(options.first { it.last() == "qrbn"[n] })
            }.show()
        else {
            selected = if (p.legal.any { it.startsWith(name(i)) }) i else -1
            render()
        }
    }

    private fun play(move: String) {
        val p = position ?: return
        val piece = p.board[squareOf(move, 0)].lowercaseChar()
        val capture = p.board[squareOf(move, 2)] != ' ' || (piece == 'p' && move[0] != move[2])
        val mark = mapOf('k' to "Кр", 'q' to "Ф", 'r' to "Л", 'b' to "С", 'n' to "К")[piece] ?: ""
        notation += if (piece == 'k' && kotlin.math.abs(move[2] - move[0]) == 2)
            (if (move[2] == 'g') "0-0" else "0-0-0")
        else mark + move.substring(0, 2) + (if (capture) "×" else "–") + move.substring(2, 4)
        moves += move
        update()
    }

    private fun undo() {
        if (busy || counted || moves.isEmpty()) return
        do moves.removeAt(moves.lastIndex) while (moves.isNotEmpty() && !friend && (moves.size % 2 == 0) != playerWhite)
        while (notation.size > moves.size) notation.removeAt(notation.lastIndex)
        update()
    }

    /** Фоновая задача; результат отбрасывается, если позиция уже сменилась */
    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        val id = game
        io.execute {
            try {
                val result = work()
                runOnUiThread { if (id == game) done(result) }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Ошибка движка: ${e.message}" }
            }
        }
    }

    private fun update() {
        game++
        busy = true
        canMove = false
        selected = -1
        val snapshot = moves.toList()
        background({ engine.inspect(snapshot) }) { p ->
            position = p
            render()
            val parts = p.fen.split(' ')
            val key = parts.take(4).joinToString(" ")
            while (history.size > snapshot.size) history.removeAt(history.lastIndex)
            history += key
            val pieces = p.board.filter { it != ' ' && it.lowercaseChar() != 'k' }
            val myTurn = friend || (parts[1] == "w") == playerWhite
            val over = when {
                p.legal.isEmpty() && p.check && friend -> if (parts[1] == "w") "Мат. Победа чёрных" else "Мат. Победа белых"
                p.legal.isEmpty() && p.check -> if (myTurn) "Мат. Вы проиграли" else "Мат. Вы победили!"
                p.legal.isEmpty() -> "Пат. Ничья"
                parts[4].toInt() >= 100 -> "Ничья: правило 50 ходов"
                history.count { it == key } >= 3 -> "Ничья: троекратное повторение"
                pieces.isEmpty() || (pieces.size == 1 && pieces[0].lowercaseChar() in "bn") ->
                    "Ничья: мало фигур для мата"
                else -> null
            }
            lastMove.text = notation.lastOrNull() ?: ""
            val turn = if (friend) (if (parts[1] == "w") "Ход белых" else "Ход чёрных")
                else if (!myTurn) "Движок думает…" else if (p.check) "Вам шах!" else "Ваш ход"
            status.text = over ?: turn
            if (over != null) reward(over, p.check)
            if (over != null || myTurn) {
                busy = false
                canMove = over == null
            } else {
                val strength = if (elo > 3100) null else elo
                background({ engine.move(snapshot, strength, p.legal) }) { play(it) }
            }
        }
    }

    private fun reward(result: String, mate: Boolean) {
        if (counted || friend) { if (friend) showWindow(result) {}; return }
        counted = true
        val won = mate && result.endsWith("победили!")
        val score = if (won) 1.0 else if (mate) 0.0 else .5
        val mine = notation.indices.filter { (it % 2 == 0) == playerWhite }
        val stats = mapOf(
            "games" to 1,
            "wins" to if (won) 1 else 0,
            "draws" to if (mate) 0 else 1,
            "moves" to mine.size,
            "captures" to mine.count { "×" in notation[it] },
            "castles" to mine.count { notation[it].startsWith("0-0") },
            "promos" to mine.count { moves[it].length == 5 },
            "blackWins" to if (won && !playerWhite) 1 else 0,
            "strong" to if (won && elo >= 1500) 1 else 0,
            "fast" to if (won && mine.size <= 30) 1 else 0
        )
        val coins = profile.finish(stats, score, elo)
        showWindow(result) {
            addView(label("Получено монет: ◉ $coins", 18f))
            button("В главное меню", true) { showMenu() }
        }
    }

    override fun onDestroy() {
        if (::engine.isInitialized) engine.close()
        io.shutdownNow()
        super.onDestroy()
    }
}
