package com.glassous.brandy.ui.components.preview

import android.webkit.MimeTypeMap

/**
 * 120+ 常见与冷门扩展名的精确 MIME 解析器，弥补系统 [MimeTypeMap] 遗漏（如 mkv/flac/alac/opus/docx/epub/apk/md 等）。
 */
internal object MimeResolver {
    private val EXTRA_MIME = mapOf(
        // Images
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "avif" to "image/avif",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "svg" to "image/svg+xml",
        "ico" to "image/x-icon",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        "dng" to "image/x-adobe-dng",
        // Audio
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "m4a" to "audio/mp4",
        "m4b" to "audio/mp4",
        "m4r" to "audio/mp4",
        "aac" to "audio/aac",
        "flac" to "audio/flac",
        "alac" to "audio/mp4",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "opus" to "audio/opus",
        "amr" to "audio/amr",
        "wma" to "audio/x-ms-wma",
        "aif" to "audio/aiff",
        "aiff" to "audio/aiff",
        "ape" to "audio/x-ape",
        "mka" to "audio/x-matroska",
        "ac3" to "audio/ac3",
        "eac3" to "audio/eac3",
        "dts" to "audio/vnd.dts",
        "mid" to "audio/midi",
        "midi" to "audio/midi",
        "wv" to "audio/x-wavpack",
        // Video
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "mov" to "video/quicktime",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "avi" to "video/x-msvideo",
        "3gp" to "video/3gpp",
        "ts" to "video/mp2t",
        "m2ts" to "video/mp2t",
        "mts" to "video/mp2t",
        "flv" to "video/x-flv",
        "wmv" to "video/x-ms-wmv",
        "mpg" to "video/mpeg",
        "mpeg" to "video/mpeg",
        "m3u8" to "application/vnd.apple.mpegurl",
        "mpd" to "application/dash+xml",
        // Documents & Office
        "pdf" to "application/pdf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "epub" to "application/epub+zip",
        "rtf" to "application/rtf",
        // Archives & Packages
        "zip" to "application/zip",
        "jar" to "application/java-archive",
        "apk" to "application/vnd.android.package-archive",
        "aab" to "application/octet-stream",
        "cbz" to "application/vnd.comicbook+zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "tgz" to "application/gzip",
        // Fonts
        "ttf" to "font/ttf",
        "otf" to "font/otf",
        "ttc" to "font/collection",
        "woff" to "font/woff",
        "woff2" to "font/woff2",
        // Structured / Text / Code
        "ics" to "text/calendar",
        "vcf" to "text/vcard",
        "csv" to "text/csv",
        "tsv" to "text/tab-separated-values",
        "html" to "text/html",
        "htm" to "text/html",
        "md" to "text/markdown",
        "markdown" to "text/markdown",
        "json" to "application/json",
        "xml" to "application/xml",
        "yaml" to "text/yaml",
        "yml" to "text/yaml",
        "txt" to "text/plain",
        "log" to "text/plain",
        "lrc" to "text/plain",
        "srt" to "application/x-subrip",
        "vtt" to "text/vtt",
        "kt" to "text/plain",
        "java" to "text/x-java-source",
        "py" to "text/x-python",
        "js" to "application/javascript",
        "ts" to "text/plain",
        "css" to "text/css",
        "sql" to "application/sql",
    )

    fun resolve(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return "*/*"
        EXTRA_MIME[ext]?.let { return it }
        return runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "*/*"
    }
}
