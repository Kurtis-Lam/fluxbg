package com.me.fluxbg

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Plays a plan onto a wallpaper surface using OpenGL ES: a single trimmed and cropped video that
 * loops, or a list of photos and videos shown one after another (in order or shuffled).
 * Everything runs on a single dedicated thread.
 */
class VideoRenderer(private val ctx: Context) {
    private companion object {
        const val NONE = 0
        const val VIDEO = 1
        const val IMAGE = 2
    }

    private val thread = HandlerThread("fluxbg-render").apply { start() }
    private val h = Handler(thread.looper)

    private var surface: Surface? = null
    private var sw = 0
    private var sh = 0
    private var visible = false
    private var plan: Plan? = null

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var glReady = false
    private var program = 0
    private var program2d = 0
    private var texId = 0
    private var imgTex = 0
    private var aPos = 0
    private var aTex = 0
    private var uTex = 0
    private var aPos2 = 0
    private var aTex2 = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var playerSurface: Surface? = null
    private val texMatrix = FloatArray(16)

    private var player: MediaPlayer? = null
    private var vw = 0
    private var vh = 0

    private var active: Plan? = null
    private var playingRev = Long.MIN_VALUE
    private var order: List<Int> = emptyList()
    private var pos = 0
    private var cur: Entry? = null
    private var mode = NONE
    private var errors = 0
    private var imageDue = 0L
    private var imageLeft = -1L
    private var imageActive = false

    private val posBuf: FloatBuffer = floatBuf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texBuf: FloatBuffer = floatBuf(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
    private val texBuf2d: FloatBuffer = floatBuf(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))

    private fun floatBuf(a: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(a); position(0)
        }

    private val tick = object : Runnable {
        override fun run() {
            val p = player ?: return
            val e = cur ?: return
            try {
                val dur = p.duration.toLong()
                val end = if (e.cfg.endMs > e.cfg.startMs && e.cfg.endMs < dur) e.cfg.endMs else dur
                val margin = (40f * e.speed).toLong().coerceAtLeast(40L)
                if (p.currentPosition >= end - margin) {
                    onVideoEnd()
                    if (player !== p) return
                }
            } catch (_: Exception) {
            }
            h.postDelayed(this, 30)
        }
    }

    private val imageNext = Runnable {
        imageActive = false
        advance(0)
    }

    fun setSurface(s: Surface?, w: Int, hh: Int) {
        h.post {
            teardown()
            surface = s
            sw = w
            sh = hh
            if (s != null && s.isValid) initGl()
            reconcile()
        }
    }

    fun setVisible(v: Boolean) {
        h.post { visible = v; reconcile() }
    }

    fun setPlan(p: Plan?) {
        h.post { plan = p; reconcile() }
    }

    fun destroy() {
        h.post {
            teardown()
            thread.quit()
        }
    }

    // ------------------------------------------------------------ playlist control

    private fun reconcile() {
        if (!glReady) return
        val p = plan
        if (p == null) {
            stopAll()
            return
        }
        if (!visible) {
            suspend()
            return
        }
        if (playingRev != p.rev) begin(p) else resume()
    }

    private fun begin(p: Plan) {
        stopAll()
        active = p
        playingRev = p.rev
        errors = 0
        order = makeOrder(p, -1)
        pos = 0
        show(0)
    }

    private fun makeOrder(p: Plan, last: Int): List<Int> {
        val l = p.entries.indices.toMutableList()
        if (p.random && l.size > 1) {
            l.shuffle()
            if (l[0] == last) {
                val t = l[0]
                l[0] = l[l.size - 1]
                l[l.size - 1] = t
            }
        }
        return l
    }

    private fun advance(tries: Int) {
        val p = active ?: return
        pos++
        if (pos >= order.size) {
            order = makeOrder(p, order.lastOrNull() ?: -1)
            pos = 0
        }
        show(tries)
    }

    private fun show(tries: Int) {
        val p = active ?: return
        if (order.isEmpty() || tries >= p.entries.size) return
        val e = p.entries[order[pos]]
        cur = e
        if (!File(ctx.filesDir, e.cfg.file).exists()) {
            advance(tries + 1)
            return
        }
        if (e.image) showImage(p, e, tries) else showVideo(e)
    }

