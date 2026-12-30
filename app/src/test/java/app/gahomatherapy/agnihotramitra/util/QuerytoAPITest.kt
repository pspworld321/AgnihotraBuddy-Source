package app.gahomatherapy.agnihotramitra.util

import app.gahomatherapy.agnihotramitra.model.Entrydate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuerytoAPITest {

    private fun sampleEntry(date: String, rise: String = "06:56:31", set: String = "17:31:20"): Entrydate {
        return Entrydate(locationId = 1, date = date, sunrise = rise, sunset = set)
    }

    @Test
    fun rejectsPartialDownloadMissingChunk0Today() {
        // Simulate Chunks 1-4 succeeding (future days only) while Chunk 0 failed
        val futureEntries = listOf(
            sampleEntry("12.03.2027"),
            sampleEntry("13.03.2027"),
            sampleEntry("31.05.2027")
        )
        val required = setOf("22.12.2026", "29.12.2026")
        val result = QuerytoAPI.validateDownload(
            entries = futureEntries,
            totalChunks = 5,
            networkFailedChunks = 1,
            requiredDates = required
        )
        assertFalse(result.isValid)
        assertEquals(required, result.missingRequiredDates)
    }

    @Test
    fun rejectsDownloadMissingRequiredDateEvenWithoutNetworkError() {
        val entries = listOf(sampleEntry("29.12.2026"), sampleEntry("30.12.2026"))
        val result = QuerytoAPI.validateDownload(
            entries = entries,
            totalChunks = 5,
            networkFailedChunks = 0,
            requiredDates = setOf("22.12.2026", "29.12.2026")
        )
        assertFalse(result.isValid)
        assertEquals(setOf("22.12.2026"), result.missingRequiredDates)
    }

    @Test
    fun acceptsCompleteDownloadAndDeduplicatesOverlap() {
        val entries = listOf(
            sampleEntry("22.12.2026"),
            sampleEntry("22.12.2026"),
            sampleEntry("29.12.2026"),
            sampleEntry("12.03.2027")
        )
        val result = QuerytoAPI.validateDownload(
            entries = entries,
            totalChunks = 5,
            networkFailedChunks = 0,
            requiredDates = setOf("22.12.2026", "29.12.2026")
        )
        assertTrue(result.isValid)
        assertEquals(3, result.uniqueEntries.size)
        assertTrue(result.missingRequiredDates.isEmpty())
    }

    @Test
    fun rejectsEmptyChunksOrEmptyEntries() {
        assertFalse(
            QuerytoAPI.validateDownload(emptyList(), totalChunks = 5, networkFailedChunks = 0, requiredDates = emptySet()).isValid
        )
        assertFalse(
            QuerytoAPI.validateDownload(listOf(sampleEntry("22.12.2026")), totalChunks = 0, networkFailedChunks = 0, requiredDates = emptySet()).isValid
        )
    }

    @Test
    fun validatesSunriseAndSunsetTimeFormats() {
        assertTrue(QuerytoAPI.isValidTime("06:56:31", isSunrise = true))
        assertTrue(QuerytoAPI.isValidTime("01:15:00", isSunrise = true)) // high-latitude summer sunrise
        assertTrue(QuerytoAPI.isValidTime("17:31:20", isSunrise = false))
        assertTrue(QuerytoAPI.isValidTime("23:10:05", isSunrise = false))

        assertFalse(QuerytoAPI.isValidTime("18:00:00", isSunrise = true)) // inverted timezone sunrise
        assertFalse(QuerytoAPI.isValidTime("06:00:00", isSunrise = false)) // inverted timezone sunset
        assertFalse(QuerytoAPI.isValidTime("", isSunrise = true))
        assertFalse(QuerytoAPI.isValidTime("6:56:31", isSunrise = true))
        assertFalse(QuerytoAPI.isValidTime("25:00:00", isSunrise = false))
        assertFalse(QuerytoAPI.isValidTime("06:60:00", isSunrise = true))
    }
}
