package com.glassous.brandy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.glassous.brandy.ui.icons.AnimatedEmptyInboxIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.glassSurface
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.TopEdgeFeather
import com.glassous.glescompose.topbar.pageTopBarTopPadding

@Composable
fun AppAvatar(url: String, name: String, size: Dp = 48.dp, modifier: Modifier = Modifier) {
    val shape = CircleShape
    Box(
        modifier = modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (url.startsWith("http") || url.startsWith("content://")) {
            AsyncImage(
                model = url, contentDescription = name, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = name.trim().take(1).ifBlank { "?" },
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun LoadingView(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }
}

@Composable
fun EmptyView(title: String, subtitle: String = "", actionLabel: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(72.dp)) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedEmptyInboxIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun ErrorView(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(BrandyIcons.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text(if (message.isBlank()) "加载失败" else message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(shapes = ButtonDefaults.shapes(), onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
fun InlineNotice(text: String, isError: Boolean = false, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text, modifier = Modifier.weight(1f),
                color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (onRetry != null) TextButton(shapes = ButtonDefaults.shapes(), onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
private fun Modifier.topBarGlassChrome(): Modifier {
    val backdrop = LocalPageContentBackdrop.current
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val baseCard = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val tintColor = baseCard.copy(alpha = if (isDark) 0.62f else 0.68f)
    val outlineColor = MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (isDark) 0.36f else 0.28f
    )
    return this
        .glassSurface(
            backdrop = backdrop,
            shape = { CircleShape },
            tintColor = tintColor,
            blurRadius = 14.dp,
            refractionHeight = 10.dp,
            refractionAmount = 20.dp,
            liquidGlassEnabled = liquidGlassEnabled,
            depthEffect = true,
            chromaticAberration = false,
        )
        .border(0.5.dp, outlineColor, CircleShape)
}

@Composable
fun TopBarActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    IconButton(
        shapes = IconButtonDefaults.shapes(),
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(44.dp).topBarGlassChrome(),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        ),
        content = content,
    )
}

@Composable
fun TopBarActionCapsule(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.height(44.dp).topBarGlassChrome(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

@Composable
fun TopBarTextActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val resolvedColor = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
    Box(
        modifier = modifier
            .height(44.dp)
            .topBarGlassChrome()
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = resolvedColor,
            maxLines = 1,
        )
    }
}

@Composable
fun BoxScope.BrandyPageTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    edgeFeatherEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (edgeFeatherEnabled) {
        TopEdgeFeather(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(LocalTopContentInset.current + 88.dp),
        )
    }
    FixedPageTopBar(
        title = title,
        onBack = onBack,
        actions = actions,
        backgroundColor = Color.Transparent,
        edgeFeatherEnabled = false,
        backIcon = BrandyIcons.ArrowBack,
    )
}

@Composable
fun BoxScope.DetailTopBar(
    title: String,
    subtitle: String = "",
    backContentDescription: String = "返回",
    edgeFeatherEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val nav = LocalBackHandler.current
    BrandyPageTopBar(
        title = if (subtitle.isNotBlank()) "$title ($subtitle)" else title,
        onBack = nav,
        edgeFeatherEnabled = edgeFeatherEnabled,
        actions = actions,
    )
}

@Composable
fun DetailPage(
    title: String,
    onBack: (() -> Unit)?,
    subtitle: String = "",
    edgeFeatherEnabled: Boolean = true,
    includeBottomInset: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    CompositionLocalProvider(LocalBackHandler provides onBack) {
        val topPadding = pageTopBarTopPadding(extra = 4.dp)
        val navBottom = if (includeBottomInset) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        } else {
            0.dp
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .clearFocusOnTapOutside(),
        ) {
            PageBackdropBox(
                modifier = Modifier.fillMaxSize(),
                topBar = {
                    DetailTopBar(
                        title = title,
                        subtitle = subtitle,
                        edgeFeatherEnabled = edgeFeatherEnabled,
                        actions = actions,
                    )
                },
            ) {
                Box(Modifier.fillMaxSize()) {
                    content(PaddingValues(top = topPadding, bottom = navBottom))
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        bottomBar()
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(16.dp),
                    ) {
                        floatingActionButton()
                    }
                }
            }
        }
    }
}

internal val LocalBackHandler = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun SettingRow(
    icon: ImageVector?,
    title: String,
    subtitle: String = "",
    onClick: (() -> Unit)? = null,
    danger: Boolean = false,
    titleModifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val leading: (@Composable () -> Unit)? = icon?.let {
        { Icon(it, null, tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
    }
    val hint: (@Composable () -> Unit)? = if (subtitle.isBlank()) null else { { Text(subtitle) } }
    val label: @Composable () -> Unit = {
        Text(title, modifier = titleModifier, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
    val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    if (onClick != null) {
        ListItem(onClick = onClick, leadingContent = leading, trailingContent = trailing,
            supportingContent = hint, colors = colors, content = label)
    } else {
        ListItem(leadingContent = leading, trailingContent = trailing,
            supportingContent = hint, colors = colors, content = label)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
) {
    val state = remember(password) { TextFieldState(value) }
    val currentValue by rememberUpdatedState(value)
    val update by rememberUpdatedState(onValueChange)
    LaunchedEffect(state, value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != currentValue) update(text)
        }
    }
    if (password) {
        OutlinedSecureTextField(
            state = state, enabled = enabled, modifier = modifier.fillMaxWidth(),
            label = { Text(label) }, shape = MaterialTheme.shapes.medium,
        )
    } else {
        OutlinedTextField(
            state = state, enabled = enabled, modifier = modifier.fillMaxWidth(),
            label = { Text(label) }, shape = MaterialTheme.shapes.medium,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = minLines),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        )
    }
}

@Composable
fun PrimaryActionButton(text: String, onClick: () -> Unit, enabled: Boolean = true, loading: Boolean = false, modifier: Modifier = Modifier) {
    Button(shapes = ButtonDefaults.shapesFor(52.dp), onClick = onClick, enabled = enabled && !loading, modifier = modifier.fillMaxWidth().height(52.dp)) {
        if (loading) {
            LoadingIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun FloatingPrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    loading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val active = enabled && !loading
    Button(
        shapes = ButtonDefaults.shapesFor(52.dp),
        onClick = onClick,
        enabled = active,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 8.dp,
            pressedElevation = 10.dp,
            focusedElevation = 8.dp,
            hoveredElevation = 9.dp,
            disabledElevation = 4.dp,
        ),
        modifier = modifier.fillMaxWidth().height(52.dp),
    ) {
        if (loading) {
            LoadingIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun DangerButton(text: String, onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Button(
        shapes = ButtonDefaults.shapes(), onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
    ) { Text(text) }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    LiquidGlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onConfirm) { Text(confirmLabel, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("取消") } },
    )
}


@Composable
fun SheetAction(
    icon: ImageVector,
    title: String,
    danger: Boolean = false,
    containerColor: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    ListItem(
        content = { Text(title, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) },
        leadingContent = { Icon(icon, null, tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) },
        colors = ListItemDefaults.colors(containerColor = containerColor),
        onClick = onClick,
    )
}

/**
 * Clears focus from any active text field and hides the soft keyboard when tapping
 * outside interactive controls (buttons, text fields, list items consume their own taps).
 */
fun Modifier.clearFocusOnTapOutside(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    pointerInput(focusManager, keyboardController) {
        detectTapGestures {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
}

enum class VipBadgeState { Permanent, Active, Expired }

/**
 * VIP badge aligned with Web VipBadge.tsx / settings.css.
 */
@Composable
fun VipBadge(
    state: VipBadgeState,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isExpired = state == VipBadgeState.Expired
    val containerColor = if (isExpired) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (isExpired) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val label = when {
        compact && !isExpired -> "VIP"
        state == VipBadgeState.Permanent -> "永久VIP"
        state == VipBadgeState.Expired -> "VIP已过期"
        else -> "VIP"
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 2.dp else 3.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (!compact) {
                Icon(
                    imageVector = BrandyIcons.Vip,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = contentColor,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
