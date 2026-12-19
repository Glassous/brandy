package com.glassous.brandy.ui.components

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

@Composable
internal fun ColumnScope.PlayerPreview(uri: Uri, video: Boolean, fail: () -> Unit, fullScreen: Boolean = false) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(uri) { MediaPlayer() }
    var playing by remember { mutableStateOf(false) }
    var duration by remember { mutableIntStateOf(0) }
    var position by remember { mutableFloatStateOf(0f) }
    var ratio by remember { mutableFloatStateOf(16f / 9) }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && playing) { player.pause(); playing = false }
        }
        lifecycle.addObserver(observer)
        player.setOnPreparedListener {
            duration = it.duration.coerceAtLeast(1)
            if (video) it.seekTo(0)
        }
        player.setOnVideoSizeChangedListener { _, w, h -> if (h > 0 && w > 0) ratio = w.toFloat() / h }
        player.setOnCompletionListener { playing = false; position = 0f; it.seekTo(0) }
        player.setOnErrorListener { _, _, _ -> fail(); true }
        try {
            when (uri.scheme) {
                "http", "https" -> player.setDataSource(uri.toString())
                "content" -> checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r")).use { player.setDataSource(it) }
                else -> error("Unsupported media source")
            }
            player.prepareAsync()
        } catch (_: Exception) { fail() }
        onDispose {
            lifecycle.removeObserver(observer)
            texture?.surfaceTextureListener = null
            player.release()
        }
    }
    LaunchedEffect(playing) {
        while (playing) { position = player.currentPosition.toFloat(); delay(300) }
    }
    if (video) {
        val frame = if (fullScreen) Modifier.weight(1f).fillMaxWidth() else Modifier.heightIn(max = 290.dp)
        Box(frame, contentAlignment = Alignment.Center) {
            AndroidView(factory = { ctx ->
                TextureView(ctx).also { view ->
                    texture = view
                    // Keep the chat poster visible until the decoder has actually produced a frame.
                    if (fullScreen) view.alpha = 0f
                    view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                            val surface = Surface(t)
                            try { player.setSurface(surface) } finally { surface.release() }
                        }
                        override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { player.setSurface(null); return true }
                        override fun onSurfaceTextureUpdated(t: SurfaceTexture) {
                            if (view.alpha == 0f) view.alpha = 1f
                        }
                        override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = Unit
                    }
                }
            }, modifier = Modifier.aspectRatio(ratio))
        }
    } else Icon(Icons.Outlined.Headphones, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
    if (duration == 0) CircularProgressIndicator() else Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = {
            if (playing) player.pause() else player.start()
            playing = !playing
        }) { Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playing) "暂停" else "播放") }
        val slider = remember(duration) { SliderState(trackRange = 0f..duration.toFloat()) }
        SideEffect { slider.value = position }
        Slider(slider, onValueChange = {
            position = it
            player.seekTo(it.toInt())
        }, modifier = Modifier.weight(1f))
        val seconds = position.toInt() / 1000
        Text("%d:%02d".format(seconds / 60, seconds % 60), style = MaterialTheme.typography.labelMedium)
    }
}
