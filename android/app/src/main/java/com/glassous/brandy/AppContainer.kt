package com.glassous.brandy

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.glassous.brandy.core.network.ApiClient
import com.glassous.brandy.core.realtime.ConnectionState
import com.glassous.brandy.core.realtime.RealtimeClient
import com.glassous.brandy.core.session.AppPreferences
import com.glassous.brandy.core.session.SessionStore
import com.glassous.brandy.data.local.BrandyDatabase
import com.glassous.brandy.data.local.CacheEntity
import com.glassous.brandy.data.repository.BrandyService
import com.glassous.brandy.data.repository.ChatRepository
import com.glassous.brandy.data.repository.SessionRepository
import com.glassous.brandy.data.repository.SessionState
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BrandyApplication : Application(), coil.ImageLoaderFactory {
    override fun newImageLoader() = coil.ImageLoader.Builder(this)
        .components {
            add(coil.decode.ImageDecoderDecoder.Factory())
            add(coil.decode.VideoFrameDecoder.Factory())
        }
        .build()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs = AppPreferences(context)
    val previewProgress = com.glassous.brandy.feature.preview.media.PreviewProgressStore(appContext)
    val media = com.glassous.brandy.feature.preview.media.BrandyMediaCoordinator(appContext, scope, prefs, previewProgress)
    val previewSession = com.glassous.brandy.feature.preview.floating.PreviewSessionManager(media)
    val sessionStore = SessionStore(context)
    val transfer = com.glassous.brandy.feature.transfer.TransferHost(this)
    private var sessionRef: SessionRepository? = null
    val api = ApiClient(
        baseUrl = BuildConfig.API_BASE,
        tokenProvider = { sessionStore.current() },
        onUnauthorized = { sessionRef?.expire() },
    )
    val service = BrandyService(api)
    val db: BrandyDatabase = Room.databaseBuilder(context.applicationContext, BrandyDatabase::class.java, "brandy.db").build()
    val session = SessionRepository(context, sessionStore, service).also { sessionRef = it }
    val realtime = RealtimeClient(api, scope) { session.expire() }
    val chat = ChatRepository(
        db = db, service = service, realtime = realtime, scope = scope,
        accountId = { session.accountId },
        userId = { (session.state.value as? SessionState.LoggedIn)?.user?.id.orEmpty() },
        userName = { (session.state.value as? SessionState.LoggedIn)?.user?.displayName.orEmpty() },
    )
    val cache = CacheStore(db)

    private var lastAccount: String = ""
    private var lastConnection: ConnectionState = ConnectionState.Disconnected

    init {
        scope.launch {
            session.state.collectLatest { state ->
                when (state) {
                    is SessionState.LoggedIn -> {
                        withContext(Dispatchers.Main) { transfer.start(state.user.id) }
                        val token = sessionStore.current()
                        if (token != null) realtime.connect(token)
                        val changed = lastAccount != state.user.id
                        lastAccount = state.user.id
                        if (changed) scope.launch {
                            runCatching { chat.catchUp(state.user.id) }
                        }
                    }
                    SessionState.LoggedOut -> {
                        withContext(Dispatchers.Main) { transfer.shutdown() }
                        realtime.disconnect()
                        if (lastAccount.isNotBlank()) {
                            chat.clearGroupDetails(lastAccount)
                            lastAccount = ""
                            withContext(Dispatchers.IO) { db.clearAllTables() }
                            chat.setActive(null)
                        }
                    }
                    else -> Unit
                }
            }
        }
        scope.launch {
            realtime.state.collect { state ->
                if (state == ConnectionState.Connected && lastConnection != ConnectionState.Connected) {
                    val account = session.accountId
                    if (account.isNotBlank()) scope.launch {
                        runCatching { chat.catchUp(account) }
                    }
                }
                lastConnection = state
            }
        }
    }

    fun onForeground() {
        transfer.foreground(true)
        chat.setForeground(true)
        media.onAppForegroundChanged(true)
        previewSession.onAppForegroundChanged(true)
        val account = session.accountId
        if (account.isNotBlank() && sessionStore.current() != null) {
            scope.launch {
                runCatching { chat.catchUp(account) }
            }
        }
    }

    fun onBackground() {
        transfer.foreground(false)
        chat.setForeground(false)
        previewSession.onAppForegroundChanged(false)
        media.onAppForegroundChanged(false)
    }
}

class CacheStore(private val db: BrandyDatabase) {
    suspend fun <T> get(account: String, key: String, type: TypeToken<T>): T? {
        if (account.isBlank()) return null
        val raw = db.cache().get(account, key)?.json ?: return null
        return try {
            com.google.gson.Gson().fromJson<T>(raw, type.type)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun put(account: String, key: String, json: String) {
        if (account.isBlank()) return
        db.cache().put(CacheEntity(account, key, json, System.currentTimeMillis()))
    }
}

