package com.litera.app.ui.screens.pal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.R
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.util.LocaleFormatter
import com.litera.app.ui.components.AdaptiveCoverBox
import com.litera.app.ui.components.FormatBadge
import com.litera.app.ui.components.LiteraSectionTopBar
import com.litera.app.ui.i18n.localizedDetail
import com.litera.app.ui.i18n.localizedDuration
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedShelf
import com.litera.app.ui.i18n.localizedShortLabel
import com.litera.app.ui.components.StarRatingBar
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import com.litera.app.ui.theme.LocalLiteraExtraColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PalScreen(
    initialTab: String = "to_read",
    onOpenBook: (String) -> Unit,
    onScanWishlist: () -> Unit,
    onManualAddWishlist: () -> Unit,
    onScrollingDownChanged: (Boolean) -> Unit = {},
    viewModel: PalViewModel = hiltViewModel()
) {
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val toReadBooks by viewModel.toReadBooks.collectAsStateWithLifecycle()
    val wishlistBooks by viewModel.wishlistBooks.collectAsStateWithLifecycle()
    val unfilteredToReadCount by viewModel.unfilteredToReadCount.collectAsStateWithLifecycle()
    val unfilteredWishlistCount by viewModel.unfilteredWishlistCount.collectAsStateWithLifecycle()
    val availableAuthors by viewModel.availableAuthors.collectAsStateWithLifecycle()
    val availableShelves by viewModel.availableShelves.collectAsStateWithLifecycle()
    val availableSagas by viewModel.availableSagas.collectAsStateWithLifecycle()

    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable(initialTab) {
        mutableIntStateOf(if (initialTab == "wishlist") 1 else 0)
    } // 0 = À lire, 1 = À acheter
    var showSortMenu by remember { mutableStateOf(false) }
    var showAdvancedSheet by remember { mutableStateOf(false) }
    var showAuthorSheet by remember { mutableStateOf(false) }
    var showFormatSheet by remember { mutableStateOf(false) }
    var showLengthSheet by remember { mutableStateOf(false) }
    var showStatusSheet by remember { mutableStateOf(false) }
    var ratingTarget by remember { mutableStateOf<Book?>(null) }
    var purchaseTarget by remember { mutableStateOf<Book?>(null) }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val toReadListState = rememberLazyListState()
    val wishlistListState = rememberLazyListState()

    val isAtTop by remember(selectedTab) {
        derivedStateOf {
            if (selectedTab == 0) {
                toReadListState.firstVisibleItemIndex == 0
            } else {
                wishlistListState.firstVisibleItemIndex == 0
            }
        }
    }

    LaunchedEffect(isAtTop) {
        onScrollingDownChanged(!isAtTop)
    }

    // Copie locale réordonnable pendant un drag-and-drop en mode Priorité manuelle
    val localOrderedToRead = remember { mutableStateListOf<Book>() }
    var draggingBookId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var averageItemHeightPx by remember { mutableFloatStateOf(420f) }

    LaunchedEffect(toReadBooks, draggingBookId) {
        if (draggingBookId == null) {
            localOrderedToRead.clear()
            localOrderedToRead.addAll(toReadBooks)
        }
    }

    val activeShownCount = if (selectedTab == 0) toReadBooks.size else wishlistBooks.size
    val totalBaseCount = if (selectedTab == 0) unfilteredToReadCount else unfilteredWishlistCount

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                LiteraSectionTopBar(
                    title = stringResource(R.string.pal_title),
                    subtitle = stringResource(R.string.pal_subtitle, toReadBooks.size, wishlistBooks.size),
                    scrollBehavior = scrollBehavior,
                    actions = {
                        IconButton(onClick = { showAdvancedSheet = true }) {
                            BadgedBox(
                                badge = {
                                    if (filterState.activeAdvancedCount > 0) {
                                        Badge { Text("${filterState.activeAdvancedCount}") }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.pal_filters_cd)
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.pal_sort_cd)
                                )
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                PalSortMode.entries.forEach { mode ->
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

                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = {
                            Text(
                                stringResource(R.string.pal_tab_to_read, toReadBooks.size),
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
                                stringResource(R.string.pal_tab_wishlist, wishlistBooks.size),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                // Rangée unique combinant puces média et filtres logiques PAL
                PalLogicalFilterChipRow(
                    filterState = filterState,
                    onSelectCategory = viewModel::setSelectedCategory,
                    onOpenAuthorSheet = { showAuthorSheet = true },
                    onOpenStatusSheet = { showStatusSheet = true },
                    onOpenFormatSheet = { showFormatSheet = true },
                    onOpenLengthSheet = { showLengthSheet = true }
                )

                if (filterState.hasActiveFilters) {
                    val resultText = pluralStringResource(
                        R.plurals.result_count,
                        activeShownCount,
                        activeShownCount
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectedTab == 0 && filterState.statusFilter != PalStatusFilter.DEFAULT) {
                                stringResource(
                                    R.string.pal_results_status,
                                    resultText,
                                    filterState.statusFilter.localizedLabel()
                                )
                            } else {
                                pluralStringResource(
                                    R.plurals.result_count_of_total,
                                    activeShownCount,
                                    activeShownCount,
                                    totalBaseCount
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(
                            onClick = viewModel::resetFilters,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_reset))
                        }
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
            if (selectedTab == 0) {
                val displayList = if (draggingBookId != null) localOrderedToRead else toReadBooks
                if (displayList.isEmpty()) {
                    PalEmptyState(
                        icon = Icons.Rounded.Bookmarks,
                        title = stringResource(
                            if (filterState.hasActiveFilters) R.string.pal_empty_filtered_title else R.string.pal_empty_title
                        ),
                        body = stringResource(
                            when {
                                filterState.hasActiveFilters -> R.string.pal_empty_filtered_body
                                unfilteredWishlistCount > 0 -> R.string.pal_empty_explainer
                                else -> R.string.pal_empty_body
                            }
                        ),
                        ctaLabel = when {
                            filterState.hasActiveFilters -> stringResource(R.string.action_reset_filters)
                            unfilteredWishlistCount > 0 -> stringResource(R.string.pal_empty_open_wishlist_btn, unfilteredWishlistCount)
                            else -> null
                        },
                        onCtaClick = if (filterState.hasActiveFilters) viewModel::resetFilters else ({ selectedTab = 1 })
                    )
                } else {
                    LazyColumn(
                        state = toReadListState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(displayList, key = { _, b -> b.id }) { index, book ->
                            val isDragged = draggingBookId == book.id
                            Box(
                                modifier = Modifier
                                    .zIndex(if (isDragged) 2f else 0f)
                                    .graphicsLayer {
                                        translationY = if (isDragged) dragOffsetY else 0f
                                    }
                                    .onSizeChanged { size ->
                                        if (size.height > 0) {
                                            averageItemHeightPx = size.height.toFloat()
                                        }
                                    }
                            ) {
                                SwipeablePalCard(
                                    book = book,
                                    rank = index + 1,
                                    showRank = sortMode == PalSortMode.MANUAL_PRIORITY && !filterState.hasActiveFilters,
                                    dragEnabled = sortMode == PalSortMode.MANUAL_PRIORITY && !filterState.hasActiveFilters,
                                    onDragStart = {
                                        draggingBookId = book.id
                                        dragOffsetY = 0f
                                    },
                                    onDragDelta = { deltaY ->
                                        dragOffsetY += deltaY
                                        val currentIdx = localOrderedToRead.indexOfFirst { it.id == book.id }
                                        val threshold = (averageItemHeightPx * 0.72f).coerceAtLeast(120f)
                                        if (currentIdx >= 0) {
                                            if (dragOffsetY > threshold && currentIdx < localOrderedToRead.lastIndex) {
                                                val moved = localOrderedToRead.removeAt(currentIdx)
                                                localOrderedToRead.add(currentIdx + 1, moved)
                                                dragOffsetY -= averageItemHeightPx
                                            } else if (dragOffsetY < -threshold && currentIdx > 0) {
                                                val moved = localOrderedToRead.removeAt(currentIdx)
                                                localOrderedToRead.add(currentIdx - 1, moved)
                                                dragOffsetY += averageItemHeightPx
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        val ids = localOrderedToRead.map { it.id }
                                        draggingBookId = null
                                        dragOffsetY = 0f
                                        viewModel.persistPriorityOrder(ids)
                                    },
                                    onOpen = { onOpenBook(book.id) },
                                    onStart = { viewModel.startReading(book) },
                                    onMarkRead = { ratingTarget = book },
                                    onMoveToTop = { viewModel.moveToTop(book) },
                                    onRemoveFromPal = { viewModel.removeFromPal(book) }
                                )
                            }
                        }
                    }
                }
            } else {
                if (wishlistBooks.isEmpty()) {
                    PalEmptyState(
                        icon = Icons.Rounded.ShoppingBag,
                        title = stringResource(
                            if (filterState.hasActiveFilters) {
                                R.string.pal_wishlist_empty_filtered_title
                            } else {
                                R.string.pal_wishlist_empty_title
                            }
                        ),
                        body = stringResource(
                            if (filterState.hasActiveFilters) {
                                R.string.pal_wishlist_empty_filtered_body
                            } else {
                                R.string.pal_wishlist_empty_body
                            }
                        ),
                        ctaLabel = stringResource(
                            if (filterState.hasActiveFilters) R.string.action_reset_filters else R.string.pal_wishlist_add_cta
                        ),
                        onCtaClick = if (filterState.hasActiveFilters) viewModel::resetFilters else onManualAddWishlist
                    )
                } else {
                    LazyColumn(
                        state = wishlistListState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(wishlistBooks, key = { it.id }) { book ->
                            WishlistCard(
                                book = book,
                                onOpen = { onOpenBook(book.id) },
                                onPurchased = { purchaseTarget = book }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAuthorSheet) {
        PalAuthorPickerSheet(
            authors = availableAuthors,
            selectedAuthor = filterState.selectedAuthor,
            authorQuery = filterState.authorQuery,
            onQueryChange = viewModel::setAuthorQuery,
            onSelectAuthor = {
                viewModel.setSelectedAuthor(it)
                showAuthorSheet = false
            },
            onDismiss = { showAuthorSheet = false }
        )
    }

    if (showStatusSheet) {
        PalOptionSheet(
            title = stringResource(R.string.pal_sheet_status_title),
            options = PalStatusFilter.entries.map { it to it.localizedLabel() },
            selected = filterState.statusFilter,
            onSelect = {
                viewModel.setStatusFilter(it)
                showStatusSheet = false
            },
            onDismiss = { showStatusSheet = false }
        )
    }

    if (showFormatSheet) {
        PalOptionSheet(
            title = stringResource(R.string.pal_sheet_format_title),
            options = PalFormatFilter.entries.map { it to it.localizedLabel() },
            selected = filterState.format,
            onSelect = {
                viewModel.setFormatFilter(it)
                showFormatSheet = false
            },
            onDismiss = { showFormatSheet = false }
        )
    }

    if (showLengthSheet) {
        PalOptionSheet(
            title = stringResource(R.string.pal_sheet_length_title),
            options = PalLengthFilter.entries.map {
                it to if (it == PalLengthFilter.ALL) it.localizedDetail() else "${it.localizedLabel()} (${it.localizedDetail()})"
            },
            selected = filterState.length,
            onSelect = {
                viewModel.setLengthFilter(it)
                showLengthSheet = false
            },
            onDismiss = { showLengthSheet = false }
        )
    }

    if (showAdvancedSheet) {
        PalAdvancedFiltersSheet(
            filterState = filterState,
            availableAuthors = availableAuthors,
            availableShelves = availableShelves,
            availableSagas = availableSagas,
            onQueryChange = viewModel::setAuthorQuery,
            onSelectAuthor = viewModel::setSelectedAuthor,
            onSelectStatus = viewModel::setStatusFilter,
            onSelectCategory = viewModel::setSelectedCategory,
            onSelectFormat = viewModel::setFormatFilter,
            onSelectLength = viewModel::setLengthFilter,
            onSelectShelf = viewModel::setShelfFilter,
            onSelectSaga = viewModel::setSagaFilter,
            onReset = viewModel::resetFilters,
            onDismiss = { showAdvancedSheet = false }
        )
    }

    ratingTarget?.let { target ->
        MarkAsReadDialog(
            title = target.title,
            onDismiss = { ratingTarget = null },
            onConfirm = { rating ->
                viewModel.markAsRead(target, rating)
                ratingTarget = null
            }
        )
    }

    purchaseTarget?.let { target ->
        PurchaseWishlistSheet(
            book = target,
            onDismiss = { purchaseTarget = null },
            onConfirm = { media, physFmt, digFmt, purchaseType, price ->
                viewModel.markWishlistAsPurchased(
                    book = target,
                    mediaType = media,
                    physicalFormat = physFmt,
                    digitalFormat = digFmt,
                    purchaseType = purchaseType,
                    purchasePrice = price
                )
                purchaseTarget = null
            }
        )
    }
}

@Composable
fun MediaFilterChipRow(
    selected: BookCategory?,
    onSelect: (BookCategory?) -> Unit,
    modifier: Modifier = Modifier
) {
    val options: List<Pair<BookCategory?, String>> = listOf(
        null to stringResource(R.string.category_all),
        BookCategory.BOOK to BookCategory.BOOK.localizedShortLabel(),
        BookCategory.COMIC to BookCategory.COMIC.localizedShortLabel(),
        BookCategory.AUDIOBOOK to BookCategory.AUDIOBOOK.localizedShortLabel()
    )
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
    )
    LazyRow(
        modifier = modifier.height(48.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(options, key = { it.second }) { (category, label) ->
            val isSelected = selected == category
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(category) },
                label = { Text(label) },
                colors = chipColors,
                border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
    }
}

@Composable
private fun PalLogicalFilterChipRow(
    filterState: PalFilterState,
    onSelectCategory: (BookCategory?) -> Unit,
    onOpenAuthorSheet: () -> Unit,
    onOpenStatusSheet: () -> Unit,
    onOpenFormatSheet: () -> Unit,
    onOpenLengthSheet: () -> Unit
) {
    val mediaOptions: List<Pair<BookCategory?, String>> = listOf(
        null to stringResource(R.string.category_all),
        BookCategory.BOOK to BookCategory.BOOK.localizedShortLabel(),
        BookCategory.COMIC to BookCategory.COMIC.localizedShortLabel(),
        BookCategory.AUDIOBOOK to BookCategory.AUDIOBOOK.localizedShortLabel()
    )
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
        items(mediaOptions, key = { it.first?.name ?: "ALL" }) { (category, label) ->
            val isSelected = filterState.category == category
            FilterChip(
                selected = isSelected,
                onClick = { onSelectCategory(category) },
                label = { Text(label, maxLines = 1) },
                colors = chipColors,
                border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }

        item(key = "pal_chip_author") {
            val selected = filterState.selectedAuthor != null || filterState.authorQuery.isNotBlank()
            val label = filterState.selectedAuthor
                ?: filterState.authorQuery.takeIf { it.isNotBlank() }?.let { "« $it »" }
                ?: stringResource(R.string.pal_chip_author)
            FilterChip(
                selected = selected,
                onClick = onOpenAuthorSheet,
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = {
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }

        item(key = "pal_chip_status") {
            val selected = filterState.statusFilter != PalStatusFilter.DEFAULT
            FilterChip(
                selected = selected,
                onClick = onOpenStatusSheet,
                label = {
                    Text(
                        if (selected) filterState.statusFilter.localizedLabel() else stringResource(R.string.pal_chip_status),
                        maxLines = 1
                    )
                },
                trailingIcon = {
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }

        item(key = "pal_chip_format") {
            val selected = filterState.format != PalFormatFilter.ALL
            FilterChip(
                selected = selected,
                onClick = onOpenFormatSheet,
                label = {
                    Text(
                        if (selected) filterState.format.localizedLabel() else stringResource(R.string.pal_chip_format),
                        maxLines = 1
                    )
                },
                trailingIcon = {
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }

        item(key = "pal_chip_length") {
            val selected = filterState.length != PalLengthFilter.ALL
            FilterChip(
                selected = selected,
                onClick = onOpenLengthSheet,
                label = {
                    Text(
                        if (selected) filterState.length.localizedLabel() else stringResource(R.string.pal_chip_length),
                        maxLines = 1
                    )
                },
                trailingIcon = {
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                colors = chipColors,
                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PalAuthorPickerSheet(
    authors: List<String>,
    selectedAuthor: String?,
    authorQuery: String,
    onQueryChange: (String) -> Unit,
    onSelectAuthor: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val filteredAuthors = remember(authors, authorQuery) {
        val q = authorQuery.trim()
        if (q.isEmpty()) authors else authors.filter { it.contains(q, ignoreCase = true) }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.pal_sheet_author_title), style = MaterialTheme.typography.titleLarge)
                if (selectedAuthor != null || authorQuery.isNotBlank()) {
                    TextButton(
                        onClick = {
                            onQueryChange("")
                            onSelectAuthor(null)
                        }
                    ) {
                        Text(stringResource(R.string.action_clear))
                    }
                }
            }
            OutlinedTextField(
                value = authorQuery,
                onValueChange = onQueryChange,
                placeholder = { Text(stringResource(R.string.pal_sheet_author_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (authorQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.pal_sheet_author_all), fontWeight = FontWeight.Medium) },
                        trailingContent = {
                            if (selectedAuthor == null) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.clickable { onSelectAuthor(null) }
                    )
                }
                items(filteredAuthors, key = { it }) { author ->
                    val isSel = author.equals(selectedAuthor, ignoreCase = true)
                    ListItem(
                        headlineContent = { Text(author) },
                        trailingContent = {
                            if (isSel) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.clickable { onSelectAuthor(author) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> PalOptionSheet(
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PalAdvancedFiltersSheet(
    filterState: PalFilterState,
    availableAuthors: List<String>,
    availableShelves: List<String>,
    availableSagas: List<String>,
    onQueryChange: (String) -> Unit,
    onSelectAuthor: (String?) -> Unit,
    onSelectStatus: (PalStatusFilter) -> Unit,
    onSelectCategory: (BookCategory?) -> Unit,
    onSelectFormat: (PalFormatFilter) -> Unit,
    onSelectLength: (PalLengthFilter) -> Unit,
    onSelectShelf: (String?) -> Unit,
    onSelectSaga: (String?) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
                Text(stringResource(R.string.pal_sheet_advanced_title), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.action_reset))
                }
            }

            OutlinedTextField(
                value = filterState.authorQuery,
                onValueChange = onQueryChange,
                label = { Text(stringResource(R.string.pal_sheet_advanced_search)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (filterState.authorQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(stringResource(R.string.pal_sheet_advanced_status), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PalStatusFilter.entries.forEach { st ->
                    FilterChip(
                        selected = filterState.statusFilter == st,
                        onClick = { onSelectStatus(st) },
                        label = { Text(st.localizedLabel()) }
                    )
                }
            }

            Text(stringResource(R.string.pal_sheet_advanced_media_type), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    null to stringResource(R.string.category_all),
                    BookCategory.BOOK to BookCategory.BOOK.localizedShortLabel(),
                    BookCategory.COMIC to BookCategory.COMIC.localizedShortLabel(),
                    BookCategory.AUDIOBOOK to BookCategory.AUDIOBOOK.localizedShortLabel()
                ).forEach { (cat, label) ->
                    FilterChip(
                        selected = filterState.category == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(label) }
                    )
                }
            }

            Text(stringResource(R.string.pal_sheet_format_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PalFormatFilter.entries.forEach { fmt ->
                    FilterChip(
                        selected = filterState.format == fmt,
                        onClick = { onSelectFormat(fmt) },
                        label = { Text(fmt.localizedLabel()) }
                    )
                }
            }

            Text(stringResource(R.string.pal_sheet_length_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PalLengthFilter.entries.forEach { len ->
                    FilterChip(
                        selected = filterState.length == len,
                        onClick = { onSelectLength(len) },
                        label = {
                            Text(
                                if (len == PalLengthFilter.ALL) len.localizedDetail()
                                else "${len.localizedLabel()} (${len.localizedDetail()})"
                            )
                        }
                    )
                }
            }

            if (availableAuthors.isNotEmpty()) {
                Text(stringResource(R.string.pal_sheet_advanced_authors), style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableAuthors.take(25), key = { it }) { author ->
                        val isSel = filterState.selectedAuthor.equals(author, ignoreCase = true)
                        FilterChip(
                            selected = isSel,
                            onClick = { onSelectAuthor(if (isSel) null else author) },
                            label = { Text(author) }
                        )
                    }
                }
            }

            if (availableSagas.isNotEmpty()) {
                Text(stringResource(R.string.pal_sheet_advanced_saga), style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableSagas, key = { it }) { saga ->
                        val isSel = filterState.saga.equals(saga, ignoreCase = true)
                        FilterChip(
                            selected = isSel,
                            onClick = { onSelectSaga(if (isSel) null else saga) },
                            label = { Text(saga) }
                        )
                    }
                }
            }

            if (availableShelves.isNotEmpty()) {
                Text(stringResource(R.string.pal_sheet_advanced_shelf), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableShelves.forEach { shelf ->
                        val isSel = filterState.shelf.equals(shelf, ignoreCase = true)
                        FilterChip(
                            selected = isSel,
                            onClick = { onSelectShelf(if (isSel) null else shelf) },
                            label = { Text(localizedShelf(shelf)) }
                        )
                    }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeablePalCard(
    book: Book,
    rank: Int,
    showRank: Boolean,
    dragEnabled: Boolean,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onMarkRead: () -> Unit,
    onMoveToTop: () -> Unit,
    onRemoveFromPal: () -> Unit
) {
    val extra = LocalLiteraExtraColors.current
    var menuExpanded by remember { mutableStateOf(false) }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    onStart()
                    true
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    onMarkRead()
                    false
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    val formatBadge = when {
        book.category == BookCategory.AUDIOBOOK -> stringResource(R.string.category_audiobook_short)
        book.mediaType == MediaType.DIGITAL -> stringResource(R.string.digital_epub)
        else -> book.physicalFormat?.localizedLabel() ?: stringResource(R.string.format_paper)
    }
    val metricLabel = book.durationMinutes?.let { localizedDuration(it) }
        ?: book.pageCount?.let { stringResource(R.string.label_pages_short, it) }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val dir = dismissState.dismissDirection
            val bgColor = when (dir) {
                SwipeToDismissBoxValue.StartToEnd -> extra.readingStatusBg
                SwipeToDismissBoxValue.EndToStart -> extra.readStatusBg
                SwipeToDismissBoxValue.Settled -> MaterialTheme.colorScheme.surfaceContainer
            }
            val fgColor = when (dir) {
                SwipeToDismissBoxValue.StartToEnd -> extra.readingStatusFg
                SwipeToDismissBoxValue.EndToStart -> extra.readStatusFg
                SwipeToDismissBoxValue.Settled -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(bgColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = when (dir) {
                    SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                    else -> Alignment.CenterEnd
                }
            ) {
                if (dir == SwipeToDismissBoxValue.StartToEnd) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = fgColor)
                        Text(stringResource(R.string.pal_swipe_start), color = fgColor, fontWeight = FontWeight.SemiBold)
                    }
                } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.pal_swipe_mark_read), color = fgColor, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = fgColor)
                    }
                }
            }
        }
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    if (dragEnabled) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .pointerInput(book.id) {
                                    detectDragGestures(
                                        onDragStart = { onDragStart() },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            onDragDelta(dragAmount.y)
                                        },
                                        onDragEnd = { onDragEnd() },
                                        onDragCancel = { onDragEnd() }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = stringResource(R.string.pal_drag_reorder_cd),
                                tint = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }

                    AdaptiveCoverBox(
                        book = book,
                        width = 60.dp,
                        cornerRadius = 8.dp
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (showRank) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "#$rank",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = LocalLiteraDisplayFont.current,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = book.authors.joinToString(", ").ifBlank { stringResource(R.string.label_unknown_author) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FormatBadge(text = formatBadge)
                            if (!metricLabel.isNullOrBlank()) {
                                Text(
                                    text = metricLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.pal_actions_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pal_menu_move_top)) },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToTop()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pal_menu_remove)) },
                                onClick = {
                                    menuExpanded = false
                                    onRemoveFromPal()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_edit)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpen()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onStart,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.pal_btn_start),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onMarkRead,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.pal_btn_already_read),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WishlistCard(
    book: Book,
    onOpen: () -> Unit,
    onPurchased: () -> Unit
) {
    val activeLocale = LocaleFormatter.activeLocale(LocalContext.current)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AdaptiveCoverBox(
                    book = book,
                    width = 60.dp,
                    cornerRadius = 8.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FormatBadge(text = book.category.localizedShortLabel())
                        book.publisherPrice?.let {
                            FormatBadge(text = LocaleFormatter.formatCurrency(it, activeLocale))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onPurchased,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp)
            ) {
                Icon(Icons.Rounded.ShoppingBag, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    stringResource(R.string.pal_btn_move_to_tbr),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MarkAsReadDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    var rating by remember { mutableFloatStateOf(4f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pal_mark_read_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.pal_mark_read_prompt, title))
                StarRatingBar(rating = rating, starSize = 30.dp, onRatingChanged = { rating = it })
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(rating) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PurchaseWishlistSheet(
    book: Book,
    onDismiss: () -> Unit,
    onConfirm: (MediaType, PhysicalFormat?, DigitalFormat?, PurchaseType, Double?) -> Unit
) {
    var mediaType by remember {
        mutableStateOf(
            if (book.category == BookCategory.AUDIOBOOK) MediaType.DIGITAL else MediaType.PHYSICAL
        )
    }
    var physicalFormat by remember {
        mutableStateOf(
            if (book.category == BookCategory.COMIC) PhysicalFormat.BD_MANGA else PhysicalFormat.BROCHE
        )
    }
    var digitalFormat by remember {
        mutableStateOf(
            if (book.category == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK else DigitalFormat.KINDLE_AZW
        )
    }
    var purchaseType by remember { mutableStateOf(PurchaseType.NEW) }
    var priceInput by remember { mutableStateOf(book.publisherPrice?.toString() ?: "") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.pal_purchase_title, book.title),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = LocalLiteraDisplayFont.current
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                MediaType.entries.forEachIndexed { idx, type ->
                    SegmentedButton(
                        selected = mediaType == type,
                        onClick = { mediaType = type },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = MediaType.entries.size)
                    ) {
                        Text(type.localizedLabel(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (mediaType == MediaType.PHYSICAL) {
                Text(stringResource(R.string.pal_sheet_format_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhysicalFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = physicalFormat == fmt,
                            onClick = { physicalFormat = fmt },
                            label = { Text(fmt.localizedLabel()) }
                        )
                    }
                }
            } else {
                Text(stringResource(R.string.edit_digital_support), style = MaterialTheme.typography.titleSmall)
                val digitalChoices = if (book.category == BookCategory.AUDIOBOOK) {
                    listOf(DigitalFormat.AUDIOBOOK)
                } else {
                    listOf(DigitalFormat.KINDLE_AZW)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    digitalChoices.forEach { fmt ->
                        FilterChip(
                            selected = digitalFormat == fmt,
                            onClick = { digitalFormat = fmt },
                            label = { Text(fmt.localizedLabel()) }
                        )
                    }
                }
            }

            Text(stringResource(R.string.pal_acquisition_mode), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PurchaseType.entries.forEach { pt ->
                    FilterChip(
                        selected = purchaseType == pt,
                        onClick = {
                            purchaseType = pt
                            if (pt == PurchaseType.GIFT || pt == PurchaseType.BORROWED) {
                                priceInput = "0"
                            }
                        },
                        label = { Text(pt.localizedLabel()) }
                    )
                }
            }

            OutlinedTextField(
                value = priceInput,
                onValueChange = { priceInput = it.replace(',', '.') },
                label = { Text(stringResource(R.string.pal_price_paid_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onConfirm(
                        mediaType,
                        if (mediaType == MediaType.PHYSICAL) physicalFormat else null,
                        if (mediaType == MediaType.DIGITAL) digitalFormat else null,
                        purchaseType,
                        priceInput.toDoubleOrNull()
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(stringResource(R.string.pal_confirm_move_to_read), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PalEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    ctaLabel: String?,
    onCtaClick: (() -> Unit)?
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
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = LocalLiteraDisplayFont.current,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!ctaLabel.isNullOrBlank() && onCtaClick != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onCtaClick) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(ctaLabel)
            }
        }
    }
}
