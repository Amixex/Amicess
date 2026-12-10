package com.example.chess

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

class BoardView(context: Context, private val onMove: (List<String>) -> Unit) : View(context) {
    var position: Position? = null
        set(v) { field = v; selected = -1; invalidate() }
    var flipped = false
    var lastMove: String? = null
    var enabledInput = false
    var is3d = false
        set(v) { field = v; requestLayout(); invalidate() }
    private var selected = -1
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val matrix3 = Matrix() // клетки доски (0..8) -> экран

    private fun name(i: Int) = "${'a' + i % 8}${i / 8 + 1}"
    private fun index(col: Int, row: Int) = if (flipped) row * 8 + 7 - col else (7 - row) * 8 + col

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, if (is3d) (width * 1.15f).toInt() else width)
    }

    private fun updateMatrix() {
        val w = width.toFloat()
        val h = height.toFloat()
        val src = floatArrayOf(0f, 0f, 8f, 0f, 8f, 8f, 0f, 8f)
        val dst = if (is3d) floatArrayOf(w * .12f, h * .2f, w * .88f, h * .2f, w, h * .92f, 0f, h * .92f)
        else floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        matrix3.setPolyToPoly(src, 0, dst, 0, 4)
    }

    override fun onDraw(c: Canvas) {
        val p = position ?: return
        updateMatrix()
        if (is3d) { // толщина доски
            paint.color = Color.parseColor("#5C3A21")
            c.drawRect(0f, height * .92f, width.toFloat(), height * .97f, paint)
        }
        c.save()
        c.concat(matrix3)
        for (row in 0..7) for (col in 0..7) {
            val i = index(col, row)
            val sq = name(i)
            val x = col.toFloat()
            val y = row.toFloat()
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor(when {
                i == selected -> "#F6E05E"
                p.check && p.board[i] == (if (p.fen.contains(" w ")) 'K' else 'k') -> "#E5534B"
                lastMove?.let { it.startsWith(sq) || it.substring(2, 4) == sq } == true -> "#CDD26A"
                (col + row) % 2 == 1 -> "#B58863"
                else -> "#F0D9B5"
            })
            c.drawRect(x, y, x + 1, y + 1, paint)
            if (selected >= 0 && p.legal.any { it.startsWith(name(selected) + sq) }) {
                paint.color = 0x99207020.toInt()
                val empty = p.board[i] == ' '
                if (!empty) { paint.style = Paint.Style.STROKE; paint.strokeWidth = .1f }
                c.drawCircle(x + .5f, y + .5f, if (empty) .17f else .44f, paint)
            }
        }
        c.restore()
        // Сначала дальние ряды, чтобы ближние фигуры их перекрывали
        for (row in 0..7) for (col in 0..7) {
            val piece = p.board[index(col, row)]
            if (piece == ' ') continue
            val pt = floatArrayOf(col + .5f, row + .5f, col.toFloat(), row + .5f, col + 1f, row + .5f)
            matrix3.mapPoints(pt)
            val u = pt[4] - pt[2]
            if (is3d) Pieces3D.draw(c, piece, pt[0], pt[1], u) else glyph(c, piece, pt[0], pt[1], u)
        }
    }

    private fun glyph(c: Canvas, piece: Char, x: Float, y: Float, s: Float) {
        val text = "♚♛♜♝♞♟"["kqrbnp".indexOf(piece.lowercaseChar())] + "\uFE0E"
        val white = piece.isUpperCase()
        paint.textSize = s * .8f
        paint.style = Paint.Style.FILL
        paint.color = if (white) Color.WHITE else Color.BLACK
        c.drawText(text, x, y + s * .28f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * .02f
        paint.color = if (white) Color.BLACK else Color.WHITE
        c.drawText(text, x, y + s * .28f, paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = position
        if (e.action != MotionEvent.ACTION_DOWN || !enabledInput || p == null) return true
        updateMatrix()
        val inverse = Matrix()
        matrix3.invert(inverse)
        val pt = floatArrayOf(e.x, e.y)
        inverse.mapPoints(pt)
        if (pt[0] < 0 || pt[0] >= 8 || pt[1] < 0 || pt[1] >= 8) return true
        val i = index(pt[0].toInt(), pt[1].toInt())
        val moves = if (selected < 0) emptyList() else p.legal.filter { it.startsWith(name(selected) + name(i)) }
        if (moves.isNotEmpty()) onMove(moves)
        else selected = if (p.legal.any { it.startsWith(name(i)) }) i else -1
        invalidate()
        return true
    }
}
