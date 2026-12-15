package com.litera.app.data.remote.kindle

import android.content.Context
import com.litera.app.R
import com.litera.app.data.backup.BackupScheduler
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.CoverDownloadManager
import com.litera.app.data.remote.CoverResolver
import com.litera.app.data.remote.ResolvedCover
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.KindleReviewItem
import com.litera.app.domain.model.KindleScrapedBook
import com.litera.app.domain.model.KindleSource
import com.litera.app.domain.model.KindleSyncResult
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.MetadataRepository
import com.litera.app.domain.util.DescriptionSanitizer
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.TitleRelevanceScorer
import com.litera.app.domain.util.TitleSubtitleNormalizer
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KindleSyncManager private constructor(
    private val bookRepository: BookRepository,
    private val metadataRepository: MetadataRepository?,
    private val coverResolver: CoverResolver?,
    private val customCoverResolver: (suspend (Book, MetadataSearchCandidate?) -> ResolvedCover?)?,
    private val readExcludedKeys: suspend () -> Set<String>,
    private val saveExcludedKeys: suspend (Set<String>) -> Unit,
    private val saveLastSync: suspend (Long, Int, String) -> Unit,
    private val triggerBackup: () -> Unit,
    private val appContext: Context? = null
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        bookRepository: BookRepository,
        metadataRepository: MetadataRepository,
        coverResolver: CoverResolver,
        preferencesManager: PreferencesManager,
        backupScheduler: BackupScheduler
    ) : this(
        bookRepository = bookRepository,
        metadataRepository = metadataRepository,
        coverResolver = coverResolver,
        customCoverResolver = null,
        readExcludedKeys = { preferencesManager.getKindleExcludedKeysOnce() },
        saveExcludedKeys = { keys -> preferencesManager.setKindleExcludedKeys(keys) },
        saveLastSync = { at, count, summary -> preferencesManager.updateKindleLastSync(at, count, summary) },
        triggerBackup = { backupScheduler.scheduleIncrementalBackup() },
        appContext = context
    )

    private fun str(resId: Int, fallback: String, vararg args: Any): String {
        val ctx = appContext?.localizedContext() ?: return fallback
        return if (args.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *args)
    }

    private fun buildSyncSummary(addedCount: Int, updatedCount: Int, excludedCount: Int, removedCount: Int): String {
        val ctx = appContext?.localizedContext()
        if (ctx != null) {
            val base = ctx.getString(R.string.kindle_sync_summary_base, addedCount, updatedCount)
            val excludedSuffix = if (excludedCount > 0) ctx.getString(R.string.kindle_sync_summary_excluded, excludedCount) else ""
            val removedSuffix = if (removedCount > 0) ctx.getString(R.string.kindle_sync_summary_removed, removedCount) else ""
            return base + excludedSuffix + removedSuffix
        }
        val addedLabel = if (addedCount > 1) "ajoutés" else "ajouté"
        val updatedLabel = "mis à jour"
        val excludedSuffix = if (excludedCount > 0) {
            val exLabel = if (excludedCount > 1) "exclus" else "exclu"
            ", $excludedCount $exLabel"
        } else {
            ""
        }
        val removedSuffix = if (removedCount > 0) {
            val remLabel = if (removedCount > 1) "retirés" else "retiré"
            ", $removedCount $remLabel"
        } else {
            ""
        }
        return "Synchronisation Kindle terminée : $addedCount $addedLabel, $updatedCount $updatedLabel$excludedSuffix$removedSuffix"
    }

    companion object {
        private const val METADATA_TIMEOUT_MS = 14_000L
        private const val ENRICH_CANDIDATE_TIMEOUT_MS = 5_000L
        private const val COVER_TIMEOUT_MS = 14_000L
        private const val DEFAULT_RATE_LIMIT_MS = 350L

        fun forTesting(
            bookRepository: BookRepository,
            metadataRepository: MetadataRepository? = null,
            coverResolver: CoverResolver? = null,
            customCoverResolver: (suspend (Book, MetadataSearchCandidate?) -> ResolvedCover?)? = null,
            readExcludedKeys: suspend () -> Set<String> = { emptySet() },
            saveExcludedKeys: suspend (Set<String>) -> Unit = {},
            saveLastSync: suspend (Long, Int, String) -> Unit = { _, _, _ -> },
            onBackup: () -> Unit = {}
        ): KindleSyncManager = KindleSyncManager(
            bookRepository = bookRepository,
            metadataRepository = metadataRepository,
            coverResolver = coverResolver,
            customCoverResolver = customCoverResolver,
            readExcludedKeys = readExcludedKeys,
            saveExcludedKeys = saveExcludedKeys,
            saveLastSync = saveLastSync,
            triggerBackup = onBackup
        )

        internal fun isGenericOrCookieProtectedCover(url: String?): Boolean {
            if (url.isNullOrBlank()) return true
            val lower = url.lowercase()
            return lower.contains("pdoc") ||
                lower.contains("generic") ||
                lower.contains("placeholder") ||
                lower.contains("no-image") ||
                lower.contains("no_image") ||
                lower.contains("digital-console") ||
                lower.contains("mycd") ||
                lower.contains("transparent-pixel") ||
                lower.contains("grey-pixel")
        }
    }

    /**
     * Étape 1 (Scan uniquement) : parse les ebooks Kindle détectés et applique la liste
     * d'exclusion persistante sans rien enregistrer dans Room.
     */
    suspend fun buildReviewList(rawJson: String): Result<List<KindleReviewItem>> = withContext(Dispatchers.IO) {
        try {
            val scrapedBooks = KindleJsonParser.parseScrapedBooks(rawJson)
            if (scrapedBooks.isEmpty()) {
                error(str(R.string.kindle_error_none_detected, "Aucun livre Kindle ou document personnel détecté sur cette page. Vérifiez que votre bibliothèque est affichée."))
            }
            val existingBooks = bookRepository.observeAllBooks().first()
            val excludedKeys = readExcludedKeys()

            val items = scrapedBooks
                .distinctBy { KindleSyncMapper.exclusionKey(it) }
                .map { scraped ->
                    val key = KindleSyncMapper.exclusionKey(scraped)
                    KindleReviewItem(
                        key = key,
                        book = scraped,
                        isExcluded = KindleSyncMapper.matchesBlacklist(scraped, excludedKeys),
                        existsInLibrary = KindleSyncMapper.findMatchingBook(scraped, existingBooks) != null
                    )
                }
            Result.success(items)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Étape 2 (Synchronisation manuelle) : persiste la liste d'exclusion, importe/met à jour
     * les livres non exclus, retire éventuellement les exclus déjà présents, puis enrichit
     * couvertures et métadonnées complètes avec progression en direct.
     */
    suspend fun syncSelectedBooks(
        scrapedBooks: List<KindleScrapedBook>,
        excludedKeys: Set<String>,
        removeExcludedFromLibrary: Boolean = false,
        @Suppress("UNUSED_PARAMETER") enrichmentScope: CoroutineScope? = null,
        onProgress: ((String) -> Unit)? = null,
        rateLimitDelayMs: Long = DEFAULT_RATE_LIMIT_MS
    ): Result<KindleSyncResult> = withContext(Dispatchers.IO) {
        try {
            if (scrapedBooks.isEmpty()) {
                error(str(R.string.kindle_error_none_to_sync, "Aucun livre Kindle à synchroniser."))
            }
            saveExcludedKeys(excludedKeys)

            val existingBooks = bookRepository.observeAllBooks().first().toMutableList()
            val now = System.currentTimeMillis()
            var addedCount = 0
            var updatedCount = 0
            var excludedCount = 0
            var removedCount = 0
            val toSave = mutableListOf<Book>()
            val booksForEnrichment = mutableListOf<Book>()

            for (scraped in scrapedBooks) {
                val existing = KindleSyncMapper.findMatchingBook(scraped, existingBooks)

                if (KindleSyncMapper.matchesBlacklist(scraped, excludedKeys)) {
                    excludedCount++
                    if (removeExcludedFromLibrary && existing != null) {
                        bookRepository.deleteBook(existing.id)
                        existingBooks.removeAll { it.id == existing.id }
                        removedCount++
                    }
                    continue
                }

                val merged = KindleSyncMapper.mergeKindleBook(scraped, existing, now)
                toSave.add(merged)

                if (existing == null) {
                    addedCount++
                    existingBooks.add(merged)
                } else {
                    updatedCount++
                    val idx = existingBooks.indexOfFirst { it.id == existing.id }
                    if (idx >= 0) existingBooks[idx] = merged
                }

                if (needsEnrichment(merged)) {
                    booksForEnrichment.add(merged)
                }
            }

            if (toSave.isNotEmpty()) {
                bookRepository.upsertBooks(toSave, triggerBackup = false)
            }

            val hasEnrichmentProvider = metadataRepository != null || coverResolver != null || customCoverResolver != null
            if (booksForEnrichment.isNotEmpty()) {
                if (hasEnrichmentProvider) {
                    enrichBooksWithProgress(
                        books = booksForEnrichment,
                        onProgress = onProgress,
                        rateLimitDelayMs = rateLimitDelayMs
                    )
                } else {
                    // Sans fournisseur réseau (ex. tests hors-ligne), applique au minimum le nettoyage local sur les PDOC
                    val locallyCleaned = booksForEnrichment.mapNotNull { book ->
                        val cleanedBook = applyLocalPdocCleanup(book)
                        cleanedBook.takeIf { it != book }
                    }
                    if (locallyCleaned.isNotEmpty()) {
                        bookRepository.upsertBooks(locallyCleaned, triggerBackup = false)
                    }
                }
            }

            if (toSave.isNotEmpty() || removedCount > 0) {
                triggerBackup()
            }

            val summary = buildSyncSummary(addedCount, updatedCount, excludedCount, removedCount)

            saveLastSync(now, toSave.size, summary)

            Result.success(
                KindleSyncResult(
                    totalExtracted = scrapedBooks.size,
                    addedCount = addedCount,
                    updatedCount = updatedCount,
                    excludedCount = excludedCount,
                    removedCount = removedCount,
                    syncedAt = now,
                    summaryText = summary
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun syncExtractedJson(
        rawJson: String,
        enrichmentScope: CoroutineScope? = null
    ): Result<KindleSyncResult> = withContext(Dispatchers.IO) {
        try {
            val scrapedBooks = KindleJsonParser.parseScrapedBooks(rawJson)
            if (scrapedBooks.isEmpty()) {
                error(str(R.string.kindle_error_none_detected, "Aucun livre Kindle ou document personnel détecté sur cette page. Vérifiez que votre bibliothèque est affichée."))
            }
            val excludedKeys = readExcludedKeys()
            syncSelectedBooks(
                scrapedBooks = scrapedBooks,
                excludedKeys = excludedKeys,
                removeExcludedFromLibrary = false,
                enrichmentScope = enrichmentScope
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun needsEnrichment(book: Book): Boolean {
        if (book.localCoverPath.isNullOrBlank()) return true
        if (book.description.isNullOrBlank() || book.publisher.isNullOrBlank()) return true
        val isPdoc = book.kindleSource == KindleSource.KINDLE_PDOC.storageValue
        if (!isPdoc) return false
        val cleaned = KindleJsonParser.cleanBookTitleAndAuthor(book.title, book.authors.firstOrNull())
        return book.primaryIsbn.isNullOrBlank() ||
            book.pageCount == null ||
            book.genres.isEmpty() ||
            (cleaned.title.isNotBlank() && cleaned.title != book.title)
    }

    private fun applyLocalPdocCleanup(book: Book): Book {
        if (book.kindleSource != KindleSource.KINDLE_PDOC.storageValue) return book
        val cleaned = KindleJsonParser.cleanBookTitleAndAuthor(book.title, book.authors.firstOrNull())
        val nextTitle = cleaned.title.ifBlank { book.title }
        val nextAuthors = if (cleaned.author != null) {
            if (book.authors.size > 1) (listOf(cleaned.author) + book.authors.drop(1)).distinct() else listOf(cleaned.author)
        } else {
            emptyList()
        }
        return book.copy(
            title = nextTitle,
            authors = nextAuthors
        )
    }

    private suspend fun enrichBooksWithProgress(
        books: List<Book>,
        onProgress: ((String) -> Unit)?,
        rateLimitDelayMs: Long
    ) {
        val total = books.size
        val pendingSave = mutableListOf<Book>()

        books.forEachIndexed { index, book ->
            onProgress?.invoke(
                str(
                    R.string.kindle_progress_enriching,
                    "Import et récupération des métadonnées (${index + 1}/$total)…",
                    index + 1,
                    total
                )
            )
            try {
                val enriched = enrichSingleBook(book)
                if (enriched != book) {
                    pendingSave.add(enriched)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Même en cas d'échec réseau total, nettoie localement le titre/auteur PDOC si nécessaire
                val cleanedFallback = applyLocalPdocCleanup(book)
                if (cleanedFallback != book) {
                    pendingSave.add(cleanedFallback)
                }
            }

            if (pendingSave.size >= 5) {
                runCatching { bookRepository.upsertBooks(pendingSave.toList(), triggerBackup = false) }
                pendingSave.clear()
            }

            if (rateLimitDelayMs > 0L && index < total - 1) {
                delay(rateLimitDelayMs)
            }
        }

        if (pendingSave.isNotEmpty()) {
            runCatching { bookRepository.upsertBooks(pendingSave.toList(), triggerBackup = false) }
        }
    }

    private suspend fun enrichSingleBook(book: Book): Book {
        val cleaned = KindleJsonParser.cleanBookTitleAndAuthor(book.title, book.authors.firstOrNull())
        val cleanTitle = cleaned.title.ifBlank { book.title.trim() }
        val cleanAuthor = cleaned.author

        val needsMeta = book.description.isNullOrBlank() ||
            book.publisher.isNullOrBlank() ||
            book.primaryIsbn.isNullOrBlank() ||
            book.pageCount == null ||
            book.genres.isEmpty() ||
            isGenericOrCookieProtectedCover(book.coverUrl)

        var meta: MetadataSearchCandidate? = null
        if (needsMeta && metadataRepository != null) {
            val identifier = book.asin ?: book.primaryIsbn
            if (!identifier.isNullOrBlank()) {
                meta = withTimeoutOrNull(METADATA_TIMEOUT_MS) {
                    runCatching {
                        metadataRepository.fetchByIsbn(identifier, preferredCategory = BookCategory.BOOK)
                    }.getOrNull()
                }
            }

            if (meta == null && cleanTitle.isNotBlank()) {
                // 1. Cascade dédiée Titre + Auteur (Google Books -> Apple Books -> Open Library -> BnF)
                meta = withTimeoutOrNull(METADATA_TIMEOUT_MS) {
                    runCatching {
                        metadataRepository.findBestMatchForTitleAuthor(
                            cleanTitle = cleanTitle,
                            cleanAuthor = cleanAuthor,
                            preferredCategory = BookCategory.BOOK
                        )
                    }.getOrNull()
                }

                // 2. Repli sur searchByQuery (utile si une implémentation ou un test ne surcharge que searchByQuery)
                if (meta == null) {
                    val fullQuery = listOfNotNull(cleanTitle, cleanAuthor).joinToString(" ").trim()
                    val candidates = withTimeoutOrNull(METADATA_TIMEOUT_MS) {
                        runCatching {
                            metadataRepository.searchByQuery(
                                query = fullQuery,
                                includeAmazon = false,
                                preferredCategory = BookCategory.BOOK
                            )
                        }.getOrNull()
                    }.orEmpty()
                    meta = pickBestMetadataCandidate(cleanTitle, cleanAuthor, candidates)

                    if (meta == null && cleanAuthor != null) {
                        val titleOnlyCandidates = withTimeoutOrNull(METADATA_TIMEOUT_MS) {
                            runCatching {
                                metadataRepository.searchByQuery(
                                    query = cleanTitle,
                                    includeAmazon = false,
                                    preferredCategory = BookCategory.BOOK
                                )
                            }.getOrNull()
                        }.orEmpty()
                        meta = pickBestMetadataCandidate(cleanTitle, cleanAuthor, titleOnlyCandidates)
                    }
                }
            }

            val baseCandidate = meta
            if (baseCandidate != null &&
                (baseCandidate.description.isNullOrBlank() || baseCandidate.coverUrl.isNullOrBlank() || baseCandidate.pageCount == null) &&
                (!baseCandidate.isbn13.isNullOrBlank() || !baseCandidate.isbn10.isNullOrBlank())
            ) {
                meta = withTimeoutOrNull(ENRICH_CANDIDATE_TIMEOUT_MS) {
                    runCatching {
                        metadataRepository.enrichCandidate(baseCandidate, preferredCategory = BookCategory.BOOK)
                    }.getOrNull()
                } ?: baseCandidate
            }
        }

        val isPdoc = book.kindleSource == KindleSource.KINDLE_PDOC.storageValue
        val normalizedMetaTitle = meta?.title?.takeIf { it.isNotBlank() }?.let { rawMetaTitle ->
            TitleSubtitleNormalizer.normalize(rawMetaTitle, meta?.subtitle)
        }
        val coverSearchTitle = if (isPdoc) {
            normalizedMetaTitle?.title?.takeIf { it.isNotBlank() } ?: cleanTitle
        } else {
            cleanTitle
        }
        val coverSearchAuthor = meta?.authors?.firstOrNull()?.takeIf { it.isNotBlank() } ?: cleanAuthor

        val metaPrimaryCover = CoverDownloadManager.normalizeHttpsUrl(meta?.coverUrl)
        val nonGenericBookCover = book.coverUrl?.takeIf { !isGenericOrCookieProtectedCover(it) }
            ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }
        val preferredCoverPrimary = if (isPdoc) {
            metaPrimaryCover ?: nonGenericBookCover
        } else {
            nonGenericBookCover ?: metaPrimaryCover
        }
        val preferredFallbacks = (
            listOfNotNull(if (isPdoc) metaPrimaryCover else null) +
                meta?.fallbackCoverUrls.orEmpty().mapNotNull { CoverDownloadManager.normalizeHttpsUrl(it) } +
                listOfNotNull(if (isPdoc) nonGenericBookCover else null)
            ).distinct()

        val resolvedCover = if (book.localCoverPath.isNullOrBlank()) {
            withTimeoutOrNull(COVER_TIMEOUT_MS) {
                runCatching {
                    if (customCoverResolver != null) {
                        customCoverResolver.invoke(book, meta)
                    } else if (isPdoc) {
                        // Réutilise exactement le moteur partagé de « Rechercher une autre couverture »
                        // (Longitood Goodreads → Apple Books → Google Books → Open Library + requêtes progressives)
                        coverResolver?.resolveBestCoverFromSharedSearch(
                            bookId = book.id,
                            isbn13 = book.isbn13 ?: meta?.isbn13,
                            isbn10 = book.isbn10 ?: meta?.isbn10,
                            asin = null,
                            title = coverSearchTitle,
                            author = coverSearchAuthor,
                            bnfArk = meta?.bnfArk,
                            fallbackUrls = preferredFallbacks
                        )
                    } else {
                        coverResolver?.resolveAndSaveCover(
                            bookId = book.id,
                            primaryUrl = preferredCoverPrimary,
                            fallbackUrls = preferredFallbacks,
                            bnfArk = meta?.bnfArk,
                            isbn13 = book.isbn13 ?: meta?.isbn13,
                            isbn10 = book.isbn10 ?: meta?.isbn10,
                            asin = book.asin,
                            title = coverSearchTitle,
                            author = coverSearchAuthor
                        ) ?: coverResolver?.resolveBestCoverFromSharedSearch(
                            bookId = book.id,
                            isbn13 = book.isbn13 ?: meta?.isbn13,
                            isbn10 = book.isbn10 ?: meta?.isbn10,
                            asin = book.asin,
                            title = coverSearchTitle,
                            author = coverSearchAuthor,
                            bnfArk = meta?.bnfArk,
                            fallbackUrls = preferredFallbacks
                        )
                    }
                }.getOrNull()
            }
        } else {
            null
        }

        val nextTitle = if (isPdoc) {
            normalizedMetaTitle?.title?.takeIf { it.isNotBlank() } ?: cleanTitle
        } else {
            book.title
        }
        val nextSubtitle = book.subtitle?.takeIf { it.isNotBlank() }
            ?: normalizedMetaTitle?.subtitle?.takeIf { it.isNotBlank() }
            ?: meta?.subtitle?.takeIf { it.isNotBlank() }

        val cleanDescription = book.description?.takeIf { it.isNotBlank() }
            ?: DescriptionSanitizer.sanitizeOrNull(meta?.description)
        val nextGenres = book.genres.ifEmpty {
            meta?.genres?.mapNotNull { GenreShelfCatalog.normalizeGenre(it) ?: it }?.distinct().orEmpty()
        }
        val nextAuthors = when {
            isPdoc && meta != null && meta.authors.isNotEmpty() -> meta.authors
            isPdoc && cleanAuthor != null -> listOf(cleanAuthor)
            isPdoc -> emptyList()
            book.authors.isNotEmpty() -> book.authors
            else -> meta?.authors.orEmpty()
        }

        val finalCoverUrl = CoverDownloadManager.normalizeHttpsUrl(resolvedCover?.sourceUrl)
            ?: preferredCoverPrimary
            ?: CoverDownloadManager.normalizeHttpsUrl(book.coverUrl)

        return book.copy(
            title = nextTitle,
            subtitle = nextSubtitle,
            authors = nextAuthors,
            isbn13 = book.isbn13?.takeIf { it.isNotBlank() } ?: meta?.isbn13?.takeIf { it.isNotBlank() },
            isbn10 = book.isbn10?.takeIf { it.isNotBlank() } ?: meta?.isbn10?.takeIf { it.isNotBlank() },
            pageCount = book.pageCount ?: meta?.pageCount?.takeIf { it > 0 },
            language = meta?.language?.takeIf { it.isNotBlank() } ?: book.language,
            localCoverPath = resolvedCover?.localPath ?: book.localCoverPath,
            coverUrl = finalCoverUrl,
            description = cleanDescription,
            genres = nextGenres,
            publisher = book.publisher?.takeIf { it.isNotBlank() } ?: meta?.publisher?.takeIf { it.isNotBlank() },
            publishedYear = book.publishedYear ?: meta?.publishedYear
        )
    }

    internal fun pickBestMetadataCandidate(
        cleanTitle: String,
        cleanAuthor: String?,
        candidates: List<MetadataSearchCandidate>
    ): MetadataSearchCandidate? {
        if (candidates.isEmpty()) return null
        val normTitle = SagaNameNormalizer.normalizeKey(cleanTitle)
        if (normTitle.isBlank()) return null

        val volumeStopWords = setOf("tome", "vol", "volume", "livre", "t", "book", "part", "partie")
        val titleTokens = normTitle.split(" ")
            .filter { it.length >= 2 && it !in volumeStopWords && !it.all { ch -> ch.isDigit() } }
            .ifEmpty { normTitle.split(" ").filter { it.length >= 2 } }
        val authorLastName = cleanAuthor
            ?.let { SagaNameNormalizer.normalizeKey(it) }
            ?.split(" ")
            ?.lastOrNull { it.length >= 2 }

        val query = listOfNotNull(cleanTitle, cleanAuthor).joinToString(" ").trim()
        val ranked = TitleRelevanceScorer.rankByQueryRelevance(
            candidates = candidates,
            query = query,
            preferredCategory = BookCategory.BOOK
        )

        val validCandidates = ranked.filter { cand ->
            val candCombined = listOfNotNull(cand.title, cand.subtitle, cand.seriesName).joinToString(" ")
            val normCand = SagaNameNormalizer.normalizeKey(candCombined)
            val normCandTitle = SagaNameNormalizer.normalizeKey(cand.title)
            if (normCandTitle.isBlank()) return@filter false
            val directMatch = normCandTitle == normTitle ||
                normCandTitle.contains(normTitle) ||
                normTitle.contains(normCandTitle)
            val candTokens = normCand.split(" ").filter { it.length >= 2 }.toSet()
            val overlapCount = titleTokens.count { it in candTokens }
            val strongTokenOverlap = titleTokens.isNotEmpty() && overlapCount * 2 >= titleTokens.size
            directMatch || strongTokenOverlap
        }
        if (validCandidates.isEmpty()) return null

        if (authorLastName != null) {
            validCandidates.firstOrNull { cand ->
                cand.authors.any { SagaNameNormalizer.normalizeKey(it).contains(authorLastName) }
            }?.let { return it }
        }
        return validCandidates.firstOrNull()
    }
}