package com.litera.app.security

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.domain.model.AudiobookshelfLibrary
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.Saga
import com.litera.app.domain.model.SavedLibraryFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class PlayProtectHardeningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveAppFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("File not found: ${candidates.map { it.absolutePath }}")
    }

    @Test
    fun `network security config enforces https by default and limits cleartext to local domains`() {
        val xml = resolveAppFile("src/main/res/xml/network_security_config.xml").readText(Charsets.UTF_8)
        assertTrue(xml.contains("""<base-config cleartextTrafficPermitted="false""""))
        assertFalse(xml.contains("""<base-config cleartextTrafficPermitted="true""""))
        assertTrue(xml.contains("""<domain-config cleartextTrafficPermitted="true">"""))
        assertTrue(xml.contains("localhost"))
        assertTrue(xml.contains("127.0.0.1"))
    }

    @Test
    fun `manifest removes REQUEST_INSTALL_PACKAGES and keeps foreground service dataSync`() {
        val manifest = resolveAppFile("src/main/AndroidManifest.xml").readText(Charsets.UTF_8)
        assertFalse(manifest.contains("android.permission.REQUEST_INSTALL_PACKAGES"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
        assertTrue(manifest.contains("androidx.work.impl.foreground.SystemForegroundService"))
        assertTrue(manifest.contains("""android:foregroundServiceType="dataSync""""))

        val filePaths = resolveAppFile("src/main/res/xml/file_paths.xml").readText(Charsets.UTF_8)
        assertFalse(filePaths.contains("apk_updates"))

        val updater = resolveAppFile("src/main/kotlin/com/litera/app/data/remote/drive/AppUpdateManager.kt").readText(Charsets.UTF_8)
        assertFalse(updater.contains("canRequestPackageInstalls"))
        assertFalse(updater.contains("ACTION_MANAGE_UNKNOWN_APP_SOURCES"))
        assertFalse(updater.contains("application/vnd.android.package-archive"))
    }

    @Test
    fun `proguard rules disable obfuscation and preserve backup serialization models`() {
        val rules = resolveAppFile("proguard-rules.pro").readText(Charsets.UTF_8)
        assertTrue(rules.contains("-dontobfuscate"))
        assertTrue(rules.contains("-dontoptimize"))
        assertTrue(rules.contains("com.litera.app.domain.model.**"))
        assertTrue(rules.contains("com.litera.app.data.backup.**"))
        assertTrue(rules.contains("com.litera.app.data.local.**"))
        assertTrue(rules.contains("com.litera.app.data.remote.**"))
    }

    @Test
    fun `backup serialization roundtrip preserves books sagas pdoc abs and preferences`() {
        val saga = Saga(
            id = 42L,
            name = "Les Archives de Roshar",
            mediaType = BookCategory.BOOK,
            totalExpectedVolumes = 5,
            description = "Cycle épique",
            coverUrl = "https://covers.example.com/roshar.jpg"
        )
        val books = listOf(
            Book(
                id = "b-phys",
                isbn13 = "9782253191234",
                isbn10 = "225319123X",
                title = "La Voie des Rois",
                subtitle = "Tome 1",
                authors = listOf("Brandon Sanderson"),
                publisher = "Le Livre de Poche",
                publishedYear = 2017,
                pageCount = 1024,
                language = "fr",
                description = "Épopée fantasy",
                coverUrl = "https://covers.example.com/rois.jpg",
                genres = listOf("Fantasy"),
                seriesName = "Les Archives de Roshar",
                seriesVolume = 1.0,
                sagaId = 42L,
                mediaType = MediaType.PHYSICAL,
                physicalFormat = PhysicalFormat.POCHE,
                condition = BookCondition.VERY_GOOD,
                location = "Fantasy / Romantasy",
                readingStatus = ReadingStatus.READ,
                rating = 5.0f,
                personalNotes = "Coup de cœur",
                publisherPrice = 12.9,
                purchasePrice = 9.5,
                purchaseType = PurchaseType.USED,
                category = BookCategory.BOOK
            ),
            Book(
                id = "b-audio",
                asin = "B08AUDIO12",
                title = "Project Hail Mary",
                authors = listOf("Andy Weir"),
                narrator = "Ray Porter",
                durationMinutes = 970,
                audioSource = "Audiobookshelf",
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.AUDIOBOOK,
                platform = "Audiobookshelf",
                readingStatus = ReadingStatus.READING,
                purchaseType = PurchaseType.NEW,
                category = BookCategory.AUDIOBOOK,
                absItemId = "abs-item-77",
                progressPercent = 42.5f,
                lastAbsSyncAt = 1734470000000L
            ),
            Book(
                id = "b-pdoc",
                title = "Nouvelle envoyée",
                authors = listOf("Auteur Indé"),
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.EPUB,
                platform = "Kindle",
                readingStatus = ReadingStatus.TO_READ,
                purchaseType = PurchaseType.NEW,
                category = BookCategory.BOOK,
                kindleSource = "PDOC",
                kindleContentId = "PDOC_ABC12345"
            )
        )

        val json = BackupSerializer.toJson(books, pretty = false, sagas = listOf(saga))
        val parsedJsonBundle = BackupSerializer.fromJsonBundle(json)
        assertEquals(3, parsedJsonBundle.books.size)
        assertEquals(1, parsedJsonBundle.sagas.size)
        assertEquals("Les Archives de Roshar", parsedJsonBundle.sagas.first().name)
        assertEquals("Ray Porter", parsedJsonBundle.books[1].narrator)
        assertEquals("PDOC_ABC12345", parsedJsonBundle.books[2].kindleContentId)

        val legacyArrayJson = Gson().toJson(books)
        val parsedLegacy = BackupSerializer.fromJsonBundle(legacyArrayJson)
        assertEquals(3, parsedLegacy.books.size)

        val csv = BackupSerializer.toCsv(books)
        val parsedCsv = BackupSerializer.fromCsv(csv)
        assertEquals(3, parsedCsv.size)
        assertEquals("PDOC", parsedCsv[2].kindleSource)

        val zipOut = ByteArrayOutputStream()
        BackupSerializer.writeZipArchive(books, zipOut, sagas = listOf(saga))
        val coversDir = tempFolder.newFolder("covers")
        val zipBundle = BackupSerializer.readZipBundle(ByteArrayInputStream(zipOut.toByteArray()), coversDir)
        assertEquals(3, zipBundle.books.size)
        assertEquals(1, zipBundle.sagas.size)

        val gson = Gson()
        val libs = listOf(AudiobookshelfLibrary(id = "lib-1", name = "Livres audio"))
        val libType = object : TypeToken<List<AudiobookshelfLibrary>>() {}.type
        assertEquals(libs, gson.fromJson<List<AudiobookshelfLibrary>>(gson.toJson(libs), libType))

        val filters = listOf(
            SavedLibraryFilter(
                id = "f1",
                name = "Audio en cours",
                filter = BookFilter(bookCategory = BookCategory.AUDIOBOOK, readingStatus = ReadingStatus.READING),
                sort = BookSort.DATE_ADDED_DESC
            )
        )
        val filterType = object : TypeToken<List<SavedLibraryFilter>>() {}.type
        assertEquals(filters, gson.fromJson<List<SavedLibraryFilter>>(gson.toJson(filters), filterType))
    }
}
