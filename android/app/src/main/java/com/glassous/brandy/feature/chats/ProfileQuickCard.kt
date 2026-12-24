package com.glassous.brandy.feature.chats

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import com.glassous.brandy.ui.icons.BrandyIcons
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glassous.brandy.data.local.ConversationEntity
import com.glassous.brandy.data.model.GroupDto
import com.glassous.brandy.data.model.User
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.BrandySpecularGlassCard
import com.glassous.glescompose.navigation.LocalSharedTransitionScope
import com.glassous.glescompose.navigation.LocalSuppressedReturnOriginState
import com.glassous.glescompose.motion.GlesMotion
import androidx.compose.foundation.shape.CircleShape

internal data class QuickProfile(val group: GroupDto? = null, val friend: User? = null)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AnimatedVisibilityScope.conversationAvatar(id: String): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return Modifier
    // The avatar travels outside the row. Detach both ends when the host cancels its return.
    val suppressedOrigin = LocalSuppressedReturnOriginState.current
    val suppressed by remember(id, suppressedOrigin) {
        val origin = BrandyOrigins.chat(id)
        derivedStateOf { suppressedOrigin.value == origin }
    }
    if (suppressed) return Modifier
    return with(shared) {
        Modifier.sharedElement(
            sharedContentState = rememberSharedContentState("conversation-avatar:$id"),
            animatedVisibilityScope = this@conversationAvatar,
            boundsTransform = GlesMotion.sharedBoundsTransform,
            clipInOverlayDuringTransition = OverlayClip(CircleShape),
            zIndexInOverlay = 4f,
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AnimatedVisibilityScope.ProfileQuickCard(
    profile: QuickProfile,
    item: ConversationEntity,
    onPin: () -> Unit,
    onMute: () -> Unit,
    onChat: () -> Unit,
) {
    val groupChat = item.kind == "group"
    val group = profile.group
    val friend = profile.friend
    val failed = group == null && friend == null
    val avatar = conversationAvatar(item.id)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        AppAvatar(item.avatar, item.title, 86.dp, avatar)
        Spacer(Modifier.height(12.dp))
        Text(group?.title ?: item.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        val subtitle = when {
            failed -> "暂时无法获取详细资料"
            group != null -> "${group.members.size} 位成员"
            friend != null -> listOfNotNull(friend.nickname.takeIf { it != item.title && it.isNotBlank() },
                friend.username.takeIf { it.isNotBlank() }?.let { "@$it" }).joinToString(" · ")
            else -> ""
        }
        if (subtitle.isNotBlank()) Text(subtitle, color = secondary, style = MaterialTheme.typography.bodyMedium)
        val bio = group?.announcement ?: friend?.bio.orEmpty()
        if (bio.isNotBlank()) {
            Text(if (groupChat) "群公告\n$bio" else bio, Modifier.padding(top = 10.dp),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onChat, modifier = Modifier.fillMaxWidth()) {
            Text(if (groupChat) "进入群聊" else "发消息")
        }
        Spacer(Modifier.height(10.dp))
        BrandySpecularGlassCard(shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                QuickSwitch(BrandyIcons.Pin, "置顶会话", item.pinnedAt > 0, onPin)
                QuickSwitch(BrandyIcons.BellOff, "消息免打扰", item.muted, onMute)
            }
        }
        group?.let {
            Spacer(Modifier.height(6.dp))
            ProfileField("创建日期", it.createdAt.take(10))
        }
        friend?.let {
            Spacer(Modifier.height(6.dp))
            ProfileField("性别", it.gender)
            ProfileField("生日", it.birthday)
            ProfileField("地区", listOf(it.country, it.city).filter(String::isNotBlank).joinToString(" "))
            ProfileField("网站", it.website)
            ProfileField("职业", it.job)
        }
    }
}

@Composable
private fun ProfileField(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, Modifier.width(88.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun QuickSwitch(icon: ImageVector, label: String, checked: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Switch) { toggle() },
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f).padding(horizontal = 12.dp))
        Switch(checked, onCheckedChange = null)
    }
}
