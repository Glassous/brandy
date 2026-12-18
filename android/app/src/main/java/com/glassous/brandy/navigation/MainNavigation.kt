package com.glassous.brandy.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.glassous.brandy.AppContainer
import com.glassous.brandy.feature.chat.ChatScreen
import com.glassous.brandy.feature.chats.ChatsScreen
import com.glassous.brandy.feature.contacts.AddFriendScreen
import com.glassous.brandy.feature.contacts.ContactRequestsScreen
import com.glassous.brandy.feature.contacts.ContactsScreen
import com.glassous.brandy.feature.contacts.FriendProfileScreen
import com.glassous.brandy.feature.contacts.NewGroupScreen
import com.glassous.brandy.feature.drive.DriveFileScreen
import com.glassous.brandy.feature.drive.DriveListScreen
import com.glassous.brandy.feature.drive.DriveOfflineScreen
import com.glassous.brandy.feature.drive.DrivePickerScreen
import com.glassous.brandy.feature.drive.DriveSharesScreen
import com.glassous.brandy.feature.drive.DriveTransferScreen
import com.glassous.brandy.feature.drive.DriveTrashScreen
import com.glassous.brandy.feature.groups.GroupAiEditScreen
import com.glassous.brandy.feature.groups.GroupAiScreen
import com.glassous.brandy.feature.groups.GroupAnnouncementScreen
import com.glassous.brandy.feature.groups.GroupEditScreen
import com.glassous.brandy.feature.groups.GroupInviteScreen
import com.glassous.brandy.feature.groups.GroupLogsScreen
import com.glassous.brandy.feature.groups.GroupMemberScreen
import com.glassous.brandy.feature.groups.GroupMembersScreen
import com.glassous.brandy.feature.groups.GroupOverviewScreen
import com.glassous.brandy.feature.me.MeAboutScreen
import com.glassous.brandy.feature.me.MeAppearanceScreen
import com.glassous.brandy.feature.me.MeEditScreen
import com.glassous.brandy.feature.me.MeScreen
import com.glassous.brandy.feature.me.MeSecurityScreen
import com.glassous.brandy.feature.me.MeVipScreen
import com.glassous.brandy.feature.search.SearchScreen
import kotlinx.coroutines.launch

private val topLevelRoutes = setOf(Routes.CHATS, Routes.CONTACTS, Routes.DRIVE, Routes.ME)

private data class Tab(val route: String, val label: String, val selectedIcon: ImageVector, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.CHATS, "聊天", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    Tab(Routes.CONTACTS, "联系人", Icons.Filled.Contacts, Icons.Outlined.Contacts),
    Tab(Routes.DRIVE, "云盘", Icons.Outlined.Folder, Icons.Outlined.Cloud),
    Tab(Routes.ME, "我的", Icons.Filled.Person, Icons.Outlined.PersonOutline),
)

