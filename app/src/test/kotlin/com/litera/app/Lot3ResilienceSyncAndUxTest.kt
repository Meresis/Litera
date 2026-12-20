package com.litera.app

import androidx.lifecycle.SavedStateHandle
import androidx.sqlite.db.SupportSQLiteProgram
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.data.remote.audiobookshelf.*
import com.litera.app.domain.model.*
import com.litera.app.domain.util.GoogleAuthErrorFormatter
import com.litera.app.ui.components.PendingBookCandidateHolder
import com.litera.app.ui.screens.addmedia.AddMediaHubViewModel
import com.litera.app.ui.screens.settings.formatBackupStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

internal inline fun <reified T> testProxy(
    crossinline call: (String, Array<out Any?>) -> Any? = { name, _ -> error(name) }
): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
    call(method.name, args.orEmpty())
} as T

@OptIn(ExperimentalCoroutinesApi::class)
class Lot3ResilienceSyncAndUxTest {
    @Test fun paginationAccountsForInvalidRecords() = runBlocking {
        val dir = Files.createTempDirectory("abs-pages").toFile()
        try {
            val client = testProxy<AudiobookshelfClient> { name, args ->
                when (name) {
                    "fetchMe" -> AbsMeResponse("Lina")
                    "fetchLibraryItemsPage" -> {
                        val page = args[3] as Int
                        val items = (if (page == 0) 1..100 else 101..101).joinToString(",") {
                            val title = if (it == 2) "" else "Title $it"
                            """{"id":"$it","media":{"metadata":{"title":"$title"}}}"""
                        }
                        AudiobookshelfJsonParser.parseLibraryItemsPage(
                            """{"page":$page,"total":101,"limit":100,"results":[$items]}"""
                        )
                    }
                    else -> error(name)
                }
            }
            val manager = AudiobookshelfSyncManager.forTesting(
                client, testProxy { name, _ -> if (name == "getApiKey") "test" else null },
                testProxy { name, args ->
                    when (name) {
                        "observeAllBooks" -> flowOf(emptyList<Book>())
                        "upsertBooks" -> assertEquals(100, (args[0] as List<*>).size)
                        else -> error(name)
                    }
                }, testProxy(), dir, configProvider = {
                    AudiobookshelfConfig("https://abs.example.com", true,
                        availableLibraries = listOf(AudiobookshelfLibrary("lib", "Audio")))
                }
            )
            val result = manager.sync(false).getOrThrow()
            assertEquals(101, result.receivedCount)
            assertEquals(100, result.totalSynced)
            assertEquals(1, result.skippedCount)
            assertEquals(1, result.skippedMissingTitleCount)
            assertEquals(0, result.skippedMalformedCount)
        } finally { dir.deleteRecursively() }
    }

    private fun resource(lang: String, key: String): String {
        val file = File("src/main/res/values-$lang/strings.xml")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) }.first {
            it.attributes.getNamedItem("name").nodeValue == key
        }.textContent
    }

    @Test fun localizedGoogleFailure() {
        val msg = GoogleAuthErrorFormatter.playServicesMessage(17, "Auth.Api.Identity ConnectionResult{SERVICE_INVALID}") {
            assertEquals(R.string.auth_err_play_services_unavailable, it)
            resource("fr", "auth_err_play_services_unavailable")
        }!!
        assertTrue("Google Play" in msg && "Auth.Api.Identity" !in msg && "ConnectionResult{" !in msg)
    }

    @Test fun statusRendersInCurrentLanguage() {
        val info = BackupStatusInfo(statusCode = BackupStatusCode.LOCAL_ONLY, bookCount = 1200, lastStatusMessage = "old")
        fun render(lang: String) = formatBackupStatus(info, "") { id, args ->
            assertEquals(R.string.worker_backup_local_only, id)
            resource(lang, "worker_backup_local_only").format(Locale.ROOT, *args)
        }
        assertTrue(render("ar").contains("النسخ المحلي ناجح (1200"))
        assertTrue(render("fr").contains("Sauvegarde locale OK (1200"))
    }

    @Test fun countMatchesPagingSqlAndBindings() {
        fun bindings(query: SupportSQLiteQuery): List<Any?> {
            val args = mutableListOf<Any?>()
            query.bindTo(testProxy<SupportSQLiteProgram> { _, values -> args.add(values[1]); Unit })
            return args
        }
        val filter = BookFilter(query = "Dune", physicalFormat = PhysicalFormat.BD_MANGA)
        val list = BookQueryBuilder.build(filter, BookSort.TITLE_ASC)
        val count = BookQueryBuilder.buildCount(filter)
        assertTrue("JOIN books_fts" in count.sql && "ORDER BY" !in count.sql)
        assertEquals(list.sql.substringAfter("FROM").substringBefore("ORDER BY"), count.sql.substringAfter("FROM"))
        assertEquals(bindings(list), bindings(count))
    }

    @Test fun offlineLookupPreservesIsbn() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = AddMediaHubViewModel(
                { error("Offline lookup does not need context") }, SavedStateHandle(),
                testProxy(), testProxy(), testProxy(), testProxy(), { error("No cover") },
                { false }, PendingBookCandidateHolder()
            )
            vm.onQueryChanged("9782070360024")
            vm.triggerImmediateSearch()
            vm.retryLastLookup()
            assertTrue(vm.uiState.value.isOfflineError)
            assertEquals("9782070360024", vm.uiState.value.query)
            assertNull(vm.uiState.value.statusMessage)
        } finally { Dispatchers.resetMain() }
    }
}
