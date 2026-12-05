package com.sukisu.nova.ui.component

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/**
 * Full-bleed, muted, looping video background backed by assets/xdovo_background.mp4.
 *
 * 为保证任何机型都能看到背景：
 *  1. 先用 MediaMetadataRetriever 取一帧作为海报图（必定可见）；
 *  2. 再把 TextureView 叠在上层播放视频；播放失败时海报图仍然保留。
 */
@Composable
fun VideoBackground(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val videoFile = remember {
        runCatching {
            val f = File(context.cacheDir, "xdovo_background.mp4")
            if (!f.exists() || f.length() == 0L) {
                context.assets.open("xdovo_background.mp4").use { input ->
                    f.outputStream().use { output -> input.copyTo(output) }
                }
            }
            f
        }.getOrNull()
    }

    var poster by remember { mutableStateOf<Bitmap?>(null) }
    remember(videoFile) {
        if (videoFile != null) {
            Thread {
                runCatching {
                    val mmr = MediaMetadataRetriever()
                    mmr.setDataSource(videoFile.absolutePath)
                    poster = mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    mmr.release()
                }
            }.start()
        }
        videoFile
    }

    Box(modifier = modifier.fillMaxSize()) {
        poster?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    // 部分 ROM 上透明 TextureView 会完全不合成，改为不透明，视频帧会盖住海报
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var player: MediaPlayer? = null

                        private fun play(surface: SurfaceTexture) {
                            try {
                                val file = videoFile ?: return
                                player?.release()
                                player = MediaPlayer().apply {
                                    setDataSource(file.absolutePath)
                                    setSurface(Surface(surface))
                                    isLooping = true
                                    setVolume(0f, 0f)
                                    setOnErrorListener { _, what, extra ->
                                        android.util.Log.e(
                                            "VideoBackground",
                                            "playback error what=$what extra=$extra",
                                        )
                                        true
                                    }
                                    setOnPreparedListener {
                                        it.start()
                                        android.util.Log.i("VideoBackground", "video started")
                                    }
                                    prepareAsync()
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("VideoBackground", "failed to start video", e)
                                player?.release()
                                player = null
                            }
                        }

                        override fun onSurfaceTextureAvailable(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) = play(surface)

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            player?.release()
                            player = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            },
        )
    }
}
