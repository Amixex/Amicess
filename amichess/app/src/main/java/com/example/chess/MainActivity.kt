package com.example.chess

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var engine: Engine
    private lateinit var board: BoardView
    private lateinit var status: TextView
    private lateinit var level: SeekBar
    private val moves = mutableListOf<String>()
    private val history = mutableListOf<String>() // позиции для троекратного повторения
    private var playerWhite = true
    private var busy = true
    private var game = 0

    private lateinit var board3d: Board3DView
    private var position: Position? = null
    private var selected = -1
    private var is3d = false
    private var canMove = false

    private fun name(i: Int) = "${'a' + i % 8}${i / 8 + 1}"

    private fun render() {
        val p = position ?: return
        val targets = if (selected < 0) emptySet() else p.legal.filter { it.startsWith(name(selected)) }
            .map { (it[2] - 'a') + (it[3] - '1') * 8 }.toSet()
        val last = moves.lastOrNull()?.let { setOf((it[0] - 'a') + (it[1] - '1') * 8, (it[2] - 'a') + (it[3] - '1') * 8) }
        val king = if (p.fen.contains(" w ")) 'K' else 'k'
        val scene = Scene(p.board, !playerWhite, selected, targets, last ?: emptySet(), if (p.check) p.board.indexOf(king) else -1)
        board.scene = scene
        board3d.scene = scene
    }

    private fun tap(i: Int) {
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

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        @Suppress("DEPRECATION")
        if (focus) window.decorView.systemUiVisibility = 0x1706 // полный экран
    }

    override fun onResume() { super.onResume(); if (::board3d.isInitialized) board3d.onResume() }
    override fun onPause() { if (::board3d.isInitialized) board3d.onPause(); super.onPause() }

    private fun elo(): Int? = if (level.progress == 19) null else 1320 + level.progress * 100

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        fun text() = TextView(this).apply { textSize = 17f; gravity = Gravity.CENTER; setPadding(8, 20, 8, 20) }
        status = text().apply { textSize = 22f }
        val label = text()
        board = BoardView(this) { tap(it) }
        board3d = Board3DView(this) { i -> runOnUiThread { tap(i) } }
        board3d.visibility = android.view.View.GONE
        level = SeekBar(this).apply {
            max = 19
            progress = getPreferences(MODE_PRIVATE).getInt("level", 0)
        }
        fun showLevel() { label.text = "Сила движка: " + (elo()?.let { "$it Эло" } ?: "максимум") }
        showLevel()
        level.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                showLevel()
                getPreferences(MODE_PRIVATE).edit().putInt("level", p).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        val d = resources.displayMetrics.density
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
        }
        listOf(status, label, level).forEach { panel.addView(it, -1, -2) }
        fun button(title: String, action: Button.() -> Unit) =
            panel.addView(Button(this).apply { text = title; setOnClickListener { action() } }, -1, -2)
        button("Вид: 2D") {
            is3d = !is3d
            text = if (is3d) "Вид: 3D" else "Вид: 2D"
            board.visibility = if (is3d) android.view.View.GONE else android.view.View.VISIBLE
            board3d.visibility = if (is3d) android.view.View.VISIBLE else android.view.View.GONE
        }
        button("Играть белыми") { newGame(true) }
        button("Играть чёрными") { newGame(false) }
        button("Отменить ход") { undo() }
        val boards = FrameLayout(this).apply { addView(board, -1, -1); addView(board3d, -1, -1) }
        setContentView(LinearLayout(this).apply {
            setBackgroundColor(0xFF1A1714.toInt())
            addView(boards, LinearLayout.LayoutParams(0, -1, 1f))
            addView(ScrollView(this@MainActivity).apply { addView(panel) }, (220 * d).toInt(), -1)
        })

        io.execute {
            try {
                engine = Engine(applicationInfo.nativeLibraryDir + "/libstockfish.so")
                runOnUiThread { newGame(true) }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Не удалось запустить Stockfish: ${e.message}" }
            }
        }
    }

    private fun newGame(white: Boolean) {
        if (!::engine.isInitialized) return
        playerWhite = white
        moves.clear(); history.clear()
        update()
    }

    private fun play(move: String) { moves += move; update() }

    private fun undo() {
        if (busy || moves.isEmpty()) return
        do moves.removeAt(moves.lastIndex) while (moves.isNotEmpty() && (moves.size % 2 == 0) != playerWhite)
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
            val over = when {
                p.legal.isEmpty() && p.check ->
                    if ((parts[1] == "w") == playerWhite) "Мат. Вы проиграли" else "Мат. Вы победили!"
                p.legal.isEmpty() -> "Пат. Ничья"
                parts[4].toInt() >= 100 -> "Ничья: правило 50 ходов"
                history.count { it == key } >= 3 -> "Ничья: троекратное повторение"
                pieces.isEmpty() || (pieces.size == 1 && pieces[0].lowercaseChar() in "bn") ->
                    "Ничья: недостаточно материала"
                else -> null
            }
            val myTurn = (parts[1] == "w") == playerWhite
            status.text = over ?: if (!myTurn) "Движок думает…" else if (p.check) "Вам шах!" else "Ваш ход"
            if (over != null || myTurn) {
                busy = false
                canMove = over == null
            } else {
                val strength = elo()
                background({ engine.bestMove(snapshot, strength, 2000L) }) { play(it) }
            }
        }
    }

    override fun onDestroy() {
        if (::engine.isInitialized) engine.close()
        io.shutdownNow()
        super.onDestroy()
    }
}
