package com.litera.app.ui.screens.pal

import com.litera.app.domain.model.PurchasePriceSource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.ResalePriceEstimator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PalSortMode(val label: String) {
    MANUAL_PRIORITY("Priorité manuelle"),
    DATE_ADDED("Ajout récent"),
    TITLE_ASC("Titre (A-Z)"),
    AUTHOR_ASC("Auteur (A-Z)"),
    YEAR_DESC("Année (récent)"),
    RATING_DESC("Note (meilleure)"),
    PURCHASE_PRICE_DESC("Prix d'achat"),
    RESALE_VALUE_DESC("Valeur de revente"),
    PAGE_COUNT("Durée / Pages"),
    GENRE("Genre"),
    SUPPORT("Support")
}

enum class PalStatusFilter(val label: String) {
    DEFAULT("À lire (PAL)"),
    AVAILABLE_ONLY("Disponibles (non prêtés)"),
    INCLUDE_READING("À lire + En cours"),
    READING_ONLY("En cours"),
    LENT_ONLY("Prêtés")
}

enum class PalFormatFilter(val label: String) {
    ALL("Tous formats"),
    PHYSICAL("Physique"),
    EPUB("EPUB / Kindle"),
    AUDIO("Audio")
}

enum class PalLengthFilter(val label: String, val detail: String) {
    ALL("Toutes", "Toutes longueurs"),
    SHORT("Court", "< 250 p. ou < 5h"),
    MEDIUM("Moyen", "250–500 p. ou 5h–12h"),
    LONG("Long", "> 500 p. ou > 12h")
}

data class PalFilterState(
    val authorQuery: String = "",
    val selectedAuthor: String? = null,
    val statusFilter: PalStatusFilter = PalStatusFilter.DEFAULT,
    val category: BookCategory? = null,
    val format: PalFormatFilter = PalFormatFilter.ALL,
    val length: PalLengthFilter = PalLengthFilter.ALL,
    val shelf: String? = null,
    val saga: String? = null
) {
    val hasActiveFilters: Boolean
        get() = authorQuery.isNotBlank() ||
            selectedAuthor != null ||
            statusFilter != PalStatusFilter.DEFAULT ||
            category != null ||
            format != PalFormatFilter.ALL ||
            length != PalLengthFilter.ALL ||
            shelf != null ||
            saga != null

    val activeAdvancedCount: Int
        get() {
            var count = 0
            if (authorQuery.isNotBlank() || selectedAuthor != null) count++
            if (statusFilter != PalStatusFilter.DEFAULT) count++
            if (format != PalFormatFilter.ALL) count++
            if (length != PalLengthFilter.ALL) count++
            if (shelf != null) count++
            if (saga != null) count++
            return count
        }
}

