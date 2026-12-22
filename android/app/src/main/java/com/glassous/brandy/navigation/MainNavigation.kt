package com.glassous.brandy.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.glassous.brandy.ui.icons.AnimatedChatNavIcon
import com.glassous.brandy.ui.icons.AnimatedCloudNavIcon
import com.glassous.brandy.ui.icons.AnimatedContactsNavIcon
import com.glassous.brandy.ui.icons.AnimatedProfileNavIcon
import com.glassous.brandy.ui.icons.AnimatedTransferNavIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.glassous.brandy.AppContainer
import com.glassous.brandy.feature.chat.ChatScreen
import com.glassous.brandy.feature.chat.ChatThumbnails
import com.glassous.brandy.feature.chat.LocalChatThumbnails
import com.glassous.brandy.feature.chats.ChatsScreen
import com.glassous.brandy.ui.components.ChatOverlayHost
import com.glassous.glescompose.glass.rememberLiquidGlassActionMenuState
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
import com.glassous.brandy.feature.groups.GroupLogsScreen
import com.glassous.brandy.feature.groups.GroupMemberScreen
import com.glassous.brandy.feature.groups.GroupMembersScreen
import com.glassous.brandy.feature.groups.GroupProfileScreen
import com.glassous.brandy.feature.me.MeAboutScreen
import com.glassous.brandy.feature.me.MeAppearanceScreen
import com.glassous.brandy.feature.me.MeEditScreen
import com.glassous.brandy.feature.me.MeScreen
import com.glassous.brandy.feature.me.MeSecurityScreen
import com.glassous.brandy.feature.me.MeVipScreen
import com.glassous.brandy.feature.me.QrLoginScreen
import com.glassous.brandy.feature.search.SearchScreen
import com.glassous.glescompose.dock.NavigationDock
import com.glassous.glescompose.dock.NavigationDockDefaults
import com.glassous.glescompose.dock.NavigationDockDestination
import com.glassous.glescompose.dock.navigationDockBottomMargin
import com.glassous.glescompose.dock.navigationDockStartPadding
import com.glassous.glescompose.dock.rememberNavigationDockCollapseConnection
import com.glassous.glescompose.dock.rememberNavigationDockCollapseState
import com.glassous.glescompose.glass.LocalRootBackdrop
import com.glassous.glescompose.layout.isTabletDevice
import com.glassous.glescompose.navigation.SecondaryPageDestination
import com.glassous.glescompose.navigation.SecondaryPageHost
import com.glassous.glescompose.navigation.SecondaryPageHostState
import com.glassous.glescompose.navigation.rememberSecondaryPageHostState
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

private class DestinationViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