    private fun resume() {
        when (mode) {
            VIDEO -> {
                val p = player
                if (p == null) {
                    show(0)
                } else {
                    try {
                        p.start()
                        h.removeCallbacks(tick)
                        h.post(tick)
                    } catch (_: Exception) {
                    }
                }
            }
            IMAGE -> {
                drawImage()
                if (imageLeft >= 0L) {
                    val left = imageLeft
                    imageLeft = -1L
                    scheduleImage(left)
                }
            }
        }
    }

    private fun suspend() {
        h.removeCallbacks(tick)
        try {
            player?.pause()
        } catch (_: Exception) {
        }
        if (imageActive) {
            imageLeft = (imageDue - SystemClock.uptimeMillis()).coerceAtLeast(300L)
            h.removeCallbacks(imageNext)
            imageActive = false
        }
    }

    private fun stopAll() {
        h.removeCallbacks(imageNext)
        imageActive = false
        imageLeft = -1L
        releasePlayer()
        active = null
        cur = null
        mode = NONE
        playingRev = Long.MIN_VALUE
        order = emptyList()
        pos = 0
    }

    private fun scheduleImage(ms: Long) {
        h.removeCallbacks(imageNext)
        imageDue = SystemClock.uptimeMillis() + ms
        imageActive = true
        h.postDelayed(imageNext, ms)
    }

    // ------------------------------------------------------------ images

    private fun showImage(p: Plan, e: Entry, tries: Int) {
        releasePlayer()
        val c = e.cfg
        val bmp = try {
            Images.render(File(ctx.filesDir, c.file), floatArrayOf(c.cl, c.ct, c.cr, c.cb), sw, sh)
        } catch (_: Throwable) {
            null
        }
        if (bmp == null || !uploadImage(bmp)) {
            advance(tries + 1)
            return
        }
        mode = IMAGE
        drawImage()
        if (p.entries.size > 1) {
            val ms = e.holdMs.coerceAtLeast(1000L)
            if (visible) scheduleImage(ms) else imageLeft = ms
        }
    }

    private fun uploadImage(bmp: Bitmap): Boolean {
        if (!glReady || program2d == 0 || sw <= 0 || sh <= 0) {
            bmp.recycle()
            return false
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, imgTex)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
        return true
    }

