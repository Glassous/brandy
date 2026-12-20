package com.glassous.brandy.feature.drive

import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.TEXT_PREVIEW_LIMIT
import com.glassous.brandy.ui.components.previewType
import com.glassous.brandy.ui.components.readTextPreview
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class DriveTest {
    private val folder = DiskItemDto(name = "Z", type = "folder")
    private val a = DiskItemDto(name = "A.pdf", createdAt = "2026-12-20T01:00:00Z", size = 100)
    private val b = DiskItemDto(name = "B.PDF", updatedAt = "2026-12-20T08:00:00+08:00", size = 200)
    private val files = listOf(b, a, folder)

    @Test fun sortsFoldersFirstAndComparesActualInstants() {
        assertEquals(listOf(folder, a, b), driveItems(files, "", DriveSort.Recent))
        assertEquals(listOf(folder, b, a), driveItems(files, "", DriveSort.Size))
        assertEquals(listOf(folder, a, b), driveItems(files, "", DriveSort.Name))
    }

    @Test fun searchesOnlyMatchingNames() {
        assertEquals(listOf(a, b), driveItems(files, " .pDf ", DriveSort.Name))
        assertEquals(listOf(folder), driveItems(files, "z", DriveSort.Size))
        assertTrue(driveItems(files, "missing", DriveSort.Recent).isEmpty())
    }

    @Test fun previewTypeUsesLastExtension() {
        assertEquals(PreviewType.Image, previewType("照片.JpG"))
        assertEquals(PreviewType.Video, previewType("视频.mp4"))
        assertEquals(PreviewType.Audio, previewType("录音.m4a"))
        assertEquals(PreviewType.Pdf, previewType("说明.PDF"))
        assertEquals(PreviewType.Text, previewType("data.backup.JSON"))
        assertEquals(PreviewType.Other, previewType("image.jpg.zip"))
        assertEquals(PreviewType.Other, previewType("pdf"))
    }

    @Test fun textPreviewReadsOnlyOneBytePastLimit() {
        assertEquals("空文件", readTextPreview("".byteInputStream()))
        assertEquals("笔记", readTextPreview("\uFEFF笔记".byteInputStream()))
        val prefix = "a".repeat(TEXT_PREVIEW_LIMIT)
        assertEquals(prefix, readTextPreview(prefix.byteInputStream()))
        val input = (prefix + "more").byteInputStream()
        assertEquals(prefix + "\n… 仅展示前 256 KiB", readTextPreview(input))
        assertEquals(3, input.available())
    }

    @Test fun pdfCopyBoundsActualBytesEvenIfSizeWasIncorrect() {
        val data = ByteArray(60000) { it.toByte() }
        val copy = ByteArrayOutputStream()
        copyPreviewPdf(data.inputStream(), copy)
        assertArrayEquals(data, copy.toByteArray())
        val stream = object : InputStream() {
            override fun read() = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int) = length
        }
        var written = 0
        val sink = object : OutputStream() {
            override fun write(b: Int) { written++ }
            override fun write(buffer: ByteArray, offset: Int, length: Int) { written += length }
        }
        assertThrows(IOException::class.java) { copyPreviewPdf(stream, sink) }
        assertEquals(PDF_LIMIT, written)
    }
}
