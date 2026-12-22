package com.glassous.brandy.ui

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class MessageFile(
    val name: String,
    val size: Long = 0,
    val fileType: String = "file",
    val url: String = "",
    val cosKey: String = "",
    val fileId: String = "",
    val uploading: Boolean = false,
    val progress: Int = 0,
)

data class MessageBody(
    val kind: String,
    val text: String,
    val title: String = "",
    val fileSize: Long = 0,
    val fileType: String = "",
    val url: String = "",
    val fileCount: Int = 0,
    val files: List<MessageFile> = emptyList(),
    val fileId: String = "",
    val isFolder: Boolean = false,
    val bundleText: String = "",
    val gameId: String = "",
    val gameType: String = "",
    val gameStatus: String = "",
    val creatorId: String = "",
    val creatorName: String = "",
    val winnerName: String = "",
    val uploading: Boolean = false,
    val progress: Int = 0,
)

private fun JsonObject.str(name: String): String {
    val value = get(name) ?: return ""
    if (value.isJsonNull || !value.isJsonPrimitive) return ""
    return runCatching { value.asString }.getOrDefault("")
}

private fun JsonObject.long(name: String): Long {
    val value = get(name) ?: return 0L
    if (value.isJsonNull || !value.isJsonPrimitive) return 0L
    return runCatching { value.asLong }.getOrNull()
        ?: runCatching { value.asString.toLongOrNull() }.getOrNull()
        ?: 0L
}

private fun JsonObject.int(name: String): Int = long(name).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

private fun JsonObject.bool(name: String): Boolean {
    val value = get(name) ?: return false
    if (value.isJsonNull || !value.isJsonPrimitive) return false
    return runCatching { value.asBoolean }.getOrDefault(false)
}

private fun JsonObject.arr(name: String): JsonArray? =
    get(name)?.takeIf { it.isJsonArray }?.asJsonArray

private fun JsonArray?.objects(): List<JsonObject> =
    this?.mapNotNull { if (it.isJsonObject) it.asJsonObject else null }.orEmpty()

internal fun inferFileType(name: String, declared: String): String {
    val type = declared.lowercase()
    if (type == "image" || type == "video" || type == "audio" || type == "file") return type
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "ico", "tif", "tiff", "dng", "svg") -> "image"
        ext in setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp", "ts", "m2ts", "mts", "flv", "f4v", "ogv", "m3u8", "mpd", "wmv", "mpg", "mpeg") -> "video"
        ext in setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "amr", "opus", "wma", "alac", "aiff", "aif", "ape", "mka", "oga", "ac3", "eac3", "dts", "mid", "midi", "wv") -> "audio"
        else -> "file"
    }
}

private fun fileLabel(type: String): String = when (type) {
    "image" -> "[图片]"
    "video" -> "[视频]"
    "audio" -> "[语音]"
    else -> "[文件]"
}

private fun parseFile(obj: JsonObject): MessageFile {
    val name = obj.str("file_name").ifBlank { obj.str("name") }
    val type = inferFileType(name, obj.str("file_type"))
    return MessageFile(
        name = name,
        size = obj.long("file_size"),
        fileType = type,
        url = obj.str("url"),
        cosKey = obj.str("cos_key"),
        fileId = obj.str("file_id"),
        uploading = obj.bool("uploading"),
        progress = obj.int("progress"),
    )
}

