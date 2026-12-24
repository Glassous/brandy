package com.glassous.brandy.data.model

import com.google.gson.annotations.SerializedName
import java.time.Instant
import java.time.OffsetDateTime

internal object Times {
    fun parse(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(value).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .getOrDefault(0L)
    }
}

data class User(
    val id: String = "",
    val username: String = "",
    val nickname: String = "",
    val avatar: String = "",
    val email: String = "",
    val bio: String = "",
    val gender: String = "",
    val birthday: String = "",
    val country: String = "",
    val city: String = "",
    val website: String = "",
    val job: String = "",
    @SerializedName("custom_transfer_path") val customTransferPath: String = "",
    @SerializedName("is_vip") val isVip: Boolean = false,
    @SerializedName("vip_expires_at") val vipExpiresAt: String? = null,
    @SerializedName("disk_used") val diskUsed: Long? = null,
    @SerializedName("disk_limit") val diskLimit: Long? = null,
    @SerializedName("created_at") val createdAt: String? = null,
) {
    val displayName: String get() = nickname.ifBlank { username }
}

data class ChatSessionDto(
    @SerializedName("friend_id") val friendId: String = "",
    @SerializedName("friend_name") val friendName: String = "",
    @SerializedName("friend_remark") val friendRemark: String = "",
    @SerializedName("friend_avatar") val friendAvatar: String = "",
    @SerializedName("group_id") val groupId: String = "",
    @SerializedName("group_name") val groupName: String = "",
    @SerializedName("group_avatar") val groupAvatar: String = "",
    @SerializedName("is_group") val isGroup: Boolean = false,
    @SerializedName("last_message") val lastMessage: String = "",
    @SerializedName("last_msg_time") val lastMsgTime: String = "",
    @SerializedName("unread_count") val unreadCount: Long = 0,
)

data class FriendDto(
    val id: String = "",
    val username: String = "",
    val nickname: String = "",
    val remark: String = "",
    val avatar: String = "",
    @SerializedName("created_at") val createdAt: String = "",
) {
    val displayName: String get() = remark.ifBlank { nickname.ifBlank { username } }
}

data class FriendRequestDto(
    @SerializedName("request_id") val requestId: String = "",
    @SerializedName("sender_id") val senderId: String = "",
    @SerializedName("sender_username") val senderUsername: String = "",
    @SerializedName("sender_nickname") val senderNickname: String = "",
    @SerializedName("sender_avatar") val senderAvatar: String = "",
    @SerializedName("created_at") val createdAt: String = "",
)

data class MessageDto(
    val id: String = "",
    @SerializedName("sender_id") val senderId: String = "",
    @SerializedName("receiver_id") val receiverId: String = "",
    @SerializedName("group_id") val groupId: String = "",
    val content: String = "",
    @SerializedName("sender_name") val senderName: String = "",
    @SerializedName("sender_avatar") val senderAvatar: String = "",
    @SerializedName("is_recalled") val isRecalled: Boolean = false,
    @SerializedName("is_edited") val isEdited: Boolean = false,
    @SerializedName("quote_id") val quoteId: String = "",
    @SerializedName("quote_sender_name") val quoteSenderName: String = "",
    @SerializedName("quote_content") val quoteContent: String = "",
    val reactions: Map<String, List<String>> = emptyMap(),
    @SerializedName("created_at") val createdAt: String = "",
)

data class GroupDto(
    val id: String = "",
    val name: String = "",
    @SerializedName("owner_id") val ownerId: String = "",
    val admins: List<String> = emptyList(),
    val members: List<User> = emptyList(),
    @SerializedName("ai_members") val aiMembers: List<AiMemberDto> = emptyList(),
    val announcement: String = "",
    @SerializedName("mute_all") val muteAll: Boolean = false,
    @SerializedName("muted_members") val mutedMembers: Map<String, MuteInfoDto> = emptyMap(),
    @SerializedName("pinned_message_ids") val pinnedMessageIds: List<String> = emptyList(),
    @SerializedName("ai_enabled") val aiEnabled: Boolean? = null,
    @SerializedName("ai_model") val aiModel: String = "",
    @SerializedName("ai_context_size") val aiContextSize: Int = 30,
    @SerializedName("created_at") val createdAt: String = "",
    val avatar: String = "",
) {
    val title: String get() = name.ifBlank { members.take(3).joinToString("、") { it.displayName }.ifBlank { "群聊" } }
}