@Composable
fun MainNavigation(container: AppContainer) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val topLevel = route in topLevelRoutes
    val account = container.session.accountId
    val conversations by androidx.compose.runtime.remember(account) { container.chat.observeConversations(account) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val unread = conversations.filter { !it.muted }.sumOf { it.unread }
    val scope = rememberCoroutineScope()

    fun tab(route: String) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun exitGroup(groupId: String) {
        scope.launch { container.chat.deleteLocal(account, "group:$groupId") }
        nav.navigate(Routes.CHATS) {
            popUpTo(Routes.CHATS) { inclusive = false }
            launchSingleTop = true
        }
    }

    Scaffold(
        bottomBar = {
            if (topLevel) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    tabs.forEach { item ->
                        val selected = route == item.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { if (!selected) tab(item.route) },
                            icon = {
                                if (item.route == Routes.CHATS && unread > 0) {
                                    BadgedBox(badge = { Badge { Text(if (unread > 99) "99+" else unread.toString()) } }) {
                                        Icon(if (selected) item.selectedIcon else item.icon, item.label)
                                    }
                                } else Icon(if (selected) item.selectedIcon else item.icon, item.label)
                            },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { outer ->
        // 顶层页内容整体停在底栏上方，避免 FAB 和列表末项被底栏覆盖；列表内部不再重复垫底栏高度。
        val bottom: Dp = 0.dp
        val barHeight = if (topLevel) outer.calculateBottomPadding() else 0.dp
        NavHost(navController = nav, startDestination = Routes.CHATS, modifier = Modifier.fillMaxSize().padding(bottom = barHeight)) {
            composable(Routes.CHATS) {
                ChatsScreen(
                    container = container, bottomPadding = bottom,
                    onOpenChat = { kind, id -> nav.navigate(Routes.chat(kind, id)) },
                    onOpenContacts = { tab(Routes.CONTACTS) },
                    onOpenSearch = { nav.navigate(Routes.SEARCH) },
                    onNewGroup = { nav.navigate(Routes.GROUP_NEW) },
                    onAddFriend = { nav.navigate(Routes.CONTACT_ADD) },
                )
            }
            composable(Routes.CONTACTS) {
                ContactsScreen(
                    container = container, bottomPadding = bottom,
                    onOpenFriend = { nav.navigate(Routes.friend(it)) },
                    onOpenRequests = { nav.navigate(Routes.CONTACT_REQUESTS) },
                    onOpenAdd = { nav.navigate(Routes.CONTACT_ADD) },
                    onNewGroup = { nav.navigate(Routes.GROUP_NEW) },
                )
            }
            composable(Routes.DRIVE) {
                DriveListScreen(
                    container = container, folderId = null, bottomPadding = bottom, onBack = null,
                    onOpenFolder = { nav.navigate(Routes.driveFolder(it)) },
                    onOpenFile = { nav.navigate(Routes.driveFile(it)) },
                    onTrash = { nav.navigate(Routes.DRIVE_TRASH) },
                    onShares = { nav.navigate(Routes.DRIVE_SHARES) },
                    onOffline = { nav.navigate(Routes.DRIVE_OFFLINE) },
                    onTransfer = { nav.navigate(Routes.DRIVE_TRANSFER) },
                    onPicker = { op, id -> nav.navigate(Routes.drivePicker(op, id)) },
                )
            }
            composable(Routes.ME) {
                MeScreen(
                    container = container, bottomPadding = bottom,
                    onEdit = { nav.navigate(Routes.ME_EDIT) },
                    onSecurity = { nav.navigate(Routes.ME_SECURITY) },
                    onVip = { nav.navigate(Routes.ME_VIP) },
                    onAppearance = { nav.navigate(Routes.ME_APPEARANCE) },
                    onAbout = { nav.navigate(Routes.ME_ABOUT) },
                )
            }

            composable(Routes.SEARCH) {
                SearchScreen(
                    container = container, onBack = { nav.popBackStack() },
                    onOpenChat = { kind, id -> nav.navigate(Routes.chat(kind, id)) },
                    onOpenFriend = { nav.navigate(Routes.friend(it)) },
                )
            }
            composable(Routes.CHAT, arguments = listOf(navArgument("kind") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType })) { entry ->
                val kind = entry.arguments?.getString("kind").orEmpty()
                val id = entry.arguments?.getString("id").orEmpty()
                ChatScreen(
                    container = container, kind = kind, targetId = id,
                    onBack = { nav.popBackStack() },
                    onOpenInfo = { if (kind == "group") nav.navigate(Routes.group(id)) else nav.navigate(Routes.friend(id)) },
                )
            }
            composable(Routes.FRIEND, arguments = listOf(navArgument("userId") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("userId").orEmpty()
                FriendProfileScreen(
                    container = container, userId = id, onBack = { nav.popBackStack() },
                    onOpenChat = { kind, target -> nav.navigate(Routes.chat(kind, target)) },
                    onDeleted = { nav.popBackStack() },
                )
            }
            composable(Routes.CONTACT_REQUESTS) { ContactRequestsScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.CONTACT_ADD) { AddFriendScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.GROUP_NEW) {
                NewGroupScreen(container, onBack = { nav.popBackStack() }) { group ->
                    scope.launch {
                        container.chat.ensureConversation(account, "group", group.id, group.title, group.avatar)
                        nav.navigate(Routes.chat("group", group.id)) {
                            popUpTo(Routes.GROUP_NEW) { inclusive = true }
                        }
                    }
                }
            }

            composable(Routes.GROUP, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("groupId").orEmpty()
                GroupOverviewScreen(
                    container = container, groupId = id, onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate(Routes.groupEdit(id)) },
                    onAnnouncement = { nav.navigate(Routes.groupAnnouncement(id)) },
                    onMembers = { nav.navigate(Routes.groupMembers(id)) },
                    onInvite = { nav.navigate(Routes.groupInvite(id)) },
                    onAi = { nav.navigate(Routes.groupAi(id)) },
                    onLogs = { nav.navigate(Routes.groupLogs(id)) },
                    onExit = { exitGroup(id) },
                )
            }
            composable(Routes.GROUP_EDIT, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                GroupEditScreen(container, entry.arguments?.getString("groupId").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable(Routes.GROUP_ANNOUNCEMENT, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                GroupAnnouncementScreen(container, entry.arguments?.getString("groupId").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable(Routes.GROUP_MEMBERS, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("groupId").orEmpty()
                GroupMembersScreen(container, id, onBack = { nav.popBackStack() }, onOpenMember = { nav.navigate(Routes.groupMember(id, it)) })
            }
            composable(Routes.GROUP_MEMBER, arguments = listOf(navArgument("groupId") { type = NavType.StringType }, navArgument("userId") { type = NavType.StringType })) { entry ->
                GroupMemberScreen(container, entry.arguments?.getString("groupId").orEmpty(), entry.arguments?.getString("userId").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable(Routes.GROUP_INVITE, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                GroupInviteScreen(container, entry.arguments?.getString("groupId").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable(Routes.GROUP_AI, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("groupId").orEmpty()
                GroupAiScreen(container, id, onBack = { nav.popBackStack() }, onAdd = { nav.navigate(Routes.groupAiNew(id)) }, onEdit = { nav.navigate(Routes.groupAiEdit(id, it)) })
            }
            composable(Routes.GROUP_AI_NEW, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                GroupAiEditScreen(container, entry.arguments?.getString("groupId").orEmpty(), null, onBack = { nav.popBackStack() })
            }
            composable(Routes.GROUP_AI_EDIT, arguments = listOf(navArgument("groupId") { type = NavType.StringType }, navArgument("aiId") { type = NavType.StringType })) { entry ->
                GroupAiEditScreen(container, entry.arguments?.getString("groupId").orEmpty(), entry.arguments?.getString("aiId").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable(Routes.GROUP_LOGS, arguments = listOf(navArgument("groupId") { type = NavType.StringType })) { entry ->
                GroupLogsScreen(container, entry.arguments?.getString("groupId").orEmpty(), onBack = { nav.popBackStack() })
            }

            composable(Routes.DRIVE_FOLDER, arguments = listOf(navArgument("folderId") { type = NavType.StringType })) { entry ->
                DriveListScreen(
                    container = container, folderId = entry.arguments?.getString("folderId").orEmpty(), bottomPadding = 0.dp,
                    onBack = { nav.popBackStack() },
                    onOpenFolder = { nav.navigate(Routes.driveFolder(it)) },
                    onOpenFile = { nav.navigate(Routes.driveFile(it)) },
                    onTrash = { nav.navigate(Routes.DRIVE_TRASH) }, onShares = { nav.navigate(Routes.DRIVE_SHARES) },
                    onOffline = { nav.navigate(Routes.DRIVE_OFFLINE) }, onTransfer = { nav.navigate(Routes.DRIVE_TRANSFER) },
                    onPicker = { op, id -> nav.navigate(Routes.drivePicker(op, id)) },
                )
            }
            composable(Routes.DRIVE_FILE, arguments = listOf(navArgument("itemId") { type = NavType.StringType })) { entry ->
                val id = entry.arguments?.getString("itemId").orEmpty()
                DriveFileScreen(
                    container = container, itemId = id, onBack = { nav.popBackStack() },
                    onPicker = { op, itemId -> nav.navigate(Routes.drivePicker(op, itemId)) },
                    onDeleted = { nav.popBackStack() },
                )
            }
            composable(Routes.DRIVE_TRASH) { DriveTrashScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.DRIVE_SHARES) { DriveSharesScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.DRIVE_OFFLINE) { DriveOfflineScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.DRIVE_TRANSFER) { DriveTransferScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.DRIVE_PICKER, arguments = listOf(navArgument("operation") { type = NavType.StringType }, navArgument("itemId") { type = NavType.StringType })) { entry ->
                DrivePickerScreen(container, entry.arguments?.getString("operation").orEmpty(), entry.arguments?.getString("itemId").orEmpty(), onBack = { nav.popBackStack() })
            }

            composable(Routes.ME_EDIT) { MeEditScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.ME_SECURITY) { MeSecurityScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.ME_VIP) { MeVipScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.ME_APPEARANCE) { MeAppearanceScreen(container, onBack = { nav.popBackStack() }) }
            composable(Routes.ME_ABOUT) { MeAboutScreen(container, onBack = { nav.popBackStack() }) }
        }
    }
}
