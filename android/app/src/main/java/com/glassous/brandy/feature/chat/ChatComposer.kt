package com.glassous.brandy.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.previewOf
import com.glassous.glescompose.glass.glassSurface
import com.glassous.glescompose.topbar.BottomEdgeFeather
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

private val ControlSize = 48.dp
private val SegmentGap = 6.dp
private val FieldPadding = 14.dp

@Composable
internal fun ChatTimelineLayout(
    timeline: @Composable (bottomPadding: Dp) -> Unit,
    composer: @Composable (Backdrop) -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val background = MaterialTheme.colorScheme.background
    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val overlay = subcompose("composer") { composer(backdrop) }.single()
            .measure(constraints.copy(minHeight = 0))
        val messages = subcompose("timeline") {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(background)) {
                timeline(overlay.height.toDp())
            }
        }.single().measure(constraints)

        layout(messages.width, messages.height) {
            messages.placeRelative(0, 0)
            overlay.placeRelative(0, messages.height - overlay.height)
        }
    }
}

@Composable
internal fun ChatComposer(
    vm: ChatViewModel,
    backdrop: Backdrop,
    onOpenAttachments: () -> Unit,
    onOpenEmoji: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = colors.surfaceContainerHigh.copy(alpha = 0.55f)
    val showSend = vm.draft.text.isNotBlank() || vm.pendingAttachments.isNotEmpty()

    Box(Modifier.fillMaxWidth().imePadding()) {
        BottomEdgeFeather(Modifier.matchParentSize())
        Layout(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            content = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    vm.quote?.let { quote ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = SegmentGap)
                                .glassSurface(backdrop, { RoundedCornerShape(18.dp) }, tint),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(start = FieldPadding, top = 6.dp, bottom = 6.dp)) {
                                Text("引用 ${quote.senderName.ifBlank { "消息" }}", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                                Text(previewOf(quote.content, quote.recalled), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { vm.quote = null }) { Icon(Icons.Filled.Close, "取消引用") }
                        }
                    }
                    if (vm.pendingAttachments.isNotEmpty() || vm.readingAttachments || vm.attachmentError != null) {
                        PendingAttachments(vm, backdrop, tint, Modifier.padding(bottom = SegmentGap))
                    }
                }
                ComposerControls(vm, backdrop, tint, showSend, onOpenAttachments, onOpenEmoji)
            },
        ) { (accessories, controls), constraints ->
            val main = controls.measure(constraints.copy(minHeight = 0))
            val extra = accessories.measure(constraints.copy(minHeight = 0, maxHeight = constraints.maxHeight - main.height))
            layout(main.width, extra.height + main.height) {
                extra.placeRelative(0, 0)
                main.placeRelative(0, extra.height)
            }
        }
    }
}

@Composable
private fun ComposerControls(
    vm: ChatViewModel,
    backdrop: Backdrop,
    tint: Color,
    showSend: Boolean,
    onOpenAttachments: () -> Unit,
    onOpenEmoji: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val actionCount = if (showSend) 2 else 1
    val segmentShape = RoundedCornerShape(24.dp)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compactTextWidth = with(LocalDensity.current) {
            maxWidth.roundToPx() - ControlSize.roundToPx() * (actionCount + 1) -
                SegmentGap.roundToPx() * 2 - FieldPadding.roundToPx() * 2
        }
        // Measure against the compact width even while expanded so a soft wrap stays expanded.
        val expanded = remember(vm.draft.text, compactTextWidth, measurer, textStyle) {
            compactTextWidth <= 0 || measurer.measure(
                text = AnnotatedString(vm.draft.text.toString()),
                style = textStyle,
                maxLines = 2,
                constraints = Constraints(maxWidth = compactTextWidth),
            ).lineCount > 1
        }
        val panel = if (expanded) Modifier.glassSurface(backdrop, { RoundedCornerShape(26.dp) }, tint) else Modifier
        val segment = if (expanded) Modifier else Modifier.glassSurface(backdrop, { segmentShape }, tint)

        Layout(
            modifier = Modifier.fillMaxWidth().then(panel),
            content = {
                BasicTextField(
                    state = vm.draft,
                    modifier = segment,
                    textStyle = textStyle,
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = if (expanded) 5 else 1),
                    cursorBrush = SolidColor(colors.primary),
                    decorator = { inner ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = ControlSize)
                                .padding(horizontal = FieldPadding, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (vm.draft.text.isEmpty()) Text("发消息…", style = textStyle, color = colors.onSurfaceVariant, maxLines = 1)
                            inner()
                        }
                    },
                )
                Box(segment) {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onOpenEmoji, modifier = Modifier.size(ControlSize)) {
                        Icon(Icons.Outlined.EmojiEmotions, "表情")
                    }
                }
                Row(segment) {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onOpenAttachments, modifier = Modifier.size(ControlSize)) {
                        Icon(Icons.Filled.Add, "添加附件")
                    }
                    if (showSend) {
                        val enabled = !vm.sending && !vm.readingAttachments
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = vm::send, enabled = enabled, modifier = Modifier.size(ControlSize)) {
                            Box(
                                Modifier.size(36.dp).background(
                                    if (enabled) colors.primary else colors.surfaceContainerHighest, CircleShape,
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send, "发送",
                                    modifier = Modifier.size(18.dp),
                                    tint = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
        ) { (field, emoji, actions), constraints ->
            val width = constraints.maxWidth
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val emojiButton = emoji.measure(loose)
            val actionButtons = actions.measure(loose)
            val gap = SegmentGap.roundToPx()
            val buttonsHeight = maxOf(emojiButton.height, actionButtons.height)
            val inputWidth = if (expanded) width else (width - emojiButton.width - actionButtons.width - gap * 2).coerceAtLeast(0)
            val inputMaxHeight = if (expanded) (constraints.maxHeight - buttonsHeight).coerceAtLeast(0) else constraints.maxHeight
            val input = field.measure(loose.copy(minWidth = inputWidth, maxWidth = inputWidth, maxHeight = inputMaxHeight))
            val height = if (expanded) input.height + buttonsHeight else maxOf(input.height, buttonsHeight)
            layout(width, height) {
                input.placeRelative(0, if (expanded) 0 else (height - input.height) / 2)
                emojiButton.placeRelative(
                    if (expanded) 0 else input.width + gap,
                    if (expanded) input.height else (height - emojiButton.height) / 2,
                )
                actionButtons.placeRelative(width - actionButtons.width, if (expanded) input.height else (height - actionButtons.height) / 2)
            }
        }
    }
}

