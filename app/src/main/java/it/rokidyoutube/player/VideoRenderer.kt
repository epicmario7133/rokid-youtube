package it.rokidyoutube.player

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import it.rokidyoutube.Background
import it.rokidyoutube.Style
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** How to draw: set by the main thread, read by the OpenGL thread. */
data class RenderParams(
    val style: Style = Style.NORMAL,
    val background: Background = Background.ORIGINAL,
    val brightness: Float = 1f,
    /** The glasses' display is green only: any color shows as green there. This green is for other screens. */
    val tint: FloatArray = floatArrayOf(0.31f, 1f, 0.47f),
    val fill: Boolean = false,
    /** "Keep level": the video is a little smaller, so it fits even when turned. */
    val level: Boolean = false,
)

object VideoFit {
    /** Where the video is drawn: with "Keep level", [rect] made smaller so it fits even when turned. */
    fun drawRect(viewW: Int, viewH: Int, videoW: Int, videoH: Int, fill: Boolean, level: Boolean): FloatArray {
        val r = rect(viewW, viewH, videoW, videoH, fill)
        val w = (r[2] - r[0]).toFloat()
        val h = (r[3] - r[1]).toFloat()
        val s = if (level) LevelMath.fitScale(viewW.toFloat(), viewH.toFloat(), w, h) else 1f
        val cx = (r[0] + r[2]) / 2f
        val cy = (r[1] + r[3]) / 2f
        return floatArrayOf(cx - w * s / 2f, cy - h * s / 2f, cx + w * s / 2f, cy + h * s / 2f)
    }

    /** The area the video can cover: with "Keep level", its bounding box at the largest angle. */
    fun coverRect(viewW: Int, viewH: Int, videoW: Int, videoH: Int, fill: Boolean, level: Boolean): IntArray {
        if (!level) return rect(viewW, viewH, videoW, videoH, fill)
        val r = drawRect(viewW, viewH, videoW, videoH, fill, true)
        val w = r[2] - r[0]
        val h = r[3] - r[1]
        val a = Math.toRadians(LevelMath.MAX_DEG.toDouble())
        val bw = w * Math.cos(a).toFloat() + h * Math.sin(a).toFloat()
        val bh = w * Math.sin(a).toFloat() + h * Math.cos(a).toFloat()
        val cx = (r[0] + r[2]) / 2f
        val cy = (r[1] + r[3]) / 2f
        return intArrayOf(
            (cx - bw / 2f).toInt().coerceAtLeast(0), (cy - bh / 2f).toInt().coerceAtLeast(0),
            (cx + bw / 2f).toInt().coerceAtMost(viewW), (cy + bh / 2f).toInt().coerceAtMost(viewH),
        )
    }
    /** Rectangle (left, top, right, bottom) of the video in the view, keeping the aspect ratio. */
    fun rect(viewW: Int, viewH: Int, videoW: Int, videoH: Int, fill: Boolean): IntArray {
        if (fill || videoW <= 0 || videoH <= 0) return intArrayOf(0, 0, viewW, viewH)
        val w: Int
        val h: Int
        if (viewW.toLong() * videoH > viewH.toLong() * videoW) {
            h = viewH
            w = (viewH.toLong() * videoW / videoH).toInt()
        } else {
            w = viewW
            h = (viewW.toLong() * videoH / videoW).toInt()
        }
        val left = (viewW - w) / 2
        val top = (viewH - h) / 2
        return intArrayOf(left, top, left + w, top + h)
    }
}

/**
 * The video comes from the player as an external texture (SurfaceTexture) and the shader turns
 * it into shades of a single color. It redraws only when a new frame arrives.
 */
