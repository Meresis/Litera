package com.litera.app

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.SavedStateHandle
import com.litera.app.data.remote.ResolvedCover
import com.litera.app.domain.model.*
import com.litera.app.domain.util.LibraryHealthAnalyzer
import com.litera.app.ui.screens.bookdetail.BookDetailViewModel
import com.litera.app.ui.screens.bookdetail.canEnrichFromIdentifier
import com.litera.app.ui.screens.library.formatFilterSummary
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Lot5PersonaEnhancementsTest {
    @Test fun wishlistIssuesDoNotChangeOwnedScore() {
        val owned = Book(title = "Dune", isbn13 = "9782070360024", authors = listOf("Frank Herbert"))
        val cross = owned.copy(id = "wish1", readingStatus = ReadingStatus.WISHLIST)
        val wish = Book(title = "Fondation", readingStatus = ReadingStatus.WISHLIST)
        val wishes = listOf(wish, wish.copy(id = "wish2"))
        val empty = LibraryHealthAnalyzer.analyze(wishes)
        assertEquals(100, empty.healthScorePercent)
        assertEquals(2, empty.totalIssueItems)
        assertTrue(empty.missingCovers.isEmpty())
        val mixed = listOf(owned, cross) + wishes
        val report = LibraryHealthAnalyzer.analyze(mixed)
        assertEquals(2, report.wishlistDuplicateGroups.size)
        assertTrue(report.wishlistDuplicateGroups.all { it.matchKey.startsWith("WL:") })
        assertTrue(report.duplicateGroups.isEmpty())
        assertEquals(LibraryHealthAnalyzer.analyze(listOf(owned)).healthScorePercent, report.healthScorePercent)
        assertEquals(1, LibraryHealthAnalyzer.analyze(mixed, setOf(empty.wishlistDuplicateGroups.single().matchKey))
            .wishlistDuplicateGroups.size)
    }

    @Test fun groupedWishesReuseExistingVolumeAndScheduleOneBackup() = runBlocking {
        val fixture = WishlistFixture()
        val original = fixture.repo.addMissingVolumeToWishlist(1, 3)
        fixture.backups = 0
        val result = fixture.repo.addMissingVolumesToWishlist(1, listOf(2, 3, 4))
        assertEquals(original.id, result[1].id)
        assertEquals(listOf(2.0, 3.0, 4.0), result.map { it.seriesVolume })
        assertEquals(result.map { it.id }, fixture.repo.addMissingVolumesToWishlist(1, listOf(2, 3, 4, 4)).map { it.id })
        assertEquals(3, fixture.books.size)
        assertEquals(1, fixture.backups)
    }

    @Test fun explicitEnrichmentRespectsPersonalFieldsAndLock() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val original = Book(
                isbn13 = "9782070360024", title = "Mon édition", metadataLocked = true,
                purchasePrice = 12.0, purchasePriceSource = PurchasePriceSource.CONFIRMED,
                personalNotes = "Note pers."
            )
            val saved = MutableStateFlow(original)
            val vm = BookDetailViewModel(
                SavedStateHandle(mapOf("bookId" to original.id)),
                testProxy { name, args ->
                    when (name) {
                        "observeBookById" -> saved
                        "getBookById" -> saved.value
                        "observeAllBooks" -> flowOf(listOf(original))
                        "upsertBook" -> { saved.value = args[0] as Book; Unit }
                        else -> error(name)
                    }
                }, testProxy(), testProxy { name, args ->
                    assertEquals("fetchByIsbn", name)
                    assertEquals(original.isbn13, args[0])
                    assertEquals(original.category, args[1])
                    MetadataSearchCandidate("test", title = "Autre titre", authors = listOf("Camus"), description = "Résumé")
                }, { error("Unexpected cover operation") }, { true }, flowOf(""), { it.toString() },
                { _, _ -> ResolvedCover("cover.jpg", "https://example.org/cover", "test") }
            )
            val collector = backgroundScope.launch(dispatcher) { vm.book.collect() }
            assertTrue(original.canEnrichFromIdentifier)
            vm.enrichIncompleteBookFromIdentifier()
            runCurrent()
            assertEquals(original.copy(
                authors = listOf("Camus"), description = "Résumé", localCoverPath = "cover.jpg",
                coverUrl = "https://example.org/cover"
            ), saved.value)
            assertFalse(saved.value.canEnrichFromIdentifier)
            assertFalse(vm.isRefreshingMetadata.value)
            collector.cancelAndJoin()
            vm.viewModelScope.cancel()
        } finally { Dispatchers.resetMain() }
    }

    @Test fun summaryIncludesFormatAndSort() {
        val text = formatFilterSummary(listOf(null, "Broché", "", "Science-fiction"), "Tri : Titre")
        assertEquals("Broché • Science-fiction • Tri : Titre", text)
    }
}
