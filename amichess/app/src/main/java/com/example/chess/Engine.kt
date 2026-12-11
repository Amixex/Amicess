package com.example.chess

/** Позиция: фигуры (0 = a1), разрешённые ходы, шах. Правила считает сам Stockfish. */
class Position(val board: CharArray, val legal: List<String>, val check: Boolean, val fen: String)

class Engine(path: String) {
    private val process = ProcessBuilder(path).redirectErrorStream(true).start()
    private val input = process.inputStream.bufferedReader()
    private val output = process.outputStream.bufferedWriter()

    init {
        send("uci"); readUntil("uciok")
        send("setoption name Threads value 2")
        send("setoption name Hash value 32")
    }

    private fun send(s: String) { output.write(s + "\n"); output.flush() }

    private fun readUntil(prefix: String): List<String> {
        val lines = mutableListOf<String>()
        while (true) {
            val line = input.readLine() ?: error("Движок остановился")
            lines += line
            if (line.startsWith(prefix)) return lines
        }
    }

    private fun setPosition(moves: List<String>) =
        send("position startpos" + if (moves.isEmpty()) "" else " moves " + moves.joinToString(" "))

    fun inspect(moves: List<String>): Position {
        setPosition(moves)
        send("d")
        val d = readUntil("Checkers:")
        val fen = d.first { it.startsWith("Fen: ") }.removePrefix("Fen: ")
        val board = CharArray(64) { ' ' }
        fen.substringBefore(' ').split('/').forEachIndexed { i, row ->
            var file = 0
            for (c in row) if (c.isDigit()) file += c.digitToInt() else board[(7 - i) * 8 + file++] = c
        }
        send("go perft 1")
        val legal = readUntil("Nodes searched").filter { it.endsWith(": 1") }.map { it.substringBefore(':') }
        return Position(board, legal, d.last().substringAfter(':').isNotBlank(), fen)
    }

    /** elo = null означает полную силу */
    fun bestMove(moves: List<String>, elo: Int?, limit: Long): String {
        send("setoption name UCI_LimitStrength value ${elo != null}")
        if (elo != null) send("setoption name UCI_Elo value $elo")
        setPosition(moves)
        send("go movetime ${minOf(if (elo == null) 2000L else 800L, limit).coerceAtLeast(50L)}")
        return readUntil("bestmove").last().split(' ')[1]
    }

    /** Ниже 1320 Stockfish не умеет: часть ходов делаем случайными */
    fun move(moves: List<String>, elo: Int?, legal: List<String>): String {
        if (elo != null && elo < 1320 && Math.random() < (1320 - elo) / 1300.0) {
            Thread.sleep(500)
            return legal.random()
        }
        return bestMove(moves, elo?.coerceAtLeast(1320), if (elo != null && elo < 1320) 100L else 2000L)
    }

    fun close() = process.destroy()
}
