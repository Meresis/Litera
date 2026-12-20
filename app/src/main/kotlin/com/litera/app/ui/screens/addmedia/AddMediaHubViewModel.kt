package com.litera.app.ui.screens.addmedia

import com.litera.app.domain.util.NetworkConnectivityChecker
import kotlinx.coroutines.ensureActive
import com.litera.app.domain.model.PurchasePriceSource
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.data.remote.CoverDownloadManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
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
import com.litera.app.domain.util.ParsedBookIdentifier
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SeriesNameGuard
import com.litera.app.domain.util.localizedContext
import com.litera.app.ui.components.PendingBookCandidateHolder
import com.litera.app.ui.components.QuickAddChoice
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class AddMediaHubUiState(
    val selectedCategory: BookCategory = BookCategory.BOOK,
    val query: String = "",
    val includeAmazon: Boolean = true,
    val isOfflineError: Boolean = false,
    val isSearching: Boolean = false,
    val hasSearchedOnce: Boolean = false,
    val isEnrichingSelection: Boolean = false,
    val isSavingQuickAdd: Boolean = false,
    val suggestions: List<MetadataSearchCandidate> = emptyList(),
    val quickAddCandidate: MetadataSearchCandidate? = null,
    val duplicateAlertBook: Book? = null,
    val pendingDuplicateCandidate: MetadataSearchCandidate? = null,
    val defaultReadingStatus: ReadingStatus = ReadingStatus.TO_READ,
    val statusMessage: String? = null
) {
    val parsedIdentifier: ParsedBookIdentifier
        get() = IsbnUtils.parseIdentifier(query)
}

