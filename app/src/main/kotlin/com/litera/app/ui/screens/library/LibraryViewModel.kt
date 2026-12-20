package com.litera.app.ui.screens.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.litera.app.data.local.PreferencesManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.LibraryViewMode
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.SavedLibraryFilter
import com.litera.app.domain.repository.BookRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val bookRepository: BookRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _filter = MutableStateFlow(BookFilter())
    val filter: StateFlow<BookFilter> = _filter

    private val _sort = MutableStateFlow(BookSort.DATE_ADDED_DESC)
    val sort: StateFlow<BookSort> = _sort

    val viewMode: StateFlow<LibraryViewMode> = preferencesManager.viewMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryViewMode.GRID)

    val wishlistCount: StateFlow<Int> = bookRepository.observeWishlistBookCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val filteredCount: StateFlow<Int> = _filter.debounce(150)
        .flatMapLatest(bookRepository::observeFilteredBookCount)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val totalCount: StateFlow<Int> = bookRepository.observeOwnedBookCount()
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val availableGenres: StateFlow<List<String>> = bookRepository.observeAvailableOwnedGenres()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val availableShelves: StateFlow<List<String>> = bookRepository.observeAvailableOwnedShelves()
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val availableYears: StateFlow<List<Int>> = bookRepository.observeAvailableOwnedYears()
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val savedFilters: StateFlow<List<SavedLibraryFilter>> = preferencesManager.savedLibraryFilters
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeSavedFilterId: StateFlow<String?> = combine(
        _filter,
        _sort,
        savedFilters
    ) { curFilter, curSort, list ->
        list.firstOrNull { it.filter == curFilter && it.sort == curSort }?.id
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val pagedBooks: Flow<PagingData<Book>> = combine(
        _filter.debounce(150),
        _sort
    ) { f, s -> f to s }
        .flatMapLatest { (f, s) ->
            bookRepository.getPagedBooks(f, s)
        }
        .cachedIn(viewModelScope)

    fun updateQuery(query: String) {
        _filter.update { it.copy(query = query) }
    }

    fun setBookCategory(category: BookCategory?) {
        _filter.update { it.copy(bookCategory = category) }
    }

    fun setMediaType(mediaType: MediaType?) {
        _filter.update {
            it.copy(
                mediaType = mediaType,
                physicalFormat = if (mediaType == MediaType.DIGITAL) null else it.physicalFormat,
                digitalFormat = if (mediaType == MediaType.PHYSICAL) null else it.digitalFormat
            )
        }
    }

    fun setPhysicalFormat(format: PhysicalFormat?) {
        _filter.update { it.copy(physicalFormat = format) }
    }

    fun setDigitalFormat(format: DigitalFormat?) {
        _filter.update { it.copy(digitalFormat = format) }
    }

    fun setReadingStatus(status: ReadingStatus?) {
        val safeStatus = if (status == ReadingStatus.WISHLIST) null else status
        _filter.update { it.copy(readingStatus = safeStatus) }
    }

    fun setGenre(genre: String?) {
        _filter.update { it.copy(genre = genre) }
    }

    fun setLocation(location: String?) {
        _filter.update { it.copy(location = location) }
    }

    fun setPublishedYear(year: Int?) {
        _filter.update { it.copy(publishedYear = year) }
    }

    fun setMinRating(minRating: Float?) {
        _filter.update { it.copy(minRating = minRating) }
    }

    fun setLentOnly(lentOnly: Boolean) {
        _filter.update { it.copy(isLentOnly = lentOnly) }
    }

    fun setSort(sort: BookSort) {
        _sort.value = sort
    }

    fun resetFilters() {
        _filter.update { BookFilter(query = it.query) }
    }

    fun applySavedFilter(saved: SavedLibraryFilter) {
        _filter.value = saved.filter
        _sort.value = saved.sort
    }

    fun saveCurrentFilter(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val snapshot = SavedLibraryFilter(
            id = UUID.randomUUID().toString(),
            name = clean,
            filter = _filter.value,
            sort = _sort.value
        )
        viewModelScope.launch {
            preferencesManager.saveLibraryFilter(snapshot)
        }
    }

    fun deleteSavedFilter(id: String) {
        viewModelScope.launch {
            preferencesManager.deleteLibraryFilter(id)
        }
    }

    fun toggleViewMode() {
        viewModelScope.launch {
            val next = if (viewMode.value == LibraryViewMode.GRID) {
                LibraryViewMode.LIST
            } else {
                LibraryViewMode.GRID
            }
            preferencesManager.setViewMode(next)
        }
    }
}
