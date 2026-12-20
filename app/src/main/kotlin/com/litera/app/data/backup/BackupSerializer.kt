package com.litera.app.data.backup

import com.litera.app.domain.model.InvalidBackupArchiveException
import com.litera.app.domain.model.InvalidBackupArchiveException.Reason
import com.google.gson.JsonElement
import com.google.gson.Strictness
import java.io.PushbackInputStream
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.Saga
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.MediaCategoryClassifier
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class LiteraBackupPayload(
    val schemaVersion: Int = 2,
    val exportedAt: Long = System.currentTimeMillis(),
    val bookCount: Int = 0,
    val books: List<Book> = emptyList(),
    val sagas: List<Saga> = emptyList()
)

data class LiteraBackupBundle(
    val books: List<Book>,
    val sagas: List<Saga> = emptyList(),
    val exportedAt: Long? = null
)

object BackupSerializer {
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val compactGson: Gson = Gson()

    private val csvHeaders = listOf(
        "id", "isbn13", "isbn10", "asin", "title", "subtitle", "authors", "publisher",
        "publishedYear", "pageCount", "language", "description", "coverUrl",
        "genres", "seriesName", "seriesVolume", "customTags",
        "bookCategory", "illustrator", "colorist", "narrator", "durationMinutes", "audioSource",
        "mediaType", "physicalFormat", "condition", "location",
        "digitalFormat", "platform", "readingStatus", "rating", "personalNotes",
        "dateAdded", "dateStarted", "dateFinished",
        "publisherPrice", "purchasePrice", "purchaseType",
        "estimatedResalePrice", "resalePriceLastUpdated",
        "isLent", "lentTo", "lentDate", "palPriority",
        "absItemId", "progressPercent", "lastAbsSyncAt",
        "kindleSource", "kindleContentId"
    )

    fun toJson(
        books: List<Book>,
        pretty: Boolean = true,
        sagas: List<Saga> = emptyList()
    ): String {
        val payload = LiteraBackupPayload(
            schemaVersion = 2,
            exportedAt = System.currentTimeMillis(),
            bookCount = books.size,
            books = books,
            sagas = sagas
        )
        return if (pretty) gson.toJson(payload) else compactGson.toJson(payload)
    }

    fun fromJsonBundle(json: String): LiteraBackupBundle = parseValidatedJsonBundle(json)

    private val strictGson = GsonBuilder().setStrictness(Strictness.STRICT).create()

    private fun parseValidatedJsonBundle(json: String): LiteraBackupBundle = try {
        val root = requireNotNull(strictGson.fromJson(json, JsonElement::class.java))
        if (root.isJsonArray) {
            val books = gson.fromJson(root, Array<Book>::class.java)
            LiteraBackupBundle(books.map(::normalizeImportedBook))
        } else {
            val obj = root.asJsonObject
            require(obj.get("books")?.isJsonArray == true)
            val payload = gson.fromJson(root, LiteraBackupPayload::class.java)
            LiteraBackupBundle(
                payload.books.map(::normalizeImportedBook),
                payload.sagas.orEmpty().map(::normalizeImportedSaga),
                obj.get("exportedAt")?.takeUnless { it.isJsonNull }?.asLong
            )
        }
    } catch (e: RuntimeException) {
        throw InvalidBackupArchiveException(Reason.CORRUPTED_JSON, e)
    }

    fun fromJson(json: String): List<Book> = fromJsonBundle(json).books

    @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
    private fun normalizeImportedBook(book: Book): Book {
        val inferred = MediaCategoryClassifier.classify(
            title = book.title,
            subtitle = book.subtitle,
            publisher = book.publisher,
            genres = book.genres ?: emptyList(),
            physicalFormat = book.physicalFormat,
            digitalFormat = book.digitalFormat,
            illustrator = book.illustrator,
            colorist = book.colorist,
            narrator = book.narrator,
            durationMinutes = book.durationMinutes,
            audioSource = book.audioSource
        )
        val rawCat: BookCategory? = book.category
        val finalCat = when {
            rawCat == null -> inferred
            rawCat == BookCategory.BOOK && inferred != BookCategory.BOOK -> inferred
            else -> rawCat
        }
        return book.copy(category = finalCat)
    }

    @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
    private fun normalizeImportedSaga(saga: Saga): Saga {
        val rawMedia: BookCategory? = saga.mediaType
        return saga.copy(mediaType = rawMedia ?: BookCategory.BOOK)
    }

