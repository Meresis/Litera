package com.litera.app.ui.screens.bookedit

import com.litera.app.domain.model.PurchasePriceSource
import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.data.remote.CoverDownloadManager
import com.litera.app.data.remote.CoverProposal
import com.litera.app.data.remote.CoverResolver
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.Saga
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
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.SeriesNameGuard
import com.litera.app.domain.util.TitleSubtitleNormalizer
import com.litera.app.domain.util.localizedContext
import com.litera.app.ui.components.PendingBookCandidateHolder
import com.litera.app.ui.components.QuickAddChoice
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

data class BookEditUiState(
    val id: String = UUID.randomUUID().toString(),
    val isEditing: Boolean = false,
    val isbn: String = "",
    val isbn10: String = "",
    val asin: String = "",
    val title: String = "",
    val subtitle: String = "",
    val authorsText: String = "",
    val publisher: String = "",
    val publishedYear: String = "",
    val pageCount: String = "",
    val language: String = "fr",
    val description: String = "",
    val coverUrl: String? = null,
    val fallbackCoverUrls: List<String> = emptyList(),
    val bnfArk: String? = null,
    val localCoverPath: String? = null,
    val isAutoTitleOnlyCover: Boolean = false,
    val coverModifiedHint: Boolean = false,
    val isSearchingCovers: Boolean = false,
    val hasSearchedCovers: Boolean = false,
    val coverProposals: List<CoverProposal> = emptyList(),
    val genresText: String = "",
    val seriesName: String = "",
    val seriesVolume: String = "",
    val sagaId: Long? = null,
    val originalSagaId: Long? = null,
    val originalSeriesName: String = "",
    val seriesTotalVolumes: Int? = null,
    val bookCategory: BookCategory = BookCategory.BOOK,
    val illustrator: String = "",
    val colorist: String = "",
    val narrator: String = "",
    val durationMinutes: String = "",
    val audioSource: String = "",
    val customTagsText: String = "",
    val mediaType: MediaType = MediaType.PHYSICAL,
    val physicalFormat: PhysicalFormat = PhysicalFormat.BROCHE,
    val condition: BookCondition = BookCondition.VERY_GOOD,
    val location: String = "",
    val digitalFormat: DigitalFormat = DigitalFormat.KINDLE_AZW,
    val platform: String = "Kindle",
    val readingStatus: ReadingStatus = ReadingStatus.TO_READ,
    val rating: Float = 0f,
    val personalNotes: String = "",
    val publisherPrice: String = "",
    val isPublisherPriceEstimated: Boolean = false,
    val purchasePrice: String = "",
    val purchasePriceSource: PurchasePriceSource? = null,
    val isPurchasePriceManuallyEdited: Boolean = false,
    val purchaseType: PurchaseType = PurchaseType.NEW,
    val estimatedResalePrice: String = "",
    val isLent: Boolean = false,
    val lentTo: String = "",
    val isLookingUp: Boolean = false,
    val lookupMessage: String? = null,
    val metadataLocked: Boolean = true,
    val duplicateBook: Book? = null,
    val searchResults: List<MetadataSearchCandidate> = emptyList(),
    val isSearching: Boolean = false,
    val includeAmazonSearch: Boolean = true,
    val dateAdded: Long = System.currentTimeMillis(),
    val dateStarted: Long? = null,
    val dateFinished: Long? = null,
    val absItemId: String? = null,
    val progressPercent: Float? = null,
    val lastAbsSyncAt: Long? = null,
    val kindleSource: String? = null,
    val kindleContentId: String? = null
)

internal fun BookEditUiState.withCoverHint(previous: BookEditUiState): BookEditUiState {
    if (previous.title == title && previous.authorsText == authorsText) return this
    return copy(
        coverModifiedHint = !localCoverPath.isNullOrBlank(),
        coverProposals = emptyList(),
        hasSearchedCovers = false
    )
}

internal fun BookEditUiState.hasOnlyTitle() = title.isNotBlank() && authorsText.isBlank() &&
    isbn.isBlank() && isbn10.isBlank() && asin.isBlank()