fun parseMessage(content: String): MessageBody {
    val trimmed = content.trim()
    if (trimmed.startsWith("{")) {
        val obj = runCatching { JsonParser.parseString(trimmed).asJsonObject }.getOrNull()
        if (obj != null) {
            val type = obj.str("type")
            if (type.isBlank()) return MessageBody("text", content)
            when (type) {
                "chat_file" -> {
                    val name = obj.str("file_name").ifBlank { "文件" }
                    val declared = obj.str("file_type")
                    val fileType = inferFileType(name, declared)
                    val kind = if (declared in setOf("image", "video", "audio", "file")) declared else fileType
                    return MessageBody(
                        kind = kind,
                        text = fileLabel(fileType) + if (fileType == "file") " " + name else "",
                        title = name,
                        fileSize = obj.long("file_size"),
                        fileType = fileType,
                        url = obj.str("url"),
                        files = listOf(parseFile(obj)),
                        uploading = obj.bool("uploading"),
                        progress = obj.int("progress"),
                    )
                }
                "file_share", "folder_share" -> {
                    val name = obj.str("file_name").ifBlank { obj.str("name") }.ifBlank { "文件" }
                    val folder = type == "folder_share" || obj.bool("is_folder")
                    val size = obj.long("file_size")
                    return MessageBody(
                        kind = "share",
                        text = (if (folder) "[文件夹] " else "[文件] ") + name,
                        title = name,
                        fileSize = size,
                        url = obj.str("url"),
                        fileId = obj.str("file_id"),
                        isFolder = folder,
                    )
                }
                "chat_bundle" -> {
                    val files = obj.arr("files")?.objects()?.map(::parseFile)
                        ?: obj.arr("items")?.objects()?.map(::parseFile)
                        ?: emptyList()
                    val bundleText = obj.str("text")
                    val count = files.size
                    return MessageBody(
                        kind = "bundle",
                        text = if (count > 0) "[文件合集] $count 个文件" else "[文件合集]",
                        title = "文件合集",
                        fileCount = count,
                        files = files,
                        bundleText = bundleText,
                    )
                }
                "sticker" -> return MessageBody(
                    kind = "sticker",
                    text = "[表情]",
                    title = "表情",
                    url = obj.str("url"),
                )
                "game_card" -> {
                    val gameType = obj.str("game_type")
                    val gameTitle = when (gameType) { "rps" -> "猜拳挑战"; "dice" -> "骰子对决"; else -> "对战游戏" }
                    val status = obj.str("status")
                    return MessageBody(
                        kind = "game",
                        text = "[游戏] $gameTitle",
                        title = gameTitle,
                        gameId = obj.str("game_id"),
                        gameType = gameType,
                        gameStatus = status,
                        creatorId = obj.str("creator_id"),
                        creatorName = obj.str("creator_name"),
                        winnerName = obj.str("winner_name"),
                    )
                }
                "game_invite", "game_result", "game" -> {
                    val gameTitle = obj.str("title").ifBlank { obj.str("game_type").let { if (it == "rps") "猜拳挑战" else if (it == "dice") "骰子对决" else "对战游戏" } }
                    return MessageBody(
                        kind = "game",
                        text = "[游戏] $gameTitle",
                        title = gameTitle,
                        gameId = obj.str("game_id"),
                        gameType = obj.str("game_type"),
                        gameStatus = obj.str("status"),
                        creatorId = obj.str("creator_id"),
                        creatorName = obj.str("creator_name"),
                        winnerName = obj.str("winner_name"),
                    )
                }
                else -> return MessageBody("unsupported", "[暂不支持的消息类型]")
            }
        }
    }
    return MessageBody("text", content)
}

fun previewOf(content: String, recalled: Boolean = false): String {
    if (recalled) return "消息已撤回"
    val parsed = parseMessage(content)
    return when (parsed.kind) {
        "image", "video", "audio" -> fileLabel(parsed.kind)
        "file" -> fileLabel("file") + parsed.title.takeIf { it.isNotBlank() && it != "文件" }?.let { " $it" }.orEmpty()
        "sticker" -> "[表情]"
        "share" -> parsed.text
        "bundle" -> if (parsed.fileCount > 0) "[文件合集] ${parsed.fileCount} 个文件" else parsed.bundleText.ifBlank { "[文件合集]" }
        "game" -> "[游戏] " + parsed.title
        "unsupported" -> "[消息]"
        else -> parsed.text.replace('\n', ' ').ifBlank { "[空消息]" }
    }
}

fun formatTime(epoch: Long): String {
    if (epoch <= 0) return ""
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), zone).format(DateTimeFormatter.ofPattern("HH:mm"))
    return when {
        date == today -> time
        date == today.minusDays(1) -> "昨天"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("M月d日"))
        else -> date.format(DateTimeFormatter.ofPattern("yy/M/d"))
    }
}

fun formatMessageTime(epoch: Long): String {
    if (epoch <= 0) return ""
    val zone = ZoneId.systemDefault()
    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), zone)
    val date = dt.toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> dt.format(DateTimeFormatter.ofPattern("HH:mm"))
        date == today.minusDays(1) -> "昨天 " + dt.format(DateTimeFormatter.ofPattern("HH:mm"))
        date.year == today.year -> dt.format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
        else -> dt.format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm"))
    }
}

fun formatFullTime(epoch: Long): String =
    if (epoch <= 0) "" else LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

fun formatFileSize(size: Long): String {
    if (size <= 0) return ""
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = size.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
    return if (index == 0) "$size B" else String.format(Locale.US, "%.1f %s", value, units[index])
}
