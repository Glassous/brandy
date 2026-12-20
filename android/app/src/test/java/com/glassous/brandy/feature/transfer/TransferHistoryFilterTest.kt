package com.glassous.brandy.feature.transfer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferHistoryFilterTest {

    private fun row(phase: Phase, vararg fileNames: String) = TransferRow(
        id = "t-${phase.name}",
        label = "测试设备",
        outgoing = true,
        files = fileNames.map { TransferFile(name = it, size = 1024L) },
        phase = phase,
        loaded = 0L,
        total = 1024L,
        speed = 0L,
        route = "",
        note = "",
        saved = emptyList(),
        savedUris = emptyList(),
        index = 0,
    )

    @Test
    fun excludesInvitesAndMatchesStatusFilters() {
        assertFalse(row(Phase.Invite, "a.png").matchesHistory(HistoryStatusFilter.All, HistoryTypeFilter.All))
        assertTrue(row(Phase.Moving, "a.png").matchesHistory(HistoryStatusFilter.All, HistoryTypeFilter.All))
        assertFalse(row(Phase.Moving, "a.png").matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.All))
        assertFalse(row(Phase.Moving, "a.png").matchesHistory(HistoryStatusFilter.Failed, HistoryTypeFilter.All))

        assertTrue(row(Phase.Done, "a.png").matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.All))
        assertFalse(row(Phase.Done, "a.png").matchesHistory(HistoryStatusFilter.Failed, HistoryTypeFilter.All))

        for (phase in listOf(Phase.Failed, Phase.Cancel, Phase.Rejected, Phase.Expired, Phase.Closed)) {
            assertTrue(row(phase, "a.png").matchesHistory(HistoryStatusFilter.All, HistoryTypeFilter.All))
            assertTrue(row(phase, "a.png").matchesHistory(HistoryStatusFilter.Failed, HistoryTypeFilter.All))
            assertFalse(row(phase, "a.png").matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.All))
        }
    }

    @Test
    fun matchesFileTypesAcrossMultiFileTransfers() {
        val mixed = row(Phase.Done, "photo.jpg", "notes.markdown", "archive.zip")
        assertTrue(mixed.matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.Image))
        assertTrue(mixed.matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.Text))
        assertTrue(mixed.matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.Other))
        assertFalse(mixed.matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.Video))
        assertFalse(mixed.matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.Audio))
        assertFalse(mixed.matchesHistory(HistoryStatusFilter.Done, HistoryTypeFilter.Pdf))

        val doc = row(Phase.Failed, "paper.pdf")
        assertTrue(doc.matchesHistory(HistoryStatusFilter.Failed, HistoryTypeFilter.Pdf))
        assertFalse(doc.matchesHistory(HistoryStatusFilter.Failed, HistoryTypeFilter.Text))
    }
}