    fun toCsv(books: List<Book>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF') // BOM UTF-8 pour Excel FR
        sb.append(csvHeaders.joinToString(";") { escapeCsv(it) }).append("\r\n")
        for (book in books) {
            val row = listOf(
                book.id,
                book.isbn13.orEmpty(),
                book.isbn10.orEmpty(),
                book.asin.orEmpty(),
                book.title,
                book.subtitle.orEmpty(),
                book.authors.joinToString(" | "),
                book.publisher.orEmpty(),
                book.publishedYear?.toString().orEmpty(),
                book.pageCount?.toString().orEmpty(),
                book.language.orEmpty(),
                book.description.orEmpty(),
                book.coverUrl.orEmpty(),
                book.genres.joinToString(" | "),
                book.seriesName.orEmpty(),
                book.seriesVolume?.toString().orEmpty(),
                book.customTags.joinToString(" | "),
                book.category.name,
                book.illustrator.orEmpty(),
                book.colorist.orEmpty(),
                book.narrator.orEmpty(),
                book.durationMinutes?.toString().orEmpty(),
                book.audioSource.orEmpty(),
                book.mediaType.name,
                book.physicalFormat?.name.orEmpty(),
                book.condition?.name.orEmpty(),
                book.location.orEmpty(),
                book.digitalFormat?.name.orEmpty(),
                book.platform.orEmpty(),
                book.readingStatus.name,
                book.rating.toString(),
                book.personalNotes.orEmpty(),
                book.dateAdded.toString(),
                book.dateStarted?.toString().orEmpty(),
                book.dateFinished?.toString().orEmpty(),
                book.publisherPrice?.toString().orEmpty(),
                book.purchasePrice?.toString().orEmpty(),
                book.purchaseType.name,
                book.estimatedResalePrice?.toString().orEmpty(),
                book.resalePriceLastUpdated?.toString().orEmpty(),
                book.isLent.toString(),
                book.lentTo.orEmpty(),
                book.lentDate?.toString().orEmpty(),
                book.palPriority.toString(),
                book.absItemId.orEmpty(),
                book.progressPercent?.toString().orEmpty(),
                book.lastAbsSyncAt?.toString().orEmpty(),
                book.kindleSource.orEmpty(),
                book.kindleContentId.orEmpty()
            )
            sb.append(row.joinToString(";") { escapeCsv(it) }).append("\r\n")
        }
        return sb.toString()
    }

