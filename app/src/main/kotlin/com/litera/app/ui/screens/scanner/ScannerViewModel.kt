package com.litera.app.ui.screens.scanner

import com.litera.app.domain.model.PurchasePriceSource
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.data.remote.CoverDownloadManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.MetadataRepository
import com.litera.app.domain.repository.ResalePriceEstimator
import com.litera.app.domain.repository.SagaRepository
import com.litera.app.domain.util.DescriptionSanitizer
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.LocaleFormatter
import com.litera.app.domain.util.MediaCategoryClassifier
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SeriesNameGuard
import com.litera.app.domain.util.localizedContext
import com.litera.app.ui.components.PendingBookCandidateHolder
import com.litera.app.ui.components.QuickAddChoice
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class BatchScannedEntry(
    val isbn: String,
    val title: String,
    val coverUrl: String?,
    val isDuplicate: Boolean,
    val isPendingMetadata: Boolean
)

data class ScannerUiState(
    val isBatchMode: Boolean = false,
    val isFlashOn: Boolean = false,
    val isProcessingSingle: Boolean = false,
    val isLoadingPreview: Boolean = false,
    val quickAddCandidate: MetadataSearchCandidate? = null,
    val isSavingQuickAdd: Boolean = false,
    val searchResults: List<MetadataSearchCandidate> = emptyList(),
    val isSearchingOnline: Boolean = false,
    val includeAmazonSearch: Boolean = true,
    val defaultReadingStatus: ReadingStatus = ReadingStatus.TO_READ,
    val preferredCategory: BookCategory? = null,
    val lastFeedbackText: String? = null,
    val duplicateAlertBook: Book? = null,
    val pendingSingleIsbn: String? = null,
    val pendingDuplicateCandidate: MetadataSearchCandidate? = null,
    val batchEntries: List<BatchScannedEntry> = emptyList(),
    val batchInFlightCount: Int = 0
)

