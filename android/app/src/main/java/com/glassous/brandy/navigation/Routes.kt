package com.glassous.brandy.navigation

import android.net.Uri

object Routes {
    const val CHATS = "chats"
    const val CONTACTS = "contacts"
    const val DRIVE = "drive"
    const val ME = "me"

    const val SEARCH = "search"
    const val CHAT = "chat/{kind}/{id}"
    const val FRIEND = "friend/{userId}"
    const val CONTACT_REQUESTS = "contacts/requests"
    const val CONTACT_ADD = "contacts/add"
    const val GROUP_NEW = "groups/new"

    const val GROUP = "group/{groupId}"
    const val GROUP_EDIT = "group/{groupId}/edit"
    const val GROUP_ANNOUNCEMENT = "group/{groupId}/announcement"
    const val GROUP_MEMBERS = "group/{groupId}/members"
    const val GROUP_MEMBER = "group/{groupId}/member/{userId}"
    const val GROUP_INVITE = "group/{groupId}/invite"
    const val GROUP_AI = "group/{groupId}/ai"
    const val GROUP_AI_NEW = "group/{groupId}/ai/new"
    const val GROUP_AI_EDIT = "group/{groupId}/ai/{aiId}"
    const val GROUP_LOGS = "group/{groupId}/logs"

    const val DRIVE_FOLDER = "drive/folder/{folderId}"
    const val DRIVE_FILE = "drive/file/{itemId}"
    const val DRIVE_TRASH = "drive/trash"
    const val DRIVE_SHARES = "drive/shares"
    const val DRIVE_OFFLINE = "drive/offline"
    const val DRIVE_TRANSFER = "drive/transfer"
    const val DRIVE_PICKER = "drive/picker/{operation}/{itemId}"

    const val ME_EDIT = "me/edit"
    const val ME_SECURITY = "me/security"
    const val ME_VIP = "me/vip"
    const val ME_APPEARANCE = "me/appearance"
    const val ME_ABOUT = "me/about"

    fun chat(kind: String, id: String) = "chat/$kind/${enc(id)}"
    fun friend(id: String) = "friend/${enc(id)}"
    fun group(id: String) = "group/${enc(id)}"
    fun groupEdit(id: String) = "group/${enc(id)}/edit"
    fun groupAnnouncement(id: String) = "group/${enc(id)}/announcement"
    fun groupMembers(id: String) = "group/${enc(id)}/members"
    fun groupMember(groupId: String, userId: String) = "group/${enc(groupId)}/member/${enc(userId)}"
    fun groupInvite(id: String) = "group/${enc(id)}/invite"
    fun groupAi(id: String) = "group/${enc(id)}/ai"
    fun groupAiNew(id: String) = "group/${enc(id)}/ai/new"
    fun groupAiEdit(id: String, aiId: String) = "group/${enc(id)}/ai/${enc(aiId)}"
    fun groupLogs(id: String) = "group/${enc(id)}/logs"
    fun driveFolder(id: String) = "drive/folder/${enc(id)}"
    fun driveFile(id: String) = "drive/file/${enc(id)}"
    fun drivePicker(operation: String, itemId: String) = "drive/picker/$operation/${enc(itemId)}"

    private fun enc(value: String) = Uri.encode(value)
}
