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
    var is3d = false
        set(v) { field = v; invalidate() }
    private val b = .6f // ширина рамки в клетках
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix2 = Matrix()
    private fun load(path: String) = context.assets.open("art/$path").use { BitmapFactory.decodeStream(it) }
    private val texture = load("board.jpg")
    private val images = "KQRBNPkqrbnp".associateWith { c ->
        load("3d/" + (if (c.isUpperCase()) "w" else "b") + c.uppercaseChar() + ".png").apply { setHasMipMap(true) }
    }

    private fun updateMatrix() {
        val w = width.toFloat()
        val h = height.toFloat()
        val e = 8 + b
        val src = floatArrayOf(-b, -b, e, -b, e, e, -b, e)
        val dst = if (is3d) {
            val s = minOf(w, h * 1.5f) / 2
            floatArrayOf(w / 2 - s * .72f, h * .19f, w / 2 + s * .72f, h * .19f, w / 2 + s, h * .89f, w / 2 - s, h * .89f)
        } else {
            val s = minOf(w, h) / 2
            floatArrayOf(w / 2 - s, h / 2 - s, w / 2 + s, h / 2 - s, w / 2 + s, h / 2 + s, w / 2 - s, h / 2 + s)
        }
        matrix2.setPolyToPoly(src, 0, dst, 0, 4)
    }

    /** Прямоугольник фигуры на экране, низ стоит на клетке */
    private fun pieceRect(piece: Char, col: Int, row: Int): RectF {
        val pt = floatArrayOf(col + .5f, row + .5f, col.toFloat(), row + .5f, col + 1f, row + .5f)
        matrix2.mapPoints(pt)
        val u = pt[4] - pt[2]
        val image = images.getValue(piece)
        val part = image.height.toFloat() / images.getValue('K').height
        // в 2D фигура крупная и по центру клетки, в 3D стоит основанием на клетке
        val h = u * if (is3d) 1.85f * part else .55f + .39f * part
        val half = minOf(h * image.width / image.height * if (is3d) 1f else 1.2f, u * .98f) / 2
        val bottom = if (is3d) pt[1] + u * .27f else pt[1] + h / 2
        return RectF(pt[0] - half, bottom - h, pt[0] + half, bottom)
    }

    override fun onDraw(c: Canvas) {
        val s = scene ?: return
        updateMatrix()
        if (is3d) drawSide(c)
        c.save()
        c.concat(matrix2)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawBitmap(texture, null, RectF(-b, -b, 8 + b, 8 + b), paint)
        for (row in 0..7) for (col in 0..7) {
            val i = s.square(col, row)
            val x = col.toFloat()
            val y = row.toFloat()
            if ((col + row) % 2 == 1) { paint.color = 0xB08A6F55.toInt(); c.drawRect(x, y, x + 1, y + 1, paint) }
            val mark = when (i) { s.selected -> 0xA0F2C94C; s.check -> 0xC0D9453B; in s.last -> 0x70C9A33A; else -> 0L }
            if (mark != 0L) { paint.color = mark.toInt(); c.drawRect(x, y, x + 1, y + 1, paint) }
            if (i in s.targets) {
                val empty = s.board[i] == ' '
                paint.color = 0xC04E9A55.toInt()
                if (!empty) { paint.style = Paint.Style.STROKE; paint.strokeWidth = .09f }
                c.drawCircle(x + .5f, y + .5f, if (empty) .17f else .44f, paint)
                paint.style = Paint.Style.FILL
            }
        }
        if (is3d) { // тени
            paint.color = 0x66000000
            for (row in 0..7) for (col in 0..7)
                if (s.board[s.square(col, row)] != ' ') c.drawOval(col + .12f, row + .5f, col + .98f, row + .9f, paint)
        }
        c.restore()
        paint.color = Color.WHITE
        for (row in 0..7) for (col in 0..7) {
            val piece = s.board[s.square(col, row)]
            if (piece == ' ') continue
            c.drawBitmap(images.getValue(piece), null, pieceRect(piece, col, row), paint)
        }
    }

    /** Передний торец доски с золотыми арками */
    private fun drawSide(c: Canvas) {
        val p = floatArrayOf(-b, 8 + b, 8 + b, 8 + b)
        matrix2.mapPoints(p)
        val y = p[1]
        val t = height * .085f
        val step = (p[2] - p[0]) / 6
        paint.style = Paint.Style.FILL
        paint.color = 0xFF191514.toInt()
        c.drawRect(p[0], y, p[2], y + t, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = t * .07f
        paint.color = 0xFFC9A36A.toInt()
        c.drawRect(p[0], y + t * .08f, p[2], y + t, paint)
        for (n in 0..5) c.drawArc(p[0] + n * step, y + t * .3f, p[0] + (n + 1) * step, y + t * 1.6f, 180f, 180f, false, paint)
        paint.style = Paint.Style.FILL
        val x = width / 2f
        val gem = Path().apply { moveTo(x, y - t * .2f); lineTo(x + t * .6f, y + t * .55f); lineTo(x, y + t * 1.25f); lineTo(x - t * .6f, y + t * .55f); close() }
        c.drawPath(gem, paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = scene
        if (e.action != MotionEvent.ACTION_DOWN || s == null) return true
        updateMatrix()
        val inverse = Matrix()
        matrix2.invert(inverse)
        val pt = floatArrayOf(e.x, e.y)
        inverse.mapPoints(pt)
        val ground = if (pt[0] >= 0 && pt[0] < 8 && pt[1] >= 0 && pt[1] < 8) s.square(pt[0].toInt(), pt[1].toInt()) else -1
        // разрешённая клетка важнее высокой фигуры, стоящей перед ней
        if (is3d && ground !in s.targets) for (row in 7 downTo 0) for (col in 0..7) {
            val i = s.square(col, row)
            if (s.board[i] != ' ' && pieceRect(s.board[i], col, row).contains(e.x, e.y)) { tap(i); return true }
        }
        if (ground >= 0) tap(ground)
        return true
    }
}