    private fun drawImage() {
        if (!glReady || program2d == 0) return
        GLES20.glViewport(0, 0, sw, sh)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program2d)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, imgTex)
        posBuf.position(0)
        texBuf2d.position(0)
        GLES20.glEnableVertexAttribArray(aPos2)
        GLES20.glVertexAttribPointer(aPos2, 2, GLES20.GL_FLOAT, false, 8, posBuf)
        GLES20.glEnableVertexAttribArray(aTex2)
        GLES20.glVertexAttribPointer(aTex2, 2, GLES20.GL_FLOAT, false, 8, texBuf2d)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos2)
        GLES20.glDisableVertexAttribArray(aTex2)
        EGL14.eglSwapBuffers(display, eglSurface)
    }

    // ------------------------------------------------------------ videos

    private fun showVideo(e: Entry) {
        releasePlayer()
        val st = surfaceTexture ?: return
        mode = VIDEO
        val c = e.cfg
        vw = 0
        vh = 0
        val ps = Surface(st)
        playerSurface = ps
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(File(ctx.filesDir, c.file).absolutePath)
            mp.setSurface(ps)
            mp.setVolume(0f, 0f)
            mp.isLooping = false
            mp.setOnVideoSizeChangedListener { _, w, hh ->
                vw = w
                vh = hh
                updateUv(c)
            }
            mp.setOnPreparedListener {
                errors = 0
                try {
                    if (e.speed != 1f) it.playbackParams = PlaybackParams().setSpeed(e.speed)
                } catch (_: Exception) {
                }
                try {
                    it.seekTo(c.startMs, MediaPlayer.SEEK_CLOSEST)
                    if (visible) {
                        it.start()
                        h.removeCallbacks(tick)
                        h.post(tick)
                    } else {
                        it.pause()
                    }
                } catch (_: Exception) {
                }
            }
            mp.setOnCompletionListener { onVideoEnd() }
            mp.setOnErrorListener { _, _, _ ->
                onVideoFailed()
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            onVideoFailed()
        }
    }

    private fun onVideoEnd() {
        val p = active ?: return
        val e = cur ?: return
        if (p.entries.size == 1) {
            try {
                player?.seekTo(e.cfg.startMs, MediaPlayer.SEEK_CLOSEST)
                if (visible) player?.start()
            } catch (_: Exception) {
            }
            return
        }
        advance(0)
    }

    private fun onVideoFailed() {
        releasePlayer()
        val p = active ?: return
        errors++
        if (errors < p.entries.size) advance(0)
    }

    private fun releasePlayer() {
        h.removeCallbacks(tick)
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        playerSurface?.release()
        playerSurface = null
    }

    private fun updateUv(c: Config) {
        val r = Store.fit(c.cl, c.ct, c.cr, c.cb, vw, vh, sw, sh)
        val l = r[0]; val t = r[1]; val rr = r[2]; val b = r[3]
        texBuf.position(0)
        texBuf.put(floatArrayOf(l, 1f - b, rr, 1f - b, l, 1f - t, rr, 1f - t))
        texBuf.position(0)
    }

    // ------------------------------------------------------------ OpenGL

    private fun initGl() {
        val s = surface ?: return
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(display, ver, 0, ver, 1)) return
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0)
        val config = configs[0] ?: return
        eglContext = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        eglSurface = EGL14.eglCreateWindowSurface(display, config, s, intArrayOf(EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) return

        program = buildProgram(
            "attribute vec4 aPos;attribute vec2 aTex;uniform mat4 uTex;varying vec2 vTex;" +
                "void main(){gl_Position=aPos;vTex=(uTex*vec4(aTex,0.0,1.0)).xy;}",
            "#extension GL_OES_EGL_image_external : require\n" +
                "precision mediump float;varying vec2 vTex;uniform samplerExternalOES sTex;" +
                "void main(){gl_FragColor=texture2D(sTex,vTex);}"
        )
        if (program == 0) return
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aTex = GLES20.glGetAttribLocation(program, "aTex")
        uTex = GLES20.glGetUniformLocation(program, "uTex")

        program2d = buildProgram(
            "attribute vec4 aPos;attribute vec2 aTex;varying vec2 vTex;" +
                "void main(){gl_Position=aPos;vTex=aTex;}",
            "precision mediump float;varying vec2 vTex;uniform sampler2D sTex;" +
                "void main(){gl_FragColor=texture2D(sTex,vTex);}"
        )
        if (program2d != 0) {
            aPos2 = GLES20.glGetAttribLocation(program2d, "aPos")
            aTex2 = GLES20.glGetAttribLocation(program2d, "aTex")
        }

        val t = IntArray(2)
        GLES20.glGenTextures(2, t, 0)
        texId = t[0]
        imgTex = t[1]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, imgTex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(texId)
        st.setOnFrameAvailableListener({ drawFrame() }, h)
        surfaceTexture = st
        glReady = true
        GLES20.glViewport(0, 0, sw, sh)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        EGL14.eglSwapBuffers(display, eglSurface)
    }

    private fun drawFrame() {
        if (!glReady) return
        val st = surfaceTexture ?: return
        try {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        } catch (_: Exception) {
            return
        }
        if (mode != VIDEO) return
        GLES20.glViewport(0, 0, sw, sh)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glUniformMatrix4fv(uTex, 1, false, texMatrix, 0)
        posBuf.position(0)
        texBuf.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 8, posBuf)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 8, texBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aTex)
        EGL14.eglSwapBuffers(display, eglSurface)
    }

    private fun teardown() {
        stopAll()
        glReady = false
        try {
            surfaceTexture?.setOnFrameAvailableListener(null)
            surfaceTexture?.release()
        } catch (_: Exception) {
        }
        surfaceTexture = null
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
            EGL14.eglTerminate(display)
        }
        display = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
        program = 0
        program2d = 0
        texId = 0
        imgTex = 0
        surface = null
    }

    private fun buildProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compile(GLES20.GL_VERTEX_SHADER, vsSrc)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) return 0
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        return if (ok[0] == GLES20.GL_TRUE) p else 0
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        return if (ok[0] == GLES20.GL_TRUE) s else 0
    }
}