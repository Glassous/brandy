package com.glassous.brandy.feature.preview.floating

import com.glassous.brandy.feature.preview.media.BrandyMediaCoordinator
import com.glassous.brandy.navigation.BrandyRoute
import com.glassous.brandy.ui.components.PreviewType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class FloatingWindowMode {
    Hidden,
    CollapsedPill,
    ExpandedCard,
}

enum class FloatingDockEdge {
    Left,
    Right,
}

data class FloatingPreviewSession(
    val id: String,
    val name: String,
    val size: Long,
    val type: PreviewType,
    val detail: String,
    val restoreRoute: BrandyRoute,
    val imageUrlOrUri: String? = null,
    val subtitleHint: String = "",
)

data class FloatingPreviewState(
    val session: FloatingPreviewSession? = null,
    val mode: FloatingWindowMode = FloatingWindowMode.Hidden,
    val dockEdge: FloatingDockEdge = FloatingDockEdge.Right,
    val verticalFraction: Float = 0.72f,
    val videoExpandedLarge: Boolean = false,
    val isAppForeground: Boolean = true,
) {
    val visibleInApp: Boolean
        get() = isAppForeground && session != null && mode != FloatingWindowMode.Hidden
}

/**
 * 全局应用内悬浮预览会话管理器：
 * - 管理预览返回后的折叠胶囊 ↔ 展开操作卡片状态机
 * - 记录当前可恢复的 [BrandyRoute] 与停靠边缘/高度
 * - 应用退后台时自动隐藏应用内悬浮窗（媒体由后台 MediaSession + 实况通知接管）
 */
class PreviewSessionManager(
    private val media: BrandyMediaCoordinator,
) {
    private val _state = MutableStateFlow(FloatingPreviewState())
    val state: StateFlow<FloatingPreviewState> = _state.asStateFlow()

    private val _pendingRestore = MutableStateFlow<BrandyRoute?>(null)
    val pendingRestore: StateFlow<BrandyRoute?> = _pendingRestore.asStateFlow()

    /** 当次会话内已通过大文件确认的文件 ID 集合（避免左右滑页或悬浮窗恢复时重复弹窗）。 */
    private val confirmedLargeIds = mutableSetOf<String>()

    fun isLargeFileConfirmed(id: String): Boolean = id in confirmedLargeIds
    fun markLargeFileConfirmed(id: String) {
        confirmedLargeIds.add(id)
    }

    fun minimize(session: FloatingPreviewSession, startExpanded: Boolean = session.type == PreviewType.Video) {
        if (!session.type.isMedia) return
        _state.update {
            it.copy(
                session = session,
                mode = if (startExpanded) FloatingWindowMode.ExpandedCard else FloatingWindowMode.CollapsedPill,
            )
        }
    }

    fun setFullScreenActive(routeSessionId: String? = null) {
        _state.update { current ->
            if (current.session == null) current
            else if (routeSessionId == null || current.session.id == routeSessionId) {
                current.copy(mode = FloatingWindowMode.Hidden)
            } else {
                current
            }
        }
    }

    fun expand() {
        _state.update {
            if (it.session != null) it.copy(mode = FloatingWindowMode.ExpandedCard) else it
        }
    }

    fun collapse() {
        _state.update {
            if (it.session != null) it.copy(mode = FloatingWindowMode.CollapsedPill) else it
        }
    }

    fun toggleVideoCardSize() {
        _state.update { it.copy(videoExpandedLarge = !it.videoExpandedLarge) }
    }

    fun updateDockPosition(edge: FloatingDockEdge, verticalFraction: Float) {
        _state.update {
            it.copy(
                dockEdge = edge,
                verticalFraction = verticalFraction.coerceIn(0.14f, 0.84f),
            )
        }
    }

    fun requestRestoreFullScreen() {
        val session = _state.value.session ?: return
        _state.update { it.copy(mode = FloatingWindowMode.Hidden) }
        _pendingRestore.value = session.restoreRoute
    }

    fun consumeRestoreRequest() {
        _pendingRestore.value = null
    }

    fun dismissAndClose(stopMedia: Boolean = true) {
        val current = _state.value.session
        _state.update { it.copy(session = null, mode = FloatingWindowMode.Hidden) }
        if (stopMedia && (current == null || current.type.isMedia)) {
            media.stopAndClear()
        }
    }

    fun onAppForegroundChanged(foreground: Boolean) {
        _state.update { it.copy(isAppForeground = foreground) }
    }
}
