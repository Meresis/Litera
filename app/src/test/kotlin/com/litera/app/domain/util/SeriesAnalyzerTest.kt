package com.litera.app.domain.util

import com.litera.app.domain.model.Book
import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesAnalyzerTest {

    @Test
    fun `detects missing integer volumes in series`() {
        val books = listOf(
            Book(title = "T1", seriesName = "Blackwater", seriesVolume = 1.0),
            Book(title = "T2", seriesName = "Blackwater", seriesVolume = 2.0),
            Book(title = "T3.5", seriesName = "Blackwater", seriesVolume = 3.5),
            Book(title = "T5", seriesName = "Blackwater", seriesVolume = 5.0)
        )
        val summaries = LibraryAnalytics.groupBySeries(books)
        assertEquals(1, summaries.size)
        assertEquals(listOf(4), summaries.first().missingIntegerVolumes)
        assertEquals(5.0, summaries.first().highestVolume ?: 0.0, 0.001)
    }
}