@Composable
private fun PendingAttachments(
    vm: ChatViewModel,
    backdrop: Backdrop,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val files = vm.pendingAttachments
    val colors = MaterialTheme.colorScheme
    var preview by remember { mutableStateOf<ChatAttachment?>(null) }
    Column(modifier.fillMaxWidth().glassSurface(backdrop, { RoundedCornerShape(20.dp) }, tint)) {
        if (vm.readingAttachments || vm.attachmentError != null) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (vm.readingAttachments) {
                    LoadingIndicator(Modifier.padding(end = 8.dp).size(18.dp))
                    Text("正在读取附件…", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(vm.attachmentError.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.error)
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = vm::clearAttachmentError) { Icon(Icons.Filled.Close, "关闭附件提示") }
                }
            }
        }
        if (files.size > 1) {
            Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ToggleButton(checked = !vm.combineAttachments, onCheckedChange = { vm.combineAttachments = false },
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(), enabled = !vm.sending) { Text("分开发送") }
                ToggleButton(checked = vm.combineAttachments, onCheckedChange = { vm.combineAttachments = true },
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(), enabled = !vm.sending) { Text("合并发送") }
            }
        }
        if (files.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(files, key = { it.id }) { file ->
                    Surface(shape = RoundedCornerShape(14.dp), color = colors.surfaceContainerHighest, modifier = Modifier.width(168.dp)) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (file.fileType == "image") {
                                    AsyncImage(
                                        model = file.previewModel, contentDescription = "预览 ${file.name}", contentScale = ContentScale.Crop,
                                        modifier = Modifier.padding(start = 8.dp).size(36.dp).clip(RoundedCornerShape(8.dp)).clickable { preview = file },
                                    )
                                } else {
                                    val icon = if (file.fileType == "audio" || file.fileType == "video") Icons.Outlined.PlayCircleOutline else Icons.Outlined.Description
                                    Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.padding(start = 8.dp).size(36.dp))
                                }
                                Column(Modifier.weight(1f).padding(start = 6.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                                    Text(file.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        file.failure ?: file.progress?.let { "上传中 $it%" } ?: formatFileSize(file.size),
                                        color = if (file.failure != null) colors.error else colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!vm.sending) {
                                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { vm.removeAttachment(file.id) }, modifier = Modifier.size(40.dp)) {
                                        Icon(Icons.Filled.Close, "移除 ${file.name}", Modifier.size(18.dp))
                                    }
                                }
                            }
                            file.progress?.let { percent ->
                                LinearWavyProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
    }
    preview?.let { file ->
        Dialog(onDismissRequest = { preview = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(shape = RoundedCornerShape(20.dp), modifier = Modifier.padding(20.dp).fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(file.name, Modifier.weight(1f).padding(start = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { preview = null }) { Icon(Icons.Filled.Close, "关闭预览") }
                    }
                    AsyncImage(
                        model = file.previewModel, contentDescription = file.name, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 480.dp),
                    )
                }
            }
        }
    }
}
