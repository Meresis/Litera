package com.litera.app.ui.screens.bookdetail

import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.util.NetworkConnectivityChecker
import com.litera.app.data.remote.ResolvedCover
import kotlinx.coroutines.flow.Flow
import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.CoverProposal
import com.litera.app.data.remote.CoverResolver
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.ResaleEstimate
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.MetadataRepository
import com.litera.app.domain.repository.ResalePriceEstimator
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SeriesNameGuard
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal val Book.canEnrichFromIdentifier: Boolean
    get() = primaryIdentifier != null && (authors.isEmpty() ||
        (description.isNullOrBlank() && coverUrl.isNullOrBlank() && localCoverPath.isNullOrBlank()))

@HiltViewModel
class BookDetailViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    private val bookRepository: BookRepository,
    private val resalePriceEstimator: ResalePriceEstimator,
    private val metadataRepository: MetadataRepository,
    private val covers: dagger.Lazy<CoverResolver>,
    private val connectivityChecker: NetworkConnectivityChecker,
    serverUrl: Flow<String>,
    private val message: (Int) -> String,
    private val resolveCover: suspend (Book, MetadataSearchCandidate?) -> ResolvedCover?
) : ViewModel() {
    @Inject constructor(
        @ApplicationContext context: Context,
        savedStateHandle: SavedStateHandle,
        bookRepository: BookRepository,
        resalePriceEstimator: ResalePriceEstimator,
        metadataRepository: MetadataRepository,
        covers: dagger.Lazy<CoverResolver>,
        preferencesManager: PreferencesManager,
        connectivityChecker: NetworkConnectivityChecker
    ) : this(
        savedStateHandle, bookRepository, resalePriceEstimator, metadataRepository, covers, connectivityChecker,
        preferencesManager.audiobookshelfConfig.map { it.serverUrl },
        { context.localizedContext().getString(it) },
        { current, candidate ->
            covers.get().resolveAndSaveCover(
                bookId = current.id,
                primaryUrl = candidate?.coverUrl ?: current.coverUrl,
                fallbackUrls = candidate?.fallbackCoverUrls.orEmpty(),
                bnfArk = candidate?.bnfArk,
                isbn13 = candidate?.isbn13 ?: current.isbn13,
                isbn10 = candidate?.isbn10 ?: current.isbn10,
                asin = candidate?.asin ?: current.asin,
                title = candidate?.title ?: current.title,
                author = candidate?.authors?.firstOrNull() ?: current.authors.firstOrNull()
            )
        }
    )

    private val coverResolver get() = covers.get()
    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    val absServerUrl: StateFlow<String> = serverUrl
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val book: StateFlow<Book?> = bookRepository.observeBookById(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val availableShelves: StateFlow<List<String>> = bookRepository.observeAllBooks()
        .map { books -> GenreShelfCatalog.availableShelves(books.map { it.location }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GenreShelfCatalog.DEFAULT_SHELVES)

    private val _resaleEstimate = MutableStateFlow<ResaleEstimate?>(null)
    val resaleEstimate: StateFlow<ResaleEstimate?> = _resaleEstimate

    private val _isEstimating = MutableStateFlow(false)
    val isEstimating: StateFlow<Boolean> = _isEstimating

    private val _isRefreshingMetadata = MutableStateFlow(false)
    val isRefreshingMetadata: StateFlow<Boolean> = _isRefreshingMetadata

    private val _isSearchingCovers = MutableStateFlow(false)
    val isSearchingCovers: StateFlow<Boolean> = _isSearchingCovers

    private val _coverProposals = MutableStateFlow<List<CoverProposal>>(emptyList())
    val coverProposals: StateFlow<List<CoverProposal>> = _coverProposals

    private val _hasSearchedCovers = MutableStateFlow(false)
    val hasSearchedCovers: StateFlow<Boolean> = _hasSearchedCovers

    private val _refreshMessage = MutableStateFlow<String?>(null)
    val refreshMessage: StateFlow<String?> = _refreshMessage

    fun updateReadingStatus(status: ReadingStatus) {
        val current = book.value ?: return
        val now = System.currentTimeMillis()
        val updated = current.copy(
            readingStatus = status,
            dateStarted = if (status == ReadingStatus.READING && current.dateStarted == null) now else current.dateStarted,
            dateFinished = if (status == ReadingStatus.READ && current.dateFinished == null) now else current.dateFinished
        )
        viewModelScope.launch { bookRepository.upsertBook(updated) }
    }

    fun updateRating(rating: Float) {
        val current = book.value ?: return
        viewModelScope.launch {
            bookRepository.upsertBook(current.copy(rating = rating))
        }
    }

    fun updateGenres(genres: List<String>) {
        val current = book.value ?: return
        val cleanGenres = genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val autoShelf = if (current.location.isNullOrBlank()) {
            GenreShelfCatalog.suggestShelf(cleanGenres, current.category)
        } else null
        viewModelScope.launch {
            bookRepository.upsertBook(
                current.copy(
                    genres = cleanGenres,
                    location = autoShelf ?: current.location
                ),
                triggerBackup = true
            )
        }
    }

    fun updateLocation(shelf: String) {
        val current = book.value ?: return
        val cleanShelf = shelf.trim().takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            bookRepository.upsertBook(
                current.copy(location = cleanShelf),
                triggerBackup = true
            )
        }
    }

    fun enrichIncompleteBookFromIdentifier() {
        val current = book.value?.takeIf { it.canEnrichFromIdentifier } ?: return
        val identifier = current.primaryIdentifier ?: return
        if (!_isRefreshingMetadata.compareAndSet(false, true)) return
        viewModelScope.launch {
            _refreshMessage.value = null
            try {
                if (!connectivityChecker.isOnline()) {
                    _refreshMessage.value = message(R.string.detail_offline_enrich_offline_err)
                    return@launch
                }
                val candidate = metadataRepository.fetchByIsbn(identifier, preferredCategory = current.category)
                val beforeCover = bookRepository.getBookById(bookId) ?: return@launch
                if (beforeCover.primaryIdentifier != identifier) return@launch
                val cover = if (beforeCover.coverUrl.isNullOrBlank() && beforeCover.localCoverPath.isNullOrBlank()) {
                    resolveCover(beforeCover, candidate)
                } else null

                // Personal fields may have changed while the network requests were running.
                val latest = bookRepository.getBookById(bookId) ?: return@launch
                if (latest.primaryIdentifier != identifier) return@launch
                val identifiers = listOfNotNull(latest.isbn13, latest.isbn10, latest.asin)
                val replaceTitle = latest.title.isBlank() || identifiers.any { it.equals(latest.title.trim(), true) }
                val missingCover = latest.coverUrl.isNullOrBlank() && latest.localCoverPath.isNullOrBlank()
                val updated = latest.copy(
                    title = if (replaceTitle) candidate?.title?.takeIf { it.isNotBlank() } ?: latest.title else latest.title,
                    authors = latest.authors.ifEmpty { candidate?.authors.orEmpty() },
                    description = latest.description?.takeIf { it.isNotBlank() } ?: candidate?.description,
                    subtitle = latest.subtitle?.takeIf { it.isNotBlank() } ?: candidate?.subtitle,
                    publisher = latest.publisher?.takeIf { it.isNotBlank() } ?: candidate?.publisher,
                    publishedYear = latest.publishedYear ?: candidate?.publishedYear,
                    pageCount = latest.pageCount ?: candidate?.pageCount,
                    genres = latest.genres.ifEmpty { candidate?.genres.orEmpty() },
                    coverUrl = if (missingCover) cover?.sourceUrl ?: candidate?.coverUrl else latest.coverUrl,
                    localCoverPath = if (missingCover) cover?.localPath else latest.localCoverPath
                )
                if (updated != latest) {
                    bookRepository.upsertBook(updated, triggerBackup = true)
                    _refreshMessage.value = message(R.string.detail_offline_enrich_success)
                } else {
                    _refreshMessage.value = message(if (connectivityChecker.isOnline()) R.string.edit_vm_not_found_generic
                        else R.string.detail_offline_enrich_offline_err)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _refreshMessage.value = message(if (connectivityChecker.isOnline()) R.string.add_media_vm_search_error
                    else R.string.detail_offline_enrich_offline_err)
            } finally {
                _isRefreshingMetadata.value = false
            }
        }
    }

    fun refreshMetadataAndCover() {
        val current = book.value ?: return
        if (_isRefreshingMetadata.value) return
        viewModelScope.launch {
            _isRefreshingMetadata.value = true
            _refreshMessage.value = null
            try {
                val identifier = current.primaryIdentifier
                if (current.isMetadataProtected) {
                    val candidatePrice = if (!identifier.isNullOrBlank()) {
                        metadataRepository.fetchByIsbn(identifier, preferredCategory = current.category)?.publisherPrice
                    } else {
                        null
                    }
                    val provisional = applyPriceOnlyRefresh(current, candidatePrice, null)
                    val resaleEst = resalePriceEstimator.estimateResalePrice(provisional)
                    val updated = applyPriceOnlyRefresh(current, candidatePrice, resaleEst)
                    bookRepository.upsertBook(updated, triggerBackup = true)
                    _refreshMessage.value = message(R.string.detail_vm_prices_refreshed)
                    return@launch
                }

                val candidate = if (!identifier.isNullOrBlank()) {
                    metadataRepository.fetchByIsbn(identifier, preferredCategory = current.category)
                } else {
                    val q = listOf(current.title, current.authors.firstOrNull().orEmpty())
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    metadataRepository.searchByQuery(q, includeAmazon = true, preferredCategory = current.category).firstOrNull()
                }

                val resolvedCover = resolveCover(current, candidate)

                val updatedGenres = current.genres.ifEmpty { candidate?.genres.orEmpty() }
                val safeSeriesName = current.seriesName?.takeIf { it.isNotBlank() }
                    ?: SeriesNameGuard.sanitize(candidate?.seriesName, candidate?.publisher ?: current.publisher)
                val autoShelf = current.location?.takeIf { it.isNotBlank() }
                    ?: GenreShelfCatalog.suggestShelf(updatedGenres, current.category)
                val provisionalUpdated = current.copy(
                    asin = current.asin?.takeIf { it.isNotBlank() } ?: candidate?.asin,
                    subtitle = current.subtitle?.takeIf { it.isNotBlank() } ?: candidate?.subtitle,
                    authors = current.authors.ifEmpty { candidate?.authors.orEmpty() },
                    publisher = current.publisher?.takeIf { it.isNotBlank() } ?: candidate?.publisher,
                    publishedYear = current.publishedYear ?: candidate?.publishedYear,
                    pageCount = current.pageCount ?: candidate?.pageCount,
                    description = current.description?.takeIf { it.isNotBlank() } ?: candidate?.description,
                    genres = updatedGenres,
                    location = autoShelf,
                    coverUrl = resolvedCover?.sourceUrl ?: candidate?.coverUrl ?: current.coverUrl,
                    localCoverPath = resolvedCover?.localPath ?: current.localCoverPath,
                    seriesName = safeSeriesName,
                    seriesVolume = if (safeSeriesName != null) current.seriesVolume ?: candidate?.seriesVolume else null,
                    category = if (current.category == BookCategory.BOOK && candidate?.bookCategory != null) {
                        candidate.bookCategory
                    } else {
                        current.category
                    },
                    illustrator = current.illustrator?.takeIf { it.isNotBlank() } ?: candidate?.illustrator,
                    colorist = current.colorist?.takeIf { it.isNotBlank() } ?: candidate?.colorist,
                    narrator = current.narrator?.takeIf { it.isNotBlank() } ?: candidate?.narrator,
                    durationMinutes = current.durationMinutes ?: candidate?.durationMinutes,
                    audioSource = current.audioSource?.takeIf { it.isNotBlank() } ?: candidate?.audioSource
                )
                val resaleEst = resalePriceEstimator.estimateResalePrice(provisionalUpdated)
                val updated = applyPriceOnlyRefresh(provisionalUpdated, candidate?.publisherPrice, resaleEst)
                bookRepository.upsertBook(updated, triggerBackup = true)
                _refreshMessage.value = message(R.string.detail_vm_all_refreshed)
            } finally {
                _isRefreshingMetadata.value = false
            }
        }
    }

    fun searchAlternativeCovers() {
        val current = book.value ?: return
        if (_isSearchingCovers.value) return
        viewModelScope.launch {
            _isSearchingCovers.value = true
            _hasSearchedCovers.value = true
            _coverProposals.value = coverResolver.findCoverProposals(
                isbn13 = current.isbn13,
                isbn10 = current.isbn10,
                asin = current.asin,
                title = current.title,
                author = current.authors.firstOrNull(),
                limit = 3
            )
            _isSearchingCovers.value = false
        }
    }

    fun selectProposedCover(proposal: CoverProposal) {
        val current = book.value ?: return
        viewModelScope.launch {
            val savedPath = coverResolver.downloadAndSaveSpecificUrl(current.id, proposal.url)
            if (savedPath != null) {
                bookRepository.upsertBook(
                    current.copy(localCoverPath = savedPath, coverUrl = proposal.url),
                    triggerBackup = true
                )
            }
        }
    }

    fun onCoverPhotoCaptured(path: String) {
        val current = book.value ?: return
        viewModelScope.launch {
            bookRepository.upsertBook(
                current.copy(localCoverPath = path),
                triggerBackup = true
            )
        }
    }

    fun importCoverFromUri(uri: Uri) {
        val current = book.value ?: return
        viewModelScope.launch {
            val savedPath = coverResolver.importCoverFromUri(current.id, uri)
            if (savedPath != null) {
                bookRepository.upsertBook(
                    current.copy(localCoverPath = savedPath),
                    triggerBackup = true
                )
            }
        }
    }

    fun refreshResaleEstimate() {
        val current = book.value ?: return
        if (_isEstimating.value) return
        viewModelScope.launch {
            _isEstimating.value = true
            try {
                val estimate = resalePriceEstimator.estimateResalePrice(current)
                _resaleEstimate.value = estimate
                if (estimate.isResalable) {
                    val latest = bookRepository.getBookById(bookId) ?: return@launch
                    bookRepository.upsertBook(
                        latest.copy(
                            estimatedResalePrice = estimate.averagePrice,
                            resalePriceLastUpdated = estimate.updatedAt
                        )
                    )
                }
            } finally {
                _isEstimating.value = false
            }
        }
    }

    fun saveObservedResalePrice(price: Double) {
        val current = book.value ?: return
        viewModelScope.launch {
            bookRepository.upsertBook(
                current.copy(
                    estimatedResalePrice = price,
                    resalePriceLastUpdated = System.currentTimeMillis()
                )
            )
        }
    }

    fun markLent(borrowerName: String) {
        val current = book.value ?: return
        val trimmed = borrowerName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            bookRepository.upsertBook(
                current.copy(
                    isLent = true,
                    lentTo = trimmed,
                    lentDate = System.currentTimeMillis()
                )
            )
        }
    }

    fun markReturned() {
        val current = book.value ?: return
        viewModelScope.launch {
            bookRepository.upsertBook(
                current.copy(isLent = false, lentTo = null, lentDate = null)
            )
        }
    }

    fun deleteBook(onDeleted: () -> Unit) {
        viewModelScope.launch {
            bookRepository.deleteBook(bookId)
            onDeleted()
        }
    }

    companion object {
        fun applyPriceOnlyRefresh(
            current: Book,
            candidateRetailPrice: Double?,
            resaleEstimate: ResaleEstimate?,
            nowMillis: Long = System.currentTimeMillis()
        ): Book {
            val validCandidatePrice = candidateRetailPrice?.takeIf {
                RetailPriceDefaults.isCoherentRetailPrice(
                    price = it,
                    mediaType = current.mediaType,
                    physicalFormat = current.physicalFormat,
                    category = current.category,
                    genres = current.genres,
                    title = current.title,
                    publisher = current.publisher
                )
            }
            val currentCoherentPrice = current.publisherPrice?.takeIf {
                RetailPriceDefaults.isCoherentRetailPrice(
                    price = it,
                    mediaType = current.mediaType,
                    physicalFormat = current.physicalFormat,
                    category = current.category,
                    genres = current.genres,
                    title = current.title,
                    publisher = current.publisher
                )
            }
            val resolvedRetailPrice = validCandidatePrice
                ?: currentCoherentPrice
                ?: RetailPriceDefaults.defaultRetailPrice(current)

            val resolvedResalePrice = when {
                current.mediaType == MediaType.DIGITAL -> 0.0
                resaleEstimate != null && resaleEstimate.isResalable -> resaleEstimate.averagePrice
                else -> current.estimatedResalePrice
            }
            val resolvedResaleTimestamp = if (resolvedResalePrice != null) {
                resaleEstimate?.updatedAt ?: nowMillis
            } else {
                current.resalePriceLastUpdated
            }

            return current.copy(
                publisherPrice = resolvedRetailPrice,
                estimatedResalePrice = resolvedResalePrice,
                resalePriceLastUpdated = resolvedResaleTimestamp
            )
        }
    }
}
