package com.litera.app.ui.screens.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.litera.app.R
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
import com.litera.app.domain.model.hasActiveCriteria
import com.litera.app.domain.util.LocaleFormatter
import com.litera.app.ui.components.AdaptiveCoverBox
import com.litera.app.ui.components.AudiobookProgressSection
import com.litera.app.ui.components.BookCoverImage
import com.litera.app.ui.components.FormatBadge
import com.litera.app.ui.components.LiteraSectionTopBar
import com.litera.app.ui.components.ReadingStatusBadge
import com.litera.app.ui.components.StarRatingBar
import com.litera.app.ui.i18n.localizedDuration
import com.litera.app.ui.i18n.localizedGenre
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedShelf
import com.litera.app.ui.i18n.localizedShortLabel
import com.litera.app.ui.theme.LocalLiteraDisplayFont

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenBook: (String) -> Unit,
    onOpenManualAdd: () -> Unit,
    onOpenWishlist: () -> Unit,
    onOpenScanner: () -> Unit = {},
    onScrollingDownChanged: (Boolean) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val wishlistCount by viewModel.wishlistCount.collectAsStateWithLifecycle()
    val filteredCount by viewModel.filteredCount.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalCount.collectAsStateWithLifecycle()
    val availableGenres by viewModel.availableGenres.collectAsStateWithLifecycle()
    val availableShelves by viewModel.availableShelves.collectAsStateWithLifecycle()
    val availableYears by viewModel.availableYears.collectAsStateWithLifecycle()
    val savedFilters by viewModel.savedFilters.collectAsStateWithLifecycle()
    val activeSavedFilterId by viewModel.activeSavedFilterId.collectAsStateWithLifecycle()
    val pagedBooks: LazyPagingItems<Book> = viewModel.pagedBooks.collectAsLazyPagingItems()

    var showFilterSheet by remember { mutableStateOf(false) }
    var showTypeSheet by remember { mutableStateOf(false) }
    var showSupportSheet by remember { mutableStateOf(false) }
    var showSaveFilterDialog by remember { mutableStateOf(false) }
    var newSavedFilterName by remember { mutableStateOf("") }

    val focusManager = LocalFocusManager.current
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val isAtTop by remember(viewMode) {
        derivedStateOf {
            if (viewMode == LibraryViewMode.GRID) {
                gridState.firstVisibleItemIndex == 0
            } else {
                listState.firstVisibleItemIndex == 0
            }
        }
    }

    LaunchedEffect(isAtTop) {
        onScrollingDownChanged(!isAtTop)
    }

    val advancedFilterCount = remember(filter) {
        var count = 0
        if (filter.physicalFormat != null) count++
        if (filter.digitalFormat != null) count++
        if (filter.genre != null) count++
        if (filter.location != null) count++
        if (filter.publishedYear != null) count++
        if (filter.minRating != null) count++
        if (filter.isLentOnly) count++
        count
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                LiteraSectionTopBar(
                    title = stringResource(R.string.app_name),
                    subtitle = stringResource(
                        R.string.library_subtitle,
                        stringResource(R.string.nav_library),
                        if (filter.hasActiveCriteria()) pluralStringResource(
                            R.plurals.book_count_filtered_of_total, totalCount, filteredCount, totalCount
                        ) else pluralStringResource(R.plurals.book_count, totalCount, totalCount)
                    ),
                    scrollBehavior = scrollBehavior,
                    actions = {
                        IconButton(onClick = viewModel::toggleViewMode) {
                            Icon(
                                imageVector = if (viewMode == LibraryViewMode.GRID) {
                                    Icons.AutoMirrored.Rounded.ViewList
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = stringResource(R.string.library_toggle_view_cd)
                            )
                        }
                        IconButton(onClick = { showFilterSheet = true }) {
                            BadgedBox(
                                badge = {
                                    if (advancedFilterCount > 0) {
                                        Badge { Text("$advancedFilterCount") }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.library_advanced_filters_cd)
                                )
                            }
                        }
                    }
                )

                // Barre de recherche M3 compacte (hauteur 48 dp, rayon 24 dp)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (filter.query.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.library_search_placeholder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = filter.query,
                                onValueChange = viewModel::updateQuery,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (filter.query.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.updateQuery("") },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenScanner,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = stringResource(R.string.library_scan_barcode_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Rangée unique de FilterChips (hauteur 48 dp)
                LibraryFilterChipRow(
                    filter = filter,
                    onOpenTypeSheet = { showTypeSheet = true },
                    onOpenSupportSheet = { showSupportSheet = true },
                    onSelectStatus = viewModel::setReadingStatus
                )
                if (savedFilters.isNotEmpty()) {
                    SavedLibraryFilterRow(
                        savedFilters = savedFilters,
                        activeSavedFilterId = activeSavedFilterId,
                        onSelectSaved = { saved ->
                            if (activeSavedFilterId == saved.id) {
                                viewModel.resetFilters()
                                viewModel.updateQuery("")
                                viewModel.setSort(BookSort.DATE_ADDED_DESC)
                            } else {
                                viewModel.applySavedFilter(saved)
                            }
                        },
                        onDeleteSaved = viewModel::deleteSavedFilter
                    )
                }
                if (activeSavedFilterId != null || filter.hasActiveCriteria() || sort != BookSort.DATE_ADDED_DESC) {
                    ActiveFilterSummaryBar(filter, sort) {
                        viewModel.updateQuery("")
                        viewModel.resetFilters()
                        viewModel.setSort(BookSort.DATE_ADDED_DESC)
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val refreshState = pagedBooks.loadState.refresh
            val appendState = pagedBooks.loadState.append
            when {
                refreshState is LoadState.Loading && pagedBooks.itemCount == 0 -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                refreshState is LoadState.Error && pagedBooks.itemCount == 0 -> {
                    LibraryErrorState(
                        message = refreshState.error.localizedMessage,
                        onRetry = { pagedBooks.retry() }
                    )
                }
                pagedBooks.itemCount == 0 && refreshState is LoadState.NotLoading -> {
                    val hasAnyFilter = filter != BookFilter()
                    EmptyLibraryState(
                        hasQueryOrFilter = hasAnyFilter,
                        wishlistCount = wishlistCount,
                        onOpenWishlist = onOpenWishlist,
                        onResetFilters = {
                            viewModel.updateQuery("")
                            viewModel.resetFilters()
                        },
                        onManualAdd = onOpenManualAdd
                    )
                }
                viewMode == LibraryViewMode.GRID -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = gridState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            count = pagedBooks.itemCount,
                            key = pagedBooks.itemKey { it.id }
                        ) { index ->
                            val book = pagedBooks[index]
                            if (book != null) {
                                BookGridItem(book = book, onClick = { onOpenBook(book.id) })
                            }
                        }
                        if (appendState is LoadState.Error) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                LibraryAppendErrorBanner(onRetry = { pagedBooks.retry() })
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            count = pagedBooks.itemCount,
                            key = pagedBooks.itemKey { it.id }
                        ) { index ->
                            val book = pagedBooks[index]
                            if (book != null) {
                                BookLibraryCard(book = book, onClick = { onOpenBook(book.id) })
                            }
                        }
                        if (appendState is LoadState.Error) {
                            item {
                                LibraryAppendErrorBanner(onRetry = { pagedBooks.retry() })
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTypeSheet) {
        OptionSelectorBottomSheet(
            title = stringResource(R.string.library_type_sheet_title),
            options = listOf(
                null to stringResource(R.string.library_type_all),
                BookCategory.BOOK to BookCategory.BOOK.localizedLabel(),
                BookCategory.COMIC to stringResource(R.string.library_type_comics),
                BookCategory.AUDIOBOOK to stringResource(R.string.library_type_audiobooks)
            ),
            selected = filter.bookCategory,
            onSelect = {
                viewModel.setBookCategory(it)
                showTypeSheet = false
            },
            onDismiss = { showTypeSheet = false }
        )
    }

    if (showSupportSheet) {
        OptionSelectorBottomSheet(
            title = stringResource(R.string.library_support_sheet_title),
            options = listOf(
                null to stringResource(R.string.library_support_all),
                MediaType.PHYSICAL to MediaType.PHYSICAL.localizedLabel(),
                MediaType.DIGITAL to MediaType.DIGITAL.localizedLabel()
            ),
            selected = filter.mediaType,
            onSelect = {
                viewModel.setMediaType(it)
                showSupportSheet = false
            },
            onDismiss = { showSupportSheet = false }
        )
    }

    if (showFilterSheet) {
        FilterAndSortSheet(
            filter = filter,
            sort = sort,
            availableGenres = availableGenres,
            availableShelves = availableShelves,
            availableYears = availableYears,
            onDismiss = { showFilterSheet = false },
            onSelectSort = viewModel::setSort,
            onSelectMediaType = viewModel::setMediaType,
            onSelectPhysicalFormat = viewModel::setPhysicalFormat,
            onSelectDigitalFormat = viewModel::setDigitalFormat,
            onSelectStatus = viewModel::setReadingStatus,
            onSelectGenre = viewModel::setGenre,
            onSelectLocation = viewModel::setLocation,
            onSelectYear = viewModel::setPublishedYear,
            onSelectMinRating = viewModel::setMinRating,
            onToggleLent = viewModel::setLentOnly,
            onReset = {
                viewModel.resetFilters()
                viewModel.setSort(BookSort.DATE_ADDED_DESC)
            },
            onSaveViewClick = {
                newSavedFilterName = ""
                showSaveFilterDialog = true
            }
        )
    }

    if (showSaveFilterDialog) {
        AlertDialog(
            onDismissRequest = { showSaveFilterDialog = false },
            title = { Text(stringResource(R.string.library_save_filter_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = newSavedFilterName,
                    onValueChange = { newSavedFilterName = it },
                    label = { Text(stringResource(R.string.library_save_filter_name_label)) },
                    placeholder = { Text(stringResource(R.string.library_save_filter_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveCurrentFilter(newSavedFilterName)
                        showSaveFilterDialog = false
                    },
                    enabled = newSavedFilterName.trim().isNotEmpty()
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveFilterDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

internal fun formatFilterSummary(criteria: List<String?>, sort: String): String =
    (criteria.filterNotNull().filter { it.isNotBlank() } + sort).joinToString(" • ")

@Composable
private fun ActiveFilterSummaryBar(filter: BookFilter, sort: BookSort, onReset: () -> Unit) {
    val locale = LocaleFormatter.activeLocale(LocalContext.current)
    val summary = formatFilterSummary(
        listOf(
            filter.bookCategory?.localizedLabel(),
            filter.mediaType?.localizedLabel(),
            filter.physicalFormat?.localizedLabel(),
            filter.digitalFormat?.localizedLabel(),
            filter.readingStatus?.localizedLabel(),
            filter.location?.let { localizedShelf(it) },
            filter.seriesName,
            filter.genre?.let { localizedGenre(it) },
            filter.publishedYear?.toString(),
            filter.minRating?.let {
                stringResource(R.string.library_rating_at_least, LocaleFormatter.formatDecimal(it.toDouble(), 1, locale))
            },
            if (filter.isLentOnly) stringResource(R.string.library_lent_only) else null,
            filter.query.trim()
        ),
        stringResource(R.string.library_sort_prefix, sort.localizedLabel())
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.library_active_filters_prefix, summary),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
        )
        TextButton(onClick = onReset) { Text(stringResource(R.string.action_reset)) }
    }
}

@Composable
private fun SavedLibraryFilterRow(
    savedFilters: List<SavedLibraryFilter>,
    activeSavedFilterId: String?,
    onSelectSaved: (SavedLibraryFilter) -> Unit,
    onDeleteSaved: (String) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        items(savedFilters.size, key = { idx -> savedFilters[idx].id }) { idx ->
            val saved = savedFilters[idx]
            val selected = saved.id == activeSavedFilterId
            FilterChip(
                selected = selected,
                onClick = { onSelectSaved(saved) },
                label = {
                    Text(
                        text = saved.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { onDeleteSaved(saved.id) },
                        modifier = Modifier.size(18.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.library_delete_saved_filter_cd, saved.name),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
    }
}

@Composable
private fun LibraryFilterChipRow(
    filter: BookFilter,
    onOpenTypeSheet: () -> Unit,
    onOpenSupportSheet: () -> Unit,
    onSelectStatus: (ReadingStatus?) -> Unit
) {
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
    )
    LazyRow(
        modifier = Modifier.height(48.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item {
            val typeLabel = filter.bookCategory?.localizedShortLabel() ?: stringResource(R.string.category_all)
            val selected = filter.bookCategory != null
            FilterChip(
                selected = selected,
                onClick = onOpenTypeSheet,
                label = { Text(stringResource(R.string.library_chip_type, typeLabel), maxLines = 1) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
        item {
            val supportLabel = filter.mediaType?.localizedLabel() ?: stringResource(R.string.category_all)
            val selected = filter.mediaType != null
            FilterChip(
                selected = selected,
                onClick = onOpenSupportSheet,
                label = { Text(stringResource(R.string.library_chip_support, supportLabel), maxLines = 1) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
        item {
            val selected = filter.readingStatus == ReadingStatus.READING
            FilterChip(
                selected = selected,
                onClick = { onSelectStatus(if (selected) null else ReadingStatus.READING) },
                label = { Text(stringResource(R.string.status_reading), maxLines = 1) },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
        item {
            val selected = filter.readingStatus == ReadingStatus.TO_READ
            FilterChip(
                selected = selected,
                onClick = { onSelectStatus(if (selected) null else ReadingStatus.TO_READ) },
                label = { Text(stringResource(R.string.status_to_read_short), maxLines = 1) },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
        item {
            val selected = filter.readingStatus == ReadingStatus.READ
            FilterChip(
                selected = selected,
                onClick = { onSelectStatus(if (selected) null else ReadingStatus.READ) },
                label = { Text(stringResource(R.string.status_read_plural), maxLines = 1) },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> OptionSelectorBottomSheet(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
            options.forEach { (value, label) ->
                val isSelected = value == selected
                ListItem(
                    headlineContent = {
                        Text(
                            text = label,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    trailingContent = {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.clickable { onSelect(value) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookLibraryCard(
    book: Book,
    onClick: () -> Unit
) {
    val formatLabel = when {
        book.category == BookCategory.AUDIOBOOK -> stringResource(R.string.category_audiobook_short)
        book.mediaType == MediaType.DIGITAL -> stringResource(R.string.digital_epub)
        else -> book.physicalFormat?.localizedLabel() ?: stringResource(R.string.format_paper)
    }
    val metricLabel = book.durationMinutes?.let { localizedDuration(it) }
        ?: book.pageCount?.let { stringResource(R.string.label_pages_short, it) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AdaptiveCoverBox(
                book = book,
                width = 68.dp,
                cornerRadius = 8.dp
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = LocalLiteraDisplayFont.current,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = book.authors.joinToString(", ").ifBlank { stringResource(R.string.label_unknown_author) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReadingStatusBadge(book.readingStatus)
                    FormatBadge(text = formatLabel)
                    if (!metricLabel.isNullOrBlank()) {
                        Text(
                            text = metricLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                }
                val progress = book.clampedProgressPercent
                if (book.category == BookCategory.AUDIOBOOK &&
                    book.readingStatus == ReadingStatus.READING &&
                    progress != null
                ) {
                    Spacer(modifier = Modifier.height(2.dp))
                    AudiobookProgressSection(
                        progressPercent = progress,
                        remainingLabel = book.formattedRemainingDuration(),
                        compact = true
                    )
                }
                if (book.rating > 0f) {
                    StarRatingBar(rating = book.rating, starSize = 14.dp)
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BookGridItem(
    book: Book,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.67f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            if (book.category == BookCategory.AUDIOBOOK) {
                BookCoverImage(
                    title = book.title,
                    coverUrl = book.coverUrl,
                    localCoverPath = book.localCoverPath,
                    cornerRadius = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                )
            } else {
                BookCoverImage(
                    title = book.title,
                    coverUrl = book.coverUrl,
                    localCoverPath = book.localCoverPath,
                    cornerRadius = 10.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = book.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = book.authors.firstOrNull().orEmpty().ifBlank { stringResource(R.string.label_unknown_author) },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LibraryErrorState(
    message: String?,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.library_paging_error_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        if (!message.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Button(onClick = onRetry, shape = RoundedCornerShape(50)) {
            Text(stringResource(R.string.library_retry_btn))
        }
    }
}

@Composable
private fun LibraryAppendErrorBanner(onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.library_paging_error_more),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.library_retry_btn))
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    hasQueryOrFilter: Boolean,
    wishlistCount: Int,
    onOpenWishlist: () -> Unit,
    onResetFilters: () -> Unit,
    onManualAdd: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (hasQueryOrFilter) R.string.library_empty_filtered_title else R.string.library_empty_title
            ),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(
                if (hasQueryOrFilter) R.string.library_empty_filtered_body else R.string.library_empty_body
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        if (hasQueryOrFilter) {
            Button(onClick = onResetFilters) {
                Text(stringResource(R.string.action_reset_filters))
            }
        } else {
            Button(onClick = onManualAdd) {
                Text(stringResource(R.string.library_add_first_book))
            }
            if (wishlistCount > 0) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.library_empty_wishlist_hint), textAlign = TextAlign.Center)
                androidx.compose.material3.FilledTonalButton(onClick = onOpenWishlist) {
                    Text(stringResource(R.string.library_empty_open_wishlist_btn, wishlistCount))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterAndSortSheet(
    filter: BookFilter,
    sort: BookSort,
    availableGenres: List<String>,
    availableShelves: List<String>,
    availableYears: List<Int>,
    onDismiss: () -> Unit,
    onSelectSort: (BookSort) -> Unit,
    onSelectMediaType: (MediaType?) -> Unit,
    onSelectPhysicalFormat: (PhysicalFormat?) -> Unit,
    onSelectDigitalFormat: (DigitalFormat?) -> Unit,
    onSelectStatus: (ReadingStatus?) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onSelectLocation: (String?) -> Unit,
    onSelectYear: (Int?) -> Unit,
    onSelectMinRating: (Float?) -> Unit,
    onToggleLent: (Boolean) -> Unit,
    onReset: () -> Unit,
    onSaveViewClick: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeLocale = LocaleFormatter.activeLocale(LocalContext.current)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.library_filters_sheet_title), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.action_clear_all))
                }
            }

            Text(stringResource(R.string.library_sort_by), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BookSort.entries.forEach { item ->
                    FilterChip(
                        selected = sort == item,
                        onClick = { onSelectSort(item) },
                        label = { Text(item.localizedLabel()) }
                    )
                }
            }

            Text(stringResource(R.string.library_support_section), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MediaType.entries.forEach { type ->
                    FilterChip(
                        selected = filter.mediaType == type,
                        onClick = { onSelectMediaType(if (filter.mediaType == type) null else type) },
                        label = { Text(type.localizedLabel()) }
                    )
                }
                FilterChip(
                    selected = filter.isLentOnly,
                    onClick = { onToggleLent(!filter.isLentOnly) },
                    label = { Text(stringResource(R.string.library_lent_only)) }
                )
            }

            if (filter.mediaType != MediaType.DIGITAL) {
                Text(stringResource(R.string.library_physical_format), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhysicalFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = filter.physicalFormat == fmt,
                            onClick = {
                                onSelectPhysicalFormat(if (filter.physicalFormat == fmt) null else fmt)
                            },
                            label = { Text(fmt.localizedLabel()) }
                        )
                    }
                }
            }

            if (filter.mediaType != MediaType.PHYSICAL) {
                Text(stringResource(R.string.library_digital_format), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(DigitalFormat.KINDLE_AZW, DigitalFormat.AUDIOBOOK).forEach { fmt ->
                        FilterChip(
                            selected = filter.digitalFormat == fmt,
                            onClick = {
                                onSelectDigitalFormat(if (filter.digitalFormat == fmt) null else fmt)
                            },
                            label = { Text(fmt.localizedLabel()) }
                        )
                    }
                }
            }

            Text(stringResource(R.string.library_reading_status), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadingStatus.entries
                    .filter { it != ReadingStatus.WISHLIST }
                    .forEach { status ->
                    FilterChip(
                        selected = filter.readingStatus == status,
                        onClick = {
                            onSelectStatus(if (filter.readingStatus == status) null else status)
                        },
                        label = { Text(status.localizedLabel()) }
                    )
                }
            }

            Text(stringResource(R.string.library_min_rating), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3f, 3.5f, 4f, 4.5f).forEach { threshold ->
                    FilterChip(
                        selected = filter.minRating == threshold,
                        onClick = {
                            onSelectMinRating(if (filter.minRating == threshold) null else threshold)
                        },
                        label = {
                            Text(
                                stringResource(
                                    R.string.library_rating_at_least,
                                    LocaleFormatter.formatDecimal(threshold.toDouble(), 1, activeLocale)
                                )
                            )
                        }
                    )
                }
            }

            if (availableGenres.isNotEmpty()) {
                Text(stringResource(R.string.library_genre), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableGenres.take(20).forEach { genre ->
                        FilterChip(
                            selected = filter.genre == genre,
                            onClick = { onSelectGenre(if (filter.genre == genre) null else genre) },
                            label = { Text(localizedGenre(genre)) }
                        )
                    }
                }
            }

            if (availableShelves.isNotEmpty()) {
                Text(stringResource(R.string.library_shelf), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableShelves.forEach { shelf ->
                        FilterChip(
                            selected = filter.location == shelf,
                            onClick = { onSelectLocation(if (filter.location == shelf) null else shelf) },
                            label = { Text(localizedShelf(shelf)) }
                        )
                    }
                }
            }

            if (availableYears.isNotEmpty()) {
                Text(stringResource(R.string.library_published_year), style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableYears.size) { index ->
                        val year = availableYears[index]
                        FilterChip(
                            selected = filter.publishedYear == year,
                            onClick = { onSelectYear(if (filter.publishedYear == year) null else year) },
                            label = { Text("$year") }
                        )
                    }
                }
            }

            if (filter.hasActiveCriteria() || sort != BookSort.DATE_ADDED_DESC) {
                OutlinedButton(
                    onClick = onSaveViewClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.library_save_filter_btn))
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Text(stringResource(R.string.action_apply))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
