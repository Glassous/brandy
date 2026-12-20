package com.glassous.brandy.ui.components

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.glassous.brandy.ui.icons.AnimatedPlayPauseIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import kotlinx.coroutines.delay

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@Composable
internal fun ColumnScope.PlayerPreview(
    uri: Uri,
    video: Boolean,
    fail: () -> Unit,
    fullScreen: Boolean = false,
    formatBadge: String = "",
    controlsModifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(uri) { MediaPlayer() }
    var playing by remember(uri) { mutableStateOf(false) }
    var duration by remember(uri) { mutableIntStateOf(0) }
    var position by remember(uri) { mutableFloatStateOf(0f) }
    var ratio by remember(uri) { mutableFloatStateOf(16f / 9f) }
    var texture by remember(uri) { mutableStateOf<TextureView?>(null) }

    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && playing) {
                player.pause()
                playing = false
            }
        }
        lifecycle.addObserver(observer)
        player.setOnPreparedListener {
            duration = it.duration.coerceAtLeast(1)
            if (video) it.seekTo(0)
        }
        player.setOnVideoSizeChangedListener { _, w, h -> if (h > 0 && w > 0) ratio = w.toFloat() / h }
        player.setOnCompletionListener {
            playing = false
            position = 0f
            it.seekTo(0)
        }
        player.setOnErrorListener { _, _, _ ->
            fail()
            true
        }
        try {
            when (uri.scheme) {
                "http", "https" -> player.setDataSource(uri.toString())
                "file" -> player.setDataSource(uri.path ?: error("Invalid file path"))
                "content" -> checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r")).use { player.setDataSource(it) }
                else -> error("Unsupported media source")
            }
            player.prepareAsync()
        } catch (_: Exception) {
            fail()
        }
        onDispose {
            lifecycle.removeObserver(observer)
            texture?.surfaceTextureListener = null
            player.release()
        }
    }

    LaunchedEffect(playing) {
        while (playing) {
            position = runCatching { player.currentPosition.toFloat() }.getOrDefault(position)
            delay(250)
        }
    }

    if (video) {
        val frame = if (fullScreen) Modifier.weight(1f).fillMaxWidth() else Modifier.heightIn(max = 290.dp)
        Box(frame, contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { view ->
                        texture = view
                        // Keep any underlying poster visible until the decoder produces its first frame.
                        if (fullScreen) view.alpha = 0f
                        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                                val surface = Surface(t)
                                try {
                                    player.setSurface(surface)
                                } finally {
                                    surface.release()
                                }
                            }
                            override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
                                player.setSurface(null)
                                return true
                            }
                            override fun onSurfaceTextureUpdated(t: SurfaceTexture) {
                                if (view.alpha == 0f) view.alpha = 1f
                            }
                            override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = Unit
                        }
                    }
                },
                modifier = Modifier.aspectRatio(ratio),
            )
            if (duration == 0) {
                CircularProgressIndicator(color = LocalContentColor.current)
            }
        }
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(bottom = 18.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(120.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        BrandyIcons.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            if (formatBadge.isNotBlank()) {
                Text(
                    text = formatBadge.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (duration > 0) {
                Text(
                    text = "${formatDuration(position.toLong())} / ${formatDuration(duration.toLong())}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Spacer(Modifier.height(4.dp))
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        }
    }

    if (duration > 0) {
        Row(
            modifier = controlsModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = {
                    if (playing) player.pause() else player.start()
                    playing = !playing
                },
            ) {
                AnimatedPlayPauseIcon(playing = playing)
            }
            Spacer(Modifier.width(8.dp))
            val slider = remember(duration) { SliderState(trackRange = 0f..duration.toFloat()) }
            SideEffect { slider.value = position }
            Slider(
                state = slider,
                onValueChange = {
                    position = it
                    player.seekTo(it.toInt())
                },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (video) {
                    "${formatDuration(position.toLong())} / ${formatDuration(duration.toLong())}"
                } else {
                    formatDuration(duration.toLong())
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}