@HiltViewModel
class BookEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val bookRepository: BookRepository,
    private val sagaRepository: SagaRepository,
    private val metadataRepository: MetadataRepository,
    private val resalePriceEstimator: ResalePriceEstimator,
    private val coverDownloadManager: CoverDownloadManager,
    private val coverResolver: CoverResolver,
    private val pendingCandidateHolder: PendingBookCandidateHolder
) : ViewModel() {

    val existingSagas: StateFlow<List<Saga>> = sagaRepository.observeAllSagas()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableShelves: StateFlow<List<String>> = bookRepository.observeAllBooks()
        .map { books -> GenreShelfCatalog.availableShelves(books.map { it.location }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GenreShelfCatalog.DEFAULT_SHELVES)

    private var lastAutoSuggestedShelf: String? = null

    private val initialBookId: String? = savedStateHandle["bookId"]
    private val initialIsbn: String? = savedStateHandle["isbn"]
    private val initialMediaType: String? = savedStateHandle["mediaType"]
    private val initialStatus: String? = savedStateHandle["defaultStatus"]
    private val initialCategory: String? = savedStateHandle["category"]

    private val _uiState = MutableStateFlow(BookEditUiState())
    val uiState: StateFlow<BookEditUiState> = _uiState

    init {
        viewModelScope.launch {
            if (!initialBookId.isNullOrBlank()) {
                val existing = bookRepository.getBookById(initialBookId)
                if (existing != null) {
                    _uiState.value = existing.toUiState()
                    return@launch
                }
            }
            if (!initialCategory.isNullOrBlank()) {
                val parsedCat = BookCategory.entries.firstOrNull { it.name == initialCategory }
                if (parsedCat != null) {
                    setBookCategory(parsedCat)
                }
            }
            if (!initialMediaType.isNullOrBlank()) {
                val parsed = MediaType.entries.firstOrNull { it.name == initialMediaType }
                if (parsed != null) {
                    _uiState.update { it.copy(mediaType = parsed) }
                }
            }
            if (!initialStatus.isNullOrBlank()) {
                val parsedStatus = ReadingStatus.entries.firstOrNull { it.name == initialStatus }
                if (parsedStatus != null) {
                    _uiState.update { it.copy(readingStatus = parsedStatus) }
                }
            }
            val pending = pendingCandidateHolder.consume()
            if (pending != null) {
                applyCandidate(pending)
                _uiState.update {
                    it.copy(
                        lookupMessage = context.localizedContext().getString(
                            R.string.edit_vm_prefilled,
                            pending.source
                        )
                    )
                }
                return@launch
            }
            if (!initialIsbn.isNullOrBlank()) {
                _uiState.update { it.copy(isbn = initialIsbn) }
                fetchByIsbn(initialIsbn)
            }
        }
    }

    fun quickSaveCandidate(
        candidate: MetadataSearchCandidate,
        choice: QuickAddChoice,
        onSaved: (String) -> Unit
    ) {
        applyQuickAddChoice(candidate, choice)
        saveBook(onSaved)
    }

    fun applyQuickAddChoice(
        candidate: MetadataSearchCandidate,
        choice: QuickAddChoice
    ) {
        applyCandidate(candidate)
        _uiState.update { state ->
            state.copy(
                readingStatus = choice.readingStatus,
                bookCategory = choice.category,
                mediaType = choice.mediaType,
                physicalFormat = choice.physicalFormat ?: state.physicalFormat,
                digitalFormat = choice.digitalFormat ?: state.digitalFormat,
                audioSource = choice.audioSource ?: state.audioSource,
                platform = if (choice.category == BookCategory.AUDIOBOOK && !choice.audioSource.isNullOrBlank()) {
                    choice.audioSource
                } else {
                    state.platform
                }
            )
        }
    }

    fun updateState(transform: (BookEditUiState) -> BookEditUiState) {
        _uiState.update { previous -> transform(previous).withCoverHint(previous) }
        checkDuplicates()
    }

    fun setPurchasePrice(value: String) = updateState {
        it.copy(
            purchasePrice = value,
            isPurchasePriceManuallyEdited = true,
            purchasePriceSource = if (value.isBlank()) PurchasePriceSource.UNKNOWN else PurchasePriceSource.CONFIRMED
        )
    }

    fun setPurchaseType(type: PurchaseType) = updateState { state ->
        if (type == state.purchaseType) return@updateState state
        val free = type == PurchaseType.GIFT || type == PurchaseType.BORROWED
        val retail = state.publisherPrice.replace(',', '.').toDoubleOrNull()
        val paid = when {
            free -> "0"
            state.isPurchasePriceManuallyEdited -> state.purchasePrice
            retail == null -> ""
            else -> RetailPriceDefaults.formatEuroInput(if (type == PurchaseType.USED) retail * 0.5 else retail)
        }
        state.copy(
            purchaseType = type,
            purchasePrice = paid,
            isPurchasePriceManuallyEdited = !free && state.isPurchasePriceManuallyEdited,
            purchasePriceSource = when {
                paid.isBlank() -> PurchasePriceSource.UNKNOWN
                free || state.isPurchasePriceManuallyEdited -> PurchasePriceSource.CONFIRMED
                else -> PurchasePriceSource.ESTIMATED
            }
        )
    }

    fun swapTitleAndSubtitle() {
        _uiState.update { state ->
            if (state.subtitle.isBlank()) state
            else state.copy(title = state.subtitle.trim(), subtitle = state.title.trim()).withCoverHint(state)
        }
        checkDuplicates()
    }

    fun setMediaType(mediaType: MediaType) {
        _uiState.update { state ->
            val updated = if (mediaType == MediaType.DIGITAL) {
                state.copy(
                    mediaType = mediaType,
                    digitalFormat = if (state.bookCategory == BookCategory.AUDIOBOOK) {
                        DigitalFormat.AUDIOBOOK
                    } else {
                        DigitalFormat.KINDLE_AZW
                    },
                    platform = state.platform.ifBlank {
                        if (state.bookCategory == BookCategory.AUDIOBOOK) "Audible" else "Kindle"
                    }
                )
            } else {
                state.copy(mediaType = mediaType)
            }
            adjustRetailPriceIfNeeded(updated, forceReplace = false)
        }
    }

    fun setPhysicalFormat(format: PhysicalFormat) {
        _uiState.update { state ->
            val updated = state.copy(physicalFormat = format)
            adjustRetailPriceIfNeeded(updated, forceReplace = false)
        }
    }

    fun applyFormatDefaultRetailPrice() {
        _uiState.update { state ->
            adjustRetailPriceIfNeeded(state, forceReplace = true)
        }
    }

    private fun adjustRetailPriceIfNeeded(state: BookEditUiState, forceReplace: Boolean): BookEditUiState {
        val currentPrice = state.publisherPrice.replace(',', '.').toDoubleOrNull()
        val parsedGenres = GenreShelfCatalog.parseGenres(state.genresText)
        val physFmt = if (state.mediaType == MediaType.PHYSICAL) state.physicalFormat else null
        val isCoherent = RetailPriceDefaults.isCoherentRetailPrice(
            price = currentPrice,
            mediaType = state.mediaType,
            physicalFormat = physFmt,
            category = state.bookCategory,
            genres = parsedGenres,
            title = state.title,
            publisher = state.publisher
        )
        if (!forceReplace && !state.isPublisherPriceEstimated && state.publisherPrice.isNotBlank() && isCoherent) {
            return state
        }
        val formatDefault = RetailPriceDefaults.defaultRetailPrice(
            mediaType = state.mediaType,
            physicalFormat = physFmt,
            category = state.bookCategory,
            genres = parsedGenres,
            title = state.title,
            publisher = state.publisher
        )
        val formattedDefault = RetailPriceDefaults.formatEuroInput(formatDefault)
        val shouldSyncPaid = !state.isPurchasePriceManuallyEdited && state.purchaseType == PurchaseType.NEW &&
            (state.purchasePrice.isBlank() || state.purchasePrice == state.publisherPrice)
        return state.copy(
            publisherPrice = formattedDefault,
            isPublisherPriceEstimated = true,
            purchasePriceSource = if (shouldSyncPaid) PurchasePriceSource.ESTIMATED else state.purchasePriceSource,
            purchasePrice = if (shouldSyncPaid) formattedDefault else state.purchasePrice
        )
    }

    fun setBookCategory(category: BookCategory) {
        _uiState.update { state ->
            val updated = when (category) {
                BookCategory.BOOK -> state.copy(
                    bookCategory = category,
                    physicalFormat = if (state.physicalFormat == PhysicalFormat.BD_MANGA) PhysicalFormat.BROCHE else state.physicalFormat,
                    digitalFormat = if (state.digitalFormat == DigitalFormat.AUDIOBOOK) DigitalFormat.KINDLE_AZW else state.digitalFormat
                )
                BookCategory.COMIC -> {
                    val autoShelf = if (state.location.isBlank() || state.location == lastAutoSuggestedShelf) {
                        GenreShelfCatalog.GENRE_BD_MANGA.also { lastAutoSuggestedShelf = it }
                    } else state.location
                    state.copy(
                        bookCategory = category,
                        mediaType = MediaType.PHYSICAL,
                        physicalFormat = PhysicalFormat.BD_MANGA,
                        location = autoShelf
                    )
                }
                BookCategory.AUDIOBOOK -> state.copy(
                    bookCategory = category,
                    mediaType = MediaType.DIGITAL,
                    digitalFormat = DigitalFormat.AUDIOBOOK,
                    audioSource = state.audioSource.ifBlank { "Audible" },
                    platform = state.platform.ifBlank { "Audible" }
                )
            }
            adjustRetailPriceIfNeeded(updated, forceReplace = false)
        }
    }

    fun setGenres(genres: List<String>) {
        _uiState.update { state ->
            val suggested = GenreShelfCatalog.suggestShelf(genres, state.bookCategory)
            val shouldAutoSelectShelf = (state.location.isBlank() || state.location == lastAutoSuggestedShelf) &&
                suggested != null
            if (shouldAutoSelectShelf) {
                lastAutoSuggestedShelf = suggested
            }
            state.copy(
                genresText = genres.joinToString(", "),
                location = if (shouldAutoSelectShelf) suggested!! else state.location
            )
        }
    }

    fun setLocation(shelf: String) {
        lastAutoSuggestedShelf = null
        _uiState.update { it.copy(location = shelf) }
    }

    fun selectExistingSaga(saga: Saga) {
        _uiState.update { state ->
            state.copy(
                sagaId = saga.id,
                seriesName = saga.name
            )
        }
    }

    fun onIdentifierInputChanged(raw: String) {
        val parsed = IsbnUtils.parseIdentifier(raw)
        val extractedDisplay = if (parsed.isAmazonUrl) {
            parsed.asin ?: parsed.isbn10 ?: parsed.isbn13
        } else null

        _uiState.update { state ->
            val resolvedField = extractedDisplay ?: raw
            val resolvedAsin = parsed.asin ?: if (parsed.isbn13 != null || parsed.isbn10 != null) state.asin else ""
            val autoDigital = parsed.isKindleAsin && !state.isEditing
            state.copy(
                isbn = resolvedField,
                isbn10 = parsed.isbn10 ?: if (parsed.asin != null && parsed.isbn13 == null) "" else state.isbn10,
                asin = resolvedAsin,
                mediaType = if (autoDigital) MediaType.DIGITAL else state.mediaType,
                digitalFormat = if (autoDigital) DigitalFormat.KINDLE_AZW else state.digitalFormat,
                platform = if (autoDigital && state.platform.isBlank()) "Kindle" else state.platform,
                lookupMessage = if (parsed.isAmazonUrl && extractedDisplay != null) {
                    context.localizedContext().getString(R.string.edit_vm_amazon_extracted, extractedDisplay)
                } else {
                    state.lookupMessage
                }
            )
        }
        checkDuplicates()
    }

    fun toggleIncludeAmazonSearch(include: Boolean) {
        _uiState.update { it.copy(includeAmazonSearch = include) }
    }

    fun fetchByIsbn(rawIsbn: String = _uiState.value.isbn) {
        val parsed = IsbnUtils.parseIdentifier(rawIsbn)
        val queryCode = parsed.isbn13 ?: parsed.isbn10 ?: parsed.asin ?: IsbnUtils.sanitize(rawIsbn)
        if (queryCode.isBlank()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLookingUp = true,
                    lookupMessage = null,
                    asin = parsed.asin ?: it.asin
                )
            }
            val candidate = metadataRepository.fetchByIsbn(
                rawIsbn = rawIsbn,
                preferredCategory = _uiState.value.bookCategory
            )
            val lCtx = context.localizedContext()
            if (candidate != null) {
                applyCandidate(candidate)
                _uiState.update {
                    it.copy(
                        isLookingUp = false,
                        lookupMessage = lCtx.getString(R.string.edit_vm_metadata_fetched, candidate.source)
                    )
                }
            } else {
                val hint = if (parsed.asin != null) {
                    lCtx.getString(R.string.edit_vm_not_found_asin, parsed.asin)
                } else {
                    lCtx.getString(R.string.edit_vm_not_found_generic)
                }
                _uiState.update {
                    it.copy(
                        isLookingUp = false,
                        lookupMessage = hint
                    )
                }
            }
            checkDuplicates()
        }
    }

    fun searchByTitleOrAuthor(query: String, includeAmazon: Boolean = _uiState.value.includeAmazonSearch) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            val results = metadataRepository.searchByQuery(
                query = query,
                includeAmazon = includeAmazon,
                preferredCategory = _uiState.value.bookCategory
            )
            _uiState.update { it.copy(isSearching = false, searchResults = results) }
        }
    }

    fun clearSearchResults() {
        _uiState.update { it.copy(searchResults = emptyList()) }
    }

    fun applyCandidate(candidate: MetadataSearchCandidate) {
        val cleanDescription = DescriptionSanitizer.sanitizeOrNull(candidate.description)
            ?: candidate.description?.trim()?.takeIf { it.isNotEmpty() }
        _uiState.update { state ->
            val inferredCategory = candidate.bookCategory ?: MediaCategoryClassifier.classify(
                title = candidate.title,
                subtitle = candidate.subtitle,
                publisher = candidate.publisher,
                genres = candidate.genres,
                physicalFormat = candidate.physicalFormat,
                digitalFormat = candidate.digitalFormat,
                illustrator = candidate.illustrator,
                colorist = candidate.colorist,
                narrator = candidate.narrator,
                durationMinutes = candidate.durationMinutes,
                audioSource = candidate.audioSource
            )
            // Une catégorie explicitement choisie (BD / Livre audio) n'est jamais écrasée par les métadonnées
            val resolvedCategory = if (state.bookCategory == BookCategory.BOOK) {
                inferredCategory
            } else {
                state.bookCategory
            }
            val shouldApplyDigital = !state.isEditing && (
                candidate.mediaType == MediaType.DIGITAL ||
                    resolvedCategory == BookCategory.AUDIOBOOK ||
                    (candidate.asin?.startsWith("B0") == true && candidate.isbn13 == null)
                )
            val resolvedMediaType = when {
                resolvedCategory == BookCategory.AUDIOBOOK -> MediaType.DIGITAL
                candidate.mediaType != null && !state.isEditing -> candidate.mediaType
                shouldApplyDigital -> MediaType.DIGITAL
                else -> state.mediaType
            }
            val normalizedPrimary = GenreShelfCatalog.primaryGenre(candidate.genres)
            val resolvedGenres = when {
                candidate.genres.isEmpty() -> GenreShelfCatalog.parseGenres(state.genresText)
                normalizedPrimary != null -> GenreShelfCatalog.withPrimaryGenre(candidate.genres, normalizedPrimary)
                else -> candidate.genres
            }
            val safeSeries = SeriesNameGuard.sanitize(candidate.seriesName, candidate.publisher ?: state.publisher)
            val suggestedShelf = if (
                !state.isEditing &&
                (state.location.isBlank() || state.location == lastAutoSuggestedShelf)
            ) {
                GenreShelfCatalog.suggestShelf(resolvedGenres, resolvedCategory)
                    ?.also { lastAutoSuggestedShelf = it }
            } else null

            val normalizedTitles = TitleSubtitleNormalizer.normalize(candidate.title, candidate.subtitle)
            val resolvedTitle = normalizedTitles.title.ifBlank { state.title }
            val resolvedSubtitle = normalizedTitles.subtitle ?: state.subtitle
            val resolvedPhysicalFmt = candidate.physicalFormat
                ?: if (resolvedCategory == BookCategory.COMIC) PhysicalFormat.BD_MANGA else state.physicalFormat
            val candidateApiPrice = candidate.publisherPrice?.takeIf { it > 0.0 }
            val validApiPrice = candidateApiPrice?.takeIf {
                RetailPriceDefaults.isCoherentRetailPrice(
                    price = it,
                    mediaType = resolvedMediaType,
                    physicalFormat = if (resolvedMediaType == MediaType.PHYSICAL) resolvedPhysicalFmt else null,
                    category = resolvedCategory,
                    genres = resolvedGenres,
                    title = resolvedTitle,
                    publisher = candidate.publisher ?: state.publisher
                )
            }
            val fallbackRetail = if (validApiPrice == null && (state.publisherPrice.isBlank() || state.isPublisherPriceEstimated || candidateApiPrice != null)) {
                RetailPriceDefaults.defaultRetailPrice(
                    mediaType = resolvedMediaType,
                    physicalFormat = if (resolvedMediaType == MediaType.PHYSICAL) resolvedPhysicalFmt else null,
                    category = resolvedCategory,
                    genres = resolvedGenres,
                    title = resolvedTitle,
                    publisher = candidate.publisher ?: state.publisher
                )
            } else null
            val resolvedRetailDouble = validApiPrice ?: fallbackRetail
            val resolvedRetailText = resolvedRetailDouble?.let { RetailPriceDefaults.formatEuroInput(it) }
                ?: state.publisherPrice
            val resolvedIsEstimated = when {
                validApiPrice != null -> false
                fallbackRetail != null -> true
                else -> state.isPublisherPriceEstimated
            }
            val resolvedPurchaseText = if (
                !state.isEditing &&
                !state.isPurchasePriceManuallyEdited && state.purchasePrice.isBlank() &&
                resolvedRetailDouble != null
            ) {
                when (state.purchaseType) {
                    PurchaseType.GIFT, PurchaseType.BORROWED -> "0"
                    PurchaseType.USED -> RetailPriceDefaults.formatEuroInput(resolvedRetailDouble * 0.5)
                    PurchaseType.NEW -> RetailPriceDefaults.formatEuroInput(resolvedRetailDouble)
                }
            } else state.purchasePrice

            val isAmazonSource = candidate.source.contains("Amazon", ignoreCase = true)
            val nextMetadataLocked = when {
                isAmazonSource -> true
                state.isEditing && state.metadataLocked -> true
                else -> false
            }

            state.copy(
                isbn = candidate.isbn13 ?: candidate.isbn10 ?: candidate.asin ?: state.isbn,
                isbn10 = candidate.isbn10 ?: state.isbn10,
                asin = candidate.asin ?: state.asin,
                title = resolvedTitle,
                subtitle = resolvedSubtitle,
                authorsText = if (candidate.authors.isNotEmpty()) candidate.authors.joinToString(", ") else state.authorsText,
                publisher = candidate.publisher ?: state.publisher,
                publishedYear = candidate.publishedYear?.toString() ?: state.publishedYear,
                pageCount = candidate.pageCount?.toString() ?: state.pageCount,
                language = candidate.language ?: state.language,
                description = cleanDescription ?: state.description,
                coverUrl = candidate.coverUrl ?: state.coverUrl,
                fallbackCoverUrls = candidate.fallbackCoverUrls,
                bnfArk = candidate.bnfArk ?: state.bnfArk,
                genresText = resolvedGenres.joinToString(", "),
                seriesName = safeSeries ?: state.seriesName,
                seriesVolume = if (safeSeries != null) candidate.seriesVolume?.toString() ?: state.seriesVolume else state.seriesVolume,
                seriesTotalVolumes = candidate.seriesTotalVolumes ?: state.seriesTotalVolumes,
                bookCategory = resolvedCategory,
                illustrator = candidate.illustrator ?: state.illustrator,
                colorist = candidate.colorist ?: state.colorist,
                narrator = candidate.narrator ?: state.narrator,
                durationMinutes = candidate.durationMinutes?.toString() ?: state.durationMinutes,
                audioSource = candidate.audioSource ?: state.audioSource,
                mediaType = resolvedMediaType,
                physicalFormat = resolvedPhysicalFmt,
                digitalFormat = if (resolvedCategory == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK
                    else candidate.digitalFormat
                    ?: if (shouldApplyDigital) DigitalFormat.KINDLE_AZW else state.digitalFormat,
                platform = candidate.platform
                    ?: if (resolvedCategory == BookCategory.AUDIOBOOK && (state.platform.isBlank() || state.platform == "Kindle")) "Audible"
                    else if (shouldApplyDigital && state.platform.isBlank()) "Kindle" else state.platform,
                location = suggestedShelf ?: state.location,
                publisherPrice = resolvedRetailText,
                isPublisherPriceEstimated = resolvedIsEstimated,
                purchasePrice = resolvedPurchaseText,
                purchasePriceSource = when {
                    state.purchaseType in listOf(PurchaseType.BORROWED, PurchaseType.GIFT) -> PurchasePriceSource.CONFIRMED
                    resolvedPurchaseText != state.purchasePrice -> PurchasePriceSource.ESTIMATED
                    else -> state.purchasePriceSource
                },
                metadataLocked = nextMetadataLocked,
                searchResults = emptyList()
            )
        }
        checkDuplicates()
        downloadLocalCoverIfNeeded(candidate)
    }

    private fun downloadLocalCoverIfNeeded(candidate: MetadataSearchCandidate) {
        val state = _uiState.value
        if (!state.localCoverPath.isNullOrBlank() && File(state.localCoverPath).exists()) return
        viewModelScope.launch {
            val resolved = coverDownloadManager.downloadAndSaveCover(
                bookId = state.id,
                primaryUrl = candidate.coverUrl ?: state.coverUrl,
                fallbackUrls = candidate.fallbackCoverUrls,
                bnfArk = candidate.bnfArk ?: state.bnfArk,
                isbn13 = candidate.isbn13 ?: IsbnUtils.normalizeToIsbn13(state.isbn),
                isbn10 = candidate.isbn10 ?: state.isbn10,
                asin = candidate.asin ?: state.asin.takeIf { it.isNotBlank() },
                title = candidate.title.ifBlank { state.title },
                author = candidate.authors.firstOrNull()
                    ?: state.authorsText.split(",").firstOrNull()?.trim()
            )
            if (resolved != null) {
                _uiState.update {
                    it.copy(
                        localCoverPath = resolved.localPath,
                        isAutoTitleOnlyCover = state.hasOnlyTitle(),
                        coverModifiedHint = it.title != state.title || it.authorsText != state.authorsText,
                        coverUrl = resolved.sourceUrl
                    )
                }
            }
        }
    }

    fun searchAlternativeCovers() {
        val state = _uiState.value
        if (state.isSearchingCovers) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearchingCovers = true, hasSearchedCovers = true) }
            val proposals = coverResolver.findCoverProposals(
                isbn13 = IsbnUtils.normalizeToIsbn13(state.isbn),
                isbn10 = state.isbn10.takeIf { it.isNotBlank() },
                asin = state.asin.takeIf { it.isNotBlank() } ?: IsbnUtils.extractAsin(state.isbn),
                title = state.title,
                author = state.authorsText.split(",").firstOrNull()?.trim(),
                bnfArk = state.bnfArk,
                limit = 3
            )
            _uiState.update { it.copy(isSearchingCovers = false, coverProposals = proposals) }
        }
    }

    fun selectProposedCover(proposal: CoverProposal) {
        val state = _uiState.value
        viewModelScope.launch {
            val savedPath = coverResolver.downloadAndSaveSpecificUrl(state.id, proposal.url)
            if (savedPath != null) {
                _uiState.update { it.copy(isAutoTitleOnlyCover = false, coverModifiedHint = false, localCoverPath = savedPath, coverUrl = proposal.url) }
            }
        }
    }

    fun importCoverFromUri(uri: Uri) {
        viewModelScope.launch {
            val savedPath = coverResolver.importCoverFromUri(_uiState.value.id, uri)
            if (savedPath != null) {
                _uiState.update { it.copy(isAutoTitleOnlyCover = false, coverModifiedHint = false, localCoverPath = savedPath) }
            }
        }
    }

    fun setCapturedCoverPath(path: String) {
        _uiState.update { it.copy(isAutoTitleOnlyCover = false, coverModifiedHint = false, localCoverPath = path) }
    }

    private fun checkDuplicates() {
        val state = _uiState.value
        viewModelScope.launch {
            val byIsbn = state.isbn.takeIf { it.isNotBlank() }?.let { bookRepository.findDuplicateByIsbn(it) }
            val byAsin = if (byIsbn == null) {
                val candidateAsin = state.asin.takeIf { it.isNotBlank() } ?: IsbnUtils.extractAsin(state.isbn)
                candidateAsin?.let { bookRepository.findDuplicateByAsin(it) }
            } else null
            val byTitle = if (byIsbn == null && byAsin == null && state.title.isNotBlank()) {
                val firstAuthor = state.authorsText.split(",").firstOrNull()?.trim()
                bookRepository.findDuplicateByTitleAndAuthor(state.title, firstAuthor)
            } else null
            val match = byIsbn ?: byAsin ?: byTitle
            _uiState.update { current ->
                current.copy(duplicateBook = match?.takeIf { it.id != current.id })
            }
        }
    }

    fun saveBook(onSaved: (String) -> Unit) {
        val state = _uiState.value
        if (state.title.isBlank()) return

        viewModelScope.launch {
            val parsed = IsbnUtils.parseIdentifier(state.isbn)
            val cleanIsbn = IsbnUtils.sanitize(state.isbn)
            val isbn13 = parsed.isbn13 ?: IsbnUtils.normalizeToIsbn13(cleanIsbn)
            val isbn10 = state.isbn10.takeIf { it.isNotBlank() }
                ?: parsed.isbn10
                ?: IsbnUtils.isbn13ToIsbn10(isbn13 ?: "")
            val asin = state.asin.takeIf { it.isNotBlank() }?.let { IsbnUtils.extractAsin(it) }
                ?: parsed.asin

            val now = System.currentTimeMillis()
            val started = if (state.readingStatus == ReadingStatus.READING && state.dateStarted == null) now else state.dateStarted
            val finished = if (state.readingStatus == ReadingStatus.READ && state.dateFinished == null) now else state.dateFinished

            val resolvedCover = if (!state.localCoverPath.isNullOrBlank() && File(state.localCoverPath).exists()) {
                null
            } else {
                coverDownloadManager.downloadAndSaveCover(
                    bookId = state.id,
                    primaryUrl = state.coverUrl,
                    fallbackUrls = state.fallbackCoverUrls,
                    bnfArk = state.bnfArk,
                    isbn13 = isbn13,
                    isbn10 = isbn10,
                    asin = asin,
                    title = state.title,
                    author = state.authorsText.split(",").firstOrNull()?.trim()
                )
            }
            val localCover = state.localCoverPath?.takeIf { File(it).exists() } ?: resolvedCover?.localPath
            val finalCoverUrl = resolvedCover?.sourceUrl ?: state.coverUrl
            if (resolvedCover != null) {
                _uiState.update { it.copy(
                    localCoverPath = localCover,
                    coverUrl = finalCoverUrl,
                    isAutoTitleOnlyCover = state.hasOnlyTitle()
                ) }
            }

            val rawSeriesInput = state.seriesName.trim()
            val cleanEditedSeries = rawSeriesInput
                .takeIf { it.isNotBlank() && !it.equals(state.publisher.trim(), ignoreCase = true) }
                ?.let { SagaNameNormalizer.cleanSeriesName(it).ifBlank { it } }
            val finalSeriesName: String?
            val resolvedSagaId: Long?

            if (cleanEditedSeries == null) {
                finalSeriesName = null
                resolvedSagaId = null
            } else if (
                state.isEditing &&
                state.originalSagaId != null &&
                state.sagaId == state.originalSagaId &&
                SagaNameNormalizer.normalizeKey(cleanEditedSeries) != SagaNameNormalizer.normalizeKey(state.originalSeriesName)
            ) {
                val existingSaga = sagaRepository.getSagaById(state.originalSagaId)
                if (existingSaga != null) {
                    val savedSaga = sagaRepository.updateSaga(existingSaga.copy(name = cleanEditedSeries))
                    finalSeriesName = savedSaga.name
                    resolvedSagaId = savedSaga.id
                } else {
                    val found = sagaRepository.findOrCreateSaga(
                        name = cleanEditedSeries,
                        mediaType = state.bookCategory,
                        totalExpectedVolumes = state.seriesTotalVolumes,
                        coverUrl = finalCoverUrl
                    )
                    finalSeriesName = found.name
                    resolvedSagaId = found.id
                }
            } else {
                val found = sagaRepository.findOrCreateSaga(
                    name = cleanEditedSeries,
                    mediaType = state.bookCategory,
                    totalExpectedVolumes = state.seriesTotalVolumes,
                    coverUrl = finalCoverUrl
                )
                finalSeriesName = found.name
                resolvedSagaId = found.id
            }

            val resolvedPublisherPrice = state.publisherPrice.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                ?: RetailPriceDefaults.defaultRetailPrice(
                    mediaType = state.mediaType,
                    physicalFormat = if (state.mediaType == MediaType.PHYSICAL) state.physicalFormat else null,
                    category = state.bookCategory,
                    genres = GenreShelfCatalog.parseGenres(state.genresText),
                    title = state.title,
                    publisher = state.publisher
                )
            val free = state.purchaseType == PurchaseType.GIFT || state.purchaseType == PurchaseType.BORROWED
            val resolvedPurchasePrice = if (free) 0.0 else state.purchasePrice.replace(',', '.').toDoubleOrNull()

            var book = Book(
                id = state.id,
                isbn13 = isbn13,
                isbn10 = isbn10,
                asin = asin,
                title = state.title.trim(),
                subtitle = state.subtitle.trim().takeIf { it.isNotEmpty() },
                authors = state.authorsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                publisher = state.publisher.trim().takeIf { it.isNotEmpty() },
                publishedYear = state.publishedYear.toIntOrNull(),
                pageCount = state.pageCount.toIntOrNull(),
                language = state.language.trim().takeIf { it.isNotEmpty() },
                description = DescriptionSanitizer.sanitizeOrNull(state.description)
                    ?: state.description.trim().takeIf { it.isNotEmpty() },
                coverUrl = finalCoverUrl,
                localCoverPath = localCover,
                genres = state.genresText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                seriesName = finalSeriesName,
                seriesVolume = state.seriesVolume.replace(',', '.').toDoubleOrNull(),
                customTags = state.customTagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                mediaType = state.mediaType,
                physicalFormat = if (state.mediaType == MediaType.PHYSICAL) state.physicalFormat else null,
                condition = if (state.mediaType == MediaType.PHYSICAL) state.condition else null,
                location = state.location.trim().takeIf { it.isNotEmpty() },
                digitalFormat = if (state.mediaType == MediaType.DIGITAL) state.digitalFormat else null,
                platform = if (state.mediaType == MediaType.DIGITAL) state.platform.trim().takeIf { it.isNotEmpty() } else null,
                readingStatus = state.readingStatus,
                rating = state.rating,
                personalNotes = state.personalNotes.trim().takeIf { it.isNotEmpty() },
                dateAdded = state.dateAdded,
                dateStarted = started,
                dateFinished = finished,
                publisherPrice = resolvedPublisherPrice,
                purchasePrice = resolvedPurchasePrice,
                purchasePriceSource = when {
                    free -> PurchasePriceSource.CONFIRMED
                    resolvedPurchasePrice == null -> PurchasePriceSource.UNKNOWN
                    else -> state.purchasePriceSource ?: PurchasePriceSource.CONFIRMED
                },
                purchaseType = state.purchaseType,
                estimatedResalePrice = state.estimatedResalePrice.replace(',', '.').toDoubleOrNull(),
                resalePriceLastUpdated = if (state.estimatedResalePrice.isNotBlank()) now else null,
                isLent = state.mediaType == MediaType.PHYSICAL && state.isLent,
                lentTo = if (state.mediaType == MediaType.PHYSICAL && state.isLent) state.lentTo.trim().takeIf { it.isNotEmpty() } else null,
                lentDate = if (state.mediaType == MediaType.PHYSICAL && state.isLent) now else null,
                category = state.bookCategory,
                illustrator = state.illustrator.trim().takeIf { it.isNotEmpty() },
                colorist = state.colorist.trim().takeIf { it.isNotEmpty() },
                narrator = state.narrator.trim().takeIf { it.isNotEmpty() },
                durationMinutes = state.durationMinutes.toIntOrNull()?.takeIf { it > 0 },
                audioSource = state.audioSource.trim().takeIf { it.isNotEmpty() },
                sagaId = resolvedSagaId,
                metadataLocked = state.metadataLocked,
                absItemId = state.absItemId,
                progressPercent = state.progressPercent,
                lastAbsSyncAt = state.lastAbsSyncAt,
                kindleSource = state.kindleSource,
                kindleContentId = state.kindleContentId
            )

            if (book.mediaType == MediaType.PHYSICAL && book.estimatedResalePrice == null) {
                val est = resalePriceEstimator.estimateResalePrice(book)
                if (est.isResalable) {
                    book = book.copy(
                        estimatedResalePrice = est.averagePrice,
                        resalePriceLastUpdated = est.updatedAt
                    )
                }
            }

            bookRepository.upsertBook(book, triggerBackup = true)
            onSaved(book.id)
        }
    }

    private fun Book.toUiState(): BookEditUiState = BookEditUiState(
        id = id,
        isEditing = true,
        isbn = isbn13 ?: isbn10 ?: asin.orEmpty(),
        isbn10 = isbn10.orEmpty(),
        asin = asin.orEmpty(),
        title = title,
        subtitle = subtitle.orEmpty(),
        authorsText = authors.joinToString(", "),
        publisher = publisher.orEmpty(),
        publishedYear = publishedYear?.toString().orEmpty(),
        pageCount = pageCount?.toString().orEmpty(),
        language = language ?: LocaleFormatter.activeLocale(context).language.ifBlank { "en" },
        description = description.orEmpty(),
        coverUrl = coverUrl,
        localCoverPath = localCoverPath,
        isAutoTitleOnlyCover = !localCoverPath.isNullOrBlank() && !coverUrl.isNullOrBlank() &&
            primaryIdentifier.isNullOrBlank() && authors.isEmpty(),
        genresText = genres.joinToString(", "),
        seriesName = seriesName.orEmpty(),
        seriesVolume = seriesVolume?.toString().orEmpty(),
        sagaId = sagaId,
        originalSagaId = sagaId,
        originalSeriesName = seriesName.orEmpty(),
        bookCategory = category,
        illustrator = illustrator.orEmpty(),
        colorist = colorist.orEmpty(),
        narrator = narrator.orEmpty(),
        durationMinutes = durationMinutes?.toString().orEmpty(),
        audioSource = audioSource.orEmpty(),
        customTagsText = customTags.joinToString(", "),
        mediaType = mediaType,
        physicalFormat = physicalFormat ?: PhysicalFormat.BROCHE,
        condition = condition ?: BookCondition.VERY_GOOD,
        location = location.orEmpty(),
        digitalFormat = digitalFormat ?: DigitalFormat.KINDLE_AZW,
        platform = platform ?: if (category == BookCategory.AUDIOBOOK) "Audible" else "Kindle",
        readingStatus = readingStatus,
        rating = rating,
        personalNotes = personalNotes.orEmpty(),
        publisherPrice = publisherPrice?.toString().orEmpty(),
        purchasePrice = purchasePrice?.toString().orEmpty(),
        purchasePriceSource = purchasePriceSource,
        isPurchasePriceManuallyEdited = purchasePrice != null && purchasePriceSource != PurchasePriceSource.ESTIMATED &&
            purchaseType != PurchaseType.GIFT && purchaseType != PurchaseType.BORROWED,
        purchaseType = purchaseType,
        estimatedResalePrice = estimatedResalePrice?.toString().orEmpty(),
        isLent = isLent,
        lentTo = lentTo.orEmpty(),
        metadataLocked = metadataLocked,
        dateAdded = dateAdded,
        dateStarted = dateStarted,
        dateFinished = dateFinished,
        absItemId = absItemId,
        progressPercent = progressPercent,
        lastAbsSyncAt = lastAbsSyncAt,
        kindleSource = kindleSource,
        kindleContentId = kindleContentId
    )
}
