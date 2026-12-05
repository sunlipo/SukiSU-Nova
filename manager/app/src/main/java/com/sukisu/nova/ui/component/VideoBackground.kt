package com.sukisu.nova.ui.component

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/**
 * Full-bleed, muted, looping video background backed by assets/xdovo_background.mp4.
 *
 * The audio track has been stripped from the asset, and volume is forced to 0 as a
 * second guard. The asset is copied to cache once because MediaPlayer cannot read a
 * compressed asset through AssetFileDescriptor.
 */
@Composable
fun VideoBackground(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            TextureView(ctx).apply {
                // Keep the surface transparent so the video layers behind the UI instead
                // of painting an opaque black sheet on some OEM ROMs.
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var player: MediaPlayer? = null

                    private fun play(surface: SurfaceTexture) {
                        try {
                            val videoFile = File(ctx.cacheDir, "xdovo_background.mp4")
                            if (!videoFile.exists() || videoFile.length() == 0L) {
                                ctx.assets.open("xdovo_background.mp4").use { input ->
                                    videoFile.outputStream().use { output -> input.copyTo(output) }
                                }
                            }
                            player?.release()
                            player = MediaPlayer().apply {
                                setDataSource(videoFile.absolutePath)
                                setSurface(Surface(surface))
                                isLooping = true
                                setVolume(0f, 0f)
                                setOnErrorListener { _, what, extra ->
                                    android.util.Log.e(
                                        "VideoBackground",
                                        "playback error what=$what extra=$extra",
                                    )
                                    false
                                }
                                setOnPreparedListener { it.start() }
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