@HiltViewModel
class PalViewModel @Inject constructor(
    private val bookRepository: BookRepository,
    private val resalePriceEstimator: ResalePriceEstimator
) : ViewModel() {

    private val _sortMode = MutableStateFlow(PalSortMode.MANUAL_PRIORITY)
    val sortMode: StateFlow<PalSortMode> = _sortMode

    private val _filterState = MutableStateFlow(PalFilterState())
    val filterState: StateFlow<PalFilterState> = _filterState

    val selectedCategory: StateFlow<BookCategory?> = _filterState
        .map { it.category }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private val allBooks = bookRepository.observeAllBooks()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val palRelevantBooks = allBooks
        .map { books ->
            books.filter {
                it.readingStatus == ReadingStatus.TO_READ ||
                    it.readingStatus == ReadingStatus.READING ||
                    it.readingStatus == ReadingStatus.WISHLIST
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val unfilteredToReadCount: StateFlow<Int> = allBooks
        .map { books -> books.count { it.readingStatus == ReadingStatus.TO_READ } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, 0)

    val unfilteredWishlistCount: StateFlow<Int> = allBooks
        .map { books -> books.count { it.readingStatus == ReadingStatus.WISHLIST } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, 0)

    val availableAuthors: StateFlow<List<String>> = palRelevantBooks
        .map { books ->
            books.flatMap { it.authors }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sortedBy { it.lowercase() }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val availableShelves: StateFlow<List<String>> = palRelevantBooks
        .map { books ->
            books.mapNotNull { it.location?.trim()?.takeIf { loc -> loc.isNotEmpty() } }
                .distinct()
                .sortedBy { it.lowercase() }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val availableSagas: StateFlow<List<String>> = palRelevantBooks
        .map { books ->
            books.mapNotNull { it.seriesName?.trim()?.takeIf { s -> s.isNotEmpty() } }
                .distinct()
                .sortedBy { it.lowercase() }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val toReadBooks: StateFlow<List<Book>> = combine(allBooks, _sortMode, _filterState) { books, sort, f ->
        val statusFiltered = books.filter { book ->
            when (f.statusFilter) {
                PalStatusFilter.DEFAULT -> book.readingStatus == ReadingStatus.TO_READ
                PalStatusFilter.AVAILABLE_ONLY -> book.readingStatus == ReadingStatus.TO_READ && !book.isLent
                PalStatusFilter.INCLUDE_READING ->
                    book.readingStatus == ReadingStatus.TO_READ || book.readingStatus == ReadingStatus.READING
                PalStatusFilter.READING_ONLY -> book.readingStatus == ReadingStatus.READING
                PalStatusFilter.LENT_ONLY ->
                    book.isLent && (book.readingStatus == ReadingStatus.TO_READ || book.readingStatus == ReadingStatus.READING)
            }
        }
        val filtered = statusFiltered.filter { matchesCommonFilters(it, f) }
        sortPalBooks(filtered, sort)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val wishlistBooks: StateFlow<List<Book>> = combine(allBooks, _sortMode, _filterState) { books, sort, f ->
        val filtered = books.filter {
            it.readingStatus == ReadingStatus.WISHLIST && matchesCommonFilters(it, f)
        }
        if (sort == PalSortMode.MANUAL_PRIORITY) {
            filtered.sortedByDescending { it.dateAdded }
        } else {
            sortPalBooks(filtered, sort)
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private fun matchesCommonFilters(book: Book, f: PalFilterState): Boolean {
        if (f.category != null && book.category != f.category) return false

        if (f.selectedAuthor != null) {
            val hasAuthor = book.authors.any { it.trim().equals(f.selectedAuthor, ignoreCase = true) }
            if (!hasAuthor) return false
        }

        val q = f.authorQuery.trim()
        if (q.isNotEmpty()) {
            val matchAuthor = book.authors.any { it.contains(q, ignoreCase = true) }
            val matchTitle = book.title.contains(q, ignoreCase = true)
            val matchSaga = book.seriesName?.contains(q, ignoreCase = true) == true
            if (!matchAuthor && !matchTitle && !matchSaga) return false
        }

        when (f.format) {
            PalFormatFilter.ALL -> Unit
            PalFormatFilter.PHYSICAL -> {
                if (book.mediaType != MediaType.PHYSICAL || book.category == BookCategory.AUDIOBOOK) return false
            }
            PalFormatFilter.EPUB -> {
                if (book.mediaType != MediaType.DIGITAL || book.category == BookCategory.AUDIOBOOK) return false
            }
            PalFormatFilter.AUDIO -> {
                if (book.category != BookCategory.AUDIOBOOK && book.digitalFormat != DigitalFormat.AUDIOBOOK) return false
            }
        }

        if (f.length != PalLengthFilter.ALL) {
            val matchesLen = if (book.category == BookCategory.AUDIOBOOK) {
                val mins = book.durationMinutes ?: return false
                when (f.length) {
                    PalLengthFilter.SHORT -> mins < 300
                    PalLengthFilter.MEDIUM -> mins in 300..720
                    PalLengthFilter.LONG -> mins > 720
                    PalLengthFilter.ALL -> true
                }
            } else {
                val pages = book.pageCount ?: return false
                when (f.length) {
                    PalLengthFilter.SHORT -> pages < 250
                    PalLengthFilter.MEDIUM -> pages in 250..500
                    PalLengthFilter.LONG -> pages > 500
                    PalLengthFilter.ALL -> true
                }
            }
            if (!matchesLen) return false
        }

        if (f.shelf != null && !book.location.equals(f.shelf, ignoreCase = true)) return false
        if (f.saga != null && !book.seriesName.equals(f.saga, ignoreCase = true)) return false

        return true
    }

    private fun sortPalBooks(books: List<Book>, sort: PalSortMode): List<Book> = when (sort) {
        PalSortMode.MANUAL_PRIORITY -> books.sortedWith(
            compareByDescending<Book> { it.palPriority }.thenByDescending { it.dateAdded }
        )
        PalSortMode.DATE_ADDED -> books.sortedByDescending { it.dateAdded }
        PalSortMode.TITLE_ASC -> books.sortedBy { it.title.lowercase() }
        PalSortMode.AUTHOR_ASC -> books.sortedWith(
            compareBy<Book> { it.authors.firstOrNull()?.lowercase() ?: "zzz" }.thenBy { it.title.lowercase() }
        )
        PalSortMode.YEAR_DESC -> books.sortedWith(
            compareByDescending<Book> { it.publishedYear ?: 0 }.thenBy { it.title.lowercase() }
        )
        PalSortMode.RATING_DESC -> books.sortedWith(
            compareByDescending<Book> { it.rating }.thenByDescending { it.dateAdded }
        )
        PalSortMode.PURCHASE_PRICE_DESC -> books.sortedByDescending { it.purchasePrice ?: 0.0 }
        PalSortMode.RESALE_VALUE_DESC -> books.sortedByDescending { it.estimatedResalePrice ?: 0.0 }
        PalSortMode.GENRE -> books.sortedWith(
            compareBy<Book> { it.genres.firstOrNull()?.lowercase() ?: "zzz" }.thenBy { it.title.lowercase() }
        )
        PalSortMode.PAGE_COUNT -> books.sortedBy { it.durationMinutes ?: it.pageCount ?: Int.MAX_VALUE }
        PalSortMode.SUPPORT -> books.sortedWith(
            compareBy<Book> { it.mediaType.label }.thenBy { it.title.lowercase() }
        )
    }

    fun setSortMode(mode: PalSortMode) {
        _sortMode.value = mode
    }

    fun setSelectedCategory(category: BookCategory?) {
        _filterState.update { it.copy(category = category) }
    }

    fun setAuthorQuery(query: String) {
        _filterState.update { it.copy(authorQuery = query) }
    }

    fun setSelectedAuthor(author: String?) {
        _filterState.update { it.copy(selectedAuthor = author) }
    }

    fun setStatusFilter(status: PalStatusFilter) {
        _filterState.update { it.copy(statusFilter = status) }
    }

    fun setFormatFilter(format: PalFormatFilter) {
        _filterState.update { it.copy(format = format) }
    }

    fun setLengthFilter(length: PalLengthFilter) {
        _filterState.update { it.copy(length = length) }
    }

    fun setShelfFilter(shelf: String?) {
        _filterState.update { it.copy(shelf = shelf) }
    }

    fun setSagaFilter(saga: String?) {
        _filterState.update { it.copy(saga = saga) }
    }

    fun resetFilters() {
        _filterState.value = PalFilterState()
    }

    fun moveToTop(book: Book) {
        val current = toReadBooks.value
        val reordered = listOf(book.id) + current.filter { it.id != book.id }.map { it.id }
        persistPriorityOrder(reordered)
    }

    fun persistPriorityOrder(orderedBookIds: List<String>) {
        if (orderedBookIds.isEmpty()) return
        viewModelScope.launch {
            val total = orderedBookIds.size
            orderedBookIds.forEachIndexed { idx, id ->
                bookRepository.updatePalPriority(id, (total - idx) * 10)
            }
        }
    }

    fun removeFromPal(book: Book) {
        viewModelScope.launch {
            bookRepository.upsertBook(
                book.copy(readingStatus = ReadingStatus.ABANDONED)
            )
        }
    }

    fun startReading(book: Book) {
        viewModelScope.launch {
            bookRepository.upsertBook(
                book.copy(
                    readingStatus = ReadingStatus.READING,
                    dateStarted = book.dateStarted ?: System.currentTimeMillis()
                )
            )
        }
    }

    fun markAsRead(book: Book, rating: Float) {
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            bookRepository.upsertBook(
                book.copy(
                    readingStatus = ReadingStatus.READ,
                    rating = rating,
                    dateFinished = book.dateFinished ?: now
                )
            )
        }
    }

    fun markWishlistAsPurchased(
        book: Book,
        mediaType: MediaType,
        physicalFormat: PhysicalFormat?,
        digitalFormat: DigitalFormat?,
        purchaseType: PurchaseType,
        purchasePrice: Double?
    ) {
        viewModelScope.launch {
            var updated = book.copy(
                readingStatus = ReadingStatus.TO_READ,
                mediaType = mediaType,
                physicalFormat = if (mediaType == MediaType.PHYSICAL) (physicalFormat ?: PhysicalFormat.BROCHE) else null,
                digitalFormat = if (mediaType == MediaType.DIGITAL) {
                    digitalFormat ?: if (book.category == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK else DigitalFormat.KINDLE_AZW
                } else null,
                platform = if (mediaType == MediaType.DIGITAL) {
                    book.platform?.takeIf { it.isNotBlank() }
                        ?: if (book.category == BookCategory.AUDIOBOOK) "Audible" else "Kindle"
                } else null,
                purchaseType = purchaseType,
                purchasePrice = purchasePrice,
                purchasePriceSource = if (purchasePrice != null || purchaseType == PurchaseType.GIFT ||
                    purchaseType == PurchaseType.BORROWED
                ) PurchasePriceSource.CONFIRMED else PurchasePriceSource.UNKNOWN,
                dateAdded = System.currentTimeMillis()
            )
            if (mediaType == MediaType.PHYSICAL && updated.estimatedResalePrice == null) {
                val est = resalePriceEstimator.estimateResalePrice(updated)
                if (est.isResalable) {
                    updated = updated.copy(
                        estimatedResalePrice = est.averagePrice,
                        resalePriceLastUpdated = est.updatedAt
                    )
                }
            }
            bookRepository.upsertBook(updated)
        }
    }
}