@Composable
fun MainNavigation(
    container: AppContainer,
    pendingQrUuid: String? = null,
    onQrUuidConsumed: () -> Unit = {},
) {
    val hostState = rememberSecondaryPageHostState(maxDepth = 8)
    val dockCollapseState = rememberNavigationDockCollapseState()
    val account = container.session.accountId
    val conversations by remember(account) { container.chat.observeConversations(account) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val unread = conversations.filter { !it.muted }.sumOf { it.unread }
    val scope = rememberCoroutineScope()
    val stores = remember { mutableStateMapOf<Long, DestinationViewModelStoreOwner>() }

    val pendingRestore by container.previewSession.pendingRestore.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(pendingRestore) {
        val route = pendingRestore
        if (route != null) {
            hostState.push(route, null)
            container.previewSession.consumeRestoreRequest()
        }
    }

    androidx.compose.runtime.LaunchedEffect(pendingQrUuid) {
        if (!pendingQrUuid.isNullOrBlank()) {
            hostState.open(BrandyRoute.QrLogin(pendingQrUuid), BrandyOrigins.MeQrLogin)
            onQrUuidConsumed()
        }
    }

    fun exitGroup(groupId: String) {
        scope.launch { container.chat.deleteLocal(account, "group:$groupId") }
        hostState.closeAll()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(Modifier.fillMaxSize()) {
            SecondaryPageHost(
                state = hostState,
                modifier = Modifier.fillMaxSize(),
                main = {
                    ChatOverlayHost {
                        MainPagerScreen(
                            container = container,
                            unread = unread,
                            dockCollapseState = dockCollapseState,
                            hostState = hostState,
                        )
                    }
                },
            ) { destination ->
                val owner = remember(destination.sessionKey) {
                    stores.getOrPut(destination.sessionKey) { DestinationViewModelStoreOwner() }
                }
                DisposableEffect(destination.sessionKey) {
                    onDispose {
                        val stillInStack = hostState.stack.any { it.sessionKey == destination.sessionKey }
                        if (!stillInStack) {
                            stores.remove(destination.sessionKey)?.viewModelStore?.clear()
                        }
                    }
                }
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    BrandySecondaryDestination(
                        container = container,
                        destination = destination,
                        hostState = hostState,
                        onExitGroup = ::exitGroup,
                    )
                }
            }

            com.glassous.brandy.feature.preview.floating.PreviewFloatingHost(
                container = container,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MainPagerScreen(
    container: AppContainer,
    unread: Int,
    dockCollapseState: com.glassous.glescompose.dock.NavigationDockCollapseState,
    hostState: SecondaryPageHostState,
) {
    val menuState = rememberLiquidGlassActionMenuState()
    val pagerState = rememberPagerState(pageCount = { 5 })
    val invitations by container.transfer.invitations.collectAsStateWithLifecycle()
    val openTransfer by container.transfer.openPage.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(openTransfer) {
        if (openTransfer) {
            pagerState.scrollToPage(3)
            container.transfer.openPage.value = false
        }
    }
    val scope = rememberCoroutineScope()
    val isTablet = isTabletDevice()
    val collapseConnection = rememberNavigationDockCollapseConnection(dockCollapseState)
    val dockBottomMargin = navigationDockBottomMargin() + if (isTablet) 0.dp else 8.dp
    val bottomInset = if (isTablet) 0.dp else NavigationDockDefaults.BarHeight + dockBottomMargin
    // 单独录制 HorizontalPager 内容给 NavigationDock 采样，避免 NavigationDock 采样包含自身的 backdrop 导致 RenderNode 循环栈溢出。
    val dockBackdrop = rememberLayerBackdrop()

    val destinations = remember(unread, invitations) {
        listOf(
            NavigationDockDestination(
                glyph = BrandyIcons.Chat,
                label = "聊天",
                badgeCount = unread,
                iconContent = { selected, tint, mod -> AnimatedChatNavIcon(selected, tint, mod) },
            ),
            NavigationDockDestination(
                glyph = BrandyIcons.Contacts,
                label = "联系人",
                iconContent = { selected, tint, mod -> AnimatedContactsNavIcon(selected, tint, mod) },
            ),
            NavigationDockDestination(
                glyph = BrandyIcons.Cloud,
                label = "云盘",
                iconContent = { selected, tint, mod -> AnimatedCloudNavIcon(selected, tint, mod) },
            ),
            NavigationDockDestination(
                glyph = BrandyIcons.Transfer,
                label = "文件传输",
                badgeCount = invitations,
                iconContent = { selected, tint, mod -> AnimatedTransferNavIcon(selected, tint, mod) },
            ),
            NavigationDockDestination(
                glyph = BrandyIcons.User,
                label = "我的",
                iconContent = { selected, tint, mod -> AnimatedProfileNavIcon(selected, tint, mod) },
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationDockStartPadding(dockCollapseState),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !menuState.expanded,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(collapseConnection)
                .layerBackdrop(dockBackdrop),
            beyondViewportPageCount = 1,
        ) { page ->
            when (page) {
                0 -> ChatsScreen(
                    menuState = menuState,
                    container = container,
                    bottomPadding = bottomInset,
                    active = pagerState.currentPage == 0 && hostState.stack.isEmpty(),
                    onOpenChat = { item ->
                        hostState.open(BrandyRoute.Chat(item.kind, item.targetId, item.title, item.avatar), BrandyOrigins.chat(item.id))
                    },
                    onOpenContacts = { scope.launch { pagerState.animateScrollToPage(1) } },
                    onOpenSearch = { hostState.open(BrandyRoute.Search, BrandyOrigins.Search) },
                    onNewGroup = { hostState.open(BrandyRoute.GroupNew, BrandyOrigins.GroupNew) },
                    onAddFriend = { hostState.open(BrandyRoute.ContactAdd, BrandyOrigins.ContactAdd) },
                    onQrScan = { hostState.open(BrandyRoute.QrLogin(), BrandyOrigins.MeQrLogin) },
                )
                1 -> ContactsScreen(
                    container = container,
                    bottomPadding = bottomInset,
                    onOpenFriend = { userId ->
                        hostState.open(BrandyRoute.Friend(userId), BrandyOrigins.friend(userId))
                    },
                    onOpenRequests = { hostState.open(BrandyRoute.ContactRequests, BrandyOrigins.ContactRequests) },
                    onOpenAdd = { hostState.open(BrandyRoute.ContactAdd, BrandyOrigins.ContactAdd) },
                    onNewGroup = { hostState.open(BrandyRoute.GroupNew, BrandyOrigins.GroupNew) },
                )
                2 -> DriveListScreen(
                    container = container,
                    folder = null,
                    active = pagerState.currentPage == 2 && hostState.stack.isEmpty(),
                    bottomPadding = bottomInset,
                    onBack = null,
                    onOpenFolder = { item -> hostState.open(BrandyRoute.DriveFolder(item), BrandyOrigins.driveItem(item.id)) },
                    onOpenFile = { item -> hostState.open(BrandyRoute.DriveFile(item), BrandyOrigins.driveItem(item.id)) },
                    onTrash = { hostState.open(BrandyRoute.DriveTrash, BrandyOrigins.DriveTrash) },
                    onShares = { hostState.open(BrandyRoute.DriveShares, BrandyOrigins.DriveShares) },
                    onOffline = { hostState.open(BrandyRoute.DriveOffline, BrandyOrigins.DriveOffline) },
                    onTransfer = { hostState.open(BrandyRoute.DriveTransfer, BrandyOrigins.DriveTransfer) },
                    onPicker = { op, id -> hostState.open(BrandyRoute.DrivePicker(op, id), null) },
                )
                3 -> com.glassous.brandy.feature.transfer.TransferPage(
                    container = container,
                    visible = pagerState.currentPage == 3,
                    bottomPadding = bottomInset,
                    onOpenHistory = { hostState.open(BrandyRoute.TransferHistory, BrandyOrigins.TransferHistory) },
                    onPreview = { file -> hostState.open(BrandyRoute.TransferPreview(file), null) },
                )
                4 -> MeScreen(
                    container = container,
                    bottomPadding = bottomInset,
                    onEditCard = { hostState.open(BrandyRoute.MeEdit, BrandyOrigins.MeEdit) },
                    onEdit = { hostState.open(BrandyRoute.MeEdit, BrandyOrigins.MeEditRow) },
                    onSecurity = { hostState.open(BrandyRoute.MeSecurity, BrandyOrigins.MeSecurity) },
                    onVip = { hostState.open(BrandyRoute.MeVip, BrandyOrigins.MeVip) },
                    onAppearance = { hostState.open(BrandyRoute.MeAppearance, BrandyOrigins.MeAppearance) },
                    onAbout = { hostState.open(BrandyRoute.MeAbout, BrandyOrigins.MeAbout) },
                )
            }
        }

        // 不传入 leadingAction（无 AI 助手，不分体）；独立采样 HorizontalPager，避免自引用循环
        CompositionLocalProvider(LocalRootBackdrop provides dockBackdrop) {
            NavigationDock(
                destinations = destinations,
                selectedIndex = pagerState.targetPage,
                onSelected = { index ->
                    if (menuState.expanded) menuState.dismiss()
                    scope.launch { pagerState.animateScrollToPage(index) }
                },
                collapseState = dockCollapseState,
                itemExtent = 54.dp,
                vertical = isTablet,
                leadingAction = null,
                bottomMargin = dockBottomMargin,
                modifier = Modifier.align(if (isTablet) Alignment.CenterStart else Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun BrandySecondaryDestination(
    container: AppContainer,
    destination: SecondaryPageDestination,
    hostState: SecondaryPageHostState,
    onExitGroup: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val account = container.session.accountId
    val pop: () -> Unit = { hostState.pop() }

    when (val route = destination.route as BrandyRoute) {
        BrandyRoute.Search -> SearchScreen(
            container = container,
            onBack = pop,
            onOpenChat = { kind, id -> hostState.push(BrandyRoute.Chat(kind, id), BrandyOrigins.chat("$kind:$id")) },
            onOpenFriend = { hostState.push(BrandyRoute.Friend(it), BrandyOrigins.friend(it)) },
        )

        is BrandyRoute.Media -> com.glassous.brandy.feature.chat.MediaPreview(route.gallery, container, pop)

        is BrandyRoute.Chat -> ChatOverlayHost {
            CompositionLocalProvider(LocalChatThumbnails provides remember { ChatThumbnails() }) {
                ChatScreen(
                    container = container,
                    kind = route.kind,
                    targetId = route.id,
                    initialName = route.name,
                    initialAvatar = route.avatar,
                    onBack = pop,
                    isTopDestination = hostState.stack.lastOrNull()?.sessionKey == destination.sessionKey,
                    onOpenInfo = {
                        if (route.kind == "group") hostState.push(BrandyRoute.Group(route.id), BrandyOrigins.group(route.id, "profile"))
                        else hostState.push(BrandyRoute.Friend(route.id), null)
                    },
                    onNavigateGroupAnnouncement = { hostState.push(BrandyRoute.GroupAnnouncement(route.id), BrandyOrigins.group(route.id, "announcement")) },
                    onNavigateGroupMembers = { hostState.push(BrandyRoute.GroupMembers(route.id), BrandyOrigins.group(route.id, "members")) },
                    onNavigateGroupAi = { hostState.push(BrandyRoute.GroupAi(route.id), BrandyOrigins.group(route.id, "ai")) },
                    onNavigateGroupLogs = { hostState.push(BrandyRoute.GroupLogs(route.id), BrandyOrigins.group(route.id, "logs")) },
                    onExitGroup = { onExitGroup(route.id) },
                    onFriendDeleted = { hostState.closeAll() },
                )
            }
        }

        is BrandyRoute.Friend -> FriendProfileScreen(
            container = container,
            userId = route.userId,
            onBack = pop,
            onOpenChat = { kind, target -> hostState.push(BrandyRoute.Chat(kind, target), null) },
            onDeleted = pop,
        )

        BrandyRoute.ContactRequests -> ContactRequestsScreen(container, onBack = pop)
        BrandyRoute.ContactAdd -> AddFriendScreen(container, onBack = pop)
        BrandyRoute.GroupNew -> NewGroupScreen(container, onBack = pop) { group ->
            scope.launch {
                container.chat.ensureConversation(account, "group", group.id, group.title, group.avatar)
                hostState.replaceTop(BrandyRoute.Chat("group", group.id), null)
            }
        }

        is BrandyRoute.Group -> GroupProfileScreen(
            groupId = route.groupId,
            onBack = pop,
            onEdit = { hostState.push(BrandyRoute.GroupEdit(route.groupId), BrandyOrigins.group(route.groupId, "edit")) },
        )

        is BrandyRoute.GroupEdit -> GroupEditScreen(route.groupId, onBack = pop)
        is BrandyRoute.GroupAnnouncement -> GroupAnnouncementScreen(route.groupId, onBack = pop)
        is BrandyRoute.GroupMembers -> GroupMembersScreen(
            container,
            route.groupId,
            onBack = pop,
            onOpenMember = { hostState.push(BrandyRoute.GroupMember(route.groupId, it), BrandyOrigins.group(route.groupId, "member:$it")) },
        )
        is BrandyRoute.GroupMember -> GroupMemberScreen(container, route.groupId, route.userId, onBack = pop)
        is BrandyRoute.GroupAi -> GroupAiScreen(
            container,
            route.groupId,
            onBack = pop,
            onAdd = { hostState.push(BrandyRoute.GroupAiNew(route.groupId), BrandyOrigins.group(route.groupId, "ai-new")) },
            onEdit = { hostState.push(BrandyRoute.GroupAiEdit(route.groupId, it), BrandyOrigins.group(route.groupId, "ai:$it")) },
        )
        is BrandyRoute.GroupAiNew -> GroupAiEditScreen(container, route.groupId, null, onBack = pop)
        is BrandyRoute.GroupAiEdit -> GroupAiEditScreen(container, route.groupId, route.aiId, onBack = pop)
        is BrandyRoute.GroupLogs -> GroupLogsScreen(container, route.groupId, onBack = pop)

        is BrandyRoute.DriveFolder -> DriveListScreen(
            container = container,
            folder = route.item,
            active = hostState.stack.lastOrNull()?.sessionKey == destination.sessionKey,
            bottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            onBack = pop,
            onOpenFolder = { item -> hostState.push(BrandyRoute.DriveFolder(item), BrandyOrigins.driveItem(item.id)) },
            onOpenFile = { item -> hostState.push(BrandyRoute.DriveFile(item), BrandyOrigins.driveItem(item.id)) },
            onTrash = { hostState.push(BrandyRoute.DriveTrash, null) },
            onShares = { hostState.push(BrandyRoute.DriveShares, null) },
            onOffline = { hostState.push(BrandyRoute.DriveOffline, null) },
            onTransfer = { hostState.push(BrandyRoute.DriveTransfer, null) },
            onPicker = { op, id -> hostState.push(BrandyRoute.DrivePicker(op, id), null) },
        )

        is BrandyRoute.DriveFile -> DriveFileScreen(
            container = container,
            initialItem = route.item,
            onBack = pop,
            onPicker = { op, itemId -> hostState.push(BrandyRoute.DrivePicker(op, itemId), null) },
            onDeleted = pop,
        )

        BrandyRoute.DriveTrash -> DriveTrashScreen(container, onBack = pop)
        BrandyRoute.DriveShares -> DriveSharesScreen(container, onBack = pop)
        BrandyRoute.DriveOffline -> DriveOfflineScreen(container, onBack = pop)
        BrandyRoute.DriveTransfer -> DriveTransferScreen(container, onBack = pop)
        BrandyRoute.TransferHistory -> com.glassous.brandy.feature.transfer.TransferHistoryScreen(
            container = container,
            onBack = pop,
            onPreview = { file -> hostState.push(BrandyRoute.TransferPreview(file), null) },
        )
        is BrandyRoute.TransferPreview -> com.glassous.brandy.feature.transfer.TransferFilePreviewScreen(route.file, pop)
        is BrandyRoute.DrivePicker -> DrivePickerScreen(container, route.operation, route.itemId, onBack = pop)

        BrandyRoute.MeEdit -> MeEditScreen(container, onBack = pop)
        BrandyRoute.MeSecurity -> MeSecurityScreen(container, onBack = pop)
        BrandyRoute.MeVip -> MeVipScreen(container, onBack = pop)
        is BrandyRoute.QrLogin -> QrLoginScreen(container, route.initialUuid, onBack = pop)
        BrandyRoute.MeAppearance -> MeAppearanceScreen(container, onBack = pop)
        BrandyRoute.MeAbout -> MeAboutScreen(container, onBack = pop)
    }
}
