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
    private var level = 0
    private var game = 0
    private val gold = 0xFFC9A36A.toInt()
    private val levels = listOf("Новичок" to 1320, "Любитель" to 1600, "Клубный игрок" to 2000,
        "Мастер" to 2500, "Максимум" to null)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        level = getPreferences(MODE_PRIVATE).getInt("difficulty", 0)
        board = BoardView(this) { tap(it) }
        status = label("", 15f)
        root = FrameLayout(this).apply { setBackgroundColor(0xFF15120F.toInt()) }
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

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        @Suppress("DEPRECATION")
        if (focus) window.decorView.systemUiVisibility = 0x1706 // полный экран
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun frame(color: Int) = GradientDrawable().apply {
        setColor(color); setStroke(dp(1), gold); cornerRadius = dp(8).toFloat()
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

    private fun showMenu() {
        inGame = false
        game++
        overlay = null
        root.removeAllViews()
        val difficulty = column()
        difficulty.addView(label("Сложность", 16f))
        levels.forEachIndexed { n, item ->
            difficulty.button(item.first + (item.second?.let { " · $it" } ?: ""), n == level) {
                level = n
                getPreferences(MODE_PRIVATE).edit().putInt("difficulty", n).apply()
                showMenu()
            }
        }
        val start = column().apply { gravity = Gravity.CENTER }
        start.addView(ImageView(this).apply { setImageResource(R.drawable.ic_launcher) }, dp(88), dp(88))
        start.addView(label("Amichess", 38f))
        start.button("Играть белыми", true) { newGame(true) }
        start.button("Играть чёрными") { newGame(false) }
        root.addView(LinearLayout(this).apply {
            addView(start, LinearLayout.LayoutParams(0, -1, 1f))
            addView(ScrollView(context).apply { addView(difficulty) }, LinearLayout.LayoutParams(0, -1, 1f))
        })
    }

    private fun newGame(white: Boolean) {
        if (!::engine.isInitialized) { toast("Движок ещё запускается"); return }
        playerWhite = white
        moves.clear(); notation.clear(); history.clear()
        position = null
        board.scene = null
        inGame = true
        overlay = null
        root.removeAllViews()
        root.addView(board)
        status = label("", 15f)
        root.addView(status, FrameLayout.LayoutParams(dp(110), -2, Gravity.TOP or Gravity.END))
        val pawn = ImageButton(this).apply {
            assets.open("art/2d/wP.png").use { setImageBitmap(BitmapFactory.decodeStream(it)) }
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = frame(0xFF231E1B.toInt())
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Меню"
            setOnClickListener { if (overlay == null) showPanel(false) else closePanel() }
        }
        root.addView(pawn, FrameLayout.LayoutParams(dp(56), dp(56)).apply { setMargins(dp(12), dp(12), 0, 0) })
        update()
    }

    private fun closePanel() { overlay?.let { root.removeView(it) }; overlay = null }

    private fun showPanel(past: Boolean) {
        closePanel()
        val list = column()
        if (past) {
            list.addView(label("Ходы партии", 18f))
            if (notation.isEmpty()) list.addView(label("Ходов пока нет", 15f))
            notation.chunked(2).forEachIndexed { n, pair ->
                list.addView(label("${n + 1}.  ${pair.joinToString("    ")}", 16f))
            }
            list.button("Назад") { showPanel(false) }
        } else {
            list.button("Отменить ход") { closePanel(); undo() }
            list.button("Прошлые ходы") { showPanel(true) }
            list.button(if (board.is3d) "Вид 2D" else "Вид 3D") { board.is3d = !board.is3d; closePanel() }
            list.button("Главное меню") { showMenu() }
            list.button("Закрыть") { closePanel() }
        }
        val panel = ScrollView(this).apply { background = frame(0xF2191513.toInt()); addView(list) }
        overlay = panel
        root.addView(panel, FrameLayout.LayoutParams(dp(240), -2).apply { setMargins(dp(12), dp(76), 0, dp(8)) })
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
        val mark = mapOf('k' to "Кр", 'q' to "Ф", 'r' to "Л", 'b' to "С", 'n' to "К")[piece] ?: ""
        notation += if (piece == 'k' && kotlin.math.abs(move[2] - move[0]) == 2)
            (if (move[2] == 'g') "0-0" else "0-0-0")
        else mark + move.substring(0, 2) + "–" + move.substring(2, 4)
        moves += move
        update()
    }

    private fun undo() {
        if (busy || moves.isEmpty()) return
        do moves.removeAt(moves.lastIndex) while (moves.isNotEmpty() && (moves.size % 2 == 0) != playerWhite)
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
            val myTurn = (parts[1] == "w") == playerWhite
            val over = when {
                p.legal.isEmpty() && p.check -> if (myTurn) "Мат. Вы проиграли" else "Мат. Вы победили!"
                p.legal.isEmpty() -> "Пат. Ничья"
                parts[4].toInt() >= 100 -> "Ничья: правило 50 ходов"
                history.count { it == key } >= 3 -> "Ничья: троекратное повторение"
                pieces.isEmpty() || (pieces.size == 1 && pieces[0].lowercaseChar() in "bn") ->
                    "Ничья: мало фигур для мата"
                else -> null
            }
            status.text = over ?: if (!myTurn) "Движок думает…" else if (p.check) "Вам шах!" else "Ваш ход"
            if (over != null || myTurn) {
                busy = false
                canMove = over == null
            } else {
                val elo = levels[level].second
                background({ engine.bestMove(snapshot, elo, 2000L) }) { play(it) }
            }
        }
    }

    override fun onDestroy() {
        if (::engine.isInitialized) engine.close()
        io.shutdownNow()
        super.onDestroy()
    }
}