data class MuteInfoDto(val muted_by: String = "", val muted_at: String = "")

data class AiMemberDto(
    val id: String = "",
    val name: String = "",
    val personality: String = "",
    val avatar: String = "",
    @SerializedName("user_id") val userId: String = "",
)

data class GroupLogDto(
    val id: String = "",
    val action: String = "",
    val details: String = "",
    @SerializedName("operator_name") val operatorName: String = "",
    @SerializedName("operator_nickname") val operatorNickname: String = "",
    @SerializedName("created_at") val createdAt: String = "",
)

data class DiskItemDto(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val size: Long = 0,
    val sha256: String = "",
    @SerializedName("mime_type") val mimeType: String = "",
    val url: String = "",
    @SerializedName("cos_key") val cosKey: String = "",
    @SerializedName("created_at") val createdAt: String = "",
    @SerializedName("updated_at") val updatedAt: String = "",
    @SerializedName("deleted_at") val deletedAt: String? = null,
)

data class TrashResponse(
    val items: List<DiskItemDto> = emptyList(),
    val total: Int = 0,
)

data class ShareDto(
    val id: String = "",
    val code: String = "",
    val name: String = "",
    val type: String = "",
    val size: Long = 0,
    val status: String = "",
    @SerializedName("has_password") val hasPassword: Boolean = false,
    @SerializedName("expires_at") val expiresAt: String? = null,
    @SerializedName("view_count") val viewCount: Long = 0,
    @SerializedName("transfer_count") val transferCount: Long = 0,
    @SerializedName("created_at") val createdAt: String = "",
)

data class ShareCreateResponse(val share: ShareDto? = null)

data class VersionDto(
    @SerializedName("version_code") val versionCode: Int = 0,
    @SerializedName("version_name") val versionName: String = "",
    @SerializedName("download_url") val downloadUrl: String = "",
    val description: String = "",
)

data class UrlTransferTask(
    @SerializedName("task_id") val taskId: String = "",
    val status: String = "",
    val progress: Int = 0,
    @SerializedName("error_message") val errorMessage: String = "",
)

data class StickerDto(
    val id: String = "",
    val url: String = "",
    @SerializedName("created_at") val createdAt: String = "",
)

data class GamePlayerDto(
    @SerializedName("user_id") val userId: String = "",
    val nickname: String = "",
    val avatar: String = "",
    val score: Int = 0,
)

data class GameRoundDto(
    @SerializedName("round_num") val roundNum: Int = 0,
    val moves: Map<String, Any?> = emptyMap(),
    @SerializedName("winner_id") val winnerId: String = "",
)

data class GameDto(
    val id: String = "",
    val type: String = "",
    @SerializedName("chat_id") val chatId: String = "",
    @SerializedName("is_group") val isGroup: Boolean = false,
    @SerializedName("creator_id") val creatorId: String = "",
    @SerializedName("creator_name") val creatorName: String = "",
    val status: String = "",
    val players: List<GamePlayerDto> = emptyList(),
    val rounds: List<GameRoundDto> = emptyList(),
    @SerializedName("max_rounds") val maxRounds: Int = 0,
    @SerializedName("current_round") val currentRound: Int = 0,
    @SerializedName("winner_id") val winnerId: String = "",
    @SerializedName("winner_name") val winnerName: String = "",
    @SerializedName("require_decisive_win") val requireDecisiveWin: Boolean = false,
)

data class TokenResponse(val token: String = "")
data class MessageResponse(val message: String = "")

data class SearchResultDto(
    val id: String = "",
    @SerializedName("sender_id") val senderId: String = "",
    val content: String = "",
    @SerializedName("created_at") val createdAt: String = "",
    @SerializedName("sender_name") val senderName: String = "",
    @SerializedName("chat_id") val chatId: String = "",
    @SerializedName("chat_name") val chatName: String = "",
    @SerializedName("chat_avatar") val chatAvatar: String = "",
    @SerializedName("is_group") val isGroup: Boolean = false,
)

