package com.glassous.brandy.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.navigation.SecondarySharedOrigin

@Immutable
data class BrandySharedOrigin(
    override val id: String,
    override val containerKey: String,
    override val titleKey: String? = null,
    override val cornerRadius: Dp = 18.dp,
    override val scaleOriginContent: Boolean = true,
) : SecondarySharedOrigin

object BrandyOrigins {
    fun chat(conversationId: String) = BrandySharedOrigin(
        id = "chat_$conversationId",
        containerKey = "brandy_chat_container_$conversationId",
        titleKey = "brandy_chat_title_$conversationId",
        cornerRadius = 16.dp,
    )

    fun friend(userId: String) = BrandySharedOrigin(
        id = "friend_$userId",
        containerKey = "brandy_friend_container_$userId",
        titleKey = "brandy_friend_title_$userId",
        cornerRadius = 16.dp,
    )

    fun group(groupId: String, section: String) = BrandySharedOrigin(
        id = "group_${groupId}_$section",
        containerKey = "brandy_group_${groupId}_$section",
        titleKey = "brandy_group_title_${groupId}_$section",
        cornerRadius = 20.dp,
    )

    fun driveItem(itemId: String) = BrandySharedOrigin(
        id = "drive_$itemId",
        containerKey = "brandy_drive_container_$itemId",
        titleKey = "brandy_drive_title_$itemId",
        cornerRadius = 16.dp,
    )

    val Search = BrandySharedOrigin(
        id = "search",
        containerKey = "brandy_search_container",
        titleKey = null,
        cornerRadius = 22.dp,
        scaleOriginContent = false,
    )

    val ContactRequests = BrandySharedOrigin("contact_requests", "brandy_contact_requests", "brandy_contact_requests_title", 16.dp)
    val ContactAdd = BrandySharedOrigin("contact_add", "brandy_contact_add", "brandy_contact_add_title", 16.dp)
    val GroupNew = BrandySharedOrigin("group_new", "brandy_group_new", "brandy_group_new_title", 16.dp)

    val MeEdit = BrandySharedOrigin("me_edit", "brandy_me_edit_container", "brandy_me_edit_title", 22.dp)
    val MeEditRow = BrandySharedOrigin("me_edit_row", "brandy_me_edit_row_container", "brandy_me_edit_row_title", 18.dp)
    val MeSecurity = BrandySharedOrigin("me_security", "brandy_me_security_container", "brandy_me_security_title", 18.dp)
    val MeVip = BrandySharedOrigin("me_vip", "brandy_me_vip_container", "brandy_me_vip_title", 18.dp)
    val MeQrLogin = BrandySharedOrigin("me_qr_login", "brandy_me_qr_login_container", "brandy_me_qr_login_title", 18.dp)
    val MeAppearance = BrandySharedOrigin("me_appearance", "brandy_me_appearance_container", "brandy_me_appearance_title", 18.dp)
    val MeAbout = BrandySharedOrigin("me_about", "brandy_me_about_container", "brandy_me_about_title", 18.dp)

    val DriveTrash = BrandySharedOrigin("drive_trash", "brandy_drive_trash", "brandy_drive_trash_title", 20.dp)
    val DriveShares = BrandySharedOrigin("drive_shares", "brandy_drive_shares", "brandy_drive_shares_title", 20.dp)
    val DriveOffline = BrandySharedOrigin("drive_offline", "brandy_drive_offline", "brandy_drive_offline_title", 20.dp)
    val DriveTransfer = BrandySharedOrigin("drive_transfer", "brandy_drive_transfer", "brandy_drive_transfer_title", 20.dp)
    val TransferHistory = BrandySharedOrigin("transfer_history", "brandy_transfer_history", null, 24.dp)
}
