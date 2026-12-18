package com.quiver.app.ui.move.terrain

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLUtils
import android.provider.MediaStore
import android.view.Surface
import com.quiver.app.ui.move.ReplayVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/**
 * Renders the 3D replay straight to an MP4 in Movies/Quiver, frame by frame, as fast as the phone
 * can draw it. Nothing is played on screen and the controls never appear in the video.
 */
object TerrainVideo {
    private const val FPS = 30
    private const val W = 720
    private const val H = 1280

    /** [seconds] of flyover plus a beat on the finished route. Null if it failed. [onProgress] gets 0..1. */
    suspend fun render(
        context: Context,
        scene: TerrainScene,
        dark: Boolean,
        accent: Int,
        name: String,
        seconds: Float,
        label: (Float) -> String,
        /** Time fraction (0..1) → fraction of the route, so the video moves at the pace of the activity. */
        pace: (Float) -> Float,
        topDown: Boolean = false,
        onProgress: (Float) -> Unit,
    ): Uri? {
        val resolver = context.contentResolver
        val uri = resolver.insert(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Quiver")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            },
        ) ?: return null
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val pfd = resolver.openFileDescriptor(uri, "rw")
        val thread = Executors.newSingleThreadExecutor()
        return try {
            codec.configure(
                MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                },
                null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
            )
            val input = codec.createInputSurface()
            codec.start()
            val muxer = MediaMuxer(pfd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            coroutineScope {
                val drain = launch(Dispatchers.IO) { ReplayVideo.drain(codec, muxer) }
                // All GL work stays on one thread: an EGL context belongs to the thread that made it current.
                withContext(thread.asCoroutineDispatcher()) {
                    val gl = GlSink(input, W, H)
                    try {
                        val renderer = TerrainRenderer(scene, dark, accent, W, H, topDown, label)
                        val frame = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
                        val moving = (seconds * FPS).toInt().coerceAtLeast(1)
                        val total = moving + FPS * 3 / 2
                        for (k in 0 until total) {
                            ensureActive()
                            renderer.render(pace((k.toFloat() / moving).coerceAtMost(1f)), frame)
                            gl.draw(frame, k * 1_000_000_000L / FPS)
                            onProgress(k.toFloat() / total)
                        }
                        frame.recycle()
                    } finally {
                        gl.release()
                    }
                }
                codec.signalEndOfInputStream()
                drain.join()
            }
            muxer.stop()
            muxer.release()
            input.release()
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        } finally {
            runCatching { codec.stop() }
            codec.release()
            pfd?.close()
            thread.shutdown()
        }
    }
}

/** Puts bitmaps onto the encoder's input surface with explicit timestamps, so speed of drawing doesn't matter. */
private class GlSink(surface: Surface, private val w: Int, private val h: Int) {
    private val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var ctx = EGL14.EGL_NO_CONTEXT
    private var surf = EGL14.EGL_NO_SURFACE
    private val prog: Int
    private val tex = IntArray(1)
    private val quad = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        // x, y, u, v — the bitmap's top row is the top of the picture.
        put(floatArrayOf(-1f, -1f, 0f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, 0f, 0f, 1f, 1f, 1f, 0f))
    }

    init {
        val v = IntArray(2)
        EGL14.eglInitialize(dpy, v, 0, v, 1)
        val cfg = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(
            dpy,
            intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE,
            ),
            0, cfg, 0, 1, IntArray(1), 0,
        )
        ctx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        surf = EGL14.eglCreateWindowSurface(dpy, cfg[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
        prog = link(
            "attribute vec4 aPos; attribute vec2 aTex; varying vec2 vTex; void main() { gl_Position = aPos; vTex = aTex; }",
            "precision mediump float; varying vec2 vTex; uniform sampler2D uTex; void main() { gl_FragColor = texture2D(uTex, vTex); }",
        )
        GLES20.glGenTextures(1, tex, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    fun draw(bmp: Bitmap, ptsNs: Long) {
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(prog)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        val pos = GLES20.glGetAttribLocation(prog, "aPos")
        val uv = GLES20.glGetAttribLocation(prog, "aTex")
        quad.position(0)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(pos)
        quad.position(2)
        GLES20.glVertexAttribPointer(uv, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(uv)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(dpy, surf, ptsNs)
        EGL14.eglSwapBuffers(dpy, surf)
    }

    fun release() {
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(dpy, surf)
        EGL14.eglDestroyContext(dpy, ctx)
        EGL14.eglReleaseThread()
    }

    private fun link(vs: String, fs: String): Int {
        fun compile(type: Int, src: String) = GLES20.glCreateShader(type).also { GLES20.glShaderSource(it, src); GLES20.glCompileShader(it) }
        return GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, compile(GLES20.GL_VERTEX_SHADER, vs))
            GLES20.glAttachShader(it, compile(GLES20.GL_FRAGMENT_SHADER, fs))
            GLES20.glLinkProgram(it)
        }
    }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142
    }
}
