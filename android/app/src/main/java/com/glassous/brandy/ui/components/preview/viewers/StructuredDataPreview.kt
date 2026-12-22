package com.glassous.brandy.ui.components.preview.viewers

import android.content.Intent
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal data class IcsEventInfo(
    val summary: String,
    val start: String,
    val end: String,
    val location: String,
    val description: String,
)

internal data class VCardInfo(
    val fullName: String,
    val phones: List<String>,
    val emails: List<String>,
    val organization: String,
    val title: String,
    val note: String,
)

internal data class TimedLine(val time: String, val text: String)

internal fun parseIcsEvents(raw: String): List<IcsEventInfo> {
    val events = mutableListOf<IcsEventInfo>()
    val unfolded = raw.replace(Regex("\r?\n[ \t]"), "")
    val regex = Regex("BEGIN:VEVENT(.*?)END:VEVENT", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    regex.findAll(unfolded).forEach { m ->
        val block = m.groupValues[1]
        fun field(key: String): String = Regex("""(?im)^$key(?:;[^:]*)?:(.*)$""")
            .find(block)?.groupValues?.getOrNull(1)?.trim()?.replace("\\n", "\n").orEmpty()
        events.add(
            IcsEventInfo(
                summary = field("SUMMARY").ifBlank { "未命名日程" },
                start = field("DTSTART"),
                end = field("DTEND"),
                location = field("LOCATION"),
                description = field("DESCRIPTION"),
            ),
        )
    }
    return events
}

internal fun parseVCards(raw: String): List<VCardInfo> {
    val cards = mutableListOf<VCardInfo>()
    val unfolded = raw.replace(Regex("\r?\n[ \t]"), "")
    val regex = Regex("BEGIN:VCARD(.*?)END:VCARD", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    regex.findAll(unfolded).forEach { m ->
        val block = m.groupValues[1]
        fun allFields(key: String): List<String> = Regex("""(?im)^$key(?:;[^:]*)?:(.*)$""")
            .findAll(block).map { it.groupValues[1].trim() }.filter { it.isNotBlank() }.toList()
        cards.add(
            VCardInfo(
                fullName = allFields("FN").firstOrNull() ?: allFields("N").firstOrNull().orEmpty().ifBlank { "联系人" },
                phones = allFields("TEL"),
                emails = allFields("EMAIL"),
                organization = allFields("ORG").firstOrNull().orEmpty(),
                title = allFields("TITLE").firstOrNull().orEmpty(),
                note = allFields("NOTE").firstOrNull().orEmpty(),
            ),
        )
    }
    return cards
}

internal fun parseLyricsOrSubtitles(raw: String, ext: String): List<TimedLine> {
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
    if (ext == "lrc") {
        val lineRegex = Regex("""\[(\d{1,2}:\d{2}(?:\.\d{1,3})?)\]\s*(.*)""")
        return normalized.lines().mapNotNull { line ->
            val m = lineRegex.find(line.trim()) ?: return@mapNotNull null
            val lyric = m.groupValues[2].trim()
            if (lyric.isEmpty()) null else TimedLine(m.groupValues[1], lyric)
        }
    }
    // SRT / VTT
    val result = mutableListOf<TimedLine>()
    val blocks = normalized.split(Regex("\n{2,}"))
    for (block in blocks) {
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val timeIdx = lines.indexOfFirst { it.contains("-->") }
        if (timeIdx >= 0 && timeIdx + 1 < lines.size) {
            val time = lines[timeIdx].substringBefore("-->").trim()
            val body = lines.drop(timeIdx + 1).joinToString("\n")
            result.add(TimedLine(time, body))
        }
    }
    return result
}

@Composable
internal fun CalendarPreviewCard(
    rawText: String,
    topPadding: Dp,
    bottomPadding: Dp,
) {
    val context = LocalContext.current
    val events = remember(rawText) { parseIcsEvents(rawText) }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = topPadding, bottom = bottomPadding + 68.dp, start = 18.dp, end = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (events.isEmpty()) {
            Text("未解析到日程事件", color = colors.onSurfaceVariant)
        } else {
            events.forEach { ev ->
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(ev.summary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (ev.start.isNotBlank()) Text("开始：${ev.start}", style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                        if (ev.end.isNotBlank()) Text("结束：${ev.end}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        if (ev.location.isNotBlank()) Text("地点：${ev.location}", style = MaterialTheme.typography.bodyMedium)
                        if (ev.description.isNotBlank()) Text(ev.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            onClick = {
                                val intent = Intent(Intent.ACTION_INSERT).apply {
                                    data = CalendarContract.Events.CONTENT_URI
                                    putExtra(CalendarContract.Events.TITLE, ev.summary)
                                    putExtra(CalendarContract.Events.EVENT_LOCATION, ev.location)
                                    putExtra(CalendarContract.Events.DESCRIPTION, ev.description)
                                }
                                runCatching { context.startActivity(intent) }
                                    .onFailure { Toast.makeText(context, "无法打开系统日历", Toast.LENGTH_SHORT).show() }
                            },
                        ) {
                            Text("添加到系统日历")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ContactPreviewCard(
    rawText: String,
    topPadding: Dp,
    bottomPadding: Dp,
) {
    val context = LocalContext.current
    val cards = remember(rawText) { parseVCards(rawText) }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = topPadding, bottom = bottomPadding + 68.dp, start = 18.dp, end = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (cards.isEmpty()) {
            Text("未解析到联系人信息", color = colors.onSurfaceVariant)
        } else {
            cards.forEach { card ->
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(card.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        val role = listOf(card.organization, card.title).filter { it.isNotBlank() }.joinToString(" · ")
                        if (role.isNotBlank()) Text(role, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        card.phones.forEach { phone ->
                            Text("电话：$phone", style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                        }
                        card.emails.forEach { email ->
                            Text("邮箱：$email", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (card.note.isNotBlank()) Text(card.note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            onClick = {
                                val intent = Intent(Intent.ACTION_INSERT).apply {
                                    type = ContactsContract.Contacts.CONTENT_TYPE
                                    putExtra(ContactsContract.Intents.Insert.NAME, card.fullName)
                                    card.phones.firstOrNull()?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
                                    card.emails.firstOrNull()?.let { putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
                                    if (card.organization.isNotBlank()) putExtra(ContactsContract.Intents.Insert.COMPANY, card.organization)
                                }
                                runCatching { context.startActivity(intent) }
                                    .onFailure { Toast.makeText(context, "无法打开系统通讯录", Toast.LENGTH_SHORT).show() }
                            },
                        ) {
                            Text("保存到通讯录")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LyricsSubtitleTimeline(
    rawText: String,
    ext: String,
    topPadding: Dp,
    bottomPadding: Dp,
) {
    val lines = remember(rawText, ext) { parseLyricsOrSubtitles(rawText, ext) }
    val colors = MaterialTheme.colorScheme
    SelectionContainer {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = topPadding, bottom = bottomPadding + 68.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (lines.isEmpty()) {
                Text(rawText, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
            } else {
                lines.forEach { item ->
                    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = item.time,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                color = colors.primary,
                            )
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
