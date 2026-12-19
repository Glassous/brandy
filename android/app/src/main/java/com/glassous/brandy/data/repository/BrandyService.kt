package com.glassous.brandy.data.repository

import android.content.Context
import android.net.Uri
import com.glassous.brandy.core.network.ApiClient
import com.glassous.brandy.data.model.AiMemberDto
import com.glassous.brandy.data.model.ChatSessionDto
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.data.model.FriendDto
import com.glassous.brandy.data.model.FriendRequestDto
import com.glassous.brandy.data.model.GroupDto
import com.glassous.brandy.data.model.GroupLogDto
import com.glassous.brandy.data.model.MessageDto
import com.glassous.brandy.data.model.MessageResponse
import com.glassous.brandy.data.model.ShareCreateResponse
import com.glassous.brandy.data.model.ShareDto
import com.glassous.brandy.data.model.TokenResponse
import com.glassous.brandy.data.model.TrashResponse
import com.glassous.brandy.data.model.UrlTransferTask
import com.glassous.brandy.data.model.User
import com.glassous.brandy.data.model.VersionDto
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BrandyService(val api: ApiClient) {
    // Auth
    suspend fun sendCode(email: String, purpose: String) {
        api.text("/api/auth/send-code", "POST", mapOf("email" to email, "purpose" to purpose), auth = false)
    }

    suspend fun auth(path: String, body: Map<String, Any?>): String {
        val raw = api.text(path, "POST", body, auth = false)
        return api.decode(raw, TokenResponse::class.java).token.ifBlank { error("登录响应无效") }
    }

    // Profile
    suspend fun profile(): User = api.get("/api/user/profile")
    suspend fun updateProfile(body: Map<String, Any?>): User = api.put("/api/user/profile", body)
    suspend fun changePassword(old: String, new: String) {
        api.text("/api/user/change-password", "POST", mapOf("old_password" to old, "new_password" to new))
    }

    suspend fun uploadAvatar(context: Context, uri: Uri): User {
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri) ?: "image/jpeg"
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取图片")
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("avatar", "avatar." + when (mime) { "image/png" -> "png"; "image/webp" -> "webp"; "image/gif" -> "gif"; else -> "jpg" },
                    bytes.toRequestBody(mime.toMediaType()))
                .build()
            val request = okhttp3.Request.Builder().url(apiBase + "/api/user/avatar")
                .header("Authorization", "Bearer " + apiToken)
                .post(body).build()
            val response = api.http.newCall(request).execute()
            response.use {
                val text = it.body?.string().orEmpty()
                if (!it.isSuccessful) {
                    val msg = runCatching { api.gson.fromJson(text, Map::class.java)["error"] as? String }.getOrNull()
                    throw com.glassous.brandy.core.network.ApiException(it.code, msg ?: "头像上传失败")
                }
            }
        }
        return profile()
    }

    private val apiBase: String get() = api.baseUrlValue
    private val apiToken: String get() = api.tokenValue().orEmpty()

    suspend fun userById(id: String): User = api.get("/api/users/search?id=" + enc(id))

    suspend fun searchUsers(q: String): List<User> {
        // 后端按完整用户名精确查找并返回单个对象；不存在时返回空结果。
        val raw = try { api.text("/api/users/search?username=" + enc(q.trim().lowercase())) }
        catch (e: com.glassous.brandy.core.network.ApiException) { if (e.statusCode == 404) return emptyList() else throw e }
        return listOfNotNull(api.decode(raw, User::class.java).takeIf { it.id.isNotBlank() })
    }

    // Contacts
    suspend fun friends(): List<FriendDto> = api.getList("/api/friends")
    suspend fun friendRequests(): List<FriendRequestDto> = api.getList("/api/friends/requests")
    suspend fun sendFriendRequest(username: String) {
        api.text("/api/friends/request", "POST", mapOf("username" to username))
    }
    suspend fun handleFriendRequest(id: String, status: String) {
        api.text("/api/friends/requests/$id", "PUT", mapOf("status" to status))
    }
    suspend fun updateRemark(id: String, remark: String) {
        api.text("/api/friends/$id/remark", "PUT", mapOf("remark" to remark))
    }
    suspend fun deleteFriend(id: String) { api.text("/api/friends/$id", "DELETE") }

    // Chats
    suspend fun sessions(): List<ChatSessionDto> = api.getList("/api/chats")
    suspend fun messages(kind: String, targetId: String, since: String? = null): List<MessageDto> {
        val path = if (kind == "group") "/api/groups/$targetId/messages" else "/api/chats/$targetId/messages"
        return api.getList(if (since.isNullOrBlank()) path else "$path?since=" + enc(since))
    }
    suspend fun recall(id: String) { api.text("/api/chats/messages/$id/recall", "POST", mapOf<String, Any>()) }
    suspend fun edit(id: String, content: String) { api.text("/api/chats/messages/$id/edit", "PUT", mapOf("content" to content)) }
    suspend fun searchMessages(q: String): List<com.glassous.brandy.data.model.SearchResultDto> = api.getList("/api/chats/search?query=" + enc(q))

    // Groups
    suspend fun group(id: String): GroupDto = api.get("/api/groups/$id")
    suspend fun groups(): List<GroupDto> = api.getList("/api/groups")
    suspend fun createGroup(name: String, members: List<String>): GroupDto =
        api.post("/api/groups", mapOf("name" to name, "members" to members))
    suspend fun updateGroup(id: String, name: String?, avatar: String?) {
        val changes = buildMap {
            if (name != null) put("name", name)
            if (avatar != null) put("avatar", avatar)
        }
        if (changes.isNotEmpty()) api.text("/api/groups/$id", "PUT", changes)
    }
    suspend fun updateAnnouncement(id: String, text: String) { api.text("/api/groups/$id/announcement", "PUT", mapOf("announcement" to text)) }
    suspend fun addMembers(id: String, members: List<String>) { api.text("/api/groups/$id/members", "POST", mapOf("members" to members)) }
    suspend fun removeMember(id: String, userId: String) { api.text("/api/groups/$id/members/$userId", "DELETE") }
    suspend fun addAdmin(id: String, userId: String) { api.text("/api/groups/$id/admins", "POST", mapOf("user_id" to userId)) }
    suspend fun removeAdmin(id: String, userId: String) { api.text("/api/groups/$id/admins/$userId", "DELETE") }
    suspend fun muteAll(id: String, mute: Boolean) { api.text("/api/groups/$id/mute-all", "POST", mapOf("mute_all" to mute)) }
    suspend fun muteMember(id: String, userId: String, mute: Boolean) { api.text("/api/groups/$id/mute-member", "POST", mapOf("user_id" to userId, "mute" to mute)) }
    suspend fun dissolve(id: String) { api.text("/api/groups/$id/dissolve", "DELETE") }
    suspend fun addAi(id: String, name: String, personality: String): AiMemberDto =
        api.post("/api/groups/$id/ai-members", mapOf("name" to name, "personality" to personality))
    suspend fun updateAi(id: String, aiId: String, name: String, personality: String) {
        api.text("/api/groups/$id/ai-members/$aiId", "PUT", mapOf("name" to name, "personality" to personality))
    }
    suspend fun removeAi(id: String, aiId: String) { api.text("/api/groups/$id/ai-members/$aiId", "DELETE") }
    suspend fun groupLogs(id: String): List<GroupLogDto> = api.getList("/api/groups/$id/logs")
    suspend fun leaveGroup(id: String, userId: String) { api.text("/api/groups/$id/members/$userId", "DELETE") }

    // Disk
    suspend fun diskItems(parentId: String?): List<DiskItemDto> =
        api.getList(if (parentId.isNullOrBlank()) "/api/disk/items" else "/api/disk/items?parent_id=$parentId")
    suspend fun diskUsage(): com.glassous.brandy.data.model.DiskUsageDto = api.get("/api/disk/usage")
    suspend fun folderPath(id: String): List<com.glassous.brandy.data.model.FolderCrumbDto> =
        api.getList("/api/disk/folders/$id/path")
    suspend fun batchDeleteItems(ids: List<String>) {
        api.text("/api/disk/items/batch-delete", "POST", mapOf("item_ids" to ids))
    }
    suspend fun saveChatFileToDisk(
        cosKey: String,
        name: String,
        size: Long,
        parentId: String = "root",
    ) {
        api.text(
            "/api/disk/save-chat-file",
            "POST",
            mapOf("cos_key" to cosKey, "name" to name, "size" to size, "parent_id" to parentId),
        )
    }
    suspend fun checkChatTransfer(cosKey: String): Boolean =
        api.get<com.glassous.brandy.data.model.TransferCheckResponse>(
            "/api/disk/check-chat-transfer?cos_key=" + enc(cosKey),
        ).transferred
    suspend fun checkTransfer(originId: String): Boolean =
        api.get<com.glassous.brandy.data.model.TransferCheckResponse>(
            "/api/disk/check-transfer/$originId",
        ).transferred
    suspend fun shareItems(code: String, parentId: String? = null): List<com.glassous.brandy.data.model.ShareItemDto> {
        val raw = api.text(
            if (parentId.isNullOrBlank()) "/api/share/$code/items" else "/api/share/$code/items?parent_id=$parentId",
            auth = false,
        )
        return runCatching {
            val type = object : com.google.gson.reflect.TypeToken<List<com.glassous.brandy.data.model.ShareItemDto>>() {}.type
            api.gson.fromJson<List<com.glassous.brandy.data.model.ShareItemDto>>(raw, type)
        }.getOrElse {
            val map = api.gson.fromJson(raw, Map::class.java)
            val itemsJson = api.gson.toJson(map["items"] ?: emptyList<Any>())
            val type = object : com.google.gson.reflect.TypeToken<List<com.glassous.brandy.data.model.ShareItemDto>>() {}.type
            api.gson.fromJson(itemsJson, type)
        }
    }
    suspend fun trash(): TrashResponse = api.get("/api/disk/trash")
    suspend fun createFolder(name: String, parentId: String?) {
        api.text("/api/disk/folders", "POST", mapOf<String, Any?>("name" to name, "parent_id" to (parentId ?: "root")))
    }
    suspend fun renameItem(id: String, name: String) { api.text("/api/disk/items/$id", "PUT", mapOf("name" to name)) }
    suspend fun deleteItem(id: String) { api.text("/api/disk/items/$id", "DELETE") }
    suspend fun moveItems(ids: List<String>, target: String) {
        api.text("/api/disk/items/move", "POST", mapOf("item_ids" to ids, "target_parent_id" to target))
    }
    suspend fun copyItems(ids: List<String>, target: String) {
        api.text("/api/disk/items/copy", "POST", mapOf("item_ids" to ids, "target_parent_id" to target))
    }
    suspend fun restoreTrash(id: String) { api.text("/api/disk/trash/$id/restore", "POST", mapOf<String, Any>()) }
    suspend fun deleteTrash(id: String) { api.text("/api/disk/trash/$id", "DELETE") }
    suspend fun clearTrash() { api.text("/api/disk/trash/clear", "POST", mapOf<String, Any>()) }
    suspend fun myShares(): List<ShareDto> = api.getList("/api/disk/share/mine")
    suspend fun createShare(itemId: String): ShareDto =
        api.post<ShareCreateResponse>("/api/disk/share/create", mapOf("item_id" to itemId)).share ?: error("分享响应无效")
    suspend fun cancelShare(id: String) { api.text("/api/disk/share/$id", "DELETE") }
    suspend fun shareToFriend(itemId: String, friendId: String) {
        api.text("/api/disk/share/friend", "POST", mapOf("item_id" to itemId, "friend_id" to friendId))
    }
    suspend fun shareInfo(code: String): Map<String, Any?> =
        api.fromJson(api.text("/api/share/$code", auth = false), Map::class.java)
    suspend fun transferShare(code: String, itemIds: List<String>, target: String) {
        api.text("/api/disk/share/$code/transfer", "POST", mapOf("item_ids" to itemIds, "target_parent_id" to target))
    }
    suspend fun startUrlTransfer(url: String, target: String): UrlTransferTask =
        api.post("/api/disk/url-transfer", mapOf("url" to url, "parent_id" to target))
    suspend fun urlTransferStatus(id: String): UrlTransferTask = api.get("/api/disk/url-transfer/status/$id")

    // Stickers & games
    suspend fun stickers(): List<com.glassous.brandy.data.model.StickerDto> = api.getList("/api/stickers")
    suspend fun addSticker(url: String): com.glassous.brandy.data.model.StickerDto =
        api.post("/api/stickers", mapOf("url" to url))
    suspend fun deleteSticker(id: String) { api.text("/api/stickers/$id", "DELETE") }
    suspend fun createGame(
        type: String,
        chatId: String,
        isGroup: Boolean,
        bestOf: Int = 3,
        decisiveWin: Boolean = false,
    ): com.glassous.brandy.data.model.GameDto = api.post(
        "/api/games",
        mapOf(
            "type" to type,
            "chat_id" to chatId,
            "is_group" to isGroup,
            "best_of" to bestOf,
            "decisive_win" to decisiveWin,
        ),
    )
    suspend fun game(id: String): com.glassous.brandy.data.model.GameDto = api.get("/api/games/$id")
    suspend fun joinGame(id: String): com.glassous.brandy.data.model.GameDto =
        api.post("/api/games/$id/join", mapOf<String, Any>())
    suspend fun makeMove(id: String, move: Any): com.glassous.brandy.data.model.GameDto =
        api.post("/api/games/$id/move", mapOf("move" to move))

    // Misc
    suspend fun version(): VersionDto = api.get("/api/app/version")
    suspend fun vipStatus(): com.glassous.brandy.data.model.VipStatusDto = api.get("/api/vip/status")
    suspend fun systemSettings(): com.glassous.brandy.data.model.SystemSettingsDto = api.get("/api/system/settings")
    suspend fun redeemVip(code: String) { api.text("/api/vip/redeem", "POST", mapOf("code" to code)) }
    suspend fun scanQr(uuid: String): com.glassous.brandy.data.model.QrScanData {
        val raw = api.text("/api/auth/qr/scan", "POST", mapOf("uuid" to uuid))
        val type = object : com.google.gson.reflect.TypeToken<com.glassous.brandy.data.model.QrEnvelope<com.glassous.brandy.data.model.QrScanData>>() {}.type
        return api.gson.fromJson<com.glassous.brandy.data.model.QrEnvelope<com.glassous.brandy.data.model.QrScanData>>(raw, type).data
            ?: com.glassous.brandy.data.model.QrScanData(status = "scanned")
    }
    suspend fun confirmQr(uuid: String) {
        api.text("/api/auth/qr/confirm", "POST", mapOf("uuid" to uuid))
    }

    private fun enc(value: String) = java.net.URLEncoder.encode(value, "UTF-8")
}
