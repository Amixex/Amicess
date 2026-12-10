package com.example.chess

import android.graphics.*

/** Объёмные фигуры: тела вращения из пар (высота, радиус) в долях клетки */
object Pieces3D {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun f(vararg v: Double) = v.map { it.toFloat() }
    private val shapes = mapOf(
        'p' to f(0.0, .34, .1, .34, .15, .22, .45, .11, .5, .2, .55, .1, .62, .16, .72, .17, .82, .12, .87, .0),
        'r' to f(0.0, .38, .12, .38, .18, .26, .7, .2, .75, .3, .95, .3),
        'b' to f(0.0, .38, .12, .38, .18, .24, .7, .11, .76, .22, .82, .12, .96, .19, 1.2, .04, 1.25, .07, 1.3, .0),
        'q' to f(0.0, .4, .12, .4, .2, .27, .95, .11, 1.02, .24, 1.08, .13, 1.3, .25, 1.35, .1, 1.45, .07, 1.5, .0),
        'k' to f(0.0, .4, .12, .4, .2, .28, 1.05, .13, 1.12, .25, 1.18, .14, 1.4, .22, 1.43, .0),
        'n' to f(0.0, .38, .12, .38, .18, .25, .36, .2)
    )
    private val horse = f(-.2, .34, .2, .34, .12, .65, .36, .7, .4, .88, .08, 1.14, .0, 1.34, -.09, 1.14, -.23, .85)

    fun draw(c: Canvas, piece: Char, x: Float, y: Float, u: Float) {
        val type = piece.lowercaseChar()
        val white = piece.isUpperCase()
        val shape = shapes.getValue(type)
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = 0x55000000
        c.drawOval(x - u * .35f, y - u * .12f, x + u * .5f, y + u * .22f, paint)
        for (outline in listOf(true, false)) {
            val grow = if (outline) u * .02f else 0f
            paint.color = if (white) Color.BLACK else Color.GRAY
            paint.shader = if (outline) null else LinearGradient(
                x - u * .4f, 0f, x + u * .4f, 0f,
                if (white) intArrayOf(0xFFE8DCC0.toInt(), 0xFFFFFFFF.toInt(), 0xFFA8987A.toInt())
                else intArrayOf(0xFF333333.toInt(), 0xFF666666.toInt(), 0xFF111111.toInt()),
                null, Shader.TileMode.CLAMP
            )
            for (s in 0 until shape.size / 2 - 1) {
                val (h1, r1) = shape[s * 2] to shape[s * 2 + 1]
                val (h2, r2) = shape[s * 2 + 2] to shape[s * 2 + 3]
                for (n in 0..12) {
                    val r = (r1 + (r2 - r1) * n / 12) * u + grow
                    val cy = y - (h1 + (h2 - h1) * n / 12) * u
                    c.drawOval(x - r, cy - r * .4f, x + r, cy + r * .4f, paint)
                }
            }
            if (type == 'n') {
                val path = Path()
                for (n in horse.indices step 2) {
                    val px = x + horse[n] * u * (if (white) 1 else -1)
                    val py = y - horse[n + 1] * u
                    if (n == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                if (outline) { paint.style = Paint.Style.STROKE; paint.strokeWidth = grow * 2 }
                c.drawPath(path, paint)
                paint.style = Paint.Style.FILL
            }
            if (type == 'k') {
                c.drawRect(x - u * .04f - grow, y - u * 1.68f - grow, x + u * .04f + grow, y - u * 1.4f, paint)
                c.drawRect(x - u * .12f - grow, y - u * 1.61f - grow, x + u * .12f + grow, y - u * 1.54f + grow, paint)
            }
        }
        paint.shader = null
    }
}
