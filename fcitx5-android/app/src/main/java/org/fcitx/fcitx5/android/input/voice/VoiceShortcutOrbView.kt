package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.content.res.AssetManager
import android.graphics.SurfaceTexture
import android.opengl.GLES30
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import org.fcitx.fcitx5.android.utils.EglWindow
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

/** Android surface for the React Bits Orb shaders. */
internal class VoiceShortcutOrbView(context: Context) : TextureView(context),
    TextureView.SurfaceTextureListener {

    private var renderer: VoiceOrbRenderer? = null
    private var level = 0f

    init {
        isOpaque = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }

    fun updateLevel(level: Float) {
        this.level = level
        renderer?.updateLevel(level)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        renderer = VoiceOrbRenderer(Surface(surface), context.assets, Size(width, height))
            .also {
                it.updateLevel(level)
                it.start()
            }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderer?.resize(Size(width, height))
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        renderer?.stopRendering()
        renderer = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}

private class VoiceOrbRenderer(
    private val surface: Surface,
    private val assets: AssetManager,
    initialSize: Size
) : Thread("KBoardVoiceOrb") {
    private data class LevelSample(val value: Float, val atMillis: Long)

    @Volatile private var size = initialSize
    @Volatile private var running = true
    @Volatile private var renderLooper: Looper? = null
    @Volatile private var levelSample = LevelSample(0f, 0L)

    fun updateLevel(level: Float) {
        levelSample = LevelSample(level, SystemClock.uptimeMillis())
    }

    fun resize(size: Size) {
        this.size = size
    }

    fun stopRendering() {
        running = false
        renderLooper?.quit()
    }

    override fun run() {
        var egl: EglWindow? = null
        try {
            Looper.prepare()
            val looper = checkNotNull(Looper.myLooper())
            renderLooper = looper
            if (!running) return
            val window = EglWindow(surface).also { egl = it }
            val program = createProgram()
            GLES30.glUseProgram(program)
            val triangle = ByteBuffer.allocateDirect(6 * Float.SIZE_BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                    put(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f))
                    position(0)
                }
            val vertexBuffer = IntArray(1)
            GLES30.glGenBuffers(1, vertexBuffer, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vertexBuffer[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, triangle.capacity() * Float.SIZE_BYTES,
                triangle, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)

            val resolution = GLES30.glGetUniformLocation(program, "uResolution")
            val time = GLES30.glGetUniformLocation(program, "uTime")
            val rotation = GLES30.glGetUniformLocation(program, "uRotation")
            val swirl = GLES30.glGetUniformLocation(program, "uSwirl")
            val orbit = GLES30.glGetUniformLocation(program, "uOrbit")
            configureUniforms(program)
            // Orb already weights RGB by alpha squared. Match that alpha when Android
            // composites the transparent surface so the outer glow stays colored.
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ZERO, GLES30.GL_SRC_ALPHA, GLES30.GL_ZERO)
            GLES30.glClearColor(0f, 0f, 0f, 0f)

            var activity = 0f
            var phase = 0f
            var lastFrame = 0L
            val clock = Choreographer.getInstance()
            val draw = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (!running) return
                    val seconds = if (lastFrame == 0L) 0f else (frameTimeNanos - lastFrame) / 1_000_000_000f
                    lastFrame = frameTimeNanos
                    val sample = levelSample
                    val target = if (SystemClock.uptimeMillis() - sample.atMillis < 140) sample.value else 0f
                    activity = voiceShortcutActivity(activity, target, seconds)
                    phase += seconds * voiceShortcutOrbSpeed(activity)

                    val viewport = size
                    val width = viewport.width
                    val height = viewport.height
                    GLES30.glViewport(0, 0, width, height)
                    GLES30.glUniform2f(resolution, width.toFloat(), height.toFloat())
                    GLES30.glUniform1f(time, 0.8f + 0.95f * phase)
                    GLES30.glUniform1f(rotation, 0.25f * phase)
                    GLES30.glUniform1f(swirl, phase)
                    GLES30.glUniform1f(orbit, 1.3f - phase)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
                    if (window.swapBuffers() && running) clock.postFrameCallback(this)
                    else looper.quit()
                }
            }
            if (running) {
                clock.postFrameCallback(draw)
                Looper.loop()
                clock.removeFrameCallback(draw)
            }
        } catch (error: Exception) {
            if (running) Timber.w(error, "Unable to draw voice Orb")
        } finally {
            renderLooper = null
            egl?.release()
            surface.release()
        }
    }

    private fun configureUniforms(program: Int) {
        intArrayOf(0x9c43fe, 0x4cc2e9, 0x101499).forEachIndexed { index, color ->
            GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uColor${index + 1}"),
                ((color shr 16) and 0xff) / 255f, ((color shr 8) and 0xff) / 255f, (color and 0xff) / 255f)
        }
        // Carry the gradient inward far enough to read as a band at IME icon size.
        val settings = mapOf(
            "uWobble" to 2.35f, "uGlow" to 2.6f, "uBleed" to 3.3f, "uHighlight" to 0.16f,
            "uScale" to 1f, "uReveal" to 1f, "uOpacity" to 1f, "uTrail" to 1f
        )
        settings.forEach { (name, value) ->
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, name), value)
        }
    }

    private fun createProgram(): Int {
        val vertex = compileShader(GLES30.GL_VERTEX_SHADER, "orb/orb.vert")
        val fragment = compileShader(GLES30.GL_FRAGMENT_SHADER, "orb/orb.frag")
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vertex)
        GLES30.glAttachShader(program, fragment)
        GLES30.glBindAttribLocation(program, 0, "aPosition")
        GLES30.glLinkProgram(program)
        GLES30.glDeleteShader(vertex)
        GLES30.glDeleteShader(fragment)
        val linked = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linked, 0)
        check(linked[0] != 0) { GLES30.glGetProgramInfoLog(program) }
        return program
    }

    private fun compileShader(type: Int, path: String): Int {
        val source = assets.open(path).bufferedReader().use { it.readText() }
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        check(compiled[0] != 0) { GLES30.glGetShaderInfoLog(shader) }
        return shader
    }
}

internal fun voiceShortcutOrbSpeed(activity: Float) = 0.55f + 4.10f * activity

internal fun voiceShortcutActivity(current: Float, target: Float, seconds: Float): Float {
    val response = if (target > current) 0.14f else 0.20f
    return current + (target - current) * (1f - exp(-seconds / response))
}
