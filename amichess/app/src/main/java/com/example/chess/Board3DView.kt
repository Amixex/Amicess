package com.example.chess

import android.content.Context
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private class Mesh(v: List<Float>) {
    val count = v.size / 6
    val data: FloatBuffer = ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply { put(v.toFloatArray()) }
}

private fun MutableList<Float>.v(vararg n: Float) { for (x in n) add(x) }

/** Тело вращения: пары (высота, радиус) */
private fun lathe(vararg p: Double): MutableList<Float> {
    val out = mutableListOf<Float>()
    for (s in 0 until p.size / 2 - 1) {
        val h1 = p[s * 2].toFloat(); val r1 = p[s * 2 + 1].toFloat()
        val h2 = p[s * 2 + 2].toFloat(); val r2 = p[s * 2 + 3].toFloat()
        val len = hypot(h2 - h1, r2 - r1)
        val nr = (h2 - h1) / len; val ny = (r1 - r2) / len
        for (i in 0 until 40) {
            fun point(j: Int, h: Float, r: Float) {
                val a = (j * 2 * PI / 40).toFloat()
                out.v(r * cos(a), h, r * sin(a), nr * cos(a), ny, nr * sin(a))
            }
            point(i, h1, r1); point(i + 1, h1, r1); point(i + 1, h2, r2)
            point(i, h1, r1); point(i + 1, h2, r2); point(i, h2, r2)
        }
    }
    return out
}

/** Выпуклый многоугольник (x, y), выдавленный на толщину ±d */
private fun prism(d: Float, vararg p: Double): MutableList<Float> {
    val out = mutableListOf<Float>()
    val n = p.size / 2
    fun x(i: Int) = p[(i % n) * 2].toFloat()
    fun y(i: Int) = p[(i % n) * 2 + 1].toFloat()
    for (z in listOf(-d, d)) for (i in 1 until n - 1)
        for (k in intArrayOf(0, i, i + 1)) out.v(x(k), y(k), z, 0f, 0f, sign(z))
    for (i in 0 until n) { // боковые грани, обход против часовой стрелки
        val dx = x(i + 1) - x(i); val dy = y(i + 1) - y(i)
        val len = hypot(dx, dy)
        for ((k, z) in listOf(i to -d, i + 1 to -d, i + 1 to d, i to -d, i + 1 to d, i to d))
            out.v(x(k), y(k), z, dy / len, -dx / len, 0f)
    }
    return out
}

class Board3DView(context: Context, private val tap: (Int) -> Unit) : GLSurfaceView(context), GLSurfaceView.Renderer {
    @Volatile var scene: Scene? = null
        set(v) { field = v; requestRender() }
    private val vp = FloatArray(16)
    private var program = 0
    private val meshes = HashMap<Char, Mesh>()
    private val heights = mapOf('p' to .9f, 'n' to 1.3f, 'b' to 1.35f, 'r' to 1f, 'q' to 1.55f, 'k' to 1.75f)

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(GLSurfaceView.EGLConfigChooser { egl, display ->
            val found = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            val base = intArrayOf(EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16, 0x3040, 4)
            // сначала пробуем сглаживание 4x
            egl.eglChooseConfig(display, base + intArrayOf(0x3032, 1, 0x3031, 4, EGL10.EGL_NONE), found, 1, n)
            if (n[0] == 0) egl.eglChooseConfig(display, base + intArrayOf(EGL10.EGL_NONE), found, 1, n)
            found[0]!!
        })
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
        val base = doubleArrayOf(0.0, .4, .08, .4, .13, .33, .18, .34, .23, .24)
        fun piece(vararg top: Double) = lathe(*(base + top))
        meshes['p'] = Mesh(piece(.48, .12, .52, .22, .57, .11, .62, .16, .7, .18, .78, .16, .85, .09, .88, .0))
        meshes['r'] = Mesh(piece(.7, .21, .76, .31, .98, .31, .98, .21, .88, .2, .88, .0))
        meshes['b'] = Mesh(piece(.72, .11, .77, .23, .83, .12, .98, .2, 1.1, .16, 1.24, .05, 1.27, .08, 1.33, .06, 1.36, .0))
        meshes['q'] = Mesh(piece(.98, .12, 1.04, .26, 1.1, .13, 1.33, .27, 1.36, .22, 1.38, .1, 1.47, .08, 1.53, .06, 1.57, .0))
        meshes['k'] = Mesh(piece(1.08, .14, 1.15, .27, 1.21, .15, 1.42, .24, 1.47, .08, 1.5, .0) +
            prism(.04f, -.045, 1.45, .045, 1.45, .045, 1.78, -.045, 1.78) +
            prism(.04f, -.13, 1.61, .13, 1.61, .13, 1.69, -.13, 1.69))
        meshes['n'] = Mesh(lathe(0.0, .4, .08, .4, .13, .33, .18, .34, .26, .25, .36, .24, .36, .0) +
            prism(.14f, -.22, .34, .2, .34, .1, .76, -.25, .98) +
            prism(.12f, -.25, .82, .34, .62, .43, .78, .08, 1.15, -.18, 1.16) +
            prism(.09f, -.14, 1.13, .04, 1.13, -.04, 1.36))
        meshes['s'] = Mesh(prism(.5f, -.5, -.1, .5, -.1, .5, 0.0, -.5, 0.0)) // клетка
        meshes['f'] = Mesh(prism(4.4f, -4.4, -.45, 4.4, -.45, 4.4, -.02, -4.4, -.02)) // рама
        meshes['d'] = Mesh(lathe(.004, .38, .005, .0)) // тень и точка
        meshes['o'] = Mesh(lathe(.006, .49, .006, .39)) // кольцо
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        fun shader(type: Int, code: String) = glCreateShader(type).also { glShaderSource(it, code); glCompileShader(it) }
        program = glCreateProgram()
        glAttachShader(program, shader(GL_VERTEX_SHADER, """
            uniform mat4 vp; uniform vec3 pos; uniform vec3 scale;
            attribute vec3 a; attribute vec3 n; varying vec3 w; varying vec3 m;
            void main() { w = a * scale + pos; m = n * sign(scale); gl_Position = vp * vec4(w, 1.0); }"""))
        glAttachShader(program, shader(GL_FRAGMENT_SHADER, """
            precision mediump float;
            uniform vec4 color; uniform float lit; varying vec3 w; varying vec3 m;
            void main() {
              vec3 N = normalize(m);
              vec3 L = normalize(vec3(-0.45, 0.8, 0.4));
              vec3 V = normalize(vec3(0.0, 10.0, 8.0) - w);
              float grain = 1.0 + 0.07 * sin(w.x * 19.0 + 3.0 * sin(w.z * 2.3 + w.y * 4.0));
              vec3 c = color.rgb * grain * (0.42 + 0.65 * max(dot(N, L), 0.0))
                     + vec3(0.35) * pow(max(dot(N, normalize(L + V)), 0.0), 40.0);
              gl_FragColor = vec4(mix(color.rgb, c, lit), color.a);
            }"""))
        glLinkProgram(program)
        glEnable(GL_DEPTH_TEST)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glClearColor(.10f, .09f, .08f, 1f)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        glViewport(0, 0, w, h)
        val projection = FloatArray(16)
        val view = FloatArray(16)
        val aspect = w.toFloat() / h
        Matrix.perspectiveM(projection, 0, if (aspect < 1.15f) 43f / aspect else 39f, aspect, 1f, 50f)
        Matrix.setLookAtM(view, 0, 0f, 10f, 8f, 0f, 0f, .35f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
    }

