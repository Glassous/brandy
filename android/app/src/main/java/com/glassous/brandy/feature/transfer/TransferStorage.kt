package com.glassous.brandy.feature.transfer

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.InputStream

internal class TransferStorage(context: Context) {
    private val resolver = context.contentResolver
    private val pending = context.getSharedPreferences("transfer-pending", Context.MODE_PRIVATE)
    private val downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    private val nameColumn = MediaStore.Downloads.DISPLAY_NAME

    fun select(uri: Uri): TransferFile {
        require(uri.scheme == "content")
        val meta = resolver.query(uri, null, null, null, null)?.use { cursor ->
            check(cursor.moveToFirst())
            val name = cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            fun number(column: String): Long? = cursor.getColumnIndex(column)
                .takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
            val size = number(OpenableColumns.SIZE) ?: resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
            require(size != null && size >= 0 && name.length in 1..255) { "无法读取文件名或大小" }
            TransferFile(name, size, number(DocumentsContract.Document.COLUMN_LAST_MODIFIED) ?: 0, uri.toString())
        } ?: error("无法读取所选文件")
        return meta
    }

    fun retain(file: TransferFile) {
        try {
            resolver.takePersistableUriPermission(Uri.parse(file.source), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Some document providers grant access only until the app is closed.
        }
    }

    fun source(file: TransferFile): InputStream {
        val uri = Uri.parse(file.source)
        check(select(uri) == file) { "原文件已变更，请重新发送" }
        return checkNotNull(resolver.openInputStream(uri)) { "无法读取原文件" }
    }

    fun release(source: String) {
        try {
            resolver.releasePersistableUriPermission(Uri.parse(source), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The document provider may have granted only temporary access.
        }
    }

    fun checkSpace(size: Long) {
        check(Environment.getExternalStorageDirectory().usableSpace >= size) { "下载目录空间不足" }
    }

    private fun isPending(uri: Uri): Boolean =
        resolver.query(uri, arrayOf(MediaStore.Downloads.IS_PENDING), null, null, null)
            ?.use { it.moveToFirst() && it.getInt(0) == 1 } == true

    private fun existing(id: String) = pending.getString(id, null)?.let(Uri::parse)

    fun discard(id: String) {
        val uri = existing(id) ?: return
        if (isPending(uri)) resolver.delete(uri, null, null)
        pending.edit().remove(id).apply()
    }

    fun prefix(id: String): InputStream {
        val uri = checkNotNull(existing(id)) { "未找到传输断点" }
        check(isPending(uri))
        return checkNotNull(resolver.openInputStream(uri))
    }

    fun open(id: String, file: TransferFile, offset: Long): Output {
        val name = file.name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")
            .trim(' ', '.').takeLast(72).ifEmpty { "文件" }
        val uri = existing(id)?.also { check(isPending(it)) } ?: run {
            check(offset == 0L) { "未找到传输断点" }
            val values = ContentValues().apply {
                put(nameColumn, name)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Brandy/")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            checkNotNull(resolver.insert(downloads, values)).also {
                pending.edit().putString(id, it.toString()).apply()
            }
        }
        return checkNotNull(resolver.openFileDescriptor(uri, "rw")).use { fd ->
            check(fd.statSize >= offset) { "接收进度不一致" }
            Os.ftruncate(fd.fileDescriptor, offset)
            Os.lseek(fd.fileDescriptor, offset, OsConstants.SEEK_SET)
            Output(id, uri, ParcelFileDescriptor.AutoCloseOutputStream(fd.dup()))
        }
    }

    inner class Output(
        private val id: String, val uri: Uri,
        private val stream: ParcelFileDescriptor.AutoCloseOutputStream,
    ) : Closeable {
        fun append(offset: Long, block: ByteArray) {
            check(stream.channel.position() == offset)
            stream.write(block)
            stream.channel.force(false)
        }

        fun publish(file: TransferFile): String {
            check(stream.channel.size() == file.size)
            close()
            val values = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            check(resolver.update(uri, values, null, null) == 1)
            pending.edit().remove(id).apply()
            val actual = resolver.query(uri, arrayOf(nameColumn), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
            return "Download/Brandy/" + (actual ?: file.name)
        }

        override fun close() = stream.close()
    }
}