class VideoRenderer(private val onSurface: (Surface) -> Unit, private val requestRender: () -> Unit) :
    GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    @Volatile var params = RenderParams()
    @Volatile var videoWidth = 0
    @Volatile var videoHeight = 0
    /** "Keep level": how far to turn the video, counterclockwise, in degrees. */
    @Volatile var levelAngle = 0f
    @Volatile var fps = 0
        private set

    private var surfaceTexture: SurfaceTexture? = null
    private val frameAvailable = AtomicBoolean(false)
    @Volatile private var hasFrame = false
    private val texMatrix = FloatArray(16)
    private var program = 0
    private var lumaProgram = 0
    private var oesTex = 0
    private var fbo = 0
    private var fboTex = 0
    private var viewW = 1
    private var viewH = 1
    private val invert = AutoInvert()
    private var lastDraw = 0L
    private var frames = 0
    private var fpsSince = 0L
    private var measured = 0
    private val readback: ByteBuffer = ByteBuffer.allocateDirect(MEASURE_W * MEASURE_H * 4).order(ByteOrder.nativeOrder())

    private val quad: FloatBuffer = floatBuffer(
        // x, y, u, v
        -1f, -1f, 0f, 0f,
        1f, -1f, 1f, 0f,
        -1f, 1f, 0f, 1f,
        1f, 1f, 1f, 1f,
    )

    /** A new video (or no video): drop the last frame, no fade. */
    fun clear() {
        hasFrame = false
        requestRender()
    }

    override fun onFrameAvailable(st: SurfaceTexture) {
        frameAvailable.set(true)
        requestRender()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = buildProgram(Shaders.VERTEX, Shaders.FRAGMENT)
        lumaProgram = buildProgram(Shaders.VERTEX, Shaders.FRAGMENT_LUMA)

        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        oesTex = ids[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        texParams(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_LINEAR)

        makeMeasureTarget()

        surfaceTexture?.release()
        val st = SurfaceTexture(oesTex)
        st.setOnFrameAvailableListener(this)
        surfaceTexture = st
        hasFrame = false
        onSurface(Surface(st))
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = SystemClock.uptimeMillis()
        val elapsed = if (lastDraw == 0L) 16f else (now - lastDraw).toFloat()
        lastDraw = now
        val p = params
        invert.mode = p.background

        var newFrame = false
        val st = surfaceTexture
        if (st != null && frameAvailable.getAndSet(false)) {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
            newFrame = true
            countFps(now)
        }
        var mean: Float? = null
        // "Always dark": brightness measured on 1 frame in 4 (7 times a second at 30 fps), enough
        // for the fade; reading back from the GPU is the costly part.
        if (newFrame && p.background == Background.AUTO && (!hasFrame || ++measured % MEASURE_EVERY == 0)) mean = measure()
        val first = newFrame && !hasFrame
        invert.update(mean, elapsed)
        if (first) invert.snap()
        if (newFrame) hasFrame = true

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewW, viewH)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (!hasFrame) return

        val r = VideoFit.drawRect(viewW, viewH, videoWidth, videoHeight, p.fill, p.level)
        val rw = (r[2] - r[0]).toInt()
        val angle = if (p.level) levelAngle else 0f
        GLES20.glUseProgram(program)
        bindQuad(program)
        GLES20.glUniformMatrix4fv(loc(program, "uPos"), 1, false, LevelMath.quadMatrix(viewW.toFloat(), viewH.toFloat(), r, angle), 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glUniform1i(loc(program, "uTex"), 0)
        GLES20.glUniformMatrix4fv(loc(program, "uTexMatrix"), 1, false, texMatrix, 0)

        // Sample distance for the outlines: about 2 display pixels (less noise on fine textures).
        val vw = videoWidth.coerceAtLeast(1).toFloat()
        val vh = videoHeight.coerceAtLeast(1).toFloat()
        val scale = maxOf(1f, vw / rw.coerceAtLeast(1)) * 2f
        GLES20.glUniform2f(loc(program, "uTexel"), scale / vw, scale / vh)
        GLES20.glUniform1i(loc(program, "uStyle"), p.style.ordinal)
        GLES20.glUniform1f(loc(program, "uInvert"), invert.value)
        GLES20.glUniform1f(loc(program, "uBright"), p.brightness)
        GLES20.glUniform3f(loc(program, "uTint"), p.tint[0], p.tint[1], p.tint[2])
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        if (invert.animating) requestRender()   // the fade continues even while the video is paused
    }

    /** Mean brightness of the frame: the video drawn at 32x24 pixels and read by the CPU. */
    private fun measure(): Float {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glViewport(0, 0, MEASURE_W, MEASURE_H)
        GLES20.glUseProgram(lumaProgram)
        bindQuad(lumaProgram)
        GLES20.glUniformMatrix4fv(loc(lumaProgram, "uPos"), 1, false, IDENTITY, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glUniform1i(loc(lumaProgram, "uTex"), 0)
        GLES20.glUniformMatrix4fv(loc(lumaProgram, "uTexMatrix"), 1, false, texMatrix, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        readback.position(0)
        GLES20.glReadPixels(0, 0, MEASURE_W, MEASURE_H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, readback)
        var sum = 0L
        for (i in 0 until MEASURE_W * MEASURE_H) sum += readback.get(i * 4).toInt() and 0xFF
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        return sum / (MEASURE_W * MEASURE_H * 255f)
    }

    private fun countFps(now: Long) {
        frames++
        if (now - fpsSince >= 1000) {
            fps = frames
            frames = 0
            fpsSince = now
        }
    }

    private fun bindQuad(prog: Int) {
        val aPos = GLES20.glGetAttribLocation(prog, "aPosition")
        val aUv = GLES20.glGetAttribLocation(prog, "aUv")
        quad.position(0)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(aPos)
        quad.position(2)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(aUv)
    }

    private fun loc(prog: Int, name: String) = GLES20.glGetUniformLocation(prog, name)

    private fun texParams(target: Int, filter: Int) {
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, filter)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, filter)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun makeMeasureTarget() {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        fboTex = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex)
        texParams(GLES20.GL_TEXTURE_2D, GLES20.GL_LINEAR)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, MEASURE_W, MEASURE_H, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glGenFramebuffers(1, ids, 0)
        fbo = ids[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, fboTex, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e(TAG, "OpenGL program not linked: " + GLES20.glGetProgramInfoLog(p))
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) Log.e(TAG, "Shader not compiled: " + GLES20.glGetShaderInfoLog(s))
        return s
    }

    private fun floatBuffer(vararg v: Float): FloatBuffer =
        ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(v)
            position(0)
        }

    companion object {
        private const val TAG = "YTLite"
        private const val MEASURE_EVERY = 4
        private const val MEASURE_W = 32
        private const val MEASURE_H = 24
        private val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
    }
}