    private fun draw(key: Char, x: Float, y: Float, z: Float, color: Long, lit: Float = 1f, sx: Float = 1f, size: Float = 1f) {
        val mesh = meshes.getValue(key)
        fun uniform(name: String) = glGetUniformLocation(program, name)
        glUniform3f(uniform("pos"), x, y, z)
        glUniform3f(uniform("scale"), sx * size, 1f, size)
        glUniform1f(uniform("lit"), lit)
        glUniform4f(uniform("color"), (color shr 16 and 255) / 255f, (color shr 8 and 255) / 255f,
            (color and 255) / 255f, (color shr 24 and 255) / 255f)
        for ((i, name) in listOf("a", "n").withIndex()) {
            val at = glGetAttribLocation(program, name)
            mesh.data.position(i * 3)
            glEnableVertexAttribArray(at)
            glVertexAttribPointer(at, 3, GL_FLOAT, false, 24, mesh.data)
        }
        glDrawArrays(GL_TRIANGLES, 0, mesh.count)
    }

    override fun onDrawFrame(gl: GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val s = scene ?: return
        glUseProgram(program)
        glUniformMatrix4fv(glGetUniformLocation(program, "vp"), 1, false, vp, 0)
        draw('f', 0f, 0f, 0f, 0xFF5A351C)
        for (row in 0..7) for (col in 0..7) {
            val i = s.square(col, row)
            val x = col - 3.5f
            val z = row - 3.5f
            val color = when {
                i == s.selected -> 0xFFEBCB3C
                i == s.check -> 0xFFD9473C
                i in s.last -> 0xFFB9BE55
                (col + row) % 2 == 0 -> 0xFFE6CB9C
                else -> 0xFF8A5A36
            }
            draw('s', x, 0f, z, color)
            val p = s.board[i]
            if (p != ' ') {
                draw('d', x + .08f, 0f, z - .05f, 0x66000000, 0f, size = 1.15f)
                draw(p.lowercaseChar(), x, 0f, z, if (p.isUpperCase()) 0xFFE9DCC0 else 0xFF35302D,
                    sx = if (p.isUpperCase()) 1f else -1f)
            }
            if (i in s.targets) {
                if (p == ' ') draw('d', x, 0f, z, 0xB0307030, 0f, size = .45f)
                else draw('o', x, 0f, z, 0xD0308030, 0f)
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = scene
        if (e.action != MotionEvent.ACTION_DOWN || s == null) return true
        val inverse = FloatArray(16)
        Matrix.invertM(inverse, 0, vp, 0)
        fun unproject(depth: Float): FloatArray {
            val r = FloatArray(4)
            Matrix.multiplyMV(r, 0, inverse, 0, floatArrayOf(e.x / width * 2 - 1, 1 - e.y / height * 2, depth, 1f), 0)
            return floatArrayOf(r[0] / r[3], r[1] / r[3], r[2] / r[3])
        }
        val a = unproject(-1f)
        val b = unproject(1f)
        // идём по лучу сверху вниз: сначала фигуры, потом сама доска
        for (step in 80 downTo 0) {
            val y = step * .0225f
            val t = (a[1] - y) / (a[1] - b[1])
            val cx = a[0] + (b[0] - a[0]) * t + 4
            val cz = a[2] + (b[2] - a[2]) * t + 4
            if (cx < 0 || cx >= 8 || cz < 0 || cz >= 8) continue
            val i = s.square(cx.toInt(), cz.toInt())
            val height = heights[s.board[i].lowercaseChar()] ?: 0f
            if (step == 0 || (y <= height && hypot(cx % 1 - .5f, cz % 1 - .5f) < .3f)) { tap(i); break }
        }
        return true
    }
}
