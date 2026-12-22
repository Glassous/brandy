package com.glassous.brandy.feature.preview.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import com.glassous.brandy.core.session.AppPreferences
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class MediaQueueEntry(
    val id: String,
    val uri: Uri,
    val title: String,
    val isVideo: Boolean,
    val size: Long = 0L,
    val subtitle: String = "",
    val ext: String = "",
)

data class MediaTrackChoice(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
)

data class AudioTechnicalSpec(
    val codec: String = "",
    val sampleRateHz: Int = 0,
    val bitrateBps: Int = 0,
    val channelCount: Int = 0,
) {
    val summary: String
        get() = buildList {
            if (codec.isNotBlank()) add(codec.uppercase())
            if (sampleRateHz > 0) {
                val khz = sampleRateHz / 1000f
                add(if (khz % 1f == 0f) "${khz.toInt()} kHz" else "%.1f kHz".format(khz))
            }
            if (bitrateBps > 0) add("${bitrateBps / 1000} kbps")
            if (channelCount > 0) {
                add(
                    when (channelCount) {
                        1 -> "单声道"
                        2 -> "立体声"
                        6 -> "5.1 声道"
                        8 -> "7.1 声道"
                        else -> "${channelCount}ch"
                    },
                )
            }
        }.joinToString(" · ")
}

data class VideoTechnicalSpec(
    val width: Int = 0,
    val height: Int = 0,
    val fps: Float = 0f,
    val codec: String = "",
) {
    val badge: String
        get() = buildList {
            val minSide = minOf(width, height)
            when {
                minSide >= 2160 -> add("4K")
                minSide >= 1440 -> add("2K")
                minSide >= 1080 -> add("1080P")
                minSide >= 720 -> add("720P")
                minSide > 0 -> add("${minSide}P")
            }
            if (fps >= 1f) add("${fps.toInt()}fps")
            if (codec.isNotBlank()) add(codec.uppercase())
        }.joinToString(" · ")
}

enum class MediaRepeatMode { Off, One, All }

data class MediaPlaybackState(
    val activeItem: MediaQueueEntry? = null,
    val queue: List<MediaQueueEntry> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isReady: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val speed: Float = 1f,
    val repeatMode: MediaRepeatMode = MediaRepeatMode.Off,
    val isMuted: Boolean = false,
    val videoAspectRatio: Float = 16f / 9f,
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackAlbum: String = "",
    val embeddedLyrics: String = "",
    val albumArt: Bitmap? = null,
    val seedColorArgb: Int? = null,
    val audioSpec: AudioTechnicalSpec = AudioTechnicalSpec(),
    val videoSpec: VideoTechnicalSpec = VideoTechnicalSpec(),
    val audioTracks: List<MediaTrackChoice> = emptyList(),
    val subtitleTracks: List<MediaTrackChoice> = emptyList(),
    val sleepTimerRemainingSec: Int = 0,
    val error: String? = null,
    val resumedFromMs: Long = 0L,
)

/**
 * 全局媒体播放协调器：桥接 [BrandyMediaService] 与 Compose UI，
 * 负责播放队列、内嵌封面与主色提取、断点续播、音轨/字幕切换、定时关闭及前后台实况通知联动。
 */
