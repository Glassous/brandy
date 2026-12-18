package com.glassous.brandy.data.repository

import android.content.Context
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.core.session.SessionStore
import com.glassous.brandy.data.model.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface SessionState {
    data object LoggedOut : SessionState
    data object Restoring : SessionState
    data class LoggedIn(val user: User) : SessionState
    data class Failed(val message: String) : SessionState
}

class SessionRepository(
    context: Context,
    private val store: SessionStore,
    private val service: BrandyService,
) {
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<SessionState>(
        if (store.current() == null) SessionState.LoggedOut else SessionState.Restoring
    )
    val state: StateFlow<SessionState> = _state

    val accountId: String get() = (_state.value as? SessionState.LoggedIn)?.user?.id.orEmpty()

    init {
        if (store.current() != null) restore()
    }

    fun restore() {
        if (store.current() == null) {
            _state.value = SessionState.LoggedOut
            return
        }
        val cached = readCached()
        if (cached != null) {
            _state.value = SessionState.LoggedIn(cached)
            scope.launch { refreshSilently() }
        } else {
            _state.value = SessionState.Restoring
            scope.launch {
                try {
                    val user = service.profile()
                    cache(user)
                    _state.value = SessionState.LoggedIn(user)
                } catch (e: ApiException) {
                    if (!e.isUnauthorized) _state.value = SessionState.Failed(e.message ?: "无法恢复登录")
                }
            }
        }
    }

    private suspend fun refreshSilently() {
        try {
            val user = service.profile()
            cache(user)
            if (_state.value is SessionState.LoggedIn) _state.value = SessionState.LoggedIn(user)
        } catch (e: ApiException) {
            // 保留已缓存的登录态；401 由 ApiClient 统一退出。
            if (e.isUnauthorized) expire()
        }
    }

    suspend fun login(token: String): Result<User> {
        store.save(token)
        return try {
            val user = service.profile()
            cache(user)
            _state.value = SessionState.LoggedIn(user)
            Result.success(user)
        } catch (e: ApiException) {
            if (e.isUnauthorized) _state.value = SessionState.LoggedOut
            else _state.value = SessionState.Failed(e.message ?: "无法读取账号资料")
            Result.failure(e)
        }
    }

    fun updateUser(user: User) {
        cache(user)
        if (_state.value is SessionState.LoggedIn) _state.value = SessionState.LoggedIn(user)
    }

    fun expire() {
        store.clear()
        prefs.edit().clear().apply()
        _state.value = SessionState.LoggedOut
    }

    fun logout() = expire()

    private fun cache(user: User) {
        prefs.edit().putString("profile", service.api.gson.toJson(user)).apply()
    }

    private fun readCached(): User? {
        val raw = prefs.getString("profile", null) ?: return null
        return runCatching { service.api.decode(raw, User::class.java) }.getOrNull()?.takeIf { it.id.isNotBlank() }
    }
}
