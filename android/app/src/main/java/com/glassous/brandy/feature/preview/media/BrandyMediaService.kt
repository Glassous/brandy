package com.glassous.brandy.feature.preview.media

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.glassous.brandy.BrandyApplication
import com.glassous.brandy.MainActivity

/**
 * Brandy 全局后台媒体播放服务：
 * - 基于 Media3 ExoPlayer + Jellyfin FFmpeg 音频软解扩展（支持 FLAC/ALAC/OPUS/WMA/AC3/EAC3/DTS/TrueHD/APE 等）
 * - 原生提供 MediaStyle 锁屏/蓝牙/车机控制与各大国产 ROM 媒体灵动岛支持
 * - 同进程通过 [activePlayer] 暴露底层 ExoPlayer，确保全屏视频与展开悬浮窗之间零重缓冲移交 TextureView
 */
@OptIn(UnstableApi::class)
class BrandyMediaService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as BrandyApplication).container

        val renderersFactory = DefaultRenderersFactory(this)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        val okHttpFactory = OkHttpDataSource.Factory(container.api.http)
        val dataSourceFactory = DefaultDataSource.Factory(this, okHttpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(15_000L)
            .setSeekForwardIncrementMs(15_000L)
            .build()

        player = exoPlayer
        activePlayer = exoPlayer

        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = BrandyMediaNotificationManager.ACTION_RESTORE_PREVIEW
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            42800,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity)
            .build()

        setMediaNotificationProvider(DefaultMediaNotificationProvider(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            BrandyMediaNotificationManager.ACTION_LIVE_TOGGLE_PLAY -> {
                player?.let { p -> if (p.isPlaying) p.pause() else p.play() }
                return START_NOT_STICKY
            }
            BrandyMediaNotificationManager.ACTION_LIVE_STOP -> {
                player?.stop()
                player?.clearMediaItems()
                BrandyMediaNotificationManager.cancelLiveUpdate(this)
                (application as? BrandyApplication)?.container?.media?.notifyStoppedExternally()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val current = player
        if (current == null || !current.playWhenReady || current.mediaItemCount == 0) {
            BrandyMediaNotificationManager.cancelLiveUpdate(this)
            stopSelf()
        }
    }

    override fun onDestroy() {
        BrandyMediaNotificationManager.cancelLiveUpdate(this)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        activePlayer = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        internal var activePlayer: ExoPlayer? = null
    }
}
