package com.glassous.brandy.ui.components.preview.viewers

import android.graphics.Typeface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun FontPreviewViewer(
    file: File,
    fileName: String,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var fontFamily by remember(file) { mutableStateOf<FontFamily?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    val sampleState = androidx.compose.foundation.text.input.rememberTextFieldState(
        initialText = "天地玄黄，宇宙洪荒。The quick brown fox jumps over 1234567890.",
    )

    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            runCatching { FontFamily(Typeface.createFromFile(file)) }
                .onSuccess { fontFamily = it }
                .onFailure { error = "字体文件解析失败：${it.message ?: "不支持的字体编码"}" }
        }
    }

    val colors = MaterialTheme.colorScheme
    when {
        error != null -> Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(error.orEmpty(), color = colors.error)
        }
        fontFamily == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        else -> {
            val ff = fontFamily!!
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = topPadding, bottom = bottomPadding + 24.dp, start = 18.dp, end = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = colors.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(fileName, style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
                        Text(
                            text = "Aa 永",
                            fontFamily = ff,
                            fontSize = 52.sp,
                            lineHeight = 58.sp,
                            color = colors.onPrimaryContainer,
                        )
                        Text(
                            text = "ABCDEFGHIJKLMNOPQRSTUVWXYZ\nabcdefghijklmnopqrstuvwxyz\n0123456789 !@#\$%^&*()",
                            fontFamily = ff,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = colors.onPrimaryContainer.copy(alpha = 0.88f),
                        )
                    }
                }

                OutlinedTextField(
                    state = sampleState,
                    label = { Text("自定义实时预览文案") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                )

                val sampleText = sampleState.text.toString().ifBlank { "输入任意文字测试字形" }
                listOf(14, 18, 24, 32, 42).forEach { sz ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${sz}sp", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                            Text(
                                text = sampleText,
                                fontFamily = ff,
                                fontSize = sz.sp,
                                lineHeight = (sz * 1.32f).sp,
                                color = colors.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
