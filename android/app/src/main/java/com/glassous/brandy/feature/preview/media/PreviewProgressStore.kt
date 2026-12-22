package com.glassous.brandy.feature.preview.media

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * 轻量持久化：记录音视频断点续播位置与长文档（PDF/EPUB/PPTX）上次阅读页码，
 * 同时提供预览/外部打开临时缓存目录的 LRU 容量管控（默认上限 300 MB）。
 */
class PreviewProgressStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("preview_progress", Context.MODE_PRIVATE)

    private fun keyFor(id: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun getMediaPosition(mediaId: String): Long = prefs.getLong("m_${keyFor(mediaId)}", 0L)

    fun saveMediaPosition(mediaId: String, positionMs: Long, durationMs: Long) {
        if (mediaId.isBlank() || durationMs < 2 * 60_000L) return
        val key = "m_${keyFor(mediaId)}"
        if (positionMs < 5_000L || durationMs - positionMs < 10_000L) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putLong(key, positionMs).apply()
        }
    }

    fun clearMediaPosition(mediaId: String) {
        prefs.edit().remove("m_${keyFor(mediaId)}").apply()
    }

    fun getDocumentPage(docId: String): Int = prefs.getInt("d_${keyFor(docId)}", 0).coerceAtLeast(0)

    fun saveDocumentPage(docId: String, page: Int) {
        if (docId.isBlank()) return
        prefs.edit().putInt("d_${keyFor(docId)}", page.coerceAtLeast(0)).apply()
    }

    fun previewCacheDir(): File = File(context.cacheDir, "preview_cache").apply { mkdirs() }
    fun externalOpenCacheDir(): File = File(context.cacheDir, "external_open").apply { mkdirs() }

    fun totalCacheBytes(): Long {
        fun dirSize(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return dirSize(previewCacheDir()) + dirSize(externalOpenCacheDir())
    }

    fun clearAllCaches() {
        previewCacheDir().deleteRecursively()
        externalOpenCacheDir().deleteRecursively()
        previewCacheDir().mkdirs()
        externalOpenCacheDir().mkdirs()
    }

    fun trimCachesIfNeeded(maxBytes: Long = MAX_PREVIEW_CACHE_BYTES) {
        val files = (previewCacheDir().walkTopDown() + externalOpenCacheDir().walkTopDown())
            .filter { it.isFile }
            .sortedBy { it.lastModified() }
            .toList()
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= maxBytes) break
            val len = file.length()
            if (file.delete()) total -= len
        }
    }

    companion object {
        const val MAX_PREVIEW_CACHE_BYTES = 300L * 1024L * 1024L
    }
}