@HiltViewModel
class AddMediaHubViewModel @Inject constructor(
    @ApplicationContext private val appContext: dagger.Lazy<Context>,
    savedStateHandle: SavedStateHandle,
    private val bookRepository: BookRepository,
    private val sagaRepository: SagaRepository,
    private val metadataRepository: MetadataRepository,
    private val resalePriceEstimator: ResalePriceEstimator,
    private val coverDownloadManager: dagger.Lazy<CoverDownloadManager>,
    private val connectivityChecker: NetworkConnectivityChecker,
    private val pendingCandidateHolder: PendingBookCandidateHolder
) : ViewModel() {

    private val context get() = appContext.get()
    private val initialStatus: ReadingStatus = savedStateHandle.get<String>("defaultStatus")
        ?.let { raw -> ReadingStatus.entries.firstOrNull { it.name == raw } }
        ?: ReadingStatus.TO_READ

    private val _uiState = MutableStateFlow(
        AddMediaHubUiState(defaultReadingStatus = initialStatus)
    )
    val uiState: StateFlow<AddMediaHubUiState> = _uiState

    private var liveSearchJob: Job? = null

    fun selectCategory(category: BookCategory) {
        if (_uiState.value.selectedCategory == category) return
        _uiState.update {
            it.copy(
                selectedCategory = category,
                suggestions = emptyList(),
                hasSearchedOnce = false,
                statusMessage = null
            )
        }
        val currentQuery = _uiState.value.query.trim()
        if (currentQuery.length >= 2) {
            scheduleSearch(currentQuery, debounceMs = 150L)
        }
    }

    fun onQueryChanged(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, statusMessage = null, isOfflineError = false) }
        val trimmed = newQuery.trim()
        if (trimmed.length < 2) {
            liveSearchJob?.cancel()
            _uiState.update {
                it.copy(
                    isSearching = false,
                    hasSearchedOnce = false,
                    suggestions = emptyList()
                )
            }
            return
        }
        scheduleSearch(trimmed, debounceMs = 350L)
    }

    fun toggleIncludeAmazon() {
        _uiState.update { it.copy(includeAmazon = !it.includeAmazon) }
        val trimmed = _uiState.value.query.trim()
        if (trimmed.length >= 2) {
            scheduleSearch(trimmed, debounceMs = 100L)
        }
    }

    private fun reportOffline(): Boolean {
        if (connectivityChecker.isOnline()) return false
        _uiState.update {
            it.copy(isOfflineError = true, isSearching = false, hasSearchedOnce = true,
                suggestions = emptyList(), statusMessage = null)
        }
        return true
    }

    fun retryLastLookup() {
        val parsed = uiState.value.parsedIdentifier
        if (parsed.isbn13 != null || parsed.isbn10 != null || parsed.asin != null) fetchDirectIdentifier()
        else triggerImmediateSearch()
    }

    fun buildOfflineManualCandidate(): MetadataSearchCandidate? {
        val state = uiState.value
        val parsed = state.parsedIdentifier
        val title = parsed.isbn13 ?: parsed.isbn10 ?: parsed.asin ?: state.query.trim().ifBlank { return null }
        return MetadataSearchCandidate(
            source = context.localizedContext().getString(R.string.add_media_offline_title),
            title = title, isbn13 = parsed.isbn13, isbn10 = parsed.isbn10, asin = parsed.asin,
            bookCategory = state.selectedCategory,
            mediaType = if (state.selectedCategory == BookCategory.AUDIOBOOK || parsed.asin != null)
                MediaType.DIGITAL else MediaType.PHYSICAL
        )
    }

    fun prepareOfflineEdit(open: (BookCategory, MediaType, ReadingStatus) -> Unit) {
        val candidate = buildOfflineManualCandidate() ?: return
        pendingCandidateHolder.set(candidate)
        open(uiState.value.selectedCategory, requireNotNull(candidate.mediaType), uiState.value.defaultReadingStatus)
    }

    fun triggerImmediateSearch() {
        val trimmed = _uiState.value.query.trim()
        if (trimmed.length < 2) return
        scheduleSearch(trimmed, debounceMs = 0L)
    }

    fun fetchDirectIdentifier() {
        val raw = _uiState.value.query.trim()
        if (raw.isEmpty()) return
        liveSearchJob?.cancel()
        liveSearchJob = viewModelScope.launch {
            if (reportOffline()) return@launch
            _uiState.update { it.copy(isSearching = true, isOfflineError = false, statusMessage = null) }
            try {
                val hit = metadataRepository.fetchByIsbn(
                    rawIsbn = raw,
                    preferredCategory = _uiState.value.selectedCategory
                )
                ensureActive()
                if (hit == null && reportOffline()) return@launch
                _uiState.update { it.copy(isSearching = false, hasSearchedOnce = true) }
                if (hit != null) {
                    presentCandidateOrDuplicate(hit)
                } else {
                    _uiState.update {
                        it.copy(statusMessage = context.localizedContext().getString(R.string.add_media_vm_no_auto_match))
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                ensureActive()
                if (reportOffline()) return@launch
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        hasSearchedOnce = true,
                        statusMessage = context.localizedContext().getString(R.string.add_media_vm_network_error)
                    )
                }
            }
        }
    }

    private fun scheduleSearch(query: String, debounceMs: Long) {
        liveSearchJob?.cancel()
        liveSearchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val category = _uiState.value.selectedCategory
            val includeAmazon = _uiState.value.includeAmazon
            if (reportOffline()) return@launch
            _uiState.update { it.copy(isSearching = true, isOfflineError = false, statusMessage = null) }
            try {
                val results = metadataRepository.searchByQuery(
                    query = query,
                    includeAmazon = includeAmazon,
                    preferredCategory = category
                )
                ensureActive()
                if (results.isEmpty() && reportOffline()) return@launch
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        hasSearchedOnce = true,
                        suggestions = results
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                ensureActive()
                if (reportOffline()) return@launch
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        hasSearchedOnce = true,
                        statusMessage = context.localizedContext().getString(R.string.add_media_vm_search_error)
                    )
                }
            }
        }
    }

    fun onSuggestionClicked(candidate: MetadataSearchCandidate) {
        if (_uiState.value.isEnrichingSelection) return
        viewModelScope.launch {
            _uiState.update { it.copy(isEnrichingSelection = true) }
            val enriched = try {
                metadataRepository.enrichCandidate(
                    candidate = candidate,
                    preferredCategory = _uiState.value.selectedCategory
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                candidate
            } finally {
                _uiState.update { it.copy(isEnrichingSelection = false) }
            }
            presentCandidateOrDuplicate(enriched)
        }
    }

    fun onAmazonImported(candidate: MetadataSearchCandidate) {
        viewModelScope.launch {
            val enriched = try {
                metadataRepository.enrichCandidate(
                    candidate = candidate,
                    preferredCategory = _uiState.value.selectedCategory
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                candidate
            }
            presentCandidateOrDuplicate(enriched)
        }
    }

    private suspend fun presentCandidateOrDuplicate(candidate: MetadataSearchCandidate) {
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
                    pendingDuplicateCandidate = candidate
                )
            }
        } else {
            _uiState.update { it.copy(quickAddCandidate = candidate) }
        }
    }

    fun dismissDuplicateDialog() {
        _uiState.update { it.copy(duplicateAlertBook = null, pendingDuplicateCandidate = null) }
    }

    fun forceOpenDuplicateInQuickAdd() {
        val candidate = _uiState.value.pendingDuplicateCandidate ?: return
        _uiState.update {
            it.copy(
                duplicateAlertBook = null,
                pendingDuplicateCandidate = null,
                quickAddCandidate = candidate
            )
        }
    }

    fun dismissQuickAdd() {
        _uiState.update { it.copy(quickAddCandidate = null, isSavingQuickAdd = false) }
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
            audioSource = choice.audioSource ?: candidate.audioSource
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
                val bookId = UUID.randomUUID().toString()
                val isbn13 = candidate.isbn13
                val isbn10 = candidate.isbn10 ?: isbn13?.let { IsbnUtils.isbn13ToIsbn10(it) }

                val resolvedCover = coverDownloadManager.get().downloadAndSaveCover(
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
                        mediaType = choice.category,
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
                val suggestedShelf = GenreShelfCatalog.suggestShelf(resolvedGenres, choice.category)

                val hubPhysicalFmt = choice.physicalFormat
                    ?: if (choice.mediaType == MediaType.PHYSICAL) PhysicalFormat.BROCHE else null
                val hubRetailPrice = RetailPriceDefaults.validateOrDefaultRetailPrice(
                    apiPrice = candidate.publisherPrice,
                    mediaType = choice.mediaType,
                    physicalFormat = hubPhysicalFmt,
                    category = choice.category,
                    genres = resolvedGenres,
                    title = candidate.title,
                    publisher = candidate.publisher
                ).first

                val now = System.currentTimeMillis()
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
                    location = suggestedShelf,
                    mediaType = choice.mediaType,
                    physicalFormat = hubPhysicalFmt,
                    digitalFormat = choice.digitalFormat,
                    platform = when {
                        choice.category == BookCategory.AUDIOBOOK -> choice.audioSource ?: candidate.platform ?: "Audible"
                        choice.mediaType == MediaType.DIGITAL -> candidate.platform ?: "Kindle"
                        else -> null
                    },
                    readingStatus = choice.readingStatus,
                    dateAdded = now,
                    dateStarted = if (choice.readingStatus == ReadingStatus.READING) now else null,
                    dateFinished = if (choice.readingStatus == ReadingStatus.READ) now else null,
                    publisherPrice = hubRetailPrice,
                    purchasePrice = null,
                    purchasePriceSource = PurchasePriceSource.UNKNOWN,
                    category = choice.category,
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
                bookRepository.upsertBook(book, triggerBackup = true)
                _uiState.update { it.copy(quickAddCandidate = null, isSavingQuickAdd = false) }
                onBookAdded(book.id)
            } finally {
                _uiState.update { it.copy(isSavingQuickAdd = false) }
            }
        }
    }
}
