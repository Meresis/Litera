package com.litera.app

import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.data.remote.*
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.util.SearchTextNormalizer
import com.litera.app.ui.screens.bookedit.BookEditUiState
import com.litera.app.ui.screens.bookedit.hasOnlyTitle
import com.litera.app.ui.screens.bookedit.withCoverHint
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis

class Lot4FtsAccentAndSignalsTest {
    @Test fun normalizedIndexPreservesScriptsAndExpandsLigatures() {
        val book = Book(title = "Été ; \"Bleu\" & Cie — 東京", personalNotes = "Cœur d’encre",
            authors = listOf("Straße", "Æsir", "كتاب", "Москва"))
        val index = book.toEntity().searchNormalized
        assertTrue(index.startsWith("ete bleu cie 東京"))
        assertTrue(index.contains("coeur d encre"))
        assertTrue(index.contains("strasse aesir كتاب москва"))
        assertEquals(SearchTextNormalizer.normalizeToken("Été"), SearchTextNormalizer.normalizeToken("ete"))
        assertEquals("", SearchTextNormalizer.normalizeForFts("\"\" & —"))
    }

    @Test fun safePrefixTokens() {
        assertEquals("ete*", BookQueryBuilder.buildFtsQuery("Été"))
        assertEquals("coeur* bleu* 東京*", BookQueryBuilder.buildFtsQuery("Cœur-Bleu 東京"))
        assertNull(BookQueryBuilder.buildFtsQuery("—"))
        assertNull(BookQueryBuilder.buildFtsQuery("\"\" & —"))
    }

    @Test fun richIsbnResultCancelsSlowSudocRequest() = runBlocking {
        val started = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.host == "www.sudoc.fr") {
                started.countDown()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12)
                while (!chain.call().isCanceled() && System.nanoTime() < deadline) Thread.sleep(5)
                if (chain.call().isCanceled()) cancelled.countDown()
                throw IOException("timeout")
            }
            if (request.url.host != "itunes.apple.com") throw IOException("unavailable")
            started.await(100, TimeUnit.MILLISECONDS)
            val payload = """{"results":[{"trackName":"Dune","artistName":"Frank Herbert",
                "description":"Sur la planète Arrakis, Paul doit apprendre à survivre dans le désert et protéger sa famille.",
                "artworkUrl100":"https://example.com/100x100bb.jpg"}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(payload.toResponseBody()).build()
        }.build()
        val repo = MetadataCascadeRepositoryImpl(
            testProxy(), testProxy(), testProxy(), client,
            FrenchBookstoreClient(client), AmazonMetadataSource(client), AudnexusMetadataSource(client),
            ComicMetadataSource(client), SagaEnrichmentSource(client)
        )
        val elapsed = measureTimeMillis {
            val result = repo.fetchByIsbn("9782070360024", BookCategory.BOOK)
            assertEquals("Dune", result?.title)
        }
        assertTrue("Lookup took $elapsed ms", elapsed < 2000)
        assertTrue(cancelled.await(1, TimeUnit.SECONDS))
    }

    @Test fun titleChangeKeepsSuggestedCover() {
        val draft = BookEditUiState(title = "Dune")
        val covered = draft.copy(localCoverPath = "cover.jpg", isAutoTitleOnlyCover = draft.hasOnlyTitle())
        assertTrue(covered.isAutoTitleOnlyCover)
        val edited = covered.copy(title = "Dune 1965").withCoverHint(covered)
        assertTrue(edited.coverModifiedHint)
        assertEquals("cover.jpg", edited.localCoverPath)
    }
}