@OptIn(UnstableApi::class)
class BrandyMediaCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: AppPreferences,
    private val progressStore: PreviewProgressStore,
) {
    private val _state = MutableStateFlow(MediaPlaybackState())
    val state: StateFlow<MediaPlaybackState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var artworkJob: Job? = null
    private var isForeground: Boolean = true
    private var lastLiveUpdatePushMs: Long = 0L
    private var attachedTexture: TextureView? = null
    private var volumeBeforeMute: Float = 1f

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            syncLiveUpdate(force = true)
            if (!isPlaying) persistCurrentProgress()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val ready = playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED
            _state.update {
                it.copy(
                    isBuffering = buffering,
                    isReady = ready,
                    durationMs = (controller?.duration ?: 0L).coerceAtLeast(0L),
                    error = if (ready) null else it.error,
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                _state.value.activeItem?.let { progressStore.clearMediaPosition(it.id) }
            }
            syncLiveUpdate(force = true)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val idx = controller?.currentMediaItemIndex ?: 0
            val queue = _state.value.queue
            val nextEntry = queue.getOrNull(idx)
            if (nextEntry != null) {
                _state.update {
                    it.copy(
                        activeItem = nextEntry,
                        currentIndex = idx,
                        trackTitle = nextEntry.title.substringBeforeLast('.').ifBlank { nextEntry.title },
                        trackArtist = nextEntry.subtitle,
                        trackAlbum = "",
                        embeddedLyrics = "",
                        albumArt = null,
                        seedColorArgb = null,
                        audioSpec = AudioTechnicalSpec(codec = nextEntry.ext),
                        videoSpec = VideoTechnicalSpec(),
                        error = null,
                    )
                }
                extractArtworkAndMetadata(nextEntry)
            }
            syncLiveUpdate(force = true)
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            val entry = _state.value.activeItem
            val fallbackTitle = entry?.title?.substringBeforeLast('.')?.ifBlank { entry.title }.orEmpty()
            val title = mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val artist = mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() }
                ?: mediaMetadata.albumArtist?.toString()?.takeIf { it.isNotBlank() }
                ?: entry?.subtitle.orEmpty()
            val album = mediaMetadata.albumTitle?.toString().orEmpty()
            _state.update {
                it.copy(
                    trackTitle = title,
                    trackArtist = artist,
                    trackAlbum = album,
                )
            }
            val artworkBytes = mediaMetadata.artworkData
            if (artworkBytes != null && artworkBytes.isNotEmpty() && _state.value.albumArt == null) {
                decodeArtworkBytes(artworkBytes)
            }
            syncLiveUpdate(force = true)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                val ratio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height
                if (ratio > 0.1f && ratio < 10f) {
                    _state.update {
                        it.copy(
                            videoAspectRatio = ratio,
                            videoSpec = it.videoSpec.copy(width = videoSize.width, height = videoSize.height),
                        )
                    }
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val audioChoices = mutableListOf<MediaTrackChoice>()
            val subtitleChoices = mutableListOf<MediaTrackChoice>()
            var audioSpec = _state.value.audioSpec
            var videoSpec = _state.value.videoSpec

            tracks.groups.forEachIndexed { groupIdx, group ->
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val selected = group.isTrackSelected(i)
                            val label = listOfNotNull(
                                fmt.label?.takeIf { it.isNotBlank() },
                                fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(),
                                friendlyCodec(fmt.sampleMimeType),
                            ).distinct().joinToString(" · ").ifBlank { "音轨 ${audioChoices.size + 1}" }
                            audioChoices.add(MediaTrackChoice(groupIdx, i, label, selected))
                            if (selected) {
                                audioSpec = AudioTechnicalSpec(
                                    codec = friendlyCodec(fmt.sampleMimeType).ifBlank { _state.value.activeItem?.ext.orEmpty() },
                                    sampleRateHz = fmt.sampleRate.coerceAtLeast(0),
                                    bitrateBps = fmt.bitrate.coerceAtLeast(0),
                                    channelCount = fmt.channelCount.coerceAtLeast(0),
                                )
                            }
                        }
                    }
                    C.TRACK_TYPE_VIDEO -> {
                        for (i in 0 until group.length) {
                            if (group.isTrackSelected(i)) {
                                val fmt = group.getTrackFormat(i)
                                videoSpec = VideoTechnicalSpec(
                                    width = fmt.width.coerceAtLeast(videoSpec.width),
                                    height = fmt.height.coerceAtLeast(videoSpec.height),
                                    fps = fmt.frameRate.takeIf { it > 0f } ?: videoSpec.fps,
                                    codec = friendlyCodec(fmt.sampleMimeType),
                                )
                            }
                        }
                    }
                    C.TRACK_TYPE_TEXT -> {
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val label = listOfNotNull(
                                fmt.label?.takeIf { it.isNotBlank() },
                                fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(),
                            ).distinct().joinToString(" · ").ifBlank { "字幕 ${subtitleChoices.size + 1}" }
                            subtitleChoices.add(MediaTrackChoice(groupIdx, i, label, group.isTrackSelected(i)))
                        }
                    }
                }
            }

            _state.update {
                it.copy(
                    audioSpec = audioSpec,
                    videoSpec = videoSpec,
                    audioTracks = audioChoices,
                    subtitleTracks = subtitleChoices,
                )
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _state.update { it.copy(speed = playbackParameters.speed) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> MediaRepeatMode.One
                Player.REPEAT_MODE_ALL -> MediaRepeatMode.All
                else -> MediaRepeatMode.Off
            }
            _state.update { it.copy(repeatMode = mapped) }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error = "播放失败：${error.errorCodeName.ifBlank { "格式或网络异常" }}",
                )
            }
            BrandyMediaNotificationManager.cancelLiveUpdate(context)
        }
    }

    private suspend fun ensureController(): MediaController = withContext(Dispatchers.Main) {
        controller?.let { return@withContext it }
        val token = SessionToken(context, ComponentName(context, BrandyMediaService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        val connected = suspendCancellableCoroutine { cont ->
            future.addListener(
                {
                    try {
                        cont.resume(future.get())
                    } catch (e: Exception) {
                        cont.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
        }
        controller = connected
        connected.addListener(playerListener)
        startTicker()
        connected
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val p = controller
                if (p != null && _state.value.activeItem != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.coerceAtLeast(0L)
                    val buf = p.bufferedPosition.coerceAtLeast(0L)
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            bufferedMs = buf,
                            isPlaying = p.isPlaying,
                        )
                    }
                    syncLiveUpdate(force = false)
                }
                delay(200L)
            }
        }
    }

    fun playEntry(
        entry: MediaQueueEntry,
        queue: List<MediaQueueEntry> = listOf(entry),
        autoPlay: Boolean = true,
    ) {
        val current = _state.value.activeItem
        if (current != null && current.id == entry.id && controller != null) {
            // 同一媒体恢复预览时保持原进度，不重新缓冲！
            if (autoPlay && controller?.isPlaying == false && _state.value.error == null) {
                controller?.play()
            }
            return
        }
        val normalizedQueue = if (queue.any { it.id == entry.id }) queue else listOf(entry)
        val startIndex = normalizedQueue.indexOfFirst { it.id == entry.id }.coerceAtLeast(0)
        val savedResumeMs = progressStore.getMediaPosition(entry.id)

        _state.value = MediaPlaybackState(
            activeItem = entry,
            queue = normalizedQueue,
            currentIndex = startIndex,
            isBuffering = true,
            trackTitle = entry.title.substringBeforeLast('.').ifBlank { entry.title },
            trackArtist = entry.subtitle,
            audioSpec = AudioTechnicalSpec(codec = entry.ext),
            resumedFromMs = savedResumeMs,
        )

        scope.launch(Dispatchers.Main) {
            try {
                val ctrl = ensureController()
                val mediaItems = normalizedQueue.map { item ->
                    MediaItem.Builder()
                        .setMediaId(item.id)
                        .setUri(item.uri)
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(item.title.substringBeforeLast('.').ifBlank { item.title })
                                .setArtist(item.subtitle.ifBlank { "Brandy 媒体" })
                                .build(),
                        )
                        .build()
                }
                ctrl.setMediaItems(mediaItems, startIndex, savedResumeMs)
                ctrl.prepare()
                ctrl.playWhenReady = autoPlay
                extractArtworkAndMetadata(entry)
            } catch (e: Exception) {
                _state.update {
                    it.copy(isBuffering = false, error = e.message ?: "无法初始化播放器")
                }
            }
        }
    }

    fun togglePlayPause() {
        val p = controller ?: return
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0L)
            p.play()
        } else if (p.isPlaying) {
            p.pause()
        } else {
            p.play()
        }
    }

    fun pause() {
        controller?.pause()
    }

    fun play() {
        controller?.play()
    }

    fun seekTo(positionMs: Long) {
        val p = controller ?: return
        val clamped = positionMs.coerceIn(0L, p.duration.coerceAtLeast(0L))
        p.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        syncLiveUpdate(force = true)
    }

    fun seekBy(deltaMs: Long) {
        val p = controller ?: return
        val target = (p.currentPosition + deltaMs).coerceIn(0L, p.duration.coerceAtLeast(0L))
        seekTo(target)
    }

    fun skipToNext() {
        val p = controller ?: return
        if (p.hasNextMediaItem()) p.seekToNextMediaItem()
    }

    fun skipToPrevious() {
        val p = controller ?: return
        if (p.currentPosition > 3_000L && !p.hasPreviousMediaItem()) {
            p.seekTo(0L)
        } else if (p.hasPreviousMediaItem()) {
            p.seekToPreviousMediaItem()
        } else {
            p.seekTo(0L)
        }
    }

    fun selectQueueIndex(index: Int) {
        val p = controller ?: return
        if (index in 0 until p.mediaItemCount) {
            p.seekToDefaultPosition(index)
            p.play()
        }
    }

    fun setSpeed(speed: Float) {
        val safe = speed.coerceIn(0.25f, 3.0f)
        controller?.setPlaybackSpeed(safe)
        _state.update { it.copy(speed = safe) }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            MediaRepeatMode.Off -> MediaRepeatMode.All
            MediaRepeatMode.All -> MediaRepeatMode.One
            MediaRepeatMode.One -> MediaRepeatMode.Off
        }
        val exoMode = when (next) {
            MediaRepeatMode.Off -> Player.REPEAT_MODE_OFF
            MediaRepeatMode.All -> Player.REPEAT_MODE_ALL
            MediaRepeatMode.One -> Player.REPEAT_MODE_ONE
        }
        controller?.repeatMode = exoMode
        _state.update { it.copy(repeatMode = next) }
    }

    fun toggleMute() {
        val p = controller ?: return
        if (_state.value.isMuted) {
            p.volume = volumeBeforeMute.coerceAtLeast(0.5f)
            _state.update { it.copy(isMuted = false) }
        } else {
            volumeBeforeMute = p.volume.takeIf { it > 0f } ?: 1f
            p.volume = 0f
            _state.update { it.copy(isMuted = true) }
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        var remaining = minutes * 60
        _state.update { it.copy(sleepTimerRemainingSec = remaining) }
        sleepTimerJob = scope.launch(Dispatchers.Main) {
            while (remaining > 0 && isActive) {
                delay(1_000L)
                remaining--
                _state.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            if (remaining <= 0) {
                controller?.pause()
                _state.update { it.copy(sleepTimerRemainingSec = 0) }
            }
        }
    }

    fun selectAudioTrack(choice: MediaTrackChoice) {
        val p = controller ?: return
        val group = p.currentTracks.groups.getOrNull(choice.groupIndex) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
            .build()
    }

    fun selectSubtitleTrack(choice: MediaTrackChoice?) {
        val p = controller ?: return
        val builder = p.trackSelectionParameters.buildUpon()
        if (choice == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val group = p.currentTracks.groups.getOrNull(choice.groupIndex) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
        }
        p.trackSelectionParameters = builder.build()
    }

    fun attachVideoSurface(textureView: TextureView) {
        val exo: ExoPlayer? = BrandyMediaService.activePlayer
        if (exo != null) {
            attachedTexture?.let { prev ->
                if (prev !== textureView) exo.clearVideoTextureView(prev)
            }
            exo.setVideoTextureView(textureView)
            attachedTexture = textureView
        } else {
            controller?.setVideoTextureView(textureView)
            attachedTexture = textureView
        }
    }

    fun detachVideoSurface(textureView: TextureView) {
        if (attachedTexture === textureView) {
            BrandyMediaService.activePlayer?.clearVideoTextureView(textureView)
                ?: controller?.clearVideoTextureView(textureView)
            attachedTexture = null
        }
    }

    fun stopAndClear() {
        persistCurrentProgress()
        sleepTimerJob?.cancel()
        artworkJob?.cancel()
        controller?.stop()
        controller?.clearMediaItems()
        BrandyMediaNotificationManager.cancelLiveUpdate(context)
        _state.value = MediaPlaybackState()
    }

    internal fun notifyStoppedExternally() {
        sleepTimerJob?.cancel()
        artworkJob?.cancel()
        _state.value = MediaPlaybackState()
    }

    fun onAppForegroundChanged(foreground: Boolean) {
        isForeground = foreground
        if (foreground) {
            BrandyMediaNotificationManager.cancelLiveUpdate(context)
        } else {
            val active = _state.value.activeItem
            if (active != null && active.isVideo && !prefs.videoBackgroundAudioEnabled.value && _state.value.isPlaying) {
                controller?.pause()
            }
            syncLiveUpdate(force = true)
        }
    }

    private fun persistCurrentProgress() {
        val s = _state.value
        val active = s.activeItem ?: return
        if (s.durationMs > 0L) {
            progressStore.saveMediaPosition(active.id, s.positionMs, s.durationMs)
        }
    }

    private fun syncLiveUpdate(force: Boolean) {
        val s = _state.value
        val active = s.activeItem
        if (isForeground || active == null || !prefs.liveUpdateMediaChipEnabled.value) {
            BrandyMediaNotificationManager.cancelLiveUpdate(context)
            return
        }
        if (!s.isPlaying && !s.isReady) {
            BrandyMediaNotificationManager.cancelLiveUpdate(context)
            return
        }
        val now = System.currentTimeMillis()
        if (!force && now - lastLiveUpdatePushMs < 1_000L) return
        lastLiveUpdatePushMs = now
        BrandyMediaNotificationManager.updateLiveUpdateChip(
            context = context,
            title = s.trackTitle.ifBlank { active.title },
            subtitle = s.trackArtist,
            isPlaying = s.isPlaying,
            positionMs = s.positionMs,
            durationMs = s.durationMs,
            accentArgb = s.seedColorArgb,
        )
    }

    private fun extractArtworkAndMetadata(entry: MediaQueueEntry) {
        artworkJob?.cancel()
        artworkJob = scope.launch(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                when (entry.uri.scheme) {
                    "content", "file" -> retriever.setDataSource(context, entry.uri)
                    "http", "https" -> retriever.setDataSource(entry.uri.toString(), emptyMap())
                    else -> return@launch
                }
                val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                val picture = retriever.embeddedPicture
                val bmp = if (picture != null && picture.isNotEmpty()) {
                    BitmapFactory.decodeByteArray(picture, 0, picture.size)
                } else if (entry.isVideo) {
                    retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } else {
                    null
                }
                val seed = bmp?.let(::extractSeedColor)
                withContext(Dispatchers.Main) {
                    if (_state.value.activeItem?.id != entry.id) return@withContext
                    _state.update {
                        it.copy(
                            trackTitle = title?.takeIf { t -> t.isNotBlank() } ?: it.trackTitle,
                            trackArtist = artist?.takeIf { a -> a.isNotBlank() } ?: it.trackArtist,
                            trackAlbum = album?.takeIf { a -> a.isNotBlank() } ?: it.trackAlbum,
                            albumArt = bmp ?: it.albumArt,
                            seedColorArgb = seed ?: it.seedColorArgb,
                        )
                    }
                    // 同步专辑封面与元数据回 MediaSession，使锁屏卡片与厂商灵动岛展示高清封面！
                    if (bmp != null || !title.isNullOrBlank() || !artist.isNullOrBlank()) {
                        pushMetadataToActiveItem(
                            title = title,
                            artist = artist,
                            album = album,
                            bitmap = bmp,
                        )
                    }
                    syncLiveUpdate(force = true)
                }
            } catch (_: Exception) {
                // 远程流不支持直接 MediaMetadataRetriever 时静默回落 ExoPlayer 自身元数据
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    private fun decodeArtworkBytes(bytes: ByteArray) {
        scope.launch(Dispatchers.IO) {
            val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return@launch
            val seed = extractSeedColor(bmp)
            withContext(Dispatchers.Main) {
                _state.update { it.copy(albumArt = bmp, seedColorArgb = seed) }
                syncLiveUpdate(force = true)
            }
        }
    }

    private fun pushMetadataToActiveItem(title: String?, artist: String?, album: String?, bitmap: Bitmap?) {
        val ctrl = controller ?: return
        val idx = ctrl.currentMediaItemIndex
        if (idx !in 0 until ctrl.mediaItemCount) return
        val existing = ctrl.getMediaItemAt(idx)
        val metaBuilder = existing.mediaMetadata.buildUpon()
        if (!title.isNullOrBlank()) metaBuilder.setTitle(title)
        if (!artist.isNullOrBlank()) metaBuilder.setArtist(artist)
        if (!album.isNullOrBlank()) metaBuilder.setAlbumTitle(album)
        if (bitmap != null) {
            val scaled = if (bitmap.width > 512 || bitmap.height > 512) {
                val factor = 512f / maxOf(bitmap.width, bitmap.height)
                Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt().coerceAtLeast(1), (bitmap.height * factor).toInt().coerceAtLeast(1), true)
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            metaBuilder.setArtworkData(out.toByteArray(), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }
        val updated = existing.buildUpon().setMediaMetadata(metaBuilder.build()).build()
        ctrl.replaceMediaItem(idx, updated)
    }

    private fun extractSeedColor(bitmap: Bitmap): Int {
        val palette = Palette.from(bitmap).maximumColorCount(16).generate()
        return palette.vibrantSwatch?.rgb
            ?: palette.lightVibrantSwatch?.rgb
            ?: palette.darkVibrantSwatch?.rgb
            ?: palette.dominantSwatch?.rgb
            ?: palette.mutedSwatch?.rgb
            ?: 0xFF4355B9.toInt()
    }

    private fun friendlyCodec(mime: String?): String = when (mime?.lowercase()) {
        "audio/flac" -> "FLAC"
        "audio/alac" -> "ALAC"
        "audio/opus" -> "OPUS"
        "audio/vorbis" -> "OGG"
        "audio/mp4a-latm", "audio/aac" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/ac3" -> "AC3"
        "audio/eac3", "audio/eac3-joc" -> "E-AC3"
        "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
        "audio/true-hd" -> "TrueHD"
        "audio/raw" -> "PCM"
        "audio/x-ms-wma" -> "WMA"
        "audio/amr-wb", "audio/3gpp" -> "AMR"
        "video/hevc" -> "HEVC"
        "video/avc" -> "H.264"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        else -> mime?.substringAfter('/')?.uppercase().orEmpty()
    }
}
