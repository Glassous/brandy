package com.glassous.brandy.navigation

import com.glassous.brandy.data.model.DiskItemDto

sealed interface BrandyRoute {
    data object Search : BrandyRoute
    data class Chat(val kind: String, val id: String, val name: String = "", val avatar: String = "") : BrandyRoute
    class Media internal constructor(internal val gallery: com.glassous.brandy.feature.chat.ChatGallery) : BrandyRoute
    data class Friend(val userId: String) : BrandyRoute
    data object ContactRequests : BrandyRoute
    data object ContactAdd : BrandyRoute
    data object GroupNew : BrandyRoute

    data class Group(val groupId: String) : BrandyRoute
    data class GroupEdit(val groupId: String) : BrandyRoute
    data class GroupAnnouncement(val groupId: String) : BrandyRoute
    data class GroupMembers(val groupId: String) : BrandyRoute
    data class GroupMember(val groupId: String, val userId: String) : BrandyRoute
    data class GroupAi(val groupId: String) : BrandyRoute
    data class GroupAiNew(val groupId: String) : BrandyRoute
    data class GroupAiEdit(val groupId: String, val aiId: String) : BrandyRoute
    data class GroupLogs(val groupId: String) : BrandyRoute

    data class DriveFolder(val item: DiskItemDto) : BrandyRoute
    data class DriveFile(val item: DiskItemDto) : BrandyRoute
    data object DriveTrash : BrandyRoute
    data object DriveShares : BrandyRoute
    data object DriveOffline : BrandyRoute
    data object DriveTransfer : BrandyRoute
    data object TransferHistory : BrandyRoute
    class TransferPreview internal constructor(internal val file: com.glassous.brandy.feature.transfer.TransferFile) : BrandyRoute
    data class DrivePicker(val operation: String, val itemId: String) : BrandyRoute

    data object MeEdit : BrandyRoute
    data object MeSecurity : BrandyRoute
    data object MeVip : BrandyRoute
    data class QrLogin(val initialUuid: String = "") : BrandyRoute
    data object MeAppearance : BrandyRoute
    data object MeAbout : BrandyRoute
}