    fun fromCsv(csvRaw: String): List<Book> {
        val clean = csvRaw.removePrefix("\uFEFF")
        val rows = parseCsvRows(clean)
        if (rows.size < 2) return emptyList()
        val headerIndex = rows.first().withIndex().associate { it.value.trim() to it.index }

        fun List<String>.col(name: String): String? {
            val idx = headerIndex[name] ?: return null
            return getOrNull(idx)?.takeIf { it.isNotBlank() }
        }

        return rows.drop(1).mapNotNull { row ->
            val title = row.col("title") ?: return@mapNotNull null
            Book(
                id = row.col("id") ?: UUID.randomUUID().toString(),
                isbn13 = row.col("isbn13"),
                isbn10 = row.col("isbn10"),
                asin = row.col("asin"),
                title = title,
                subtitle = row.col("subtitle"),
                authors = row.col("authors")?.split("|")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                publisher = row.col("publisher"),
                publishedYear = row.col("publishedYear")?.toIntOrNull(),
                pageCount = row.col("pageCount")?.toIntOrNull(),
                language = row.col("language"),
                description = row.col("description"),
                coverUrl = row.col("coverUrl"),
                genres = GenreShelfCatalog.normalizeGenreList(
                    row.col("genres")?.split("|")?.map { it.trim() }.orEmpty()
                ),
                seriesName = row.col("seriesName"),
                seriesVolume = row.col("seriesVolume")?.toDoubleOrNull(),
                customTags = row.col("customTags")?.split("|")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                mediaType = enumOrDefault(row.col("mediaType"), MediaType.PHYSICAL),
                physicalFormat = row.col("physicalFormat")?.let { enumOrNull<PhysicalFormat>(it) },
                condition = row.col("condition")?.let { enumOrNull<BookCondition>(it) },
                location = row.col("location"),
                digitalFormat = row.col("digitalFormat")?.let { enumOrNull<DigitalFormat>(it) },
                platform = row.col("platform"),
                readingStatus = enumOrDefault(row.col("readingStatus"), ReadingStatus.TO_READ),
                rating = row.col("rating")?.toFloatOrNull() ?: 0f,
                personalNotes = row.col("personalNotes"),
                dateAdded = row.col("dateAdded")?.toLongOrNull() ?: System.currentTimeMillis(),
                dateStarted = row.col("dateStarted")?.toLongOrNull(),
                dateFinished = row.col("dateFinished")?.toLongOrNull(),
                publisherPrice = row.col("publisherPrice")?.toDoubleOrNull(),
                purchasePrice = row.col("purchasePrice")?.toDoubleOrNull(),
                purchaseType = enumOrDefault(row.col("purchaseType"), PurchaseType.NEW),
                estimatedResalePrice = row.col("estimatedResalePrice")?.toDoubleOrNull(),
                resalePriceLastUpdated = row.col("resalePriceLastUpdated")?.toLongOrNull(),
                isLent = row.col("isLent")?.toBooleanStrictOrNull() ?: false,
                lentTo = row.col("lentTo"),
                lentDate = row.col("lentDate")?.toLongOrNull(),
                palPriority = row.col("palPriority")?.toIntOrNull() ?: 0,
                category = row.col("bookCategory")?.let { enumOrNull<BookCategory>(it) }
                    ?: MediaCategoryClassifier.classify(
                        title = title,
                        subtitle = row.col("subtitle"),
                        publisher = row.col("publisher"),
                        genres = row.col("genres")?.split("|")?.map { it.trim() }.orEmpty(),
                        physicalFormat = row.col("physicalFormat")?.let { enumOrNull<PhysicalFormat>(it) },
                        digitalFormat = row.col("digitalFormat")?.let { enumOrNull<DigitalFormat>(it) },
                        illustrator = row.col("illustrator"),
                        colorist = row.col("colorist"),
                        narrator = row.col("narrator"),
                        durationMinutes = row.col("durationMinutes")?.toIntOrNull(),
                        audioSource = row.col("audioSource")
                    ),
                illustrator = row.col("illustrator"),
                colorist = row.col("colorist"),
                narrator = row.col("narrator"),
                durationMinutes = row.col("durationMinutes")?.toIntOrNull(),
                audioSource = row.col("audioSource"),
                absItemId = row.col("absItemId"),
                progressPercent = row.col("progressPercent")?.toFloatOrNull(),
                lastAbsSyncAt = row.col("lastAbsSyncAt")?.toLongOrNull(),
                kindleSource = row.col("kindleSource"),
                kindleContentId = row.col("kindleContentId")
            )
        }
    }

