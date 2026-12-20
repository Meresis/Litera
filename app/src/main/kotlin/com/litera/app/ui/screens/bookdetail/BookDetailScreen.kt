package com.litera.app.ui.screens.bookdetail

import android.content.Intent
import android.net.Uri
import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.litera.app.R
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.ResaleEstimate
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.LocaleFormatter
import com.litera.app.domain.util.ResaleMarketplace
import com.litera.app.domain.util.ResaleUrlBuilder
import com.litera.app.ui.components.AudiobookProgressSection
import com.litera.app.ui.components.AudiobookshelfBadge
import com.litera.app.ui.components.BookCategoryBadge
import com.litera.app.ui.components.BookCoverImage
import com.litera.app.ui.components.CoverPickerSheet
import com.litera.app.ui.components.FullScreenCoverDialog
import com.litera.app.ui.components.GenreSelectorField
import com.litera.app.ui.components.LiteraTopAppBar
import com.litera.app.ui.components.MediaTypeBadge
import com.litera.app.ui.components.PillBadge
import com.litera.app.ui.components.ReadingStatusBadge
import com.litera.app.ui.components.ShelfSelectorField
import com.litera.app.ui.components.StarRatingBar
import com.litera.app.ui.i18n.localizedDisplayFormat
import com.litera.app.ui.i18n.localizedDuration
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedRemainingDuration
import com.litera.app.ui.i18n.localizedSourceDescription
import com.litera.app.ui.i18n.localizedVolumeLabel
import com.litera.app.ui.theme.LocalLiteraDisplayFont

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenSaga: (Long) -> Unit = {},
    viewModel: BookDetailViewModel = hiltViewModel()
) {
    val book by viewModel.book.collectAsStateWithLifecycle()
    val availableShelves by viewModel.availableShelves.collectAsStateWithLifecycle()
    val absServerUrl by viewModel.absServerUrl.collectAsStateWithLifecycle()
    val estimate by viewModel.resaleEstimate.collectAsStateWithLifecycle()
    val isEstimating by viewModel.isEstimating.collectAsStateWithLifecycle()
    val isRefreshingMetadata by viewModel.isRefreshingMetadata.collectAsStateWithLifecycle()
    val isSearchingCovers by viewModel.isSearchingCovers.collectAsStateWithLifecycle()
    val coverProposals by viewModel.coverProposals.collectAsStateWithLifecycle()
    val hasSearchedCovers by viewModel.hasSearchedCovers.collectAsStateWithLifecycle()
    val refreshMessage by viewModel.refreshMessage.collectAsStateWithLifecycle()

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showLentDialog by remember { mutableStateOf(false) }
    var showCoverSheet by remember { mutableStateOf(false) }
    var showFullScreenCover by remember { mutableStateOf(false) }
    var expandSynopsis by remember { mutableStateOf(false) }

    val currentBook = book
    val hasCover = currentBook != null && (
        (!currentBook.localCoverPath.isNullOrBlank() && File(currentBook.localCoverPath).exists()) ||
            !currentBook.coverUrl.isNullOrBlank()
        )

    LaunchedEffect(currentBook?.id) {
        if (currentBook != null && currentBook.mediaType == MediaType.PHYSICAL && estimate == null) {
            if (currentBook.estimatedResalePrice == null) {
                viewModel.refreshResaleEstimate()
            }
        }
    }

    Scaffold(
        topBar = {
            LiteraTopAppBar(
                subtitle = currentBook?.seriesName,
                onNavigateBack = onBack,
                actions = {
                    if (currentBook != null) {
                        IconButton(
                            onClick = viewModel::refreshMetadataAndCover,
                            enabled = !isRefreshingMetadata
                        ) {
                            if (isRefreshingMetadata) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.Rounded.Sync,
                                    contentDescription = stringResource(
                                        if (currentBook.isMetadataProtected) {
                                            R.string.detail_refresh_prices_cd
                                        } else {
                                            R.string.detail_refresh_info_cd
                                        }
                                    )
                                )
                            }
                        }
                        IconButton(onClick = { onEdit(currentBook.id) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (currentBook == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ImmersiveCoverHeader(
                book = currentBook,
                hasCover = hasCover,
                onCoverClick = { if (hasCover) showFullScreenCover = true },
                onChangeCoverClick = { showCoverSheet = true }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                refreshMessage?.let { msg ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                if (currentBook.canEnrichFromIdentifier) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.detail_offline_enrich_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.detail_offline_enrich_body), style = MaterialTheme.typography.bodyMedium)
                            Button(
                                onClick = viewModel::enrichIncompleteBookFromIdentifier,
                                enabled = !isRefreshingMetadata
                            ) {
                                if (isRefreshingMetadata) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(R.string.detail_offline_enrich_btn))
                            }
                        }
                    }
                }

                // Statut & Note
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(stringResource(R.string.detail_reading_tracker), style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReadingStatus.entries.forEach { status ->
                                FilterChip(
                                    selected = currentBook.readingStatus == status,
                                    onClick = { viewModel.updateReadingStatus(status) },
                                    label = { Text(status.localizedLabel()) }
                                )
                            }
                        }
                        val activeLocale = LocaleFormatter.activeLocale(LocalContext.current)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.detail_my_rating), style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StarRatingBar(
                                    rating = currentBook.rating,
                                    starSize = 26.dp,
                                    onRatingChanged = viewModel::updateRating
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.label_rating_value,
                                        LocaleFormatter.formatDecimal(currentBook.rating.toDouble(), 1, activeLocale)
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        val detailProgress = currentBook.clampedProgressPercent
                        if (currentBook.category == BookCategory.AUDIOBOOK &&
                            currentBook.readingStatus == ReadingStatus.READING &&
                            detailProgress != null
                        ) {
                            HorizontalDivider()
                            AudiobookProgressSection(
                                progressPercent = detailProgress,
                                remainingLabel = currentBook.localizedRemainingDuration(),
                                compact = false
                            )
                        }
                        if (currentBook.category == BookCategory.AUDIOBOOK &&
                            currentBook.isAudiobookshelfSource &&
                            !currentBook.absItemId.isNullOrBlank() &&
                            absServerUrl.isNotBlank()
                        ) {
                            val detailContext = LocalContext.current
                            OutlinedButton(
                                onClick = {
                                    val absUrl = "${absServerUrl.trimEnd('/')}/item/${currentBook.absItemId}"
                                    runCatching {
                                        detailContext.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(absUrl))
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.detail_open_abs))
                            }
                        }
                    }
                }

                // Genre & Étagère (immédiatement accessibles)
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(stringResource(R.string.detail_genre_and_shelf), style = MaterialTheme.typography.titleMedium)
                        GenreSelectorField(
                            genres = currentBook.genres,
                            onGenresChange = viewModel::updateGenres,
                            modifier = Modifier.fillMaxWidth()
                        )
                        ShelfSelectorField(
                            selectedShelf = currentBook.location.orEmpty(),
                            availableShelves = availableShelves,
                            suggestedShelf = GenreShelfCatalog.suggestShelf(currentBook.genres, currentBook.category),
                            onShelfSelected = viewModel::updateLocation,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Section dédiée « Résumé » toujours affichée
                SynopsisCard(
                    description = currentBook.description,
                    expanded = expandSynopsis,
                    isRefreshingMetadata = isRefreshingMetadata,
                    onToggleExpand = { expandSynopsis = !expandSynopsis },
                    onRefreshMetadata = viewModel::refreshMetadataAndCover,
                    onManualEdit = { onEdit(currentBook.id) }
                )

                // Notes & Citations personnelles
                if (!currentBook.personalNotes.isNullOrBlank()) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(stringResource(R.string.detail_notes_quotes), style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = currentBook.personalNotes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Informations éditoriales
                EditorialDetailsCard(book = currentBook, onOpenSaga = onOpenSaga)

                // Bloc Valorisation & Revente
                ValuationCard(
                    book = currentBook,
                    estimate = estimate,
                    isEstimating = isEstimating,
                    onRefreshEstimate = viewModel::refreshResaleEstimate,
                    onSaveObservedPrice = viewModel::saveObservedResalePrice
                )

                // Bloc Prêt (livres physiques)
                if (currentBook.mediaType == MediaType.PHYSICAL) {
                    LoanTrackingCard(
                        book = currentBook,
                        onOpenLentDialog = { showLentDialog = true },
                        onMarkReturned = viewModel::markReturned
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.detail_delete_title)) },
            text = { Text(stringResource(R.string.detail_delete_body, currentBook?.title.orEmpty())) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteBook(onBack)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showLentDialog) {
        var borrower by remember { mutableStateOf(currentBook?.lentTo.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showLentDialog = false },
            title = { Text(stringResource(R.string.detail_lend_title)) },
            text = {
                OutlinedTextField(
                    value = borrower,
                    onValueChange = { borrower = it },
                    label = { Text(stringResource(R.string.detail_lend_to_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.markLent(borrower)
                        showLentDialog = false
                    },
                    enabled = borrower.isNotBlank()
                ) {
                    Text(stringResource(R.string.detail_lend_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLentDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showCoverSheet && currentBook != null) {
        CoverPickerSheet(
            bookId = currentBook.id,
            isSearchingProposals = isSearchingCovers,
            proposals = coverProposals,
            hasSearchedOnce = hasSearchedCovers,
            onSearchProposals = viewModel::searchAlternativeCovers,
            onSelectProposal = viewModel::selectProposedCover,
            onPhotoCaptured = viewModel::onCoverPhotoCaptured,
            onImagePicked = viewModel::importCoverFromUri,
            onDismiss = { showCoverSheet = false }
        )
    }

    if (showFullScreenCover && currentBook != null) {
        FullScreenCoverDialog(
            title = currentBook.title,
            coverUrl = currentBook.coverUrl,
            localCoverPath = currentBook.localCoverPath,
            onDismiss = { showFullScreenCover = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImmersiveCoverHeader(
    book: Book,
    hasCover: Boolean,
    onCoverClick: () -> Unit,
    onChangeCoverClick: () -> Unit
) {
    val coverData: Any? = when {
        !book.localCoverPath.isNullOrBlank() && File(book.localCoverPath).exists() -> File(book.localCoverPath)
        !book.coverUrl.isNullOrBlank() -> book.coverUrl
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
    ) {
        if (coverData != null) {
            AsyncImage(
                model = coverData,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(22.dp)
                    .alpha(0.28f)
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookCoverImage(
                    title = book.title,
                    coverUrl = book.coverUrl,
                    localCoverPath = book.localCoverPath,
                    modifier = Modifier
                        .width(120.dp)
                        .height(176.dp)
                        .clickable(enabled = hasCover, onClick = onCoverClick),
                    cornerRadius = 16.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontFamily = LocalLiteraDisplayFont.current
                    )
                    if (!book.subtitle.isNullOrBlank()) {
                        Text(
                            text = book.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (book.authors.isNotEmpty()) {
                        Text(
                            text = book.authors.joinToString(", "),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReadingStatusBadge(status = book.readingStatus)
                        if (book.category != BookCategory.BOOK) {
                            BookCategoryBadge(category = book.category, durationLabel = book.localizedDuration())
                        }
                        MediaTypeBadge(mediaType = book.mediaType, formatLabel = book.localizedDisplayFormat())
                        if (book.category == BookCategory.AUDIOBOOK && book.isAudiobookshelfSource) {
                            AudiobookshelfBadge()
                        }
                        if (book.isLent) {
                            PillBadge(
                                text = stringResource(R.string.detail_lent_badge, book.lentTo.orEmpty()),
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onChangeCoverClick,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.detail_change_cover_btn))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SynopsisCard(
    description: String?,
    expanded: Boolean,
    isRefreshingMetadata: Boolean,
    onToggleExpand: () -> Unit,
    onRefreshMetadata: () -> Unit,
    onManualEdit: () -> Unit
) {
    var hasOverflow by remember(description) { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.detail_synopsis_title), style = MaterialTheme.typography.titleMedium)
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else 5,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (!expanded) {
                            hasOverflow = result.hasVisualOverflow
                        }
                    },
                    modifier = Modifier.clickable {
                        if (hasOverflow || expanded) onToggleExpand()
                    }
                )
                if (hasOverflow || expanded) {
                    Text(
                        text = stringResource(if (expanded) R.string.action_see_less else R.string.action_see_more),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = onToggleExpand)
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.detail_synopsis_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRefreshMetadata,
                        enabled = !isRefreshingMetadata,
                        shape = RoundedCornerShape(50)
                    ) {
                        if (isRefreshingMetadata) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.detail_synopsis_searching))
                        } else {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.detail_synopsis_fetch))
                        }
                    }
                    TextButton(onClick = onManualEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.detail_synopsis_add))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorialDetailsCard(
    book: Book,
    onOpenSaga: (Long) -> Unit = {}
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.detail_bib_card_title), style = MaterialTheme.typography.titleMedium)
            DetailLine(stringResource(R.string.library_type_sheet_title), book.category.localizedLabel())
            if (book.category == BookCategory.COMIC) {
                DetailLine(stringResource(R.string.detail_writer), book.authors.joinToString(", ").takeIf { it.isNotBlank() })
                DetailLine(stringResource(R.string.detail_artist), book.illustrator)
                DetailLine(stringResource(R.string.detail_colors), book.colorist)
            }
            if (book.category == BookCategory.AUDIOBOOK) {
                DetailLine(stringResource(R.string.detail_narrator), book.narrator)
                DetailLine(stringResource(R.string.detail_duration), book.localizedDuration())
                DetailLine(stringResource(R.string.quick_add_audio_source), book.audioSource)
            }
            DetailLine(stringResource(R.string.detail_publisher), book.publisher)
            DetailLine(stringResource(R.string.detail_year), book.publishedYear?.toString())
            if (book.category != BookCategory.AUDIOBOOK) {
                DetailLine(stringResource(R.string.detail_pages), book.pageCount?.let { stringResource(R.string.label_pages_long, it) })
            }
            DetailLine(stringResource(R.string.detail_isbn13), book.isbn13)
            DetailLine(stringResource(R.string.detail_isbn10), book.isbn10)
            DetailLine(stringResource(R.string.detail_asin), book.asin)
            DetailLine(stringResource(R.string.detail_language), book.language?.uppercase())
            if (!book.seriesName.isNullOrBlank()) {
                val vol = localizedVolumeLabel(book.seriesVolume).orEmpty()
                val sagaText = listOf(book.seriesName, vol).filter { it.isNotBlank() }.joinToString(" • ")
                val sagaId = book.sagaId
                if (sagaId != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSaga(sagaId) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.detail_series),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = sagaText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    DetailLine(stringResource(R.string.detail_series), sagaText)
                }
            }
            if (book.mediaType == MediaType.PHYSICAL) {
                DetailLine(stringResource(R.string.detail_condition), book.condition?.localizedLabel())
            } else {
                DetailLine(stringResource(R.string.detail_platform), book.platform)
            }
            if (book.customTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    book.customTags.forEach { tag ->
                        PillBadge(
                            text = "#$tag",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValuationCard(
    book: Book,
    estimate: ResaleEstimate?,
    isEstimating: Boolean,
    onRefreshEstimate: () -> Unit,
    onSaveObservedPrice: (Double) -> Unit
) {
    val context = LocalContext.current
    val activeLocale = LocaleFormatter.activeLocale(context)
    var customPriceInput by remember(book.estimatedResalePrice) {
        mutableStateOf(book.estimatedResalePrice?.toString().orEmpty())
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        stringResource(R.string.detail_valuation_title),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (book.mediaType == MediaType.PHYSICAL) {
                    OutlinedButton(
                        onClick = onRefreshEstimate,
                        enabled = !isEstimating,
                        shape = RoundedCornerShape(50)
                    ) {
                        if (isEstimating) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.detail_calculating))
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_recalculate))
                        }
                    }
                }
            }

            DetailLine(
                stringResource(R.string.detail_retail_price),
                book.publisherPrice?.let { LocaleFormatter.formatCurrency(it, activeLocale) }
            )
            DetailLine(
                stringResource(R.string.detail_purchase_price, book.purchaseType.localizedLabel()),
                book.purchasePrice?.let { LocaleFormatter.formatCurrency(it, activeLocale) }
            )

            if (book.mediaType == MediaType.PHYSICAL) {
                val avgPrice = estimate?.averagePrice ?: book.estimatedResalePrice
                if (avgPrice != null) {
                    Text(
                        text = if (estimate != null) {
                            stringResource(
                                R.string.detail_resale_range,
                                LocaleFormatter.formatCurrency(estimate.averagePrice, activeLocale),
                                LocaleFormatter.formatCurrency(estimate.minPrice, activeLocale),
                                LocaleFormatter.formatCurrency(estimate.maxPrice, activeLocale)
                            )
                        } else {
                            stringResource(
                                R.string.detail_resale_single,
                                LocaleFormatter.formatCurrency(avgPrice, activeLocale)
                            )
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (estimate != null) {
                    Text(
                        text = estimate.localizedSourceDescription(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = stringResource(R.string.detail_verify_on),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ResaleMarketplace.entries.forEach { marketplace ->
                        OutlinedButton(
                            onClick = {
                                val url = ResaleUrlBuilder.buildUrl(marketplace, book)
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                context.startActivity(intent)
                            },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(marketplace.label)
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = customPriceInput,
                        onValueChange = { customPriceInput = it.replace(',', '.') },
                        label = { Text(stringResource(R.string.detail_observed_price_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            customPriceInput.toDoubleOrNull()?.let { onSaveObservedPrice(it) }
                        },
                        enabled = customPriceInput.toDoubleOrNull() != null
                    ) {
                        Text(stringResource(R.string.action_validate))
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.detail_digital_not_resalable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LoanTrackingCard(
    book: Book,
    onOpenLentDialog: () -> Unit,
    onMarkReturned: () -> Unit
) {
    val activeLocale = LocaleFormatter.activeLocale(LocalContext.current)
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.PersonOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.detail_loan_title), style = MaterialTheme.typography.titleMedium)
            }
            if (book.isLent) {
                val dateLabel = book.lentDate?.let {
                    " " + stringResource(R.string.detail_loan_since, LocaleFormatter.formatDate(it, activeLocale))
                }.orEmpty()
                Text(
                    text = stringResource(R.string.detail_loan_lent_text, book.lentTo.orEmpty(), dateLabel),
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onMarkReturned) { Text(stringResource(R.string.detail_loan_mark_returned)) }
                    OutlinedButton(onClick = onOpenLentDialog) { Text(stringResource(R.string.action_edit)) }
                }
            } else {
                Text(
                    text = stringResource(R.string.detail_loan_in_library),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onOpenLentDialog) { Text(stringResource(R.string.detail_lend_title)) }
            }
        }
    }
}
