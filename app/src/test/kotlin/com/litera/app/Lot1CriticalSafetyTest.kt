package com.litera.app

import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.*
import com.litera.app.data.repository.SagaRepositoryImpl
import com.litera.app.domain.model.InvalidBackupArchiveException
import com.litera.app.domain.model.InvalidBackupArchiveException.Reason
import com.litera.app.domain.util.BackupDiffAnalyzer
import com.litera.app.domain.util.DocumentUriMetadataResolver
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class WishlistFixture {
    val books = mutableListOf<BookEntity>()
    var backups = 0

    private inline fun <reified T> dao(crossinline call: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            call(method.name, args.orEmpty())
        } as T

    val repo = SagaRepositoryImpl.forTesting(
        dao<SagaDao> { name, _ ->
            check(name == "getSagaById")
            SagaEntity(id = 1, name = "Cycle")
        },
        dao<BookDao> { name, args ->
            when (name) {
                "getAllBooksOnce" -> books.toList()
                "upsert" -> { books.add(args[0] as BookEntity); Unit }
                else -> error(name)
            }
        },
        onBackup = { backups++ },
        runInTransaction = { yield(); it() }
    )
}

class Lot1CriticalSafetyTest {
    @Test fun concurrentRequestsCreateOneWish() = runBlocking {
        val fixture = WishlistFixture()
        val ids = List(2) { async { fixture.repo.addMissingVolumeToWishlist(1, 11).id } }.awaitAll()
        assertEquals(listOf(fixture.books.single().id), ids.distinct())
        assertEquals("WISHLIST", fixture.books.single().readingStatus)
        assertEquals(1, fixture.backups)
    }

    private fun zip(json: String?, name: String = "litera_backup.json") = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            if (json != null) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(json.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun rejected(bytes: ByteArray, reason: Reason) {
        val dir = Files.createTempDirectory("litera-invalid").toFile()
        try {
            for (preview in listOf(true, false)) {
                val error = assertThrows(InvalidBackupArchiveException::class.java) {
                    if (preview) BackupSerializer.readZipJsonOnly(bytes.inputStream())
                    else BackupSerializer.readZipBundle(bytes.inputStream(), dir)
                }
                assertEquals(reason, error.reason)
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun nonZip() = rejected("not an archive\r\n".toByteArray(), Reason.NOT_A_ZIP)
    @Test fun emptyFile() = rejected(byteArrayOf(), Reason.EMPTY_FILE)
    @Test fun missingManifest() {
        rejected(zip(null), Reason.MISSING_MANIFEST)
        rejected(zip("[]", "other.json"), Reason.MISSING_MANIFEST)
    }
    @Test fun malformedJson() {
        listOf("{corrupted", "{}", " ", "{books:[]}").forEach { rejected(zip(it), Reason.CORRUPTED_JSON) }
    }
    @Test fun validButEmpty() {
        val bundle = BackupSerializer.readZipJsonOnly(zip("[]").inputStream())
        assertTrue(bundle.books.isEmpty() && bundle.sagas.isEmpty())
        assertTrue(BackupDiffAnalyzer.computePreview(emptyList(), bundle.books, 0, "test", true).isEmptyArchive)
        val dated = BackupSerializer.readZipJsonOnly(zip("""{"books":[],"exportedAt":42}""").inputStream())
        assertEquals(42L, dated.exportedAt)
    }
    @Test fun opaqueNames() {
        val sanitize = DocumentUriMetadataResolver::sanitizeDisplayName
        assertEquals("fallback", sanitize("1", "1", "fallback"))
        assertEquals("fallback", sanitize(null, "msf:1000000020", "fallback"))
        assertEquals("litera_archive_complete.zip", sanitize("litera_archive_complete.zip", "msf:1000000020", "fallback"))
    }
}