    fun writeZipArchive(books: List<Book>, outputStream: OutputStream, sagas: List<Saga> = emptyList()) {
        ZipOutputStream(BufferedOutputStream(outputStream)).use { zip ->
            val jsonBytes = toJson(books, pretty = false, sagas = sagas).toByteArray(StandardCharsets.UTF_8)
            zip.putNextEntry(ZipEntry("litera_backup.json"))
            zip.write(jsonBytes)
            zip.closeEntry()

            val seenFiles = mutableSetOf<String>()
            for (book in books) {
                val path = book.localCoverPath ?: continue
                val file = File(path)
                if (!file.exists() || !file.isFile) continue
                val entryName = "covers/${file.name}"
                if (seenFiles.add(entryName)) {
                    zip.putNextEntry(ZipEntry(entryName))
                    file.inputStream().use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    fun readZipJsonOnly(inputStream: InputStream): LiteraBackupBundle = readValidatedZip(inputStream)

    internal fun openValidatedZipStream(inputStream: InputStream): ZipInputStream {
        val stream = PushbackInputStream(BufferedInputStream(inputStream), 4)
        val header = ByteArray(4)
        var size = 0
        while (size < header.size) {
            val next = stream.read()
            if (next == -1) break
            header[size++] = next.toByte()
        }
        when {
            size == 0 -> throw InvalidBackupArchiveException(Reason.EMPTY_FILE)
            header.contentEquals(byteArrayOf(80, 75, 5, 6)) ->
                throw InvalidBackupArchiveException(Reason.MISSING_MANIFEST)
            !header.contentEquals(byteArrayOf(80, 75, 3, 4)) ->
                throw InvalidBackupArchiveException(Reason.NOT_A_ZIP)
        }
        stream.unread(header)
        return ZipInputStream(stream)
    }

    // Preview and restore enforce the same limits, even for entries after the manifest.
    private fun readValidatedZip(
        input: InputStream,
        stageCover: (String) -> File? = { null }
    ): LiteraBackupBundle = try {
        input.use {
            openValidatedZipStream(input).use { zip ->
                var manifest: String? = null
                var count = 0
                var bytes = 0L
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++count > 10000) throw InvalidBackupArchiveException(Reason.OVERSIZED_ARCHIVE)
                    if (entry.name == "litera_backup.json") {
                        if (manifest != null) throw InvalidBackupArchiveException(Reason.CORRUPTED_JSON)
                        manifest = readStreamBounded(zip, 32L * 1024 * 1024).toString(StandardCharsets.UTF_8)
                    } else {
                        val name = File(entry.name).name
                        val target = if (entry.name.startsWith("covers/") && !entry.isDirectory &&
                            name.isNotBlank() && name != "." && name != ".."
                        ) stageCover(name) else null
                        bytes += copyStreamBounded(zip, target, 25L * 1024 * 1024)
                        if (bytes > 250L * 1024 * 1024) throw InvalidBackupArchiveException(Reason.OVERSIZED_ARCHIVE)
                    }
                    zip.closeEntry()
                }
                if (count == 0) throw InvalidBackupArchiveException(Reason.NOT_A_ZIP)
                parseValidatedJsonBundle(manifest ?: throw InvalidBackupArchiveException(Reason.MISSING_MANIFEST))
            }
        }
    } catch (e: java.util.zip.ZipException) {
        throw InvalidBackupArchiveException(Reason.NOT_A_ZIP, e)
    } catch (e: java.io.EOFException) {
        throw InvalidBackupArchiveException(Reason.NOT_A_ZIP, e)
    }

    fun readZipArchive(inputStream: InputStream, coversDir: File): List<Book> =
        readZipBundle(inputStream, coversDir).books

    fun readZipBundle(inputStream: InputStream, coversDir: File): LiteraBackupBundle {
        coversDir.mkdirs()
        val stagingDir = File(
            coversDir.parentFile ?: coversDir,
            ".litera_zip_staging_${UUID.randomUUID()}"
        ).apply { mkdirs() }
        val stagedFiles = mutableMapOf<String, File>()
        try {
            val bundle = readValidatedZip(inputStream) { name ->
                stagedFiles.getOrPut(name) { File(stagingDir, name) }
            }
            if (bundle.books.isEmpty()) return bundle

            val restoredCoverMap = mutableMapOf<String, String>()
            for ((fileName, stagedFile) in stagedFiles) {
                val finalTarget = File(coversDir, fileName)
                val tmpTarget = File(coversDir, ".$fileName.tmp")
                stagedFile.copyTo(tmpTarget, overwrite = true)
                if (!tmpTarget.renameTo(finalTarget)) {
                    tmpTarget.copyTo(finalTarget, overwrite = true)
                    tmpTarget.delete()
                }
                restoredCoverMap[fileName] = finalTarget.absolutePath
            }

            val remappedBooks = bundle.books.map { book ->
                val oldName = book.localCoverPath?.let { File(it).name }
                val mappedPath = oldName?.let { restoredCoverMap[it] }
                if (mappedPath != null) book.copy(localCoverPath = mappedPath) else book
            }
            return bundle.copy(books = remappedBooks)
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    fun writeTextAtomically(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            tmp.writeText(content, StandardCharsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    private fun readStreamBounded(input: InputStream, maxBytes: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw InvalidBackupArchiveException(Reason.OVERSIZED_ARCHIVE)
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun copyStreamBounded(input: InputStream, target: File?, maxBytes: Long): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        target?.outputStream().use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw InvalidBackupArchiveException(Reason.OVERSIZED_ARCHIVE)
                }
                out?.write(buffer, 0, read)
            }
        }
        return total
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(';') || value.contains('"') ||
            value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }

    private fun parseCsvRows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentCell = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = input.length

        while (i < len) {
            val c = input[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && input[i + 1] == '"') {
                        currentCell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    currentCell.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ';' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.clear()
                    }
                    '\r' -> {
                        if (i + 1 < len && input[i + 1] == '\n') i++
                        currentRow.add(currentCell.toString())
                        currentCell.clear()
                        if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.clear()
                        if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> currentCell.append(c)
                }
            }
            i++
        }
        if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentCell.toString())
            if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
        }
        return rows
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return enumOrNull<T>(raw) ?: default
    }

    private inline fun <reified T : Enum<T>> enumOrNull(raw: String): T? {
        return enumValues<T>().firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
    }
}
