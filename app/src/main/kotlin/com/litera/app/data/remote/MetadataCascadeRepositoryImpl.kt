package com.litera.app.data.remote

import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.repository.MetadataRepository
import com.litera.app.domain.util.DescriptionSanitizer
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.MediaCategoryClassifier
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.SeriesNameGuard
import com.litera.app.domain.util.TitleRelevanceScorer
import com.litera.app.domain.util.TitleSubtitleNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataCascadeRepositoryImpl @Inject constructor(
    private val googleBooksApi: GoogleBooksApi,
    private val openLibraryApi: OpenLibraryApi,
    private val bnfSruApi: BnfSruApi,
    private val okHttpClient: OkHttpClient,
    private val frenchBookstoreClient: FrenchBookstoreClient,
    private val amazonMetadataSource: AmazonMetadataSource,
    private val audnexusMetadataSource: AudnexusMetadataSource,
    private val comicMetadataSource: ComicMetadataSource,
    private val sagaEnrichmentSource: SagaEnrichmentSource
) : MetadataRepository {

    private val shortClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val sudocClient by lazy {
        shortClient.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    override suspend fun fetchByIsbn(
        rawIsbn: String,
        preferredCategory: BookCategory?
    ): MetadataSearchCandidate? = coroutineScope {
        val parsed = IsbnUtils.parseIdentifier(rawIsbn)
        val clean = IsbnUtils.sanitize(rawIsbn)
        val isbn13 = parsed.isbn13 ?: clean.takeIf { it.length == 13 && IsbnUtils.isValidIsbn13(it) }
        val isbn10 = parsed.isbn10 ?: clean.takeIf { it.length == 10 && IsbnUtils.isValidIsbn10(it) }
        val asin = parsed.asin

        if (isbn13 == null && isbn10 == null && asin == null) {
            return@coroutineScope null
        }

        // Parcours prioritaire ASIN (Audible / Kindle / KDP sans ISBN)
        if (isbn13 == null && isbn10 == null && asin != null) {
            val audnexusDeferred = async {
                withTimeoutOrNull(7_000L) { runCatching { audnexusMetadataSource.fetchByAsin(asin) }.getOrNull() }
            }
            val amazonDeferred = async {
                withTimeoutOrNull(8_000L) { runCatching { amazonMetadataSource.fetchByIdentifier(asin) }.getOrNull() }
            }
            val googleAsinDeferred = async {
                if (preferredCategory == BookCategory.AUDIOBOOK) null
                else withTimeoutOrNull(7_000L) {
                    runCatching {
                        googleBooksApi.searchVolumes(asin, maxResults = 3).items.orEmpty()
                            .mapNotNull { it.toCandidate() }
                            .firstOrNull()
                    }.getOrNull()
                }
            }
            val itunesAsinDeferred = async {
                withTimeoutOrNull(7_000L) { runCatching { fetchItunesByQuery(asin, queriedIsbn = null) }.getOrNull() }
            }
            val baseCandidates = listOfNotNull(
                audnexusDeferred.await(),
                amazonDeferred.await(),
                googleAsinDeferred.await(),
                itunesAsinDeferred.await()
            )
            var mergedAsin = mergeCandidates(baseCandidates, asin = asin)
            if (mergedAsin != null && (mergedAsin.description.isNullOrBlank() || mergedAsin.coverUrl.isNullOrBlank())) {
                val authorHint = mergedAsin.authors.firstOrNull().orEmpty()
                val titleQuery = listOf(mergedAsin.title, authorHint).filter { it.isNotBlank() }.joinToString(" ").trim()
                if (titleQuery.isNotBlank()) {
                    val googleFrFallback = async {
                        withTimeoutOrNull(7_000L) {
                            runCatching {
                                googleBooksApi.searchVolumes(titleQuery, maxResults = 5, langRestrict = "fr")
                                    .items.orEmpty().mapNotNull { it.toCandidate() }
                                    .firstOrNull { it.title.contains(mergedAsin!!.title, ignoreCase = true) }
                            }.getOrNull()
                        }
                    }
                    val itunesFrFallback = async {
                        withTimeoutOrNull(7_000L) {
                            runCatching {
                                fetchItunesSearchList(titleQuery, limit = 5)
                                    .firstOrNull { it.title.contains(mergedAsin!!.title, ignoreCase = true) }
                            }.getOrNull()
                        }
                    }
                    val extra = listOfNotNull(googleFrFallback.await(), itunesFrFallback.await())
                    if (extra.isNotEmpty()) {
                        mergedAsin = mergeCandidates(baseCandidates + extra, asin = asin)
                    }
                }
            }
            val currentAsinCandidate = mergedAsin
            if (currentAsinCandidate != null && currentAsinCandidate.seriesName.isNullOrBlank()) {
                val enriched = withTimeoutOrNull(4_000L) {
                    runCatching {
                        sagaEnrichmentSource.enrichSeries(
                            title = currentAsinCandidate.title,
                            author = currentAsinCandidate.authors.firstOrNull(),
                            isbn13 = currentAsinCandidate.isbn13
                        )
                    }.getOrNull()
                }
                if (enriched != null) {
                    val safeSeries = SeriesNameGuard.sanitize(enriched.seriesName, currentAsinCandidate.publisher)
                    if (safeSeries != null) {
                        mergedAsin = currentAsinCandidate.copy(
                            seriesName = safeSeries,
                            seriesVolume = currentAsinCandidate.seriesVolume ?: enriched.volumeNumber,
                            seriesTotalVolumes = currentAsinCandidate.seriesTotalVolumes ?: enriched.totalVolumes
                        )
                    }
                }
            }
            return@coroutineScope mergedAsin?.let { applyPreferredCategory(it, preferredCategory) }
        }

        val queryIsbn = isbn13 ?: isbn10 ?: clean

        val bnfDeferred = async {
            withTimeoutOrNull(9_000L) { runCatching { fetchBnfByIsbn(queryIsbn, isbn10) }.getOrNull() }
        }
        val bookstoreDeferred = async {
            withTimeoutOrNull(9_000L) { runCatching { frenchBookstoreClient.fetchByIsbn(queryIsbn) }.getOrNull() }
        }
        val googleDeferred = async {
            withTimeoutOrNull(8_000L) { runCatching { fetchGoogleByIsbn(queryIsbn, isbn10) }.getOrNull() }
        }
        val itunesDeferred = async {
            withTimeoutOrNull(7_000L) { runCatching { fetchItunesByQuery(queryIsbn, queriedIsbn = queryIsbn) }.getOrNull() }
        }
        val sudocDeferred = async {
            withTimeoutOrNull(8_000L) { runCatching { fetchSudocByIsbn(queryIsbn, isbn10) }.getOrNull() }
        }
        val openLibDeferred = async {
            withTimeoutOrNull(8_000L) { runCatching { fetchOpenLibraryByIsbn(queryIsbn, isbn10) }.getOrNull() }
        }
        val comicDeferred = async {
            if (preferredCategory == BookCategory.BOOK || preferredCategory == BookCategory.AUDIOBOOK) null
            else withTimeoutOrNull(5_500L) { runCatching { comicMetadataSource.fetchByIsbn(queryIsbn) }.getOrNull() }
        }

        // Priorité de fusion : sources françaises en tête pour les titres/auteurs/éditions FR
        val baseList = listOfNotNull(
            bnfDeferred.await(),
            bookstoreDeferred.await(),
            comicDeferred.await(),
            googleDeferred.await(),
            itunesDeferred.await(),
            openLibDeferred.await()
        ).toMutableList()
        var merged = mergeCandidates(baseList, isbn13, isbn10, asin)
        if (merged != null && merged.title.isNotBlank() && merged.authors.isNotEmpty() &&
            !merged.description.isNullOrBlank() && !merged.coverUrl.isNullOrBlank()
        ) {
            sudocDeferred.cancel()
        } else {
            val sudoc = sudocDeferred.await()
            if (sudoc != null) {
                baseList.add(sudoc)
                merged = mergeCandidates(baseList, isbn13, isbn10, asin)
            }
        }

        // Fallback Amazon.fr si aucune source classique n'a répondu ou si résumé/couverture manquant
        if (merged == null || merged.description.isNullOrBlank() || merged.coverUrl.isNullOrBlank()) {
            val amazonHit = withTimeoutOrNull(8_000L) {
                runCatching { amazonMetadataSource.fetchByIdentifier(asin ?: isbn10 ?: queryIsbn) }.getOrNull()
            }
            if (amazonHit != null) {
                baseList.add(amazonHit)
                merged = mergeCandidates(baseList, isbn13, isbn10, asin)
            }
        }

        // Fallback Titre + Auteur (langRestrict=fr + Apple Books + Open Library) si résumé propre ou couverture manquante
        if (merged != null && (merged.description.isNullOrBlank() || merged.coverUrl.isNullOrBlank())) {
            val anchorTitle = merged.title
            val authorHint = merged.authors.firstOrNull().orEmpty()
            val titleQuery = listOf(anchorTitle, authorHint).filter { it.isNotBlank() }.joinToString(" ").trim()
            if (titleQuery.isNotBlank()) {
                val googleFrFallback = async {
                    withTimeoutOrNull(7_000L) {
                        runCatching {
                            googleBooksApi.searchVolumes(titleQuery, maxResults = 5, langRestrict = "fr")
                                .items.orEmpty()
                                .mapNotNull { it.toCandidate() }
                                .firstOrNull {
                                    it.title.equals(anchorTitle, ignoreCase = true) ||
                                        it.title.contains(anchorTitle, ignoreCase = true)
                                }
                        }.getOrNull()
                    }
                }
                val itunesFrFallback = async {
                    withTimeoutOrNull(7_000L) {
                        runCatching {
                            fetchItunesSearchList(titleQuery, limit = 5)
                                .firstOrNull {
                                    it.title.equals(anchorTitle, ignoreCase = true) ||
                                        it.title.contains(anchorTitle, ignoreCase = true)
                                }
                        }.getOrNull()
                    }
                }
                val openLibFallback = async {
                    withTimeoutOrNull(7_000L) {
                        runCatching {
                            openLibraryApi.search(titleQuery, limit = 5)
                                .docs.orEmpty()
                                .mapNotNull { it.toCandidate() }
                                .firstOrNull { it.title.contains(anchorTitle, ignoreCase = true) }
                        }.getOrNull()
                    }
                }
                val extra = listOfNotNull(
                    googleFrFallback.await(),
                    itunesFrFallback.await(),
                    openLibFallback.await()
                )
                if (extra.isNotEmpty()) {
                    merged = mergeCandidates(baseList + extra, isbn13, isbn10, asin)
                }
            }
        }

        if (merged != null && merged.seriesName.isNullOrBlank()) {
            val enriched = withTimeoutOrNull(4_000L) {
                runCatching {
                    sagaEnrichmentSource.enrichSeries(
                        title = merged!!.title,
                        author = merged!!.authors.firstOrNull(),
                        isbn13 = isbn13
                    )
                }.getOrNull()
            }
            if (enriched != null) {
                val safeSeries = SeriesNameGuard.sanitize(enriched.seriesName, merged.publisher)
                if (safeSeries != null) {
                    merged = merged.copy(
                        seriesName = safeSeries,
                        seriesVolume = merged.seriesVolume ?: enriched.volumeNumber,
                        seriesTotalVolumes = merged.seriesTotalVolumes ?: enriched.totalVolumes
                    )
                }
            }
        }

        val finalMerged = if (merged != null && isbn13 != null) {
            val openLibCover = "https://covers.openlibrary.org/b/isbn/$isbn13-L.jpg?default=false"
            val updatedFallbacks = (merged.fallbackCoverUrls + openLibCover).distinct()
            merged.copy(
                coverUrl = merged.coverUrl ?: openLibCover,
                fallbackCoverUrls = updatedFallbacks
            )
        } else {
            merged
        }
        finalMerged?.let { applyPreferredCategory(it, preferredCategory) }
    }

    override suspend fun searchByQuery(
        query: String,
        includeAmazon: Boolean,
        preferredCategory: BookCategory?
    ): List<MetadataSearchCandidate> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope emptyList()

        val parsedId = IsbnUtils.parseIdentifier(trimmed)
        if (parsedId.asin != null || parsedId.isbn13 != null || parsedId.isbn10 != null) {
            val directHit = withTimeoutOrNull(9_000L) {
                fetchByIsbn(trimmed, preferredCategory = preferredCategory)
            }
            if (directHit != null) return@coroutineScope listOf(directHit)
        }

        val combined: List<MetadataSearchCandidate> = when (preferredCategory) {
            BookCategory.AUDIOBOOK -> {
                val itunesAudioDeferred = async {
                    withTimeoutOrNull(6_000L) {
                        runCatching { audnexusMetadataSource.searchItunesAudiobooks(trimmed, limit = 10) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val amazonAudioDeferred = async {
                    if (!includeAmazon) emptyList()
                    else withTimeoutOrNull(8_000L) {
                        runCatching { amazonMetadataSource.searchAudiobooks(trimmed, limit = 8) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val googleAudioDeferred = async {
                    withTimeoutOrNull(6_000L) {
                        runCatching {
                            googleBooksApi.searchVolumes("$trimmed audiobook", maxResults = 6, langRestrict = "fr")
                                .items.orEmpty()
                                .mapNotNull { it.toCandidate() }
                                .map {
                                    it.copy(
                                        bookCategory = BookCategory.AUDIOBOOK,
                                        mediaType = MediaType.DIGITAL,
                                        digitalFormat = DigitalFormat.AUDIOBOOK,
                                        audioSource = it.audioSource ?: "Livre audio"
                                    )
                                }
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                itunesAudioDeferred.await() + amazonAudioDeferred.await() + googleAudioDeferred.await()
            }

            BookCategory.COMIC -> {
                val bedethequeDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching { comicMetadataSource.searchByTitle(trimmed, limit = 6) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val googleComicDeferred = async {
                    runCatching {
                        googleBooksApi.searchVolumes(trimmed, maxResults = 12, langRestrict = "fr")
                            .items.orEmpty()
                            .mapNotNull { it.toCandidate() }
                    }.getOrDefault(emptyList())
                }
                val googleBdExtraDeferred = async {
                    runCatching {
                        googleBooksApi.searchVolumes("$trimmed bande dessinée", maxResults = 8, langRestrict = "fr")
                            .items.orEmpty()
                            .mapNotNull { it.toCandidate() }
                            .map { applyPreferredCategory(it, BookCategory.COMIC) }
                    }.getOrDefault(emptyList())
                }
                val bnfBdDeferred = async {
                    withTimeoutOrNull(5_000L) { searchBnfByTitle(trimmed, maxRecords = 5) } ?: emptyList()
                }
                val openLibDeferred = async {
                    runCatching {
                        openLibraryApi.search(trimmed, limit = 10).docs.orEmpty()
                            .mapNotNull { it.toCandidate() }
                    }.getOrDefault(emptyList())
                }
                val amazonBdDeferred = async {
                    if (!includeAmazon) emptyList()
                    else withTimeoutOrNull(8_000L) {
                        runCatching { amazonMetadataSource.searchByTitleOrAuthor(trimmed, limit = 8, categoryHint = BookCategory.COMIC) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }

                (
                    bedethequeDeferred.await() +
                        bnfBdDeferred.await() +
                        googleBdExtraDeferred.await() +
                        amazonBdDeferred.await() +
                        googleComicDeferred.await() +
                        openLibDeferred.await()
                    ).map { candidate ->
                    if (candidate.bookCategory == BookCategory.COMIC) candidate
                    else applyPreferredCategory(candidate, BookCategory.COMIC)
                }
            }

            BookCategory.BOOK -> {
                val googleDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching {
                            googleBooksApi.searchVolumes(trimmed, maxResults = 12, langRestrict = "fr")
                                .items.orEmpty()
                                .mapNotNull { it.toCandidate() }
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val googleAnyDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching {
                            googleBooksApi.searchVolumes(trimmed, maxResults = 8)
                                .items.orEmpty()
                                .mapNotNull { it.toCandidate() }
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val bnfDeferred = async {
                    withTimeoutOrNull(4_500L) { searchBnfByTitle(trimmed, maxRecords = 5) } ?: emptyList()
                }
                val itunesDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching { fetchItunesSearchList(trimmed, limit = 8) }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val openLibDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching {
                            openLibraryApi.search(trimmed, limit = 12).docs.orEmpty()
                                .mapNotNull { it.toCandidate() }
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val amazonDeferred = async {
                    if (!includeAmazon) emptyList()
                    else withTimeoutOrNull(7_000L) {
                        runCatching { amazonMetadataSource.searchByTitleOrAuthor(trimmed, limit = 8, categoryHint = BookCategory.BOOK) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }

                (
                    googleDeferred.await() +
                        bnfDeferred.await() +
                        itunesDeferred.await() +
                        amazonDeferred.await() +
                        googleAnyDeferred.await() +
                        openLibDeferred.await()
                    ).filter { it.bookCategory != BookCategory.AUDIOBOOK }
            }

            null -> {
                val googleDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching {
                            googleBooksApi.searchVolumes(trimmed, maxResults = 12, langRestrict = "fr")
                                .items.orEmpty()
                                .mapNotNull { it.toCandidate() }
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val googleAnyDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching {
                            googleBooksApi.searchVolumes(trimmed, maxResults = 8)
                                .items.orEmpty()
                                .mapNotNull { it.toCandidate() }
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val itunesDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching { fetchItunesSearchList(trimmed, limit = 8) }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val itunesAudioDeferred = async {
                    withTimeoutOrNull(5_000L) {
                        runCatching { audnexusMetadataSource.searchItunesAudiobooks(trimmed, limit = 6) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val openLibDeferred = async {
                    withTimeoutOrNull(4_500L) {
                        runCatching {
                            openLibraryApi.search(trimmed, limit = 12).docs.orEmpty()
                                .mapNotNull { it.toCandidate() }
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                }
                val amazonDeferred = async {
                    if (!includeAmazon) emptyList()
                    else withTimeoutOrNull(8_000L) {
                        runCatching { amazonMetadataSource.searchByTitleOrAuthor(trimmed, limit = 8) }
                            .getOrDefault(emptyList())
                    } ?: emptyList()
                }

                googleDeferred.await() +
                    itunesDeferred.await() +
                    itunesAudioDeferred.await() +
                    amazonDeferred.await() +
                    googleAnyDeferred.await() +
                    openLibDeferred.await()
            }
        }

        val deduped = combined.distinctBy { candidate ->
            val catTag = candidate.bookCategory?.name ?: BookCategory.BOOK.name
            val baseKey = candidate.asin ?: candidate.isbn13 ?: "${SagaNameNormalizer.normalizeKey(candidate.title)}|${candidate.authors.firstOrNull()?.let { SagaNameNormalizer.normalizeKey(it) }.orEmpty()}"
            "$catTag|$baseKey"
        }
        TitleRelevanceScorer.rankByQueryRelevance(deduped, trimmed, preferredCategory)
    }

    override suspend fun enrichCandidate(
        candidate: MetadataSearchCandidate,
        preferredCategory: BookCategory?
    ): MetadataSearchCandidate = coroutineScope {
        val targetCat = preferredCategory ?: candidate.bookCategory
        if (targetCat == BookCategory.AUDIOBOOK && !candidate.asin.isNullOrBlank() &&
            (candidate.narrator.isNullOrBlank() || candidate.durationMinutes == null)
        ) {
            val audnexus = withTimeoutOrNull(5_000L) {
                runCatching { audnexusMetadataSource.fetchByAsin(candidate.asin) }.getOrNull()
            }
            if (audnexus != null) {
                val merged = mergeCandidates(listOf(audnexus, candidate), asin = candidate.asin) ?: candidate
                return@coroutineScope applyPreferredCategory(merged, targetCat)
            }
        }
        val identifier = candidate.isbn13 ?: candidate.isbn10 ?: candidate.asin
        if (!identifier.isNullOrBlank() && (candidate.description.isNullOrBlank() || candidate.seriesName.isNullOrBlank() || candidate.coverUrl.isNullOrBlank())) {
            val full = withTimeoutOrNull(7_000L) {
                runCatching { fetchByIsbn(identifier, preferredCategory = targetCat) }.getOrNull()
            }
            if (full != null) {
                val merged = mergeCandidates(listOf(candidate, full), full.isbn13, full.isbn10, full.asin) ?: candidate
                return@coroutineScope applyPreferredCategory(merged, targetCat)
            }
        }
        applyPreferredCategory(candidate, preferredCategory)
    }

    /**
     * Cascade progressive séquentielle (anti-timeout et anti rate-limiting) pour enrichir
     * un Document Personnel sans ISBN :
     * 1. Google Books API (`intitle:` + `inauthor:` FR puis général)
     * 2. Apple Books / iTunes FR (`titre + auteur` puis `titre`)
     * 3. Google Books texte libre (`titre + auteur` puis `titre`)
     * 4. Open Library API (`titre + auteur` puis `titre`)
     * 5. BnF SRU (`searchBnfByTitle`)
     * + enrichissement final par ISBN si trouvé.
     */
    override suspend fun findBestMatchForTitleAuthor(
        cleanTitle: String,
        cleanAuthor: String?,
        preferredCategory: BookCategory
    ): MetadataSearchCandidate? {
        val title = cleanTitle.trim()
        if (title.length < 2) return null
        val author = cleanAuthor?.trim()?.takeIf { it.isNotBlank() }

        val matchedSources = mutableListOf<MetadataSearchCandidate>()
        val combinedTerm = listOfNotNull(title, author).joinToString(" ").trim()

        // Tentative 1 : Google Books API structurée (intitle + inauthor)
        val googleStructured = buildString {
            append("intitle:").append(title)
            if (author != null) append(" inauthor:").append(author)
        }
        val gbFr = withTimeoutOrNull(4_500L) {
            runCatching {
                googleBooksApi.searchVolumes(googleStructured, maxResults = 6, langRestrict = "fr")
                    .items.orEmpty().mapNotNull { it.toCandidate() }
            }.getOrDefault(emptyList())
        }.orEmpty()
        pickVerifiedTitleAuthorMatch(title, author, gbFr)?.let { matchedSources.add(it) }

        if (matchedSources.isEmpty()) {
            val gbAll = withTimeoutOrNull(4_500L) {
                runCatching {
                    googleBooksApi.searchVolumes(googleStructured, maxResults = 6)
                        .items.orEmpty().mapNotNull { it.toCandidate() }
                }.getOrDefault(emptyList())
            }.orEmpty()
            pickVerifiedTitleAuthorMatch(title, author, gbAll)?.let { matchedSources.add(it) }
        }

        // Tentative 2 : Apple Books / iTunes FR (rapide, excellent sur romans FR & couvertures HD)
        val needsItunes = matchedSources.isEmpty() ||
            matchedSources.none { !it.coverUrl.isNullOrBlank() } ||
            matchedSources.none { !DescriptionSanitizer.sanitizeOrNull(it.description).isNullOrBlank() }
        if (needsItunes) {
            val itunesList = withTimeoutOrNull(4_000L) {
                runCatching { fetchItunesSearchList(combinedTerm, limit = 6) }.getOrDefault(emptyList())
            }.orEmpty()
            val itunesHit = pickVerifiedTitleAuthorMatch(title, author, itunesList) ?: if (author != null) {
                val itunesTitleOnly = withTimeoutOrNull(4_000L) {
                    runCatching { fetchItunesSearchList(title, limit = 6) }.getOrDefault(emptyList())
                }.orEmpty()
                pickVerifiedTitleAuthorMatch(title, author, itunesTitleOnly)
            } else {
                null
            }
            itunesHit?.let { matchedSources.add(it) }
        }

        // Tentative 3 : Google Books texte libre si toujours aucun résultat
        if (matchedSources.isEmpty()) {
            val gbFreeFr = withTimeoutOrNull(4_500L) {
                runCatching {
                    googleBooksApi.searchVolumes(combinedTerm, maxResults = 6, langRestrict = "fr")
                        .items.orEmpty().mapNotNull { it.toCandidate() }
                }.getOrDefault(emptyList())
            }.orEmpty()
            val freeHit = pickVerifiedTitleAuthorMatch(title, author, gbFreeFr) ?: run {
                val gbFreeAny = withTimeoutOrNull(4_500L) {
                    runCatching {
                        googleBooksApi.searchVolumes(title, maxResults = 6)
                            .items.orEmpty().mapNotNull { it.toCandidate() }
                    }.getOrDefault(emptyList())
                }.orEmpty()
                pickVerifiedTitleAuthorMatch(title, author, gbFreeAny)
            }
            freeHit?.let { matchedSources.add(it) }
        }

        // Tentative 4 : Open Library API (si aucun match ou manque ISBN/couverture/pages)
        val needsOpenLib = matchedSources.isEmpty() ||
            matchedSources.none { !it.isbn13.isNullOrBlank() || !it.isbn10.isNullOrBlank() } ||
            matchedSources.none { !it.coverUrl.isNullOrBlank() } ||
            matchedSources.none { (it.pageCount ?: 0) > 0 }
        if (needsOpenLib) {
            val olList = withTimeoutOrNull(4_500L) {
                runCatching {
                    openLibraryApi.search(combinedTerm, limit = 8).docs.orEmpty().mapNotNull { it.toCandidate() }
                }.getOrDefault(emptyList())
            }.orEmpty()
            val olHit = pickVerifiedTitleAuthorMatch(title, author, olList) ?: if (author != null && matchedSources.isEmpty()) {
                val olTitleOnly = withTimeoutOrNull(4_500L) {
                    runCatching {
                        openLibraryApi.search(title, limit = 8).docs.orEmpty().mapNotNull { it.toCandidate() }
                    }.getOrDefault(emptyList())
                }.orEmpty()
                pickVerifiedTitleAuthorMatch(title, author, olTitleOnly)
            } else {
                null
            }
            olHit?.let { matchedSources.add(it) }
        }

        // Tentative 5 : BnF SRU si toujours aucun match ou manque éditeur/résumé/ISBN
        val needsBnf = matchedSources.isEmpty() ||
            matchedSources.none { !it.isbn13.isNullOrBlank() } ||
            matchedSources.none { !DescriptionSanitizer.sanitizeOrNull(it.description).isNullOrBlank() }
        if (needsBnf) {
            val bnfList = withTimeoutOrNull(4_500L) { searchBnfByTitle(title, maxRecords = 5) }.orEmpty()
            pickVerifiedTitleAuthorMatch(title, author, bnfList)?.let { matchedSources.add(it) }
        }

        var best = mergeCandidates(matchedSources) ?: return null
        val foundIsbn = best.isbn13 ?: best.isbn10
        if (!foundIsbn.isNullOrBlank() &&
            (DescriptionSanitizer.sanitizeOrNull(best.description).isNullOrBlank() || best.coverUrl.isNullOrBlank() || best.pageCount == null)
        ) {
            best = withTimeoutOrNull(5_000L) {
                runCatching { enrichCandidate(best, preferredCategory) }.getOrNull()
            } ?: best
        }

        val openLibFallback = best.isbn13?.let { "https://covers.openlibrary.org/b/isbn/$it-L.jpg?default=false" }
        val normalizedCovers = (listOfNotNull(best.coverUrl) + best.fallbackCoverUrls + listOfNotNull(openLibFallback))
            .mapNotNull { CoverDownloadManager.normalizeHttpsUrl(it) }
            .distinct()

        return applyPreferredCategory(
            best.copy(
                coverUrl = normalizedCovers.firstOrNull(),
                fallbackCoverUrls = normalizedCovers.drop(1)
            ),
            preferredCategory
        )
    }

    private fun pickVerifiedTitleAuthorMatch(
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
        val ranked = TitleRelevanceScorer.rankByQueryRelevance(candidates, query, BookCategory.BOOK)
        val verified = ranked.filter { cand ->
            val candCombined = listOfNotNull(cand.title, cand.subtitle, cand.seriesName).joinToString(" ")
            val normCand = SagaNameNormalizer.normalizeKey(candCombined)
            val normCandTitle = SagaNameNormalizer.normalizeKey(cand.title)
            if (normCandTitle.isBlank()) return@filter false
            val directMatch = normCandTitle == normTitle ||
                normCandTitle.contains(normTitle) ||
                normTitle.contains(normCandTitle)
            val candTokens = normCand.split(" ").filter { it.length >= 2 }.toSet()
            val overlap = titleTokens.count { it in candTokens }
            val strongTokenOverlap = titleTokens.isNotEmpty() && overlap * 2 >= titleTokens.size
            directMatch || strongTokenOverlap
        }
        if (verified.isEmpty()) return null
        if (authorLastName != null) {
            verified.firstOrNull { cand ->
                cand.authors.any { SagaNameNormalizer.normalizeKey(it).contains(authorLastName) }
            }?.let { return it }
        }
        return verified.firstOrNull()
    }

    private suspend fun searchBnfByTitle(query: String, maxRecords: Int = 5): List<MetadataSearchCandidate> {
        val clean = query.replace("\"", "").trim()
        if (clean.length < 2) return emptyList()
        val xml = runCatching {
            bnfSruApi.searchByIsbn(
                query = """bib.title all "$clean"""",
                recordSchema = "unimarcxchange",
                maximumRecords = maxRecords
            )
        }.getOrNull() ?: return emptyList()
        return BnfXmlParser.parseUnimarcList(xml, sourceName = "BnF", maxItems = maxRecords)
    }

    private fun applyPreferredCategory(
        candidate: MetadataSearchCandidate,
        preferredCategory: BookCategory?
    ): MetadataSearchCandidate {
        if (preferredCategory == null) return candidate
        return when (preferredCategory) {
            BookCategory.BOOK -> if (candidate.bookCategory == null) candidate.copy(bookCategory = BookCategory.BOOK) else candidate
            BookCategory.COMIC -> candidate.copy(
                bookCategory = BookCategory.COMIC,
                physicalFormat = candidate.physicalFormat ?: PhysicalFormat.BD_MANGA
            )
            BookCategory.AUDIOBOOK -> candidate.copy(
                bookCategory = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.AUDIOBOOK,
                audioSource = candidate.audioSource ?: "Audible",
                platform = candidate.platform ?: "Audible"
            )
        }
    }

    private suspend fun fetchGoogleByIsbn(isbn13: String, isbn10: String?): MetadataSearchCandidate? {
        val exact13 = googleBooksApi.searchVolumes("isbn:$isbn13", maxResults = 5)
            .items?.firstOrNull()?.toCandidate()
        if (exact13 != null) return exact13

        if (!isbn10.isNullOrBlank()) {
            val exact10 = googleBooksApi.searchVolumes("isbn:$isbn10", maxResults = 5)
                .items?.firstOrNull()?.toCandidate()
            if (exact10 != null) return exact10
        }

        // Repli sans préfixe isbn: (certaines nouveautés FR ne répondent qu'en recherche brute)
        val bareResp = googleBooksApi.searchVolumes(isbn13, maxResults = 5)
        val bareItems = bareResp.items.orEmpty().mapNotNull { it.toCandidate() }
        val matchingIsbn = bareItems.firstOrNull { candidate ->
            candidate.isbn13 == isbn13 || (!isbn10.isNullOrBlank() && candidate.isbn10 == isbn10)
        }
        if (matchingIsbn != null) return matchingIsbn
        if (bareResp.totalItems in 1..3) return bareItems.firstOrNull()
        return null
    }

    private suspend fun fetchBnfByIsbn(isbn13: String, isbn10: String?): MetadataSearchCandidate? {
        val queries = buildList {
            add("""bib.ean all "$isbn13"""")
            add("""bib.isbn all "$isbn13"""")
            if (!isbn10.isNullOrBlank()) {
                add("""bib.isbn all "$isbn10"""")
            }
        }
        for (q in queries) {
            val xml = runCatching {
                bnfSruApi.searchByIsbn(query = q, recordSchema = "unimarcxchange", maximumRecords = 2)
            }.getOrNull()
            if (!xml.isNullOrBlank()) {
                BnfXmlParser.parseUnimarc(xml, isbn13, sourceName = "BnF")?.let { return it }
            }
        }
        val dcXml = runCatching {
            bnfSruApi.searchByIsbn(
                query = """bib.isbn adj "$isbn13"""",
                recordSchema = "dublincore",
                maximumRecords = 2
            )
        }.getOrNull() ?: return null
        return BnfXmlParser.parseDublinCore(dcXml, isbn13)
    }

    // Cancel the underlying socket too. Cancelling an async wrapping execute() would still
    // leave the parent coroutine waiting for the blocking read to finish.
    private suspend fun sudocString(url: String): String? = suspendCancellableCoroutine { continuation ->
        val call = sudocClient.newCall(Request.Builder().url(url).build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resumeWith(runCatching {
                    response.use { if (it.isSuccessful) it.body?.string() else null }
                })
            }
        })
    }

    private suspend fun fetchSudocByIsbn(isbn13: String, isbn10: String?): MetadataSearchCandidate? {
        try {
            for (isbn in listOfNotNull(isbn13, isbn10).distinct()) {
                val json = sudocString("https://www.sudoc.fr/services/isbn2ppn/$isbn&format=text/json") ?: continue
                val ppn = parseSudocPpn(json) ?: continue
                val xml = sudocString("https://www.sudoc.fr/$ppn.xml") ?: continue
                BnfXmlParser.parseUnimarc(xml, isbn13, sourceName = "Sudoc")?.let { return it }
            }
        } catch (_: IOException) {
            // Both identifiers use the same host. Do not retry a failing connection.
            return null
        }
        return null
    }

    private suspend fun fetchOpenLibraryByIsbn(isbn13: String, isbn10: String?): MetadataSearchCandidate? {
        val key13 = "ISBN:$isbn13"
        val map = runCatching { openLibraryApi.getBooksByIsbn(key13) }.getOrNull().orEmpty()
        val data = map[key13] ?: isbn10?.let {
            runCatching { openLibraryApi.getBooksByIsbn("ISBN:$it")["ISBN:$it"] }.getOrNull()
        }

        val edition = runCatching { openLibraryApi.getEditionByIsbn(isbn13) }.getOrNull()
            ?: isbn10?.let { runCatching { openLibraryApi.getEditionByIsbn(it) }.getOrNull() }

        val workPath = edition?.works?.firstOrNull()?.key?.trimStart('/')
        val work = if (!workPath.isNullOrBlank()) {
            runCatching { openLibraryApi.getWork(workPath) }.getOrNull()
        } else null

        val title = (data?.title ?: edition?.title)?.trim().orEmpty()
        if (title.isEmpty()) return null

        val urls = buildList {
            add(CoverDownloadManager.normalizeHttpsUrl(data?.cover?.large))
            add(CoverDownloadManager.normalizeHttpsUrl(data?.cover?.medium))
            add(CoverDownloadManager.normalizeHttpsUrl(data?.cover?.small))
            edition?.covers.orEmpty().filter { it > 0 }.forEach { coverId ->
                add("https://covers.openlibrary.org/b/id/$coverId-L.jpg?default=false")
            }
            add("https://covers.openlibrary.org/b/isbn/$isbn13-L.jpg?default=false")
        }.filterNotNull().distinct()

        val rawDescriptions = listOfNotNull(
            extractJsonText(work?.description),
            extractJsonText(edition?.description),
            extractJsonText(data?.notes)
        )
        val cleanDescription = rawDescriptions
            .mapNotNull { DescriptionSanitizer.sanitizeOrNull(it) }
            .maxByOrNull { it.length }

        val genres = (data?.subjects.orEmpty().mapNotNull { it.name?.trim() } + work?.subjects.orEmpty())
            .map { it.trim() }
            .filter { it.isNotBlank() && it.length <= 40 }
            .distinct()
            .take(5)

        val openLibSeriesRaw = edition?.series?.firstOrNull()?.trim()
        val seriesHint = SagaNameNormalizer.extractSeriesFromTitle(
            openLibSeriesRaw ?: title,
            data?.subtitle ?: edition?.subtitle
        )
        val openLibPub = data?.publishers.orEmpty().firstOrNull()?.name?.trim()
            ?: edition?.publishers?.firstOrNull()?.trim()
        val seriesName = (
            SeriesNameGuard.sanitize(openLibSeriesRaw, openLibPub)
                ?: SeriesNameGuard.sanitize(seriesHint?.seriesName, openLibPub)
            )
        val seriesVolume = if (seriesName != null) seriesHint?.volumeNumber else null

        return MetadataSearchCandidate(
            source = "Open Library",
            isbn13 = isbn13,
            isbn10 = isbn10,
            title = title,
            subtitle = data?.subtitle ?: edition?.subtitle,
            authors = data?.authors.orEmpty().mapNotNull { it.name?.trim() },
            publisher = openLibPub,
            publishedYear = extractYear(data?.publish_date ?: edition?.publish_date),
            pageCount = data?.number_of_pages ?: edition?.number_of_pages,
            description = cleanDescription,
            coverUrl = urls.firstOrNull(),
            fallbackCoverUrls = urls.drop(1),
            genres = genres,
            seriesName = seriesName,
            seriesVolume = seriesVolume
        )
    }

    private suspend fun fetchItunesByQuery(
        term: String,
        queriedIsbn: String? = null
    ): MetadataSearchCandidate? {
        val encoded = URLEncoder.encode(term, StandardCharsets.UTF_8.toString())
        val json = fetchString("https://itunes.apple.com/search?term=$encoded&media=ebook&country=fr&limit=3")
            ?: return null
        return parseItunesCandidate(json, queriedIsbn)
    }

    private suspend fun fetchItunesSearchList(term: String, limit: Int): List<MetadataSearchCandidate> {
        val encoded = URLEncoder.encode(term, StandardCharsets.UTF_8.toString())
        val json = fetchString("https://itunes.apple.com/search?term=$encoded&media=ebook&country=fr&limit=$limit")
            ?: return emptyList()
        return parseItunesCandidateList(json)
    }

    private suspend fun fetchString(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).build()
            shortClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun extractJsonText(elem: JsonElement?): String? {
        if (elem == null || elem.isJsonNull) return null
        return when {
            elem.isJsonPrimitive -> elem.asString
            elem.isJsonObject && elem.asJsonObject.has("value") -> {
                val valElem = elem.asJsonObject.get("value")
                if (valElem != null && valElem.isJsonPrimitive) valElem.asString else null
            }
            else -> null
        }
    }

    private fun GoogleVolumeItem.toCandidate(): MetadataSearchCandidate? {
        val info = volumeInfo ?: return null
        val title = info.title?.trim().orEmpty()
        if (title.isEmpty()) return null

        val ids = info.industryIdentifiers.orEmpty()
        val i13 = ids.firstOrNull { it.type == "ISBN_13" }?.identifier?.let { IsbnUtils.sanitize(it) }
        val i10 = ids.firstOrNull { it.type == "ISBN_10" }?.identifier?.let { IsbnUtils.sanitize(it) }

        val coverUrls = selectBestCoverUrls(info.imageLinks)
        val price = saleInfo?.listPrice?.amount ?: saleInfo?.retailPrice?.amount
        val inferredFormat = when {
            info.categories?.any { it.contains("Comics", true) || it.contains("Manga", true) } == true -> PhysicalFormat.BD_MANGA
            else -> null
        }
        val seriesHint = SagaNameNormalizer.extractSeriesFromTitle(title, info.subtitle)
        val classified = MediaCategoryClassifier.classify(
            title = title,
            subtitle = info.subtitle,
            publisher = info.publisher,
            genres = info.categories.orEmpty(),
            physicalFormat = inferredFormat
        )

        val safeGoogleSeries = SeriesNameGuard.sanitize(seriesHint?.seriesName, info.publisher)
        return MetadataSearchCandidate(
            source = "Google Books",
            isbn13 = i13,
            isbn10 = i10,
            title = title,
            subtitle = info.subtitle,
            authors = info.authors.orEmpty(),
            publisher = info.publisher,
            publishedYear = extractYear(info.publishedDate),
            pageCount = info.pageCount,
            language = info.language,
            description = DescriptionSanitizer.sanitizeOrNull(info.description),
            coverUrl = coverUrls.firstOrNull(),
            fallbackCoverUrls = coverUrls.drop(1),
            genres = info.categories.orEmpty(),
            publisherPrice = price,
            physicalFormat = if (classified == BookCategory.COMIC && inferredFormat == null) PhysicalFormat.BD_MANGA else inferredFormat,
            seriesName = safeGoogleSeries,
            seriesVolume = if (safeGoogleSeries != null) seriesHint?.volumeNumber else null,
            bookCategory = classified
        )
    }

    private fun OpenLibrarySearchDoc.toCandidate(): MetadataSearchCandidate? {
        val t = title?.trim().orEmpty()
        if (t.isEmpty()) return null
        val cleanIsbns = isbn.orEmpty().map { IsbnUtils.sanitize(it) }
        val i13 = cleanIsbns.firstOrNull { IsbnUtils.isValidIsbn13(it) }
        val i10 = cleanIsbns.firstOrNull { IsbnUtils.isValidIsbn10(it) }
        val urls = listOfNotNull(
            cover_i?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg?default=false" },
            i13?.let { "https://covers.openlibrary.org/b/isbn/$it-L.jpg?default=false" }
        ).distinct()
        val seriesHint = SagaNameNormalizer.extractSeriesFromTitle(series?.firstOrNull() ?: t, subtitle)
        val pub = publisher.orEmpty().firstOrNull()
        val subj = subject.orEmpty().take(5)
        val classified = MediaCategoryClassifier.classify(title = t, subtitle = subtitle, publisher = pub, genres = subj)

        val safeOpenLibSeries = SeriesNameGuard.sanitize(series?.firstOrNull(), pub)
            ?: SeriesNameGuard.sanitize(seriesHint?.seriesName, pub)
        return MetadataSearchCandidate(
            source = "Open Library",
            isbn13 = i13,
            isbn10 = i10,
            title = t,
            subtitle = subtitle,
            authors = author_name.orEmpty(),
            publisher = pub,
            publishedYear = first_publish_year,
            pageCount = number_of_pages_median,
            language = language.orEmpty().firstOrNull(),
            coverUrl = urls.firstOrNull(),
            fallbackCoverUrls = urls.drop(1),
            genres = subj,
            physicalFormat = if (classified == BookCategory.COMIC) PhysicalFormat.BD_MANGA else null,
            seriesName = safeOpenLibSeries,
            seriesVolume = if (safeOpenLibSeries != null) seriesHint?.volumeNumber else null,
            bookCategory = classified
        )
    }

    companion object {
        private val yearRegex = Regex("""(1[89]\d{2}|20[0-3]\d)""")

        fun extractYear(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            return yearRegex.find(raw)?.groupValues?.get(1)?.toIntOrNull()
        }

        fun parseSudocPpn(json: String): String? {
            if (json.isBlank()) return null
            return runCatching {
                val root = JsonParser.parseString(json).asJsonObject
                val sudoc = root.getAsJsonObject("sudoc") ?: return@runCatching null
                val queryElem = sudoc.get("query") ?: return@runCatching null
                val queryObj = when {
                    queryElem.isJsonObject -> queryElem.asJsonObject
                    queryElem.isJsonArray && queryElem.asJsonArray.size() > 0 ->
                        queryElem.asJsonArray[0].asJsonObject
                    else -> return@runCatching null
                }
                val resultElem = queryObj.get("result") ?: return@runCatching null
                when {
                    resultElem.isJsonObject -> resultElem.asJsonObject.get("ppn")?.asString?.takeIf { it.isNotBlank() }
                    resultElem.isJsonArray && resultElem.asJsonArray.size() > 0 ->
                        resultElem.asJsonArray[0].asJsonObject.get("ppn")?.asString?.takeIf { it.isNotBlank() }
                    else -> null
                }
            }.getOrNull()
        }

        fun parseItunesCandidate(
            json: String,
            queriedIsbn: String? = null
        ): MetadataSearchCandidate? {
            return parseItunesCandidateList(json, queriedIsbn).firstOrNull()
        }

        fun parseItunesCandidateList(
            json: String,
            queriedIsbn: String? = null
        ): List<MetadataSearchCandidate> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val root = JsonParser.parseString(json).asJsonObject
                val results = root.getAsJsonArray("results") ?: return emptyList()
                val cleanQueried = queriedIsbn?.let { IsbnUtils.sanitize(it) }
                results.mapNotNull { elem ->
                    if (!elem.isJsonObject) return@mapNotNull null
                    val obj = elem.asJsonObject
                    val title = obj.get("trackName")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                        ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val author = obj.get("artistName")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    val rawDesc = obj.get("description")?.takeIf { it.isJsonPrimitive }?.asString
                    val cover = obj.get("artworkUrl100")?.takeIf { it.isJsonPrimitive }?.asString
                        ?.replace("100x100bb", "600x600bb")
                        ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }
                    val price = obj.get("price")?.takeIf { it.isJsonPrimitive }?.asDouble
                        ?.takeIf { it in 0.5..500.0 }
                    val currency = obj.get("currency")?.takeIf { it.isJsonPrimitive }?.asString
                    val eurPrice = if (currency.equals("EUR", ignoreCase = true) || currency == null) price else null
                    val releaseYear = extractYear(
                        obj.get("releaseDate")?.takeIf { it.isJsonPrimitive }?.asString
                    )
                    val genres = obj.getAsJsonArray("genres")?.mapNotNull { g ->
                        if (g.isJsonPrimitive) g.asString.trim().takeIf { it.isNotEmpty() } else null
                    }?.take(5).orEmpty()

                    MetadataSearchCandidate(
                        source = "Apple Books",
                        isbn13 = cleanQueried?.takeIf { it.length == 13 },
                        isbn10 = cleanQueried?.takeIf { it.length == 10 },
                        title = title,
                        authors = listOfNotNull(author),
                        publishedYear = releaseYear,
                        language = "fr",
                        description = DescriptionSanitizer.sanitizeOrNull(rawDesc),
                        coverUrl = cover,
                        genres = genres,
                        publisherPrice = eurPrice
                    )
                }
            }.getOrDefault(emptyList())
        }

        fun selectBestCoverUrls(links: GoogleImageLinks?): List<String> {
            if (links == null) return emptyList()
            return listOfNotNull(
                links.extraLarge,
                links.large,
                links.medium,
                links.thumbnail,
                links.smallThumbnail
            ).mapNotNull { CoverDownloadManager.normalizeHttpsUrl(it) }.distinct()
        }

        fun mergeCandidates(
            candidates: List<MetadataSearchCandidate>,
            isbn13: String? = null,
            isbn10: String? = null,
            asin: String? = null
        ): MetadataSearchCandidate? {
            if (candidates.isEmpty()) return null
            val primary = candidates.first()
            val mergedGenres = candidates.flatMap { it.genres }.distinct().take(6)
            val mergedSources = candidates.map { it.source }.distinct().joinToString(" + ")

            val cleanDescription = candidates
                .mapNotNull { DescriptionSanitizer.sanitizeOrNull(it.description) }
                .maxByOrNull { it.length }

            val allCovers = candidates
                .flatMap { listOfNotNull(it.coverUrl) + it.fallbackCoverUrls }
                .mapNotNull { CoverDownloadManager.normalizeHttpsUrl(it) }
                .distinct()

            val resolvedTitles = TitleSubtitleNormalizer.resolveMergedTitle(candidates)
            val mergedSubtitle = resolvedTitles.subtitle
            val mergedPublisher = candidates.firstNotNullOfOrNull { it.publisher }
            val mergedPhysicalFormat = candidates.firstNotNullOfOrNull { it.physicalFormat }
            val mergedDigitalFormat = candidates.firstNotNullOfOrNull { it.digitalFormat }
            val mergedIllustrator = candidates.firstNotNullOfOrNull { it.illustrator }
            val mergedColorist = candidates.firstNotNullOfOrNull { it.colorist }
            val mergedNarrator = candidates.firstNotNullOfOrNull { it.narrator }
            val mergedDuration = candidates.firstNotNullOfOrNull { it.durationMinutes }
            val mergedAudioSource = candidates.firstNotNullOfOrNull { it.audioSource }
            val titleSeriesHint = SagaNameNormalizer.extractSeriesFromTitle(resolvedTitles.title, mergedSubtitle)

            val explicitCategory = candidates.mapNotNull { it.bookCategory }
                .firstOrNull { it != BookCategory.BOOK }
                ?: candidates.firstNotNullOfOrNull { it.bookCategory }
            val inferredCategory = MediaCategoryClassifier.classify(
                title = resolvedTitles.title,
                subtitle = mergedSubtitle,
                publisher = mergedPublisher,
                genres = mergedGenres,
                physicalFormat = mergedPhysicalFormat,
                digitalFormat = mergedDigitalFormat,
                illustrator = mergedIllustrator,
                colorist = mergedColorist,
                narrator = mergedNarrator,
                durationMinutes = mergedDuration,
                audioSource = mergedAudioSource
            )
            val resolvedCategory = when {
                inferredCategory != BookCategory.BOOK -> inferredCategory
                explicitCategory != null -> explicitCategory
                else -> BookCategory.BOOK
            }
            val resolvedMediaType = candidates.firstNotNullOfOrNull { it.mediaType }
                ?: if (resolvedCategory == BookCategory.AUDIOBOOK) MediaType.DIGITAL else null
            val resolvedPhysicalFormat = mergedPhysicalFormat
                ?: if (resolvedCategory == BookCategory.COMIC && resolvedMediaType != MediaType.DIGITAL) PhysicalFormat.BD_MANGA else null
            val resolvedDigitalFormat = mergedDigitalFormat
                ?: if (resolvedCategory == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK else null
            val mergedRetailPrice = candidates.firstNotNullOfOrNull { cand ->
                cand.publisherPrice?.takeIf { price ->
                    RetailPriceDefaults.isCoherentRetailPrice(
                        price = price,
                        mediaType = resolvedMediaType ?: MediaType.PHYSICAL,
                        physicalFormat = resolvedPhysicalFormat,
                        category = resolvedCategory,
                        genres = mergedGenres,
                        title = resolvedTitles.title,
                        publisher = mergedPublisher
                    )
                }
            } ?: candidates.firstNotNullOfOrNull { it.publisherPrice }

            return MetadataSearchCandidate(
                source = mergedSources,
                isbn13 = candidates.firstNotNullOfOrNull { it.isbn13 } ?: isbn13,
                isbn10 = candidates.firstNotNullOfOrNull { it.isbn10 } ?: isbn10,
                asin = candidates.firstNotNullOfOrNull { it.asin } ?: asin,
                title = resolvedTitles.title,
                subtitle = mergedSubtitle,
                authors = candidates.firstOrNull { it.authors.isNotEmpty() }?.authors.orEmpty(),
                publisher = mergedPublisher,
                publishedYear = candidates.firstNotNullOfOrNull { it.publishedYear },
                pageCount = candidates.firstNotNullOfOrNull { it.pageCount },
                language = candidates.firstNotNullOfOrNull { it.language },
                description = cleanDescription,
                coverUrl = allCovers.firstOrNull(),
                fallbackCoverUrls = allCovers.drop(1),
                bnfArk = candidates.firstNotNullOfOrNull { it.bnfArk },
                genres = mergedGenres,
                publisherPrice = mergedRetailPrice,
                mediaType = resolvedMediaType,
                physicalFormat = resolvedPhysicalFormat,
                digitalFormat = resolvedDigitalFormat,
                platform = candidates.firstNotNullOfOrNull { it.platform },
                seriesName = candidates.firstNotNullOfOrNull { SeriesNameGuard.sanitize(it.seriesName, mergedPublisher) }
                    ?: SeriesNameGuard.sanitize(titleSeriesHint?.seriesName, mergedPublisher),
                seriesVolume = candidates.firstNotNullOfOrNull { it.seriesVolume } ?: titleSeriesHint?.volumeNumber,
                bookCategory = resolvedCategory,
                illustrator = mergedIllustrator,
                colorist = mergedColorist,
                narrator = mergedNarrator,
                durationMinutes = mergedDuration,
                audioSource = mergedAudioSource,
                seriesTotalVolumes = candidates.firstNotNullOfOrNull { it.seriesTotalVolumes }
            )
        }
    }
}
