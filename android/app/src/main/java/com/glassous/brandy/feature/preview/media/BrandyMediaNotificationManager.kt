package com.glassous.brandy.feature.preview.media

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.glassous.brandy.MainActivity
import com.glassous.brandy.R

/**
 * 双轨媒体通知管理器的「轨道 2」：Android 16 (API 36+) 原生 Live Updates 实况进度胶囊。
 *
 * 轨道 1 由 [BrandyMediaService] 内置的 Media3 `MediaStyle` 提供（完整锁屏、蓝牙与各厂商原生媒体岛）；
 * 轨道 2 仅在 API 36+、App 位于后台、用户开启设置且系统授予实况提升权限时发布，回到前台或停止播放立刻撤销。
 */
object BrandyMediaNotificationManager {
    const val CHANNEL_LIVE_UPDATE = "brandy-media-live"
    const val LIVE_UPDATE_NOTIFICATION_ID = 42801
    const val ACTION_RESTORE_PREVIEW = "com.glassous.brandy.RESTORE_PREVIEW"
    const val ACTION_LIVE_TOGGLE_PLAY = "com.glassous.brandy.LIVE_TOGGLE_PLAY"
    const val ACTION_LIVE_STOP = "com.glassous.brandy.LIVE_STOP"

    fun isLiveUpdatePlatformSupported(): Boolean = Build.VERSION.SDK_INT >= 36

    fun canPostLiveUpdates(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching { nm.canPostPromotedNotifications() }.getOrDefault(false)
    }

    fun openLiveUpdateSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= 36) {
            Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_LIVE_UPDATE) == null) {
            val channel = NotificationChannel(
                CHANNEL_LIVE_UPDATE,
                "媒体实况进度胶囊",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "在后台播放音视频时于状态栏与锁屏展示实况播放进度（灵动岛效果）"
                setShowBadge(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun cancelLiveUpdate(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(LIVE_UPDATE_NOTIFICATION_ID)
    }

    fun updateLiveUpdateChip(
        context: Context,
        title: String,
        subtitle: String,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        accentArgb: Int?,
    ) {
        if (Build.VERSION.SDK_INT < 36) return
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!canPostLiveUpdates(context)) return

        ensureChannel(context)

        val safeDuration = durationMs.coerceAtLeast(1L)
        val safePos = positionMs.coerceIn(0L, safeDuration)
        val progressMax = 1000
        val progressVal = ((safePos * progressMax) / safeDuration).toInt().coerceIn(0, progressMax)
        val remainingMs = (safeDuration - safePos).coerceAtLeast(0L)
        val chipText = if (isPlaying) {
            if (durationMs > 0L) formatChipTime(remainingMs) else "播放中"
        } else {
            "已暂停"
        }

        val activeColor = accentArgb ?: Color.rgb(67, 85, 185)
        val trackColor = Color.argb(72, 160, 168, 184)

        val progressStyle = NotificationCompat.ProgressStyle()
            .setStyledByProgress(false)
            .setProgress(progressVal)
            .setProgressSegments(
                listOf(
                    NotificationCompat.ProgressStyle.Segment(progressVal.coerceAtLeast(1)).setColor(activeColor),
                    NotificationCompat.ProgressStyle.Segment((progressMax - progressVal).coerceAtLeast(1)).setColor(trackColor),
                ),
            )

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_RESTORE_PREVIEW
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            42802,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleIntent = Intent(context, BrandyMediaService::class.java).setAction(ACTION_LIVE_TOGGLE_PLAY)
        val togglePending = PendingIntent.getService(
            context,
            42803,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(context, BrandyMediaService::class.java).setAction(ACTION_LIVE_STOP)
        val stopPending = PendingIntent.getService(
            context,
            42804,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val safeTitle = title.ifBlank { "正在播放媒体" }
        val statusLine = buildString {
            if (subtitle.isNotBlank()) {
                append(subtitle)
                append(" · ")
            }
            append(formatClock(safePos))
            if (durationMs > 0L) {
                append(" / ")
                append(formatClock(safeDuration))
            }
        }

        // 严格遵循 Android 16 Live Updates 规范：无 RemoteViews、不设 setColorized(true)、非 IMPORTANCE_MIN。
        val notification = NotificationCompat.Builder(context, CHANNEL_LIVE_UPDATE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(safeTitle)
            .setContentText(statusLine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(chipText)
            .setContentIntent(openPending)
            .setStyle(progressStyle)
            .addAction(
                NotificationCompat.Action.Builder(
                    0,
                    if (isPlaying) "暂停" else "播放",
                    togglePending,
                ).build(),
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    0,
                    "关闭",
                    stopPending,
                ).build(),
            )
            .build()

        nm.notify(LIVE_UPDATE_NOTIFICATION_ID, notification)
    }

    private fun formatChipTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) "${hours}h${mins}m" else "%d:%02d".format(mins, secs)
    }

    private fun formatClock(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) "%d:%02d:%02d".format(hours, mins, secs) else "%d:%02d".format(mins, secs)
    }
}
