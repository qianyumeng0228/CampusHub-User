package com.jmdx.campus

import android.content.Intent
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge

class SplashActivity : ComponentActivity() {
    private var finished = false
    private var player: MediaPlayer? = null
    private var videoView: TextureView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this)
        val video = TextureView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                    startVideo(this@apply)
                }

                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                    applyFill(this@apply)
                }

                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                    releasePlayer()
                    return true
                }

                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
        }
        videoView = video
        root.addView(video)

        val skip = TextView(this).apply {
            text = "跳过"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(28, 12, 28, 12)
            background = GradientDrawable().apply {
                setColor(Color.argb(110, 0, 0, 0))
                cornerRadius = 40f
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = 58
                marginEnd = 22
            }
            setOnClickListener { goMain() }
        }
        root.addView(skip)
        setContentView(root)
    }

    private fun startVideo(texture: TextureView) {
        if (player != null) return
        runCatching {
            val afd = resources.openRawResourceFd(R.raw.splash) ?: return
            player = MediaPlayer().apply {
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setSurface(Surface(texture.surfaceTexture))
                setOnPreparedListener { mp ->
                    applyFill(texture, mp.videoWidth, mp.videoHeight)
                    mp.start()
                }
                setOnCompletionListener { goMain() }
                setOnErrorListener { _, _, _ ->
                    goMain()
                    true
                }
                prepareAsync()
            }
        }.onFailure { goMain() }
    }

    private fun applyFill(texture: TextureView, videoWidth: Int = 0, videoHeight: Int = 0) {
        val vw = if (videoWidth > 0) videoWidth else player?.videoWidth ?: 0
        val vh = if (videoHeight > 0) videoHeight else player?.videoHeight ?: 0
        if (vw <= 0 || vh <= 0 || texture.width <= 0 || texture.height <= 0) return
        val scale = maxOf(texture.width.toFloat() / vw, texture.height.toFloat() / vh)
        val matrix = Matrix().apply {
            setScale(scale, scale, texture.width / 2f, texture.height / 2f)
        }
        texture.setTransform(matrix)
    }

    private fun releasePlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }

    private fun goMain() {
        if (finished) return
        finished = true
        releasePlayer()
        startActivity(Intent(this, MainActivity::class.java))
        finish()
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        super.onDestroy()
        finished = true
        releasePlayer()
    }
}
