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

    private val times = LongArray(2) // 0 белые, 1 чёрные
    private var running = -1
    private var lastTick = 0L
    private var waitingPress = false
    private var finished = false
    private var minutes = 5
    private lateinit var topClock: Button
    private lateinit var bottomClock: Button
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() { tick(); handler.postDelayed(this, 100) }
    }
    private val me get() = if (playerWhite) 0 else 1

    private fun tick() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (running >= 0) {
            times[running] = maxOf(0L, times[running] - (now - lastTick))
            if (times[running] == 0L) {
                status.text = if (running == me) "Время вышло. Вы проиграли" else "У движка вышло время. Победа!"
                game++
                running = -1; finished = true; busy = false; waitingPress = false
                board.enabledInput = false
            }
        }
        lastTick = now
        showClocks()
    }

    private fun showClocks() {
        fun show(button: Button, side: Int, title: String) {
            val sec = (times[side] + 999) / 1000
            button.text = "$title\n%d:%02d".format(sec / 60, sec % 60)
            button.alpha = if (running == side || (side == me && waitingPress)) 1f else .5f
        }
        show(topClock, 1 - me, "Движок")
        show(bottomClock, me, if (waitingPress) "НАЖМИ" else "Вы")
    }

    private fun startClock(side: Int) { tick(); running = side }

    private fun pressClock() {
        if (!waitingPress) return
        tick()
        if (finished) return
        bottomClock.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 60).let { tone ->
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 60)
            handler.postDelayed({ tone.release() }, 200)
        }
        waitingPress = false
        update()
    }

    override fun onResume() {
        super.onResume()
        lastTick = android.os.SystemClock.elapsedRealtime()
        if (::topClock.isInitialized) handler.post(ticker)
    }

    override fun onPause() { tick(); handler.removeCallbacks(ticker); super.onPause() }

    private fun elo(): Int? = if (level.progress == 19) null else 1320 + level.progress * 100

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            fitsSystemWindows = true
        }
        fun text() = TextView(this).apply { textSize = 18f; gravity = Gravity.CENTER; setPadding(16, 24, 16, 24) }
        status = text()
        val label = text()
        board = BoardView(this) { options ->
            if (options.size == 1) play(options[0])
            else AlertDialog.Builder(this).setTitle("Превращение")
                .setItems(arrayOf("Ферзь", "Ладья", "Слон", "Конь")) { _, n ->
                    play(options.first { it.last() == "qrbn"[n] })
                }.show()
        }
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
        val buttons = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun button(title: String, action: () -> Unit) =
            buttons.addView(Button(this).apply { text = title; setOnClickListener { action() } })
        button("Белыми") { newGame(true) }
        button("Чёрными") { newGame(false) }
        button("Назад") { undo() }
        val options = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun option(title: String, action: Button.() -> Unit) =
            options.addView(Button(this).apply { text = title; setOnClickListener { action() } })
        option("Вид: 2D") { board.is3d = !board.is3d; text = if (board.is3d) "Вид: 3D" else "Вид: 2D" }
        option("Часы: 5 мин") {
            minutes = when (minutes) { 3 -> 5; 5 -> 10; 10 -> 30; else -> 3 }
            text = "Часы: $minutes мин"
            newGame(playerWhite)
        }
        topClock = Button(this)
        bottomClock = Button(this).apply { setOnClickListener { pressClock() } }
        val d = resources.displayMetrics.density
        val clocks = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(topClock, -1, (110 * d).toInt())
            addView(bottomClock, -1, (110 * d).toInt())
        }
        times.fill(minutes * 60_000L)
        showClocks()
        val middle = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(board, LinearLayout.LayoutParams(0, -2, 1f))
            addView(clocks, (84 * d).toInt(), -2)
        }
        listOf(status, middle, label, level, buttons, options).forEach { root.addView(it, -1, -2) }
        setContentView(root)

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
        board.flipped = !white
        moves.clear(); history.clear()
        running = -1; waitingPress = false; finished = false
        times.fill(minutes * 60_000L)
        update()
    }

    private fun play(move: String) {
        tick()
        if (finished) return
        // свои часы игрок переключает сам, движок — сразу после хода
        waitingPress = (moves.size % 2) == me
        if (!waitingPress) startClock(me)
        moves += move
        update()
    }

    private fun undo() {
        if (busy || finished || moves.isEmpty()) return
        waitingPress = false
        do moves.removeAt(moves.lastIndex) while (moves.isNotEmpty() && (moves.size % 2 == 0) != playerWhite)
        startClock(me)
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
        board.enabledInput = false
        val snapshot = moves.toList()
        background({ engine.inspect(snapshot) }) { p ->
            board.lastMove = snapshot.lastOrNull()
            board.position = p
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
            status.text = over ?: if (waitingPress) "Нажмите на свои часы" else if (!myTurn) "Движок думает…" else if (p.check) "Вам шах!" else "Ваш ход"
            if (over != null) { running = -1; waitingPress = false; finished = true }
            if (over != null || myTurn || waitingPress) {
                busy = false
                board.enabledInput = over == null && !waitingPress
            } else {
                val strength = elo()
                if (snapshot.isNotEmpty()) startClock(1 - me)
                val limit = times[1 - me] / 30
                background({ engine.bestMove(snapshot, strength, limit) }) { play(it) }
            }
        }
    }

    override fun onDestroy() {
        if (::engine.isInitialized) engine.close()
        io.shutdownNow()
        super.onDestroy()
    }
}
