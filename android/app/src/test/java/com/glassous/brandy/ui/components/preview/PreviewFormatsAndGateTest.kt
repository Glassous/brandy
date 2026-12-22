package com.glassous.brandy.ui.components.preview

import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.preview.viewers.ArchiveEntryInfo
import com.glassous.brandy.ui.components.preview.viewers.columnIndexFromCellRef
import com.glassous.brandy.ui.components.preview.viewers.excelColumnLabel
import com.glassous.brandy.ui.components.preview.viewers.listArchiveChildren
import com.glassous.brandy.ui.components.preview.viewers.parseIcsEvents
import com.glassous.brandy.ui.components.preview.viewers.parseLyricsOrSubtitles
import com.glassous.brandy.ui.components.preview.viewers.parseVCards
import com.glassous.brandy.ui.components.previewType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewFormatsAndGateTest {

    @Test
    fun resolvesAccurateMimeTypesForRichFormats() {
        assertEquals("audio/flac", MimeResolver.resolve("track.FLAC"))
        assertEquals("audio/opus", MimeResolver.resolve("voice.opus"))
        assertEquals("video/x-matroska", MimeResolver.resolve("clip.mkv"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            MimeResolver.resolve("doc.docx"),
        )
        assertEquals("application/vnd.android.package-archive", MimeResolver.resolve("app.apk"))
        assertEquals("application/epub+zip", MimeResolver.resolve("novel.epub"))
        assertEquals("text/calendar", MimeResolver.resolve("invite.ics"))
        assertEquals("text/vcard", MimeResolver.resolve("contact.vcf"))
        assertEquals("font/ttf", MimeResolver.resolve("sans.ttf"))
        assertEquals("*/*", MimeResolver.resolve("no_extension"))
    }

    @Test
    fun largeFileGateHonorsUnifiedThresholdAndRemoteOnly() {
        val twentyOneMb = 21L * 1024L * 1024L
        val nineteenMb = 19L * 1024L * 1024L
        assertTrue(shouldGateLargeFile(twentyOneMb, isRemote = true, thresholdMb = 20))
        assertFalse(shouldGateLargeFile(nineteenMb, isRemote = true, thresholdMb = 20))
        assertFalse(shouldGateLargeFile(twentyOneMb, isRemote = false, thresholdMb = 20))
        assertFalse(shouldGateLargeFile(twentyOneMb, isRemote = true, thresholdMb = 0))
    }

    @Test
    fun buildsHierarchicalArchiveChildrenCorrectly() {
        val entries = listOf(
            ArchiveEntryInfo("src/main/App.kt", false, 1200, 600),
            ArchiveEntryInfo("src/main/Util.kt", false, 800, 400),
            ArchiveEntryInfo("README.md", false, 300, 150),
        )
        val root = listArchiveChildren(entries, "")
        assertEquals(2, root.size)
        assertTrue(root[0].isDirectory)
        assertEquals("src", root[0].name)
        assertEquals(2, root[0].childCount)
        assertEquals("README.md", root[1].name)

        val srcMain = listArchiveChildren(entries, "src/main/")
        assertEquals(listOf("App.kt", "Util.kt"), srcMain.map { it.name })
    }

    @Test
    fun parsesExcelCellRefsAndLabels() {
        assertEquals(0, columnIndexFromCellRef("A1"))
        assertEquals(25, columnIndexFromCellRef("Z12"))
        assertEquals(26, columnIndexFromCellRef("AA3"))
        assertEquals("A", excelColumnLabel(0))
        assertEquals("Z", excelColumnLabel(25))
        assertEquals("AA", excelColumnLabel(26))
    }

    @Test
    fun parsesIcsVcardAndLyrics() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:Product Review
            DTSTART:20261223T090000Z
            LOCATION:Room 302
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val events = parseIcsEvents(ics)
        assertEquals(1, events.size)
        assertEquals("Product Review", events[0].summary)
        assertEquals("Room 302", events[0].location)

        val vcf = """
            BEGIN:VCARD
            FN:Alice Chen
            TEL:+8613800138000
            EMAIL:alice@example.com
            ORG:Brandy Lab
            END:VCARD
        """.trimIndent()
        val cards = parseVCards(vcf)
        assertEquals(1, cards.size)
        assertEquals("Alice Chen", cards[0].fullName)
        assertEquals(listOf("+8613800138000"), cards[0].phones)

        val lrc = "[00:12.50]Hello world\n[00:18.00]Second line"
        val timed = parseLyricsOrSubtitles(lrc, "lrc")
        assertEquals(2, timed.size)
        assertEquals("00:12.50", timed[0].time)
        assertEquals("Hello world", timed[0].text)
    }

    @Test
    fun classifiesExtendedMediaAndDocFormats() {
        assertEquals(PreviewType.Audio, previewType("symphony.flac"))
        assertEquals(PreviewType.Audio, previewType("track.ape"))
        assertEquals(PreviewType.Audio, previewType("sound.ac3"))
        assertEquals(PreviewType.Video, previewType("stream.m3u8"))
        assertEquals(PreviewType.Video, previewType("clip.ts"))
        assertEquals(PreviewType.Calendar, previewType("meeting.ics"))
        assertEquals(PreviewType.Contact, previewType("card.vcf"))
        assertEquals(PreviewType.Lyrics, previewType("song.lrc"))
        assertEquals(PreviewType.Lyrics, previewType("movie.srt"))
    }
}
