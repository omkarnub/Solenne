package com.solenne.app

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/**
 * Hardware-accelerated looping video player for Apple Music animated album covers.
 * Keyed strictly by file path so switching tracks or layouts cleanly tears down and
 * recreates the TextureView/MediaPlayer without stale SurfaceTexture glitches.
 */
@Composable
fun AnimatedArtworkVideo(
    file: File,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    key(file.absolutePath) {
        var firstFrameRendered by remember { mutableStateOf(false) }
        val videoAlpha by animateFloatAsState(
            targetValue = if (firstFrameRendered) 1f else 0f,
            animationSpec = tween(durationMillis = 420, easing = AppleFluidEasing),
            label = "anim_art_alpha",
        )

        val holder = remember { VideoPlayerHolder(file) }
        val curPlaying by rememberUpdatedState(isPlaying)

        LaunchedEffect(isPlaying) {
            holder.setPlaying(isPlaying)
        }

        DisposableEffect(Unit) {
            onDispose { holder.release() }
        }

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            holder.attach(this@apply, st, width, height, curPlaying) {
                                firstFrameRendered = true
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            holder.updateTransform(this@apply, width, height)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            holder.release()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                            if (!firstFrameRendered && holder.isPrepared()) {
                                firstFrameRendered = true
                            }
                        }
                    }
                }
            },
            update = { tv ->
                holder.setPlaying(isPlaying)
                if (tv.width > 0 && tv.height > 0) {
                    holder.updateTransform(tv, tv.width, tv.height)
                }
            },
            modifier = modifier.graphicsLayer { alpha = videoAlpha },
        )
    }
}

private class VideoPlayerHolder(private val file: File) {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var wantPlaying = true
    private var videoW = 0
    private var videoH = 0
    private var lastTxKey = 0L
    private var lastAppliedPlaying: Boolean? = null

    fun attach(
        textureView: TextureView,
        surfaceTexture: SurfaceTexture,
        viewW: Int,
        viewH: Int,
        initialPlaying: Boolean,
        onFirstFrame: () -> Unit,
    ) {
        release()
        wantPlaying = initialPlaying
        val surf = Surface(surfaceTexture)
        surface = surf

        val mp = MediaPlayer()
        player = mp
        runCatching {
            mp.setDataSource(file.absolutePath)
            mp.setSurface(surf)
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.setOnVideoSizeChangedListener { cbMp, w, h ->
                if (player !== cbMp) return@setOnVideoSizeChangedListener
                videoW = w
                videoH = h
                updateTransform(textureView, textureView.width.coerceAtLeast(viewW), textureView.height.coerceAtLeast(viewH))
            }
            mp.setOnInfoListener { cbMp, what, _ ->
                if (player !== cbMp) return@setOnInfoListener false
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    onFirstFrame()
                    true
                } else false
            }
            mp.setOnPreparedListener { readyMp ->
                if (player !== readyMp) return@setOnPreparedListener
                prepared = true
                videoW = readyMp.videoWidth
                videoH = readyMp.videoHeight
                updateTransform(textureView, textureView.width.coerceAtLeast(viewW), textureView.height.coerceAtLeast(viewH))
                lastAppliedPlaying = wantPlaying
                if (wantPlaying) {
                    runCatching { readyMp.start() }
                    textureView.postDelayed({
                        if (player === readyMp && prepared) onFirstFrame()
                    }, 160L)
                } else {
                    runCatching {
                        readyMp.seekTo(1)
                        onFirstFrame()
                    }
                }
            }
            mp.setOnErrorListener { errMp, what, extra ->
                Log.w("SolenneAnimArt", "MediaPlayer error what=$what extra=$extra for ${file.name}")
                if (player === errMp) {
                    release()
                    runCatching { if (file.exists()) file.delete() }
                } else {
                    runCatching { errMp.release() }
                }
                true
            }
            mp.prepareAsync()
        }.onFailure {
            release()
        }
    }

    fun isPrepared(): Boolean = prepared

    fun setPlaying(playing: Boolean) {
        wantPlaying = playing
        val mp = player ?: return
        if (!prepared || lastAppliedPlaying == playing) return
        lastAppliedPlaying = playing
        runCatching {
            if (playing) mp.start() else mp.pause()
        }
    }

    fun updateTransform(textureView: TextureView, viewW: Int, viewH: Int) {
        if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) return
        val key = (viewW.toLong() shl 48) xor (viewH.toLong() shl 32) xor (videoW.toLong() shl 16) xor videoH.toLong()
        if (key == lastTxKey) return
        lastTxKey = key
        val viewRatio = viewW.toFloat() / viewH.toFloat()
        val videoRatio = videoW.toFloat() / videoH.toFloat()
        var scaleX = 1f
        var scaleY = 1f
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio
        } else {
            scaleY = viewRatio / videoRatio
        }
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
        textureView.setTransform(matrix)
    }

    fun release() {
        prepared = false
        lastTxKey = 0L
        lastAppliedPlaying = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { surface?.release() }
        surface = null
    }
}
