package com.glassous.brandy.feature.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.brandy.AppContainer
import com.glassous.brandy.data.model.FriendDto
import com.glassous.brandy.data.model.GroupDto
import com.glassous.brandy.data.model.User
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.*
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.glescompose.sheet.FloatingBottomSheet
import kotlinx.coroutines.CancellationException

@Composable
internal fun MemberPreview(group: GroupDto, onMembers: () -> Unit, onAdd: () -> Unit) {
    val shape = MaterialTheme.shapes.extraLarge
    SharedCardOriginContainer(BrandyOrigins.group(group.id, "members"), shape, Modifier.padding(horizontal = 12.dp)) { title ->
        Surface(onClick = onMembers, shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("群成员", title, style = MaterialTheme.typography.titleMediumEmphasized)
                    Text("  ${group.members.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.weight(1f))
                    Text("查看全部", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, Modifier.padding(start = 6.dp).size(14.dp))
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val count = (maxWidth / 60.dp).toInt().coerceIn(3, 9)
                    Row(Modifier.fillMaxWidth()) {
                        group.members.take(count - 1).forEach { user ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                AppAvatar(user.avatar, user.displayName, 46.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(user.displayName, Modifier.padding(horizontal = 3.dp), style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Column(Modifier.weight(1f).clickable(onClick = onAdd), horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                                Icon(Icons.Default.Add, "添加成员", Modifier.size(46.dp).padding(11.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("添加", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        val unused = count - group.members.size - 1
                        if (unused > 0) Spacer(Modifier.weight(unused.toFloat()))
                    }
                }
            }
        }
    }
}

private data class GroupLink(val key: String, val label: String, val icon: ImageVector, val hint: String, val open: () -> Unit)

@Composable
internal fun GroupLinks(group: GroupDto, admin: Boolean, profile: () -> Unit, announcement: () -> Unit, ai: () -> Unit, logs: () -> Unit) {
    val links = buildList {
        add(GroupLink("profile", "群资料", Icons.Outlined.Info, group.title, profile))
        add(GroupLink("announcement", "群公告", Icons.Outlined.Campaign, group.announcement.ifBlank { "未设置" }, announcement))
        if (admin) {
            add(GroupLink("ai", "AI 成员", Icons.Outlined.SmartToy, "${group.aiMembers.size} 个", ai))
            add(GroupLink("logs", "管理日志", Icons.Outlined.History, "", logs))
        }
    }
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        links.forEachIndexed { index, link ->
            val shapes = ListItemDefaults.segmentedShapes(index, links.size)
            SharedCardOriginContainer(BrandyOrigins.group(group.id, link.key), shapes.shape) { title ->
                SegmentedListItem(
                    onClick = link.open, shapes = shapes,
                    leadingContent = { Icon(link.icon, null, tint = MaterialTheme.colorScheme.primary) },
                    supportingContent = if (link.hint.isEmpty()) null else {
                        { Text(link.hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, Modifier.size(14.dp)) },
                ) { Text(link.label, title) }
            }
        }
    }
}

@Composable
internal fun MuteAllRow(vm: GroupViewModel, group: GroupDto) {
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(0, 1),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        leadingContent = { Icon(Icons.Outlined.NotificationsOff, null) },
        supportingContent = { Text("开启后仅群主可发言") },
        trailingContent = { LiquidGlassSwitch(checked = group.muteAll, onCheckedChange = vm::muteAll, enabled = !vm.busy) },
    ) { Text("全员禁言") }
}

internal fun GroupViewModel.canChangeMute(group: GroupDto, id: String): Boolean =
    isOwner(group) || group.mutedMembers[id]?.muted_by != "owner"

@Composable
fun GroupMembersScreen(container: AppContainer, groupId: String, onBack: () -> Unit, onOpenMember: (String) -> Unit) {
    val vm = appViewModel(key = "group-members-$groupId") { GroupViewModel(it, groupId) }
    val group = vm.group
    var adding by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var managing by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    DetailPage("群成员", onBack, group?.let { "${it.members.size} 人" }.orEmpty(), actions = {
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { adding = true }, enabled = group != null && !vm.busy) {
            Icon(Icons.Outlined.PersonAdd, "添加成员")
        }
    }) { padding ->
        if (group == null) {
            if (vm.error != null) ErrorView(vm.error.orEmpty(), vm::reload, Modifier.padding(padding))
            else LoadingView(Modifier.padding(padding))
            return@DetailPage
        }
        val members = remember(group, search) {
            val q = search.trim()
            group.members.filter { it.displayName.contains(q, true) || it.username.contains(q, true) }
                .sortedBy { when (it.id) { group.ownerId -> 0; in group.admins -> 1; else -> 2 } }
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                FormTextField(search, { search = it }, "搜索昵称或用户名", Modifier.padding(12.dp))
                vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::reload) }
                if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
                if (vm.isOwner(group)) MuteAllRow(vm, group)
                if (members.isEmpty()) Text("没有匹配的成员", Modifier.padding(20.dp))
            }
            itemsIndexed(members, key = { _, member -> member.id }) { index, member ->
                val role = when (member.id) { group.ownerId -> "群主"; in group.admins -> "管理员"; else -> "群成员" }
                val shapes = ListItemDefaults.segmentedShapes(index, members.size)
                SharedCardOriginContainer(BrandyOrigins.group(groupId, "member:${member.id}"), shapes.shape, Modifier.padding(horizontal = 12.dp)) { title ->
                    SegmentedListItem(
                        shapes = shapes, onClick = { onOpenMember(member.id) },
                        leadingContent = { AppAvatar(member.avatar, member.displayName, 44.dp) },
                        supportingContent = {
                            val status = if (member.id in group.mutedMembers) " · 已禁言" else ""
                            Text("$role$status · @${member.username}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            if (vm.isAdmin(group) && member.id != vm.account && member.id != group.ownerId) {
                                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { managing = member.id }, enabled = !vm.busy) {
                                    Icon(Icons.Default.MoreVert, "管理${member.displayName}")
                                }
                            }
                        },
                    ) { Text(member.displayName, title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
    if (group == null) return
    if (adding) AddMembersSheet(vm, group) { adding = false }
    if (!vm.isAdmin(group)) return
    val targetId = managing ?: removing ?: return
    val target = group.members.firstOrNull { it.id == targetId && it.id != group.ownerId && it.id != vm.account } ?: return
    if (managing != null) MemberActions(vm, container, group, target, onDismiss = { managing = null }, onRemove = { removing = target.id })
    if (removing != null) ConfirmDialog("移出群聊", "确定将 ${target.displayName} 移出群聊吗？", "移出", {
        removing = null
        vm.act("成员已移出") { container.service.removeMember(groupId, target.id) }
    }, { removing = null }, danger = true)
}

@Composable
private fun MemberActions(vm: GroupViewModel, container: AppContainer, group: GroupDto, user: User, onDismiss: () -> Unit, onRemove: () -> Unit) {
    val muted = user.id in group.mutedMembers
    val admin = user.id in group.admins
    FloatingBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = handleTopInset, bottom = 16.dp)) {
            ListItem(leadingContent = { AppAvatar(user.avatar, user.displayName, 44.dp) },
                supportingContent = { Text("@${user.username}") },
                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(user.displayName) }
            if (vm.canChangeMute(group, user.id)) {
                SettingRow(Icons.Outlined.NotificationsOff, if (muted) "解除禁言" else "禁言", onClick = {
                    onDismiss()
                    vm.act(if (muted) "已解除禁言" else "成员已禁言") { container.service.muteMember(group.id, user.id, !muted) }
                })
            } else Text("此成员由群主禁言，仅群主可解除", Modifier.padding(16.dp))
            if (vm.isOwner(group)) SettingRow(Icons.Outlined.ManageAccounts, if (admin) "撤销管理员" else "设为管理员", onClick = {
                onDismiss()
                vm.act("管理员已更新") {
                    if (admin) container.service.removeAdmin(group.id, user.id) else container.service.addAdmin(group.id, user.id)
                }
            })
            SettingRow(Icons.Outlined.PersonRemove, "移出群聊", danger = true, onClick = { onDismiss(); onRemove() })
        }
    }
}

@Composable
internal fun AddMembersSheet(vm: GroupViewModel, group: GroupDto, dismiss: () -> Unit) {
    var friends by remember { mutableStateOf<List<FriendDto>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    LaunchedEffect(attempt) {
        loadError = null
        try {
            friends = vm.friends()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { loadError = e.message ?: "好友加载失败" }
    }
    val eligible = remember(group, friends) {
        val existing = group.members.mapTo(mutableSetOf(vm.account)) { it.id }
        friends.orEmpty().filterNot { it.id in existing }
    }
    val ids = remember(eligible, selected) { selected.intersect(eligible.map { it.id }.toSet()).toList() }
    val results = remember(eligible, query) {
        val q = query.trim()
        eligible.filter { it.displayName.contains(q, true) || it.username.contains(q, true) || it.nickname.contains(q, true) }
    }
    FloatingBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = handleTopInset)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("添加成员", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.addMembers(ids, dismiss) }, enabled = ids.isNotEmpty() && !vm.busy) {
                    Text(if (vm.busy) "添加中…" else "添加 (${ids.size})")
                }
            }
            vm.error?.let { InlineNotice(it, isError = true) }
            when {
                loadError != null -> InlineNotice(loadError.orEmpty(), isError = true, onRetry = { attempt++ }, modifier = Modifier.padding(vertical = 20.dp))
                friends == null -> LoadingView(Modifier.height(140.dp))
                eligible.isEmpty() -> Text("暂无可添加的好友", Modifier.padding(vertical = 26.dp))
                else -> {
                    FormTextField(query, { query = it }, "搜索好友", Modifier.padding(vertical = 8.dp))
                    LazyColumn(Modifier.heightIn(max = 420.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                        if (results.isEmpty()) item { Text("没有匹配的好友", Modifier.padding(16.dp)) }
                        items(results, key = { it.id }) { friend ->
                            val checked = friend.id in selected
                            ListItem(
                                onClick = { selected = if (checked) selected - friend.id else selected + friend.id },
                                enabled = !vm.busy,
                                leadingContent = { AppAvatar(friend.avatar, friend.displayName, 40.dp) },
                                supportingContent = { Text("@${friend.username}") },
                                trailingContent = { Checkbox(checked, onCheckedChange = null) },
                                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            ) { Text(friend.displayName) }
                        }
                    }
                }
            }
        }
    }
}
