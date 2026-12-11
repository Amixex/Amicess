package com.example.chess

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

/** Что рисовать. Клетки: 0 = a1 */
class Scene(val board: CharArray, val flipped: Boolean, val selected: Int, val targets: Set<Int>, val last: Set<Int>, val check: Int) {
    fun square(col: Int, row: Int) = if (flipped) row * 8 + 7 - col else (7 - row) * 8 + col
}

class BoardView(context: Context, private val tap: (Int) -> Unit) : View(context) {
    var scene: Scene? = null
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pieces = "KQRBNPkqrbnp".associateWith { c ->
        val name = (if (c.isUpperCase()) "w" else "b") + c.uppercaseChar()
        context.assets.open("pieces/$name.png").use { BitmapFactory.decodeStream(it) }
    }
    private val side get() = minOf(width, height).toFloat()
    private val margin get() = side * .035f
    private val cell get() = (side - 2 * margin) / 8
    private val left get() = (width - side) / 2 + margin
    private val top get() = (height - side) / 2 + margin

    override fun onDraw(c: Canvas) {
        val s = scene ?: return
        val q = cell
        paint.color = 0xFF4A2C17.toInt()
        c.drawRoundRect(left - margin, top - margin, left + 8 * q + margin, top + 8 * q + margin, margin, margin, paint)
        paint.textSize = margin * .75f
        paint.textAlign = Paint.Align.CENTER
        for (n in 0..7) {
            paint.color = 0xFFE8D3AE.toInt()
            val file = 'a' + s.square(n, 7) % 8
            c.drawText("$file", left + (n + .5f) * q, top + 8 * q + margin * .75f, paint)
            c.drawText("${s.square(0, n) / 8 + 1}", left - margin / 2, top + (n + .5f) * q + margin * .25f, paint)
        }
        for (row in 0..7) for (col in 0..7) {
            val i = s.square(col, row)
            val x = left + col * q
            val y = top + row * q
            val light = (col + row) % 2 == 0
            paint.color = (if (light) 0xFFF0D9B5 else 0xFFB58863).toInt()
            c.drawRect(x, y, x + q, y + q, paint)
            val mark = when (i) { s.selected -> 0xB0F6D743; s.check -> 0xC0E5453B; in s.last -> 0x80C9D24A; else -> 0L }
            if (mark != 0L) { paint.color = mark.toInt(); c.drawRect(x, y, x + q, y + q, paint) }
            pieces[s.board[i]]?.let { c.drawBitmap(it, null, RectF(x, y, x + q, y + q), paint) }
            if (i in s.targets) {
                paint.color = 0x80205020.toInt()
                if (s.board[i] != ' ') { paint.style = Paint.Style.STROKE; paint.strokeWidth = q * .08f }
                c.drawCircle(x + q / 2, y + q / 2, q * if (s.board[i] == ' ') .16f else .45f, paint)
                paint.style = Paint.Style.FILL
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = scene ?: return true
        val x = e.x - left
        val y = e.y - top
        if (e.action == MotionEvent.ACTION_DOWN && x >= 0 && y >= 0 && x < 8 * cell && y < 8 * cell)
            tap(s.square((x / cell).toInt(), (y / cell).toInt()))
        return true
    }
}
