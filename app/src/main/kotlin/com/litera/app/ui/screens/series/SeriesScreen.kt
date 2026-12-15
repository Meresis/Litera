package com.litera.app.ui.screens.series

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.SeriesSummary
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.SagaRepository
import com.litera.app.domain.util.LibraryAnalytics
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.ui.components.AdaptiveCoverBox
import com.litera.app.ui.components.BookCategoryBadge
import com.litera.app.ui.components.FormatBadge
import com.litera.app.ui.components.LiteraSectionTopBar
import com.litera.app.ui.components.PillBadge
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedShelf
import com.litera.app.ui.i18n.localizedShortLabel
import com.litera.app.ui.i18n.localizedVolumeLabel
import com.litera.app.ui.screens.pal.MediaFilterChipRow
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SeriesSortMode(val label: String) {
    NAME_ASC("Nom (A-Z)"),
    NAME_DESC("Nom (Z-A)"),
    DATE_ADDED_DESC("Ajout récent"),
    BOOK_COUNT_DESC("Nombre de livres"),
    AUTHOR_ASC("Auteur (A-Z)"),
    YEAR_DESC("Année (récent)"),
    RATING_DESC("Note (meilleure)"),
    PURCHASE_PRICE_DESC("Prix d'achat"),
    RESALE_VALUE_DESC("Valeur de revente"),
    READ_PROGRESS_DESC("Progression / lus")
}

