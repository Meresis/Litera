package com.litera.app.ui.screens.settings

import com.litera.app.domain.model.ReadingStatus
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.ImageNotSupported
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.data.local.PreferencesManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.util.DuplicateBookGroup
import com.litera.app.domain.util.DuplicateMatchReason
import com.litera.app.domain.util.LibraryHealthAnalyzer
import com.litera.app.domain.util.LibraryHealthReport
import com.litera.app.ui.components.AdaptiveCoverBox
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryHealthViewModel @Inject constructor(
    bookRepository: BookRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    val ignoredCount: StateFlow<Int> = preferencesManager.healthIgnoredDuplicateKeys
        .distinctUntilChanged()
        .combine(bookRepository.observeAllBooks()) { ignoredKeys, _ -> ignoredKeys.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val report: StateFlow<LibraryHealthReport> = combine(
        bookRepository.observeAllBooks().distinctUntilChanged(),
        preferencesManager.healthIgnoredDuplicateKeys.distinctUntilChanged()
    ) { books, ignoredKeys ->
        LibraryHealthAnalyzer.analyze(books, ignoredKeys)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryHealthReport())

    fun ignoreDuplicateGroup(matchKey: String) {
        viewModelScope.launch {
            preferencesManager.ignoreDuplicateGroup(matchKey)
        }
    }

    fun resetIgnoredDuplicates() {
        viewModelScope.launch {
            preferencesManager.clearIgnoredDuplicateGroups()
        }
    }
}

private enum class HealthFilterTab {
    ALL, DUPLICATES, COVERS, METADATA
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryHealthScreen(
    onBack: () -> Unit,
    onOpenBook: (String) -> Unit,
    viewModel: LibraryHealthViewModel = hiltViewModel()
) {
    val report by viewModel.report.collectAsStateWithLifecycle()
    val ignoredCount by viewModel.ignoredCount.collectAsStateWithLifecycle()
    var activeFilter by remember { mutableStateOf(HealthFilterTab.ALL) }

    val showDuplicates = activeFilter == HealthFilterTab.ALL || activeFilter == HealthFilterTab.DUPLICATES
    val showCovers = activeFilter == HealthFilterTab.ALL || activeFilter == HealthFilterTab.COVERS
    val showMetadata = activeFilter == HealthFilterTab.ALL || activeFilter == HealthFilterTab.METADATA

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.health_screen_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                HealthScoreSummaryCard(report = report)
            }

            item {
                val dupCount = report.duplicateGroups.size + report.wishlistDuplicateGroups.size
                val coverCount = report.missingCovers.size
                val metaCount = report.missingSynopsis.size +
                    report.missingGenres.size +
                    report.missingIdentifiers.size +
                    report.missingPrices.size
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = activeFilter == HealthFilterTab.ALL,
                            onClick = { activeFilter = HealthFilterTab.ALL },
                            label = { Text(stringResource(R.string.health_filter_all)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = activeFilter == HealthFilterTab.DUPLICATES,
                            onClick = { activeFilter = HealthFilterTab.DUPLICATES },
                            label = { Text(stringResource(R.string.health_filter_duplicates, dupCount)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = activeFilter == HealthFilterTab.COVERS,
                            onClick = { activeFilter = HealthFilterTab.COVERS },
                            label = { Text(stringResource(R.string.health_filter_covers, coverCount)) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = activeFilter == HealthFilterTab.METADATA,
                            onClick = { activeFilter = HealthFilterTab.METADATA },
                            label = { Text(stringResource(R.string.health_filter_metadata, metaCount)) }
                        )
                    }
                }
            }

            if (report.totalIssueItems == 0 && ignoredCount > 0) {
                item {
                    TextButton(onClick = viewModel::resetIgnoredDuplicates) {
                        Text(stringResource(R.string.health_reset_ignored_duplicates, ignoredCount))
                    }
                }
            }
            if (report.totalIssueItems == 0) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = stringResource(R.string.health_all_clean_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.health_all_clean_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                if (showDuplicates && report.duplicateGroups.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.health_section_duplicates, report.duplicateGroups.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            if (ignoredCount > 0) {
                                TextButton(onClick = viewModel::resetIgnoredDuplicates) {
                                    Text(stringResource(R.string.health_reset_ignored_duplicates, ignoredCount))
                                }
                            }
                        }
                    }
                    items(report.duplicateGroups, key = { it.matchKey }) { group ->
                        DuplicateGroupCard(
                            group = group,
                            onOpenBook = onOpenBook,
                            onIgnore = { viewModel.ignoreDuplicateGroup(group.matchKey) }
                        )
                    }
                } else if (showDuplicates && ignoredCount > 0) {
                    item {
                        TextButton(onClick = viewModel::resetIgnoredDuplicates) {
                            Text(stringResource(R.string.health_reset_ignored_duplicates, ignoredCount))
                        }
                    }
                }

                if (showDuplicates && report.wishlistDuplicateGroups.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.health_section_wishlist_duplicates, report.wishlistDuplicateGroups.size),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(report.wishlistDuplicateGroups, key = { it.matchKey }) { group ->
                        DuplicateGroupCard(
                            group = group,
                            onOpenBook = onOpenBook,
                            onIgnore = { viewModel.ignoreDuplicateGroup(group.matchKey) }
                        )
                    }
                }

                if (showCovers && report.missingCovers.isNotEmpty()) {
                    item {
                        HealthIssueBookGroupCard(
                            title = stringResource(R.string.health_section_missing_covers, report.missingCovers.size),
                            icon = Icons.Rounded.ImageNotSupported,
                            books = report.missingCovers,
                            onOpenBook = onOpenBook
                        )
                    }
                }

                if (showMetadata && report.missingSynopsis.isNotEmpty()) {
                    item {
                        HealthIssueBookGroupCard(
                            title = stringResource(R.string.health_section_missing_synopsis, report.missingSynopsis.size),
                            icon = Icons.Rounded.Info,
                            books = report.missingSynopsis,
                            onOpenBook = onOpenBook
                        )
                    }
                }

                if (showMetadata && report.missingGenres.isNotEmpty()) {
                    item {
                        HealthIssueBookGroupCard(
                            title = stringResource(R.string.health_section_missing_genres, report.missingGenres.size),
                            icon = Icons.Rounded.Info,
                            books = report.missingGenres,
                            onOpenBook = onOpenBook
                        )
                    }
                }

                if (showMetadata && report.missingIdentifiers.isNotEmpty()) {
                    item {
                        HealthIssueBookGroupCard(
                            title = stringResource(R.string.health_section_missing_identifiers, report.missingIdentifiers.size),
                            icon = Icons.Rounded.Info,
                            books = report.missingIdentifiers,
                            onOpenBook = onOpenBook
                        )
                    }
                }

                if (showMetadata && report.missingPrices.isNotEmpty()) {
                    item {
                        HealthIssueBookGroupCard(
                            title = stringResource(R.string.health_section_missing_prices, report.missingPrices.size),
                            icon = Icons.Rounded.Info,
                            books = report.missingPrices,
                            onOpenBook = onOpenBook
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun HealthScoreSummaryCard(report: LibraryHealthReport) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HealthAndSafety,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.health_score_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.health_score_sub, report.totalOwnedBooks),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "${report.healthScorePercent} %",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { (report.healthScorePercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateBookGroup,
    onOpenBook: (String) -> Unit,
    onIgnore: () -> Unit
) {
    val reasonText = when (group.reasonType) {
        DuplicateMatchReason.ISBN -> stringResource(R.string.health_dup_reason_isbn)
        DuplicateMatchReason.ASIN -> stringResource(R.string.health_dup_reason_asin)
        DuplicateMatchReason.TITLE_AUTHOR -> stringResource(R.string.health_dup_reason_title_author)
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = reasonText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onIgnore) {
                    Text(
                        text = stringResource(R.string.health_ignore_duplicate),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            group.books.forEachIndexed { idx, book ->
                if (idx > 0) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                }
                HealthBookRow(book = book, onClick = { onOpenBook(book.id) })
            }
        }
    }
}

@Composable
private fun HealthIssueBookGroupCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    books: List<Book>,
    onOpenBook: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            books.take(30).forEachIndexed { idx, book ->
                if (idx > 0) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                }
                HealthBookRow(book = book, onClick = { onOpenBook(book.id) })
            }
            if (books.size > 30) {
                Text(
                    text = stringResource(R.string.health_more_items, books.size - 30),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun HealthBookRow(
    book: Book,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AdaptiveCoverBox(
            book = book,
            width = 40.dp
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val wish = book.readingStatus == ReadingStatus.WISHLIST
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (wish) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    stringResource(if (wish) R.string.health_badge_wishlist else R.string.health_badge_owned),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall
                )
            }
            if (book.authors.isNotEmpty()) {
                Text(
                    text = book.authors.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
