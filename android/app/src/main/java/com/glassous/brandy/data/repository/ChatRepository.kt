package com.glassous.brandy.data.repository

import androidx.room.withTransaction
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.core.realtime.ConnectionState
import com.glassous.brandy.core.realtime.RealtimeClient
import com.glassous.brandy.core.realtime.RealtimeEvent
import com.glassous.brandy.data.local.BrandyDatabase
import com.glassous.brandy.data.local.ConversationEntity
import com.glassous.brandy.data.local.MessageDao
import com.glassous.brandy.data.local.MessageEntity
import com.glassous.brandy.data.local.MessageStatus
import com.glassous.brandy.data.model.ChatSessionDto
import com.glassous.brandy.data.model.GroupDto
import com.glassous.brandy.data.model.MessageDto
import com.glassous.brandy.data.model.Times
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class ChatRepository(
    private val db: BrandyDatabase,
    private val service: BrandyService,
    private val realtime: RealtimeClient,
    private val scope: CoroutineScope,
    private val accountId: () -> String,
    private val userId: () -> String,
    private val userName: () -> String,
) {
    private val conversations = db.conversations()
    private val messages = db.messages()
    private val syncMutex = Mutex()

    private class GroupDetails {
        val state = MutableStateFlow<GroupDto?>(null)
        val request = Mutex()
    }
    private val groupDetails = ConcurrentHashMap<Pair<String, String>, GroupDetails>()

    private val _activeConversation = MutableStateFlow<String?>(null)
    val activeConversation: StateFlow<String?> = _activeConversation
    private val _foreground = MutableStateFlow(false)
    val foreground: StateFlow<Boolean> = _foreground
    val groupEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val friendEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val typingEvents = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 32)
    val readReceiptEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val reactionEvents = MutableSharedFlow<Pair<String, Map<String, List<String>>>>(extraBufferCapacity = 32)
    val aiStreamEvents = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 128)

    init {
        scope.launch {
            realtime.events.collect { event -> handleEvent(event) }
        }
        scope.launch {
            realtime.state.collect { state ->
                if (state != ConnectionState.Connected) {
                    val account = accountId().ifBlank { return@collect }
                    val pending = messages.allPending(account)
                    pending.forEach { messages.setStatus(it.localId, MessageStatus.UNCERTAIN) }
                }
            }
        }
    }

    fun setForeground(value: Boolean) { _foreground.value = value }
    fun setActive(conversationId: String?) { _activeConversation.value = conversationId }

    fun conversationId(kind: String, targetId: String) = "$kind:$targetId"

    fun observeConversations(account: String) = conversations.observeAll(account)
    fun observeConversation(account: String, id: String) = conversations.observe(account, id)
    fun observeGroupDetails(account: String, groupId: String): StateFlow<GroupDto?> =
        groupDetails.getOrPut(account to groupId, ::GroupDetails).state

    suspend fun loadGroupDetails(account: String, groupId: String, refresh: Boolean = false): GroupDto {
        val entry = groupDetails.getOrPut(account to groupId, ::GroupDetails)
        return entry.request.withLock {
            if (!refresh) entry.state.value?.let { return@withLock it }
            val group = service.group(groupId)
            if (account == accountId()) {
                entry.state.value = group
                updateConversationInfo(account, "group", groupId, group.title, group.avatar)
            }
            group
        }
    }

    fun clearGroupDetails(account: String) {
        groupDetails.keys.removeAll { it.first == account }
    }
    fun observeMessages(account: String, conversationId: String, limit: Int, offset: Int = 0) =
        messages.observePage(account, conversationId, limit, offset)
    suspend fun messageCount(account: String, conversationId: String) = messages.count(account, conversationId)
    suspend fun conversation(account: String, id: String) = conversations.get(account, id)

    suspend fun ensureConversation(account: String, kind: String, targetId: String, title: String, avatar: String = "") {
        val id = conversationId(kind, targetId)
        if (conversations.get(account, id) == null) {
            conversations.upsert(ConversationEntity(accountId = account, id = id, kind = kind, targetId = targetId, title = title.ifBlank { if (kind == "group") "群聊" else "聊天" }, avatar = avatar))
        }
    }

    suspend fun upsertSyncedConversation(account: String, dto: ChatSessionDto) {
        val kind = if (dto.isGroup) "group" else "friend"
        val targetId = if (dto.isGroup) dto.groupId else dto.friendId
        if (targetId.isBlank()) return
        val id = conversationId(kind, targetId)
        val existing = conversations.get(account, id)
        val title = (if (dto.isGroup) dto.groupName else dto.friendRemark.ifBlank { dto.friendName }).ifBlank { existing?.title ?: "聊天" }
        val avatar = if (dto.isGroup) dto.groupAvatar else dto.friendAvatar
        val lastAt = Times.parse(dto.lastMsgTime)
        val preview = dto.lastMessage.takeIf { it.isNotBlank() } ?: existing?.lastPreview.orEmpty()
        val newer = existing != null && lastAt > existing.lastAt
        val serverUnread = dto.unreadCount.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        conversations.upsert(
            existing?.copy(
                title = title, avatar = avatar.ifBlank { existing.avatar }, lastPreview = preview, lastAt = maxOf(existing.lastAt, lastAt),
                // 离线期间新到的好友消息：按较新的服务端时间校准未读；已读会话不会因滞后的 unread_count 重新长出角标。
                unread = if (newer && !dto.isGroup) maxOf(existing.unread, serverUnread) else existing.unread,
            ) ?: ConversationEntity(
                accountId = account, id = id, kind = kind, targetId = targetId, title = title, avatar = avatar,
                lastPreview = preview, lastAt = lastAt, unread = if (kind == "friend") serverUnread else 0,
            )
        )
    }

    suspend fun refreshConversations(account: String, markMissing: Boolean = false) {
        syncMutex.withLock {
            val remote = service.sessions()
            remote.forEach { upsertSyncedConversation(account, it) }
            if (markMissing) {
                val ids = remote.map { conversationId(if (it.isGroup) "group" else "friend", if (it.isGroup) it.groupId else it.friendId) }.toSet()
                conversations.list(account).filter { it.syncedAt > 0 && it.id !in ids }.forEach {
                    conversations.delete(account, it.id)
                    messages.deleteConversation(account, it.id)
                }
            }
            conversations.list(account).forEach { conversations.upsert(it.copy(syncedAt = System.currentTimeMillis())) }
        }
    }

    suspend fun refreshMessages(account: String, kind: String, targetId: String, markRead: Boolean = true, reconcileFailures: Boolean = true) {
        syncMutex.withLock {
            val id = conversationId(kind, targetId)
            val latest = messages.latestServerTime(account, id)
            val since = latest?.let { Instant.ofEpochMilli(it).minusSeconds(2).toString() }
            val remote = service.messages(kind, targetId, since)
            ingestBatch(account, id, remote, fromSync = true, reconcileFailures = reconcileFailures)
            if (remote.isNotEmpty()) {
                val last = remote.last()
                val lastAt = Times.parse(last.createdAt).takeIf { it > 0 } ?: System.currentTimeMillis()
                val existing = conversations.get(account, id)
                if (existing != null) {
                    conversations.upsert(existing.copy(lastPreview = last.content, lastAt = maxOf(existing.lastAt, lastAt)))
                } else {
                    val title = if (kind == "group") "群聊" else last.senderName.ifBlank { "聊天" }
                    conversations.upsert(ConversationEntity(account, id, kind, targetId, title, lastPreview = last.content, lastAt = lastAt))
                }
            }
            if (markRead) conversations.markRead(account, id)
        }
    }

    suspend fun catchUp(account: String) {
        try {
            refreshConversations(account)
            val active = _activeConversation.value
            if (active != null) {
                val conv = conversations.get(account, active)
                if (conv != null) refreshMessages(account, conv.kind, conv.targetId)
            }
            // 其他会话里有断线时未确认的消息：拉一次增量，能对上的转已发送，确认不到才标失败。
            conversations.list(account).filter { it.id != active }.forEach { conv ->
                val unresolved = messages.byStatus(account, conv.id, MessageStatus.UNCERTAIN) + messages.byStatus(account, conv.id, MessageStatus.PENDING)
                if (unresolved.isNotEmpty()) {
                    try { refreshMessages(account, conv.kind, conv.targetId, markRead = false) }
                    catch (e: ApiException) { if (e.isUnauthorized) return }
                }
            }
        } catch (e: ApiException) {
            // 401 已由 ApiClient 触发 onUnauthorized() 退出登录，不能向上抛到顶层协程导致闪退
            if (e.isUnauthorized) return
            // 后台补拉失败时保持现有本地数据，由连接状态提示用户。
        }
    }

    private suspend fun ingestBatch(account: String, conversationId: String, list: List<MessageDto>, fromSync: Boolean, reconcileFailures: Boolean) {
        val me = userId()
        val pending = messages.pending(account, conversationId).toMutableList()
        db.withTransaction {
            for (dto in list) {
                if (dto.id.isBlank()) continue
                val sourceConv = conversationIdOf(account, dto) ?: conversationId
                val existing = messages.byServerId(account, dto.id)
                if (existing != null) {
                    messages.upsert(existing.copy(content = dto.content, recalled = dto.isRecalled, edited = dto.isEdited, status = MessageStatus.SENT))
                    continue
                }
                val created = Times.parse(dto.createdAt).takeIf { it > 0 } ?: System.currentTimeMillis()
                if (dto.senderId == me) {
                    val index = pending.indexOfFirst { it.content == dto.content && abs(it.clientSentAt - created) < 15 * 60_000L }
                    if (index >= 0) {
                        val local = pending.removeAt(index)
                        messages.confirm(local.localId, dto.id, created)
                        messages.upsert(messages.byServerId(account, dto.id)?.copy(quoteId = dto.quoteId, quoteSenderName = dto.quoteSenderName, quoteContent = dto.quoteContent) ?: local)
                        continue
                    }
                }
                val incoming = toEntity(account, sourceConv, dto, created)
                messages.upsert(incoming)
                if (!fromSync) onNewMessage(account, sourceConv, dto)
            }
            if ((fromSync || reconcileFailures) && pending.isNotEmpty()) {
                pending.forEach { messages.setStatus(it.localId, MessageStatus.FAILED) }
            }
        }
    }

    private fun conversationIdOf(account: String, dto: MessageDto): String? {
        if (dto.groupId.isNotBlank()) return conversationId("group", dto.groupId)
        val me = userId()
        val other = when {
            dto.receiverId.isNotBlank() && dto.receiverId != me -> dto.receiverId
            dto.senderId.isNotBlank() && dto.senderId != me -> dto.senderId
            else -> return null
        }
        return conversationId("friend", other)
    }

    private fun toEntity(account: String, conversationId: String, dto: MessageDto, created: Long) = MessageEntity(
        localId = "s_${dto.id}", accountId = account, conversationId = conversationId, serverId = dto.id,
        senderId = dto.senderId, senderName = dto.senderName, senderAvatar = dto.senderAvatar,
        content = dto.content, createdAt = created, status = MessageStatus.SENT,
        recalled = dto.isRecalled, edited = dto.isEdited, quoteId = dto.quoteId,
        quoteSenderName = dto.quoteSenderName, quoteContent = dto.quoteContent,
    )

    private suspend fun onNewMessage(account: String, conversationId: String, dto: MessageDto) {
        val created = Times.parse(dto.createdAt).takeIf { it > 0 } ?: System.currentTimeMillis()
        var conv = conversations.get(account, conversationId)
        if (conv == null) {
            val kind = conversationId.substringBefore(':')
            val target = conversationId.substringAfter(':')
            val title = if (kind == "group") "群聊" else dto.senderName.ifBlank { "聊天" }
            conv = ConversationEntity(account, conversationId, kind, target, title, lastPreview = dto.content, lastAt = created)
            conversations.upsert(conv)
        } else {
            conversations.upsert(conv.copy(lastPreview = dto.content, lastAt = maxOf(conv.lastAt, created)))
        }
        val incoming = dto.senderId != userId()
        if (incoming) {
            if (_activeConversation.value == conversationId && _foreground.value) {
                conversations.markRead(account, conversationId)
            } else {
                conversations.incrementUnread(account, conversationId)
            }
        }
    }

    private suspend fun handleEvent(event: RealtimeEvent) {
        val data = event.data ?: return
        val account = accountId().ifBlank { return }
        when (event.name) {
            "message" -> {
                val dto = gsonFrom(data, MessageDto::class.java) ?: return
                val conv = conversationIdOf(account, dto) ?: return
                ingestBatch(account, conv, listOf(dto), fromSync = false, reconcileFailures = false)
            }
            "message_recall" -> {
                val id = data.get("message_id")?.asString.orEmpty()
                if (id.isNotBlank()) {
                    messages.markRecalled(account, id)
                    updatePreviewIfLatest(account, id, "[已撤回]")
                }
            }
            "message_edit" -> {
                val id = data.get("message_id")?.asString.orEmpty()
                val content = data.get("content")?.asString.orEmpty()
                if (id.isNotBlank()) {
                    messages.markEdited(account, id, content)
                    updatePreviewIfLatest(account, id, content)
                }
            }
            "group_announcement_update", "group_mute_all", "group_mute_member", "group_dissolved", "group_pins_update", "group_space_update" -> {
                val groupId = data.get("group_id")?.asString.orEmpty()
                if (groupId.isNotBlank()) {
                    if (event.name == "group_dissolved") {
                        groupDetails.remove(account to groupId)?.state?.value = null
                        val id = conversationId("group", groupId)
                        messages.deleteConversation(account, id)
                        conversations.delete(account, id)
                    } else groupEvents.tryEmit(groupId)
                }
            }
            "friend_request", "friend_update" -> friendEvents.tryEmit(event.name)
            "typing" -> {
                val sid = data.get("sender_id")?.asString.orEmpty()
                val typing = data.get("is_typing")?.asBoolean ?: false
                if (sid.isNotBlank()) typingEvents.tryEmit(sid to typing)
            }
            "messages_read" -> {
                val rid = data.get("reader_id")?.asString.orEmpty()
                if (rid.isNotBlank()) readReceiptEvents.tryEmit(rid)
            }
            "message_reaction" -> {
                val mid = data.get("message_id")?.asString.orEmpty()
                val rObj = data.getAsJsonObject("reactions")
                if (mid.isNotBlank() && rObj != null) {
                    val map = rObj.entrySet().associate { (k, v) ->
                        k to v.asJsonArray.mapNotNull { runCatching { it.asString }.getOrNull() }
                    }
                    reactionEvents.tryEmit(mid to map)
                }
            }
            "ai_stream_start", "ai_stream_delta", "ai_stream_done" -> {
                aiStreamEvents.tryEmit(event)
                if (event.name == "ai_stream_done") {
                    val dto = gsonFrom(data, MessageDto::class.java)
                    if (dto != null) {
                        val conv = conversationIdOf(account, dto)
                        if (conv != null) ingestBatch(account, conv, listOf(dto), fromSync = false, reconcileFailures = false)
                    }
                }
            }
            else -> Unit
        }
    }

    private suspend fun updatePreviewIfLatest(account: String, serverId: String, preview: String) {
        val existing = messages.byServerId(account, serverId) ?: return
        val convId = existing.conversationId
        val latest = messages.latest(account, convId) ?: return
        if (latest.serverId != serverId) return
        val conv = conversations.get(account, convId) ?: return
        conversations.upsert(conv.copy(lastPreview = preview))
    }

    private fun <T> gsonFrom(data: JsonObject, clazz: Class<T>): T? =
        runCatching { service.api.gson.fromJson(data, clazz) }.getOrNull()

    suspend fun sendMessage(
        account: String, conversationId: String, kind: String, targetId: String, content: String,
        quoteId: String = "", quoteSenderName: String = "", quoteContent: String = "",
    ): Boolean {
        val now = System.currentTimeMillis()
        val localId = UUID.randomUUID().toString()
        val entity = MessageEntity(
            localId = localId, accountId = account, conversationId = conversationId, senderId = userId(),
            senderName = userName(), content = content, createdAt = now, status = MessageStatus.PENDING,
            quoteId = quoteId, quoteSenderName = quoteSenderName, quoteContent = quoteContent, clientSentAt = now,
        )
        messages.upsert(entity)
        val conv = conversations.get(account, conversationId)
        if (conv != null) conversations.upsert(conv.copy(lastPreview = content, lastAt = now)) else conversations.upsert(
            ConversationEntity(account, conversationId, kind, targetId, if (kind == "group") "群聊" else "聊天", lastPreview = content, lastAt = now)
        )
        return transmit(entity, kind, targetId)
    }

    suspend fun retryMessage(entity: MessageEntity, kind: String, targetId: String): Boolean {
        messages.setStatus(entity.localId, MessageStatus.PENDING)
        return transmit(entity.copy(status = MessageStatus.PENDING), kind, targetId)
    }

    private fun transmit(entity: MessageEntity, kind: String, targetId: String): Boolean {
        val data = JsonObject().apply {
            addProperty("content", entity.content)
            if (kind == "group") addProperty("group_id", targetId) else addProperty("receiver_id", targetId)
            if (entity.quoteId.isNotBlank()) {
                addProperty("quote_id", entity.quoteId)
                addProperty("quote_sender_name", entity.quoteSenderName)
                addProperty("quote_content", entity.quoteContent)
            }
        }
        val envelope = JsonObject().apply {
            addProperty("event", "message")
            add("data", data)
        }
        val sent = realtime.send(envelope.toString())
        if (!sent) scope.launch { messages.setStatus(entity.localId, MessageStatus.FAILED) }
        return sent
    }

    suspend fun recall(account: String, serverId: String) {
        service.recall(serverId)
        messages.markRecalled(account, serverId)
    }

    suspend fun edit(account: String, serverId: String, content: String) {
        service.edit(serverId, content)
        messages.markEdited(account, serverId, content)
    }

    suspend fun toggleReaction(serverId: String, emoji: String): Map<String, List<String>> =
        service.toggleReaction(serverId, emoji)

    suspend fun markRead(account: String, conversationId: String) = conversations.markRead(account, conversationId)

    suspend fun setDraft(account: String, conversationId: String, draft: String) =
        conversations.updateDraft(account, conversationId, draft)

    suspend fun togglePin(account: String, conversationId: String) {
        val conv = conversations.get(account, conversationId) ?: return
        conversations.updatePinned(account, conversationId, if (conv.pinnedAt > 0) 0L else System.currentTimeMillis())
        syncPreferencesToCloud(account)
    }

    suspend fun toggleMute(account: String, conversationId: String) {
        val conv = conversations.get(account, conversationId) ?: return
        conversations.updateMuted(account, conversationId, !conv.muted)
        syncPreferencesToCloud(account)
    }

    private fun syncPreferencesToCloud(account: String) {
        scope.launch {
            runCatching {
                val all = conversations.list(account)
                val pinned = all.filter { it.pinnedAt > 0 }.map { it.targetId }
                val muted = all.filter { it.muted }.map { it.targetId }
                service.updatePreferences(pinnedChats = pinned, mutedChats = muted)
            }
        }
    }

    suspend fun deleteLocal(account: String, conversationId: String) {
        messages.deleteConversation(account, conversationId)
        conversations.delete(account, conversationId)
    }

    suspend fun updateConversationInfo(account: String, kind: String, targetId: String, title: String, avatar: String = "") {
        val id = conversationId(kind, targetId)
        conversations.updateInfo(account, id, title, avatar.ifBlank { "" })
    }
}