@HiltViewModel
class ScannerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val bookRepository: BookRepository,
    private val sagaRepository: SagaRepository,
    private val metadataRepository: MetadataRepository,
    private val resalePriceEstimator: ResalePriceEstimator,
    private val coverDownloadManager: CoverDownloadManager,
    private val pendingCandidateHolder: PendingBookCandidateHolder
) : ViewModel() {

    private val defaultStatus: ReadingStatus = savedStateHandle.get<String>("defaultStatus")
        ?.let { raw -> ReadingStatus.entries.firstOrNull { it.name == raw } }
        ?: ReadingStatus.TO_READ

    private val initialCategory: BookCategory? = savedStateHandle.get<String>("category")
        ?.let { raw -> BookCategory.entries.firstOrNull { it.name == raw } }

    private val _uiState = MutableStateFlow(
        ScannerUiState(
            defaultReadingStatus = defaultStatus,
            preferredCategory = initialCategory
        )
    )
    val uiState: StateFlow<ScannerUiState> = _uiState

    private val batchSeenIsbns = mutableSetOf<String>()

    fun toggleBatchMode(enabled: Boolean) {
        _uiState.update { it.copy(isBatchMode = enabled) }
    }

    fun toggleFlash() {
        _uiState.update { it.copy(isFlashOn = !it.isFlashOn) }
    }

    fun dismissDuplicateDialog() {
        _uiState.update {
            it.copy(
                duplicateAlertBook = null,
                pendingSingleIsbn = null,
                pendingDuplicateCandidate = null
            )
        }
    }

    fun forceOpenDuplicateCandidateInQuickAdd() {
        val candidate = _uiState.value.pendingDuplicateCandidate ?: return
        _uiState.update {
            it.copy(
                duplicateAlertBook = null,
                pendingSingleIsbn = null,
                pendingDuplicateCandidate = null,
                quickAddCandidate = candidate
            )
        }
    }

    fun dismissQuickAdd() {
        _uiState.update { it.copy(quickAddCandidate = null, isSavingQuickAdd = false) }
    }

    fun toggleIncludeAmazonSearch(include: Boolean) {
        _uiState.update { it.copy(includeAmazonSearch = include) }
    }

    fun searchOnline(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearchingOnline = true) }
            val results = metadataRepository.searchByQuery(
                query = trimmed,
                includeAmazon = _uiState.value.includeAmazonSearch,
                preferredCategory = initialCategory
            )
            _uiState.update { it.copy(isSearchingOnline = false, searchResults = results) }
        }
    }

    fun clearSearchResults() {
        _uiState.update { it.copy(searchResults = emptyList()) }
    }

    fun selectCandidateForQuickAdd(candidate: MetadataSearchCandidate) {
        viewModelScope.launch {
            val dupByIsbn = (candidate.isbn13 ?: candidate.isbn10)?.let {
                bookRepository.findDuplicateByIsbn(it)
            }
            val dupByAsin = if (dupByIsbn == null) {
                candidate.asin?.let { bookRepository.findDuplicateByAsin(it) }
            } else null
            val dupByTitle = if (dupByIsbn == null && dupByAsin == null) {
                bookRepository.findDuplicateByTitleAndAuthor(
                    candidate.title,
                    candidate.authors.firstOrNull()
                )
            } else null

            val match = dupByIsbn ?: dupByAsin ?: dupByTitle
            if (match != null) {
                _uiState.update {
                    it.copy(
                        duplicateAlertBook = match,
                        pendingDuplicateCandidate = candidate,
                        pendingSingleIsbn = candidate.isbn13 ?: candidate.isbn10 ?: candidate.asin
                    )
                }
            } else {
                _uiState.update { it.copy(quickAddCandidate = candidate) }
            }
        }
    }

    fun prepareEditFromQuickAdd(
        choice: QuickAddChoice,
        onNavigateToEdit: (BookCategory, MediaType, ReadingStatus) -> Unit
    ) {
        val candidate = _uiState.value.quickAddCandidate ?: return
        val adjusted = candidate.copy(
            bookCategory = choice.category,
            mediaType = choice.mediaType,
            physicalFormat = choice.physicalFormat,
            digitalFormat = choice.digitalFormat,
            audioSource = choice.audioSource
        )
        pendingCandidateHolder.set(adjusted)
        _uiState.update { it.copy(quickAddCandidate = null) }
        onNavigateToEdit(choice.category, choice.mediaType, choice.readingStatus)
    }

    fun confirmQuickAdd(
        choice: QuickAddChoice,
        onBookAdded: (String) -> Unit
    ) {
        val candidate = _uiState.value.quickAddCandidate ?: return
        if (_uiState.value.isSavingQuickAdd) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingQuickAdd = true) }
            try {
                val book = createBookFromCandidate(candidate, choice)
                bookRepository.upsertBook(book, triggerBackup = true)
                _uiState.update { it.copy(quickAddCandidate = null, isSavingQuickAdd = false) }
                onBookAdded(book.id)
            } finally {
                _uiState.update { it.copy(isSavingQuickAdd = false) }
            }
        }
    }

    fun onCodeDetected(
        rawIsbn: String,
        viaOcr: Boolean,
        onNavigateToEditWithIsbn: (String) -> Unit
    ) {
        val isbn13 = IsbnUtils.normalizeToIsbn13(rawIsbn) ?: return
        val lCtx = context.localizedContext()
        val sourceLabel = lCtx.getString(if (viaOcr) R.string.scanner_source_ocr else R.string.scanner_source_barcode)

        if (_uiState.value.isBatchMode) {
            if (!batchSeenIsbns.add(isbn13)) return
            handleBatchScan(isbn13, sourceLabel)
        } else {
            val s = _uiState.value
            if (s.isProcessingSingle || s.isLoadingPreview || s.quickAddCandidate != null || s.duplicateAlertBook != null) {
                return
            }
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        isProcessingSingle = true,
                        isLoadingPreview = true,
                        lastFeedbackText = lCtx.getString(R.string.scanner_detected_code, sourceLabel, isbn13)
                    )
                }
                val existing = bookRepository.findDuplicateByIsbn(isbn13)
                if (existing != null) {
                    _uiState.update {
                        it.copy(
                            isProcessingSingle = false,
                            isLoadingPreview = false,
                            duplicateAlertBook = existing,
                            pendingSingleIsbn = isbn13
                        )
                    }
                    return@launch
                }

                val candidate = metadataRepository.fetchByIsbn(isbn13, preferredCategory = initialCategory)
                if (candidate != null) {
                    _uiState.update {
                        it.copy(
                            isProcessingSingle = false,
                            isLoadingPreview = false,
                            quickAddCandidate = candidate
                        )
                    }
                } else {
                    _uiState.update { it.copy(isProcessingSingle = false, isLoadingPreview = false) }
                    onNavigateToEditWithIsbn(isbn13)
                }
            }
        }
    }

    private suspend fun createBookFromCandidate(
        candidate: MetadataSearchCandidate,
        choice: QuickAddChoice
    ): Book {
        val status = choice.readingStatus
        val bookId = UUID.randomUUID().toString()
        val resolvedCategory = choice.category
        val inferredMediaType = choice.mediaType
        val isbn13 = candidate.isbn13
        val isbn10 = candidate.isbn10 ?: isbn13?.let { IsbnUtils.isbn13ToIsbn10(it) }

        val resolvedCover = coverDownloadManager.downloadAndSaveCover(
            bookId = bookId,
            primaryUrl = candidate.coverUrl,
            fallbackUrls = candidate.fallbackCoverUrls,
            bnfArk = candidate.bnfArk,
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = candidate.asin,
            title = candidate.title,
            author = candidate.authors.firstOrNull()
        )
        val finalCoverUrl = resolvedCover?.sourceUrl ?: candidate.coverUrl
        val safeSeriesName = SeriesNameGuard.sanitize(candidate.seriesName, candidate.publisher)
        val resolvedSagaId = safeSeriesName?.let { sName ->
            sagaRepository.findOrCreateSaga(
                name = sName,
                mediaType = resolvedCategory,
                totalExpectedVolumes = candidate.seriesTotalVolumes,
                coverUrl = finalCoverUrl
            ).id
        }
        val normalizedPrimaryGenre = GenreShelfCatalog.primaryGenre(candidate.genres)
        val resolvedGenres = if (normalizedPrimaryGenre != null) {
            GenreShelfCatalog.withPrimaryGenre(candidate.genres, normalizedPrimaryGenre)
        } else {
            candidate.genres
        }
        val suggestedShelf = GenreShelfCatalog.suggestShelf(resolvedGenres, resolvedCategory)

        val now = System.currentTimeMillis()
        val resolvedPhysicalFmt = if (inferredMediaType == MediaType.PHYSICAL) {
            choice.physicalFormat ?: candidate.physicalFormat ?: if (resolvedCategory == BookCategory.COMIC) PhysicalFormat.BD_MANGA else PhysicalFormat.BROCHE
        } else null
        val finalRetailPrice = RetailPriceDefaults.validateOrDefaultRetailPrice(
            apiPrice = candidate.publisherPrice,
            mediaType = inferredMediaType,
            physicalFormat = resolvedPhysicalFmt,
            category = resolvedCategory,
            genres = resolvedGenres,
            title = candidate.title,
            publisher = candidate.publisher
        ).first
        var book = Book(
            id = bookId,
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = candidate.asin,
            title = candidate.title.ifBlank { context.localizedContext().getString(R.string.label_untitled_book) },
            subtitle = candidate.subtitle,
            authors = candidate.authors,
            publisher = candidate.publisher,
            publishedYear = candidate.publishedYear,
            pageCount = candidate.pageCount,
            language = candidate.language ?: LocaleFormatter.activeLocale(context).language.ifBlank { "en" },
            description = DescriptionSanitizer.sanitizeOrNull(candidate.description)
                ?: candidate.description?.trim()?.takeIf { it.isNotEmpty() },
            coverUrl = finalCoverUrl,
            localCoverPath = resolvedCover?.localPath,
            genres = resolvedGenres,
            seriesName = safeSeriesName,
            seriesVolume = if (safeSeriesName != null) candidate.seriesVolume else null,
            mediaType = inferredMediaType,
            physicalFormat = resolvedPhysicalFmt,
            location = suggestedShelf,
            digitalFormat = if (inferredMediaType == MediaType.DIGITAL) {
                choice.digitalFormat ?: candidate.digitalFormat ?: if (resolvedCategory == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK else DigitalFormat.KINDLE_AZW
            } else null,
            platform = if (inferredMediaType == MediaType.DIGITAL) {
                choice.audioSource ?: candidate.platform ?: if (resolvedCategory == BookCategory.AUDIOBOOK) "Audible" else "Kindle"
            } else null,
            readingStatus = status,
            dateAdded = now,
            dateStarted = if (status == ReadingStatus.READING) now else null,
            dateFinished = if (status == ReadingStatus.READ) now else null,
            publisherPrice = finalRetailPrice,
            purchasePrice = null,
            purchasePriceSource = PurchasePriceSource.UNKNOWN,
            category = resolvedCategory,
            illustrator = candidate.illustrator,
            colorist = candidate.colorist,
            narrator = candidate.narrator,
            durationMinutes = candidate.durationMinutes,
            audioSource = choice.audioSource ?: candidate.audioSource,
            sagaId = resolvedSagaId,
            metadataLocked = candidate.source.contains("Amazon", ignoreCase = true) || (isbn13 == null && isbn10 == null)
        )
        if (book.mediaType == MediaType.PHYSICAL) {
            val est = resalePriceEstimator.estimateResalePrice(book)
            if (est.isResalable) {
                book = book.copy(
                    estimatedResalePrice = est.averagePrice,
                    resalePriceLastUpdated = est.updatedAt
                )
            }
        }
        return book
    }

    private fun handleBatchScan(isbn13: String, sourceLabel: String) {
        val lCtx = context.localizedContext()
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    batchInFlightCount = state.batchInFlightCount + 1,
                    lastFeedbackText = lCtx.getString(R.string.scanner_batch_feedback, sourceLabel, isbn13),
                    batchEntries = listOf(
                        BatchScannedEntry(
                            isbn = isbn13,
                            title = lCtx.getString(R.string.scanner_batch_searching, isbn13),
                            coverUrl = null,
                            isDuplicate = false,
                            isPendingMetadata = true
                        )
                    ) + state.batchEntries
                )
            }

            val existing = bookRepository.findDuplicateByIsbn(isbn13)
            if (existing != null) {
                updateBatchEntry(
                    isbn13,
                    BatchScannedEntry(
                        isbn = isbn13,
                        title = lCtx.getString(R.string.scanner_batch_duplicate, existing.title),
                        coverUrl = existing.coverUrl,
                        isDuplicate = true,
                        isPendingMetadata = false
                    )
                )
                return@launch
            }

            val candidate = metadataRepository.fetchByIsbn(isbn13, preferredCategory = initialCategory)
            val bookId = UUID.randomUUID().toString()
            val resolvedCover = coverDownloadManager.downloadAndSaveCover(
                bookId = bookId,
                primaryUrl = candidate?.coverUrl,
                fallbackUrls = candidate?.fallbackCoverUrls.orEmpty(),
                bnfArk = candidate?.bnfArk,
                isbn13 = isbn13,
                isbn10 = candidate?.isbn10 ?: IsbnUtils.isbn13ToIsbn10(isbn13),
                asin = candidate?.asin,
                title = candidate?.title,
                author = candidate?.authors?.firstOrNull()
            )
            val resolvedCategory = initialCategory?.takeIf { it != BookCategory.BOOK }
                ?: candidate?.bookCategory
                ?: MediaCategoryClassifier.classify(
                title = candidate?.title,
                publisher = candidate?.publisher,
                genres = candidate?.genres.orEmpty(),
                physicalFormat = candidate?.physicalFormat,
                illustrator = candidate?.illustrator,
                colorist = candidate?.colorist,
                narrator = candidate?.narrator,
                durationMinutes = candidate?.durationMinutes,
                audioSource = candidate?.audioSource
            )
            val batchSafeSeries = SeriesNameGuard.sanitize(candidate?.seriesName, candidate?.publisher)
            val batchMediaType = candidate?.mediaType ?: if (resolvedCategory == BookCategory.AUDIOBOOK) MediaType.DIGITAL else MediaType.PHYSICAL
            val batchGenres = candidate?.genres.orEmpty()
            val batchPhysicalFmt = if (resolvedCategory != BookCategory.AUDIOBOOK) {
                candidate?.physicalFormat ?: if (resolvedCategory == BookCategory.COMIC) PhysicalFormat.BD_MANGA else PhysicalFormat.BROCHE
            } else null
            val batchRetailPrice = RetailPriceDefaults.validateOrDefaultRetailPrice(
                apiPrice = candidate?.publisherPrice,
                mediaType = batchMediaType,
                physicalFormat = batchPhysicalFmt,
                category = resolvedCategory,
                genres = batchGenres,
                title = candidate?.title.orEmpty(),
                publisher = candidate?.publisher
            ).first
            var book = Book(
                id = bookId,
                isbn13 = isbn13,
                isbn10 = candidate?.isbn10 ?: IsbnUtils.isbn13ToIsbn10(isbn13),
                asin = candidate?.asin,
                title = candidate?.title ?: lCtx.getString(R.string.scanner_batch_fallback_title, isbn13),
                subtitle = candidate?.subtitle,
                authors = candidate?.authors.orEmpty(),
                publisher = candidate?.publisher,
                publishedYear = candidate?.publishedYear,
                pageCount = candidate?.pageCount,
                language = candidate?.language ?: LocaleFormatter.activeLocale(context).language.ifBlank { "en" },
                description = candidate?.description,
                coverUrl = resolvedCover?.sourceUrl ?: candidate?.coverUrl,
                localCoverPath = resolvedCover?.localPath,
                genres = batchGenres,
                seriesName = batchSafeSeries,
                seriesVolume = if (batchSafeSeries != null) candidate?.seriesVolume else null,
                mediaType = batchMediaType,
                physicalFormat = batchPhysicalFmt,
                location = GenreShelfCatalog.suggestShelf(batchGenres, resolvedCategory),
                digitalFormat = if (resolvedCategory == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK else null,
                readingStatus = defaultStatus,
                publisherPrice = batchRetailPrice,
                purchasePrice = null,
                purchasePriceSource = PurchasePriceSource.UNKNOWN,
                category = resolvedCategory,
                illustrator = candidate?.illustrator,
                colorist = candidate?.colorist,
                narrator = candidate?.narrator,
                durationMinutes = candidate?.durationMinutes,
                audioSource = candidate?.audioSource,
                metadataLocked = (candidate == null) ||
                    candidate.source.contains("Amazon", ignoreCase = true) ||
                    (isbn13.isBlank() && candidate.isbn10.isNullOrBlank())
            )
            val est = resalePriceEstimator.estimateResalePrice(book)
            if (est.isResalable) {
                book = book.copy(
                    estimatedResalePrice = est.averagePrice,
                    resalePriceLastUpdated = est.updatedAt
                )
            }
            bookRepository.upsertBook(book, triggerBackup = true)

            updateBatchEntry(
                isbn13,
                BatchScannedEntry(
                    isbn = isbn13,
                    title = book.title,
                    coverUrl = book.coverUrl,
                    isDuplicate = false,
                    isPendingMetadata = false
                )
            )
        }
    }

    private fun updateBatchEntry(isbn: String, updated: BatchScannedEntry) {
        _uiState.update { state ->
            state.copy(
                batchInFlightCount = (state.batchInFlightCount - 1).coerceAtLeast(0),
                batchEntries = state.batchEntries.map { if (it.isbn == isbn) updated else it }
            )
        }
    }
}