data class VipStatusDto(
    @SerializedName("is_vip") val isVip: Boolean = false,
    val effective: Boolean = false,
    val level: String = "free",
    @SerializedName("vip_expires_at") val vipExpiresAt: String? = null,
    @SerializedName("main_quota_bytes") val mainQuotaBytes: Long = 0,
    @SerializedName("recycle_quota_bytes") val recycleQuotaBytes: Long = 0,
    @SerializedName("recycle_days") val recycleDays: Int = 30,
) {
    val isPermanent: Boolean get() = effective && vipExpiresAt.isNullOrBlank()
    val isExpired: Boolean get() = isVip && !effective
}

data class DiskUsageDto(
    @SerializedName("used_space") val usedSpace: Long = 0,
    @SerializedName("limit_space") val limitSpace: Long = 0,
    @SerializedName("over_space") val overSpace: Long = 0,
    @SerializedName("available_space") val availableSpace: Long = 0,
    val level: String = "free",
    @SerializedName("recycle_used_space") val recycleUsedSpace: Long = 0,
    @SerializedName("recycle_limit") val recycleLimit: Long = 0,
    @SerializedName("recycle_over_space") val recycleOverSpace: Long = 0,
    @SerializedName("recycle_available") val recycleAvailable: Long = 0,
    @SerializedName("recycle_days") val recycleDays: Int = 30,
)

data class FolderCrumbDto(
    val id: String = "",
    val name: String = "",
)

data class TransferCheckResponse(
    val transferred: Boolean = false,
)

data class SystemSettingsDto(
    @SerializedName("free_main_quota_bytes") val freeMainQuotaBytes: Long = 0,
    @SerializedName("free_recycle_quota_bytes") val freeRecycleQuotaBytes: Long = 0,
    @SerializedName("free_recycle_days") val freeRecycleDays: Int = 30,
    @SerializedName("vip_main_quota_bytes") val vipMainQuotaBytes: Long = 0,
    @SerializedName("vip_recycle_quota_bytes") val vipRecycleQuotaBytes: Long = 0,
    @SerializedName("vip_recycle_days") val vipRecycleDays: Int = 30,
)

data class ShareItemDto(
    val id: String = "",
    val name: String = "",
    val type: String = "",
    val size: Long = 0,
    val url: String = "",
)

data class QrEnvelope<T>(
    val code: Int = 0,
    val data: T? = null,
)

data class QrScanData(
    val status: String = "",
    val nickname: String = "",
    val avatar: String = "",
)

data class QrConfirmData(
    val status: String = "",
)

data class UserSessionDto(
    @SerializedName("session_id") val sessionId: String = "",
    @SerializedName("device_name") val deviceName: String = "",
    val ip: String = "",
    val method: String = "",
    @SerializedName("is_current") val isCurrent: Boolean = false,
    @SerializedName("last_seen_at") val lastSeenAt: String = "",
    @SerializedName("expires_at") val expiresAt: String = "",
    @SerializedName("created_at") val createdAt: String = "",
)

data class UserSessionsResponse(val sessions: List<UserSessionDto> = emptyList())

data class UserPreferencesDto(
    @SerializedName("pinned_chats") val pinnedChats: List<String> = emptyList(),
    @SerializedName("hidden_chats") val hiddenChats: List<String> = emptyList(),
    @SerializedName("muted_chats") val mutedChats: List<String> = emptyList(),
    val theme: Map<String, Any?> = emptyMap(),
)

data class GroupAiConfigDto(
    @SerializedName("ai_enabled") val aiEnabled: Boolean = true,
    @SerializedName("ai_model") val aiModel: String = "",
    @SerializedName("ai_context_size") val aiContextSize: Int = 30,
)

data class DiskSearchResponse(
    val items: List<DiskItemDto> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val limit: Int = 50,
)

data class DiskTaskItemDto(
    val id: String = "",
    val status: String = "",
    val filename: String = "",
    val size: Long = 0,
    val progress: Int = 0,
    @SerializedName("error_message") val errorMessage: String = "",
    @SerializedName("updated_at") val updatedAt: String = "",
)

data class DiskTasksResponse(val tasks: List<DiskTaskItemDto> = emptyList())

data class InstantUploadResponse(
    val hit: Boolean = false,
    val item: DiskItemDto? = null,
)

data class ReactionResponse(val reactions: Map<String, List<String>> = emptyMap())

data class GroupItemsResponse(val items: List<DiskItemDto> = emptyList())

data class PinnedMessagesResponse(val messages: List<MessageDto> = emptyList())