@HiltViewModel
class SeriesViewModel @Inject constructor(
    private val bookRepository: BookRepository,
    private val sagaRepository: SagaRepository
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow<BookCategory?>(null)
    val selectedCategory: StateFlow<BookCategory?> = _selectedCategory

    private val _sortMode = MutableStateFlow(SeriesSortMode.NAME_ASC)
    val sortMode: StateFlow<SeriesSortMode> = _sortMode

    private val rawBooks: StateFlow<List<Book>> = bookRepository.observeAllBooks()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allBooks: StateFlow<List<Book>> = bookRepository.observeOwnedBooks()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val allSagas = sagaRepository.observeAllSagas()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val seriesSummaries: StateFlow<List<SeriesSummary>> = combine(
        rawBooks,
        allSagas,
        _selectedCategory,
        _sortMode
    ) { books, sagas, category, sort ->
        val grouped = LibraryAnalytics.groupBySeries(books, sagas)
        val filtered = if (category == null) grouped else grouped.filter { it.mediaType == category }
        sortSeriesSummaries(filtered, sort)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Étagères paramétrées (physiques & numériques), indépendantes des Sagas. */
    val shelfGroups: StateFlow<List<Pair<String, List<Book>>>> = combine(
        allBooks,
        _selectedCategory,
        _sortMode
    ) { books, category, sort ->
        val filtered = if (category == null) books else books.filter { it.category == category }
        val grouped = LibraryAnalytics.groupByShelf(filtered)
        sortShelfGroups(grouped, sort)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun setSelectedCategory(category: BookCategory?) {
        _selectedCategory.value = category
    }

    fun setSortMode(mode: SeriesSortMode) {
        _sortMode.value = mode
    }

    private fun sortSeriesSummaries(list: List<SeriesSummary>, sort: SeriesSortMode): List<SeriesSummary> = when (sort) {
        SeriesSortMode.NAME_ASC -> list.sortedBy { it.seriesName.lowercase() }
        SeriesSortMode.NAME_DESC -> list.sortedByDescending { it.seriesName.lowercase() }
        SeriesSortMode.DATE_ADDED_DESC -> list.sortedByDescending { s -> s.books.maxOfOrNull { it.dateAdded } ?: 0L }
        SeriesSortMode.BOOK_COUNT_DESC -> list.sortedWith(
            compareByDescending<SeriesSummary> { it.books.size }.thenBy { it.seriesName.lowercase() }
        )
        SeriesSortMode.AUTHOR_ASC -> list.sortedWith(
            compareBy<SeriesSummary> { s ->
                s.books.firstNotNullOfOrNull { b -> b.authors.firstOrNull()?.lowercase() } ?: "zzz"
            }.thenBy { it.seriesName.lowercase() }
        )
        SeriesSortMode.YEAR_DESC -> list.sortedWith(
            compareByDescending<SeriesSummary> { s -> s.books.maxOfOrNull { it.publishedYear ?: 0 } ?: 0 }
                .thenBy { it.seriesName.lowercase() }
        )
        SeriesSortMode.RATING_DESC -> list.sortedWith(
            compareByDescending<SeriesSummary> { s ->
                val rated = s.books.filter { it.rating > 0f }
                if (rated.isEmpty()) 0.0 else rated.sumOf { it.rating.toDouble() } / rated.size.toDouble()
            }.thenBy { it.seriesName.lowercase() }
        )
        SeriesSortMode.PURCHASE_PRICE_DESC -> list.sortedWith(
            compareByDescending<SeriesSummary> { s -> s.books.sumOf { it.purchasePrice ?: 0.0 } }
                .thenBy { it.seriesName.lowercase() }
        )
        SeriesSortMode.RESALE_VALUE_DESC -> list.sortedWith(
            compareByDescending<SeriesSummary> { s -> s.books.sumOf { it.estimatedResalePrice ?: 0.0 } }
                .thenBy { it.seriesName.lowercase() }
        )
        SeriesSortMode.READ_PROGRESS_DESC -> list.sortedWith(
            compareByDescending<SeriesSummary> { s ->
                val target = (s.totalExpectedVolumes ?: s.books.size).coerceAtLeast(1)
                s.readCount.toDouble() / target.toDouble()
            }.thenByDescending { it.readCount }.thenBy { it.seriesName.lowercase() }
        )
    }

    private fun sortShelfGroups(
        groups: List<Pair<String, List<Book>>>,
        sort: SeriesSortMode
    ): List<Pair<String, List<Book>>> {
        val sortedInner = groups.map { (shelf, books) -> shelf to sortBooksInsideShelf(books, sort) }
        val unassigned = sortedInner.filter { it.first == LibraryAnalytics.UNASSIGNED_SHELF_LABEL }
        val nonEmpty = sortedInner.filter { it.first != LibraryAnalytics.UNASSIGNED_SHELF_LABEL && it.second.isNotEmpty() }
        val empty = sortedInner.filter { it.first != LibraryAnalytics.UNASSIGNED_SHELF_LABEL && it.second.isEmpty() }

        val sortedNonEmpty = when (sort) {
            SeriesSortMode.NAME_ASC -> nonEmpty.sortedBy { it.first.lowercase() }
            SeriesSortMode.NAME_DESC -> nonEmpty.sortedByDescending { it.first.lowercase() }
            SeriesSortMode.DATE_ADDED_DESC -> nonEmpty.sortedByDescending { (_, b) -> b.maxOfOrNull { it.dateAdded } ?: 0L }
            SeriesSortMode.BOOK_COUNT_DESC -> nonEmpty.sortedWith(
                compareByDescending<Pair<String, List<Book>>> { it.second.size }.thenBy { it.first.lowercase() }
            )
            SeriesSortMode.AUTHOR_ASC -> nonEmpty.sortedWith(
                compareBy<Pair<String, List<Book>>> { (_, b) ->
                    b.firstNotNullOfOrNull { it.authors.firstOrNull()?.lowercase() } ?: "zzz"
                }.thenBy { it.first.lowercase() }
            )
            SeriesSortMode.YEAR_DESC -> nonEmpty.sortedWith(
                compareByDescending<Pair<String, List<Book>>> { (_, b) -> b.maxOfOrNull { it.publishedYear ?: 0 } ?: 0 }
                    .thenBy { it.first.lowercase() }
            )
            SeriesSortMode.RATING_DESC -> nonEmpty.sortedWith(
                compareByDescending<Pair<String, List<Book>>> { (_, b) ->
                    val rated = b.filter { it.rating > 0f }
                    if (rated.isEmpty()) 0.0 else rated.sumOf { it.rating.toDouble() } / rated.size.toDouble()
                }.thenBy { it.first.lowercase() }
            )
            SeriesSortMode.PURCHASE_PRICE_DESC -> nonEmpty.sortedWith(
                compareByDescending<Pair<String, List<Book>>> { (_, b) -> b.sumOf { it.purchasePrice ?: 0.0 } }
                    .thenBy { it.first.lowercase() }
            )
            SeriesSortMode.RESALE_VALUE_DESC -> nonEmpty.sortedWith(
                compareByDescending<Pair<String, List<Book>>> { (_, b) -> b.sumOf { it.estimatedResalePrice ?: 0.0 } }
                    .thenBy { it.first.lowercase() }
            )
            SeriesSortMode.READ_PROGRESS_DESC -> nonEmpty.sortedWith(
                compareByDescending<Pair<String, List<Book>>> { (_, b) ->
                    if (b.isEmpty()) 0.0 else b.count { it.readingStatus == com.litera.app.domain.model.ReadingStatus.READ }.toDouble() / b.size.toDouble()
                }.thenBy { it.first.lowercase() }
            )
        }
        val sortedEmpty = if (sort == SeriesSortMode.NAME_DESC) {
            empty.sortedByDescending { it.first.lowercase() }
        } else {
            empty.sortedBy { it.first.lowercase() }
        }
        return sortedNonEmpty + sortedEmpty + unassigned
    }

    private fun sortBooksInsideShelf(books: List<Book>, sort: SeriesSortMode): List<Book> = when (sort) {
        SeriesSortMode.NAME_ASC -> books.sortedBy { it.title.lowercase() }
        SeriesSortMode.NAME_DESC -> books.sortedByDescending { it.title.lowercase() }
        SeriesSortMode.DATE_ADDED_DESC -> books.sortedByDescending { it.dateAdded }
        SeriesSortMode.BOOK_COUNT_DESC -> books.sortedBy { it.title.lowercase() }
        SeriesSortMode.AUTHOR_ASC -> books.sortedWith(
            compareBy<Book> { it.authors.firstOrNull()?.lowercase() ?: "zzz" }.thenBy { it.title.lowercase() }
        )
        SeriesSortMode.YEAR_DESC -> books.sortedWith(
            compareByDescending<Book> { it.publishedYear ?: 0 }.thenBy { it.title.lowercase() }
        )
        SeriesSortMode.RATING_DESC -> books.sortedWith(
            compareByDescending<Book> { it.rating }.thenByDescending { it.dateAdded }
        )
        SeriesSortMode.PURCHASE_PRICE_DESC -> books.sortedByDescending { it.purchasePrice ?: 0.0 }
        SeriesSortMode.RESALE_VALUE_DESC -> books.sortedByDescending { it.estimatedResalePrice ?: 0.0 }
        SeriesSortMode.READ_PROGRESS_DESC -> books.sortedWith(
            compareByDescending<Book> { it.readingStatus == com.litera.app.domain.model.ReadingStatus.READ }
                .thenBy { it.title.lowercase() }
        )
    }

    fun createManualSaga(
        name: String,
        mediaType: BookCategory,
        totalExpectedVolumes: Int?,
        description: String?,
        selectedBooksWithVolumes: List<Pair<String, Double?>>,
        onCreated: (Long) -> Unit
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val saga = sagaRepository.createSagaWithBooks(
                name = name,
                mediaType = mediaType,
                totalExpectedVolumes = totalExpectedVolumes,
                description = description,
                selectedBooksWithVolumes = selectedBooksWithVolumes
            )
            onCreated(saga.id)
        }
    }

    fun assignShelfToBooks(shelfName: String, bookIds: List<String>) {
        val clean = shelfName.trim()
        if (clean.isEmpty() || bookIds.isEmpty()) return
        viewModelScope.launch {
            val targets = allBooks.value.filter { it.id in bookIds }
                .map { it.copy(location = clean) }
            if (targets.isNotEmpty()) {
                bookRepository.upsertBooks(targets, triggerBackup = true)
            }
        }
    }

    fun openSummary(summary: SeriesSummary, onOpenSaga: (Long) -> Unit) {
        val existingId = summary.sagaId
        if (existingId != null) {
            onOpenSaga(existingId)
            return
        }
        viewModelScope.launch {
            val saga = sagaRepository.findOrCreateSaga(
                name = summary.seriesName,
                mediaType = summary.mediaType,
                totalExpectedVolumes = summary.totalExpectedVolumes,
                coverUrl = summary.coverUrl
            )
            onOpenSaga(saga.id)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesScreen(
    onOpenBook: (String) -> Unit,
    onOpenSaga: (Long) -> Unit,
    viewModel: SeriesViewModel = hiltViewModel()
) {
    val series by viewModel.seriesSummaries.collectAsStateWithLifecycle()
    val shelves by viewModel.shelfGroups.collectAsStateWithLifecycle()
    val allBooks by viewModel.allBooks.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()

    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateSagaDialog by remember { mutableStateOf(false) }
    var showCreateShelfDialog by remember { mutableStateOf(false) }
    var inspectedShelf by remember { mutableStateOf<Pair<String, List<Book>>?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Sagas, 1 = Étagères

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val sagasListState = rememberLazyListState()
    val shelvesListState = rememberLazyListState()
    val isFabExpanded by remember(selectedTab) {
        derivedStateOf {
            if (selectedTab == 0) {
                sagasListState.firstVisibleItemIndex == 0
            } else {
                shelvesListState.firstVisibleItemIndex == 0
            }
        }
    }

    val filledShelvesCount = remember(shelves) {
        shelves.count { it.first != LibraryAnalytics.UNASSIGNED_SHELF_LABEL && it.second.isNotEmpty() }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                LiteraSectionTopBar(
                    title = stringResource(R.string.series_title),
                    subtitle = if (selectedTab == 0) {
                        pluralStringResource(R.plurals.saga_count, series.size, series.size)
                    } else {
                        pluralStringResource(
                            R.plurals.active_shelf_count,
                            filledShelvesCount,
                            filledShelvesCount
                        )
                    },
                    scrollBehavior = scrollBehavior,
                    actions = {
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.series_sort_cd)
                                )
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                SeriesSortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = mode.localizedLabel(),
                                                fontWeight = if (sortMode == mode) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        },
                                        trailingIcon = {
                                            if (sortMode == mode) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        },
                                        onClick = {
                                            viewModel.setSortMode(mode)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                )

                // Ordre harmonisé avec PAL : PrimaryTabRow au-dessus des FilterChips
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = {
                            Text(
                                stringResource(R.string.series_tab_sagas, series.size),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = {
                            Text(
                                stringResource(R.string.series_tab_shelves, filledShelvesCount),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                MediaFilterChipRow(
                    selected = selectedCategory,
                    onSelect = viewModel::setSelectedCategory
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (selectedTab == 0) showCreateSagaDialog = true else showCreateShelfDialog = true
                },
                expanded = isFabExpanded,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = {
                    Text(
                        stringResource(
                            if (selectedTab == 0) R.string.series_new_saga else R.string.series_new_shelf
                        ),
                        maxLines = 1
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (selectedTab == 1) {
                if (shelves.isEmpty()) {
                    EmptySeriesHint(
                        text = stringResource(R.string.series_empty_shelves),
                        ctaLabel = stringResource(R.string.series_new_shelf),
                        onCtaClick = { showCreateShelfDialog = true }
                    )
                } else {
                    LazyColumn(
                        state = shelvesListState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(shelves, key = { "shelf_${it.first}" }) { shelfEntry ->
                            val (shelfName, books) = shelfEntry
                            ShelfCard(
                                shelfName = shelfName,
                                books = books,
                                onOpenShelf = { inspectedShelf = shelfEntry },
                                onOpenBook = onOpenBook
                            )
                        }
                    }
                }
            } else {
                if (series.isEmpty()) {
                    EmptySeriesHint(
                        text = stringResource(R.string.series_empty_sagas),
                        ctaLabel = stringResource(R.string.series_new_saga),
                        onCtaClick = { showCreateSagaDialog = true }
                    )
                } else {
                    LazyColumn(
                        state = sagasListState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(series, key = { it.sagaId?.let { id -> "saga_$id" } ?: it.seriesName }) { summary ->
                            SeriesCard(
                                summary = summary,
                                onOpenSaga = { viewModel.openSummary(summary, onOpenSaga) },
                                onOpenBook = onOpenBook
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateSagaDialog) {
        CreateSagaDialog(
            availableBooks = allBooks,
            initialMediaType = selectedCategory ?: BookCategory.BOOK,
            onDismiss = { showCreateSagaDialog = false },
            onConfirm = { name, mediaType, expectedCount, desc, selectedBooks ->
                showCreateSagaDialog = false
                viewModel.createManualSaga(
                    name = name,
                    mediaType = mediaType,
                    totalExpectedVolumes = expectedCount,
                    description = desc,
                    selectedBooksWithVolumes = selectedBooks,
                    onCreated = onOpenSaga
                )
            }
        )
    }

    if (showCreateShelfDialog) {
        CreateShelfDialog(
            availableBooks = allBooks,
            onDismiss = { showCreateShelfDialog = false },
            onConfirm = { shelfName, selectedIds ->
                showCreateShelfDialog = false
                viewModel.assignShelfToBooks(shelfName, selectedIds)
            }
        )
    }

    inspectedShelf?.let { (shelfName, shelfBooks) ->
        ShelfDetailBottomSheet(
            shelfName = shelfName,
            books = shelfBooks,
            onDismiss = { inspectedShelf = null },
            onOpenBook = { bookId ->
                inspectedShelf = null
                onOpenBook(bookId)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesCard(
    summary: SeriesSummary,
    onOpenSaga: () -> Unit,
    onOpenBook: (String) -> Unit
) {
    val totalExpected = summary.totalExpectedVolumes
    val readPart = pluralStringResource(R.plurals.read_volume_count, summary.readCount, summary.readCount)
    val progressLabel = if (totalExpected != null && totalExpected > 0) {
        stringResource(R.string.series_progress_expected, summary.books.size, totalExpected, readPart)
    } else {
        stringResource(
            R.string.series_progress_open,
            pluralStringResource(R.plurals.volume_count, summary.books.size, summary.books.size),
            readPart
        )
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenSaga)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = summary.seriesName,
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = LocalLiteraDisplayFont.current,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BookCategoryBadge(category = summary.mediaType)
                        PillBadge(
                            text = progressLabel,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.series_view_saga_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (totalExpected != null && totalExpected > 0) {
                LinearProgressIndicator(
                    progress = { (summary.books.size.toFloat() / totalExpected.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (summary.missingIntegerVolumes.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.missingIntegerVolumes.take(6).forEach { missingVol ->
                        FormatBadge(text = stringResource(R.string.series_missing_volume, missingVol))
                    }
                    if (summary.missingIntegerVolumes.size > 6) {
                        FormatBadge(text = stringResource(R.string.series_more_missing, summary.missingIntegerVolumes.size - 6))
                    }
                }
            }

            if (summary.books.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(summary.books, key = { it.id }) { book ->
                        Column(
                            modifier = Modifier
                                .width(84.dp)
                                .clickable { onOpenBook(book.id) },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AdaptiveCoverBox(
                                book = book,
                                width = 84.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val volLabel = localizedVolumeLabel(book.seriesVolume) ?: book.title
                            Text(
                                text = volLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfCard(
    shelfName: String,
    books: List<Book>,
    onOpenShelf: () -> Unit,
    onOpenBook: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenShelf)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = localizedShelf(shelfName),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                PillBadge(
                    text = "${books.size}",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.series_view_shelf_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (books.isEmpty()) {
                Text(
                    text = stringResource(R.string.series_shelf_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(books, key = { it.id }) { book ->
                        Column(
                            modifier = Modifier
                                .width(80.dp)
                                .clickable { onOpenBook(book.id) }
                        ) {
                            AdaptiveCoverBox(
                                book = book,
                                width = 80.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            // Toujours afficher le titre du livre (et non l'auteur) sous la couverture
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShelfDetailBottomSheet(
    shelfName: String,
    books: List<Book>,
    onDismiss: () -> Unit,
    onOpenBook: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = localizedShelf(shelfName),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
            Text(
                text = pluralStringResource(R.plurals.book_count, books.size, books.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            if (books.isEmpty()) {
                Text(
                    text = stringResource(R.string.series_shelf_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp)
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(books, key = { it.id }) { book ->
                        ListItem(
                            leadingContent = {
                                AdaptiveCoverBox(book = book, width = 44.dp, cornerRadius = 6.dp)
                            },
                            headlineContent = {
                                Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(
                                    book.authors.joinToString(", ").ifBlank { stringResource(R.string.label_unknown_author) },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                            },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.clickable { onOpenBook(book.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateShelfDialog(
    availableBooks: List<Book>,
    onDismiss: () -> Unit,
    onConfirm: (shelfName: String, bookIds: List<String>) -> Unit
) {
    var shelfName by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    val filtered = remember(availableBooks, search) {
        val q = search.trim()
        val sorted = availableBooks.sortedBy { it.title.lowercase() }
        if (q.isEmpty()) sorted else sorted.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.authors.any { a -> a.contains(q, ignoreCase = true) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.series_shelf_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = shelfName,
                    onValueChange = { shelfName = it },
                    label = { Text(stringResource(R.string.series_shelf_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.series_shelf_books_to_place, selectedIds.size),
                    style = MaterialTheme.typography.labelLarge
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(R.string.series_search_book_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    filtered.take(25).forEach { book ->
                        val checked = book.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(book.id) else selectedIds.add(book.id)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) {
                                        if (book.id !in selectedIds) selectedIds.add(book.id)
                                    } else {
                                        selectedIds.remove(book.id)
                                    }
                                }
                            )
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(shelfName.trim(), selectedIds.toList()) },
                enabled = shelfName.isNotBlank() && selectedIds.isNotEmpty()
            ) {
                Text(stringResource(R.string.action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateSagaDialog(
    availableBooks: List<Book>,
    initialMediaType: BookCategory,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        mediaType: BookCategory,
        totalExpectedVolumes: Int?,
        description: String?,
        selectedBooks: List<Pair<String, Double?>>
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var mediaType by remember { mutableStateOf(initialMediaType) }
    var expectedText by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var bookSearch by remember { mutableStateOf("") }
    val selectedBookVolumes = remember { mutableStateMapOf<String, String>() }

    val filteredBooks = remember(availableBooks, bookSearch) {
        val q = bookSearch.trim()
        val base = availableBooks.sortedBy { it.title.lowercase() }
        if (q.isEmpty()) base else base.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.authors.any { a -> a.contains(q, ignoreCase = true) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.series_saga_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.series_saga_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = expectedText,
                        onValueChange = { expectedText = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.series_saga_expected_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(stringResource(R.string.pal_sheet_advanced_media_type), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BookCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = mediaType == cat,
                            onClick = { mediaType = cat },
                            label = { Text(cat.localizedShortLabel()) }
                        )
                    }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.series_saga_description_opt)) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.series_saga_attach_label, selectedBookVolumes.size),
                    style = MaterialTheme.typography.labelLarge
                )
                OutlinedTextField(
                    value = bookSearch,
                    onValueChange = { bookSearch = it },
                    placeholder = { Text(stringResource(R.string.series_filter_library_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    filteredBooks.take(25).forEach { book ->
                        val isChecked = book.id in selectedBookVolumes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isChecked) {
                                        selectedBookVolumes.remove(book.id)
                                    } else {
                                        selectedBookVolumes[book.id] = book.seriesVolume?.let {
                                            if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                                        }.orEmpty()
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        selectedBookVolumes[book.id] = book.seriesVolume?.let {
                                            if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                                        }.orEmpty()
                                    } else {
                                        selectedBookVolumes.remove(book.id)
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (book.authors.isNotEmpty()) {
                                    Text(
                                        text = book.authors.joinToString(", "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isChecked) {
                                OutlinedTextField(
                                    value = selectedBookVolumes[book.id].orEmpty(),
                                    onValueChange = { v -> selectedBookVolumes[book.id] = v },
                                    label = { Text(stringResource(R.string.label_volume_short_field)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.width(64.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val selected = selectedBookVolumes.entries.map { (id, volStr) ->
                        id to volStr.replace(',', '.').toDoubleOrNull()
                    }
                    onConfirm(
                        name.trim(),
                        mediaType,
                        expectedText.toIntOrNull(),
                        description.trim().takeIf { it.isNotEmpty() },
                        selected
                    )
                },
                enabled = name.isNotBlank()
            ) {
                Text(stringResource(R.string.action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun EmptySeriesHint(
    text: String,
    ctaLabel: String,
    onCtaClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Rounded.CollectionsBookmark,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(onClick = onCtaClick) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(ctaLabel)
        }
    }
}
