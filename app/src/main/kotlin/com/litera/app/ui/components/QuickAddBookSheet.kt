package com.litera.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.litera.app.R
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.ui.i18n.localizedDuration
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedVolumeLabel
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.MediaCategoryClassifier
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import javax.inject.Inject
import javax.inject.Singleton

data class QuickAddChoice(
    val readingStatus: ReadingStatus,
    val category: BookCategory,
    val mediaType: MediaType,
    val physicalFormat: PhysicalFormat?,
    val digitalFormat: DigitalFormat?,
    val audioSource: String? = null
)

@Singleton
class PendingBookCandidateHolder @Inject constructor() {
    @Volatile
    private var pending: MetadataSearchCandidate? = null

    fun set(candidate: MetadataSearchCandidate) {
        pending = candidate
    }

    fun consume(): MetadataSearchCandidate? {
        val value = pending
        pending = null
        return value
    }
}

@Composable
fun rememberFabNestedScrollConnection(
    onScrollingDownChanged: (Boolean) -> Unit
): NestedScrollConnection {
    return remember(onScrollingDownChanged) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8f) {
                    onScrollingDownChanged(true)
                } else if (available.y > 8f) {
                    onScrollingDownChanged(false)
                }
                return Offset.Zero
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickAddBookSheet(
    candidate: MetadataSearchCandidate,
    initialStatus: ReadingStatus,
    preferredCategory: BookCategory? = null,
    isSaving: Boolean,
    onConfirmQuickAdd: (QuickAddChoice) -> Unit,
    onEditDetails: (QuickAddChoice) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val quickStatuses = remember {
        listOf(ReadingStatus.TO_READ, ReadingStatus.READ, ReadingStatus.WISHLIST)
    }
    var selectedStatus by remember(candidate.title, initialStatus) {
        mutableStateOf(if (initialStatus in quickStatuses) initialStatus else ReadingStatus.TO_READ)
    }

    val inferredCategory = preferredCategory ?: candidate.bookCategory ?: MediaCategoryClassifier.classify(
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

    val initialMediaType = candidate.mediaType
        ?: when {
            inferredCategory == BookCategory.AUDIOBOOK -> MediaType.DIGITAL
            candidate.asin?.startsWith("B0") == true && candidate.isbn13 == null -> MediaType.DIGITAL
            else -> MediaType.PHYSICAL
        }

    var selectedMediaType by remember(candidate.title, inferredCategory) { mutableStateOf(initialMediaType) }
    var selectedPhysicalFormat by remember(candidate.title, inferredCategory) {
        mutableStateOf(
            candidate.physicalFormat
                ?: if (inferredCategory == BookCategory.COMIC) PhysicalFormat.BD_MANGA else PhysicalFormat.BROCHE
        )
    }
    var selectedDigitalFormat by remember(candidate.title, inferredCategory) {
        mutableStateOf(
            candidate.digitalFormat
                ?: if (inferredCategory == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK else DigitalFormat.KINDLE_AZW
        )
    }
    var selectedAudioSource by remember(candidate.title, inferredCategory) {
        mutableStateOf(candidate.audioSource ?: "Audible")
    }

    fun buildChoice(): QuickAddChoice = QuickAddChoice(
        readingStatus = selectedStatus,
        category = inferredCategory,
        mediaType = selectedMediaType,
        physicalFormat = if (selectedMediaType == MediaType.PHYSICAL) selectedPhysicalFormat else null,
        digitalFormat = if (selectedMediaType == MediaType.DIGITAL) selectedDigitalFormat else null,
        audioSource = if (inferredCategory == BookCategory.AUDIOBOOK) selectedAudioSource else null
    )

    val formatLabel = when {
        inferredCategory == BookCategory.AUDIOBOOK -> selectedAudioSource
        selectedMediaType == MediaType.DIGITAL -> selectedDigitalFormat.label
        else -> selectedPhysicalFormat.label
    }
    val durationLabel = SagaNameNormalizer.formatDurationMinutes(candidate.durationMinutes)

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookCoverImage(
                    title = candidate.title,
                    coverUrl = candidate.coverUrl,
                    localCoverPath = null,
                    modifier = Modifier
                        .width(76.dp)
                        .height(112.dp),
                    cornerRadius = 12.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = candidate.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = LocalLiteraDisplayFont.current,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!candidate.subtitle.isNullOrBlank()) {
                        Text(
                            text = candidate.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (candidate.authors.isNotEmpty()) {
                        Text(
                            text = candidate.authors.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (inferredCategory == BookCategory.COMIC && !candidate.illustrator.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.quick_add_illustrator, candidate.illustrator),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (inferredCategory == BookCategory.AUDIOBOOK && !candidate.narrator.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.quick_add_narrator, candidate.narrator),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val localizedDurationLabel = candidate.durationMinutes?.let { localizedDuration(it) } ?: durationLabel
                    val localizedFormatLabel = when {
                        selectedMediaType == MediaType.PHYSICAL -> selectedPhysicalFormat.localizedLabel()
                        else -> selectedDigitalFormat.localizedLabel()
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (inferredCategory != BookCategory.BOOK) {
                            BookCategoryBadge(category = inferredCategory, durationLabel = localizedDurationLabel)
                        } else {
                            MediaTypeBadge(mediaType = selectedMediaType, formatLabel = localizedFormatLabel)
                        }
                        candidate.pageCount?.takeIf { inferredCategory != BookCategory.AUDIOBOOK }?.let {
                            PillBadge(
                                text = stringResource(R.string.label_pages_short, it),
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!candidate.seriesName.isNullOrBlank()) {
                        val volStr = localizedVolumeLabel(candidate.seriesVolume)
                        Text(
                            text = listOfNotNull(
                                stringResource(R.string.quick_add_saga_label, candidate.seriesName),
                                volStr
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val metaLine = listOfNotNull(
                        candidate.publisher,
                        candidate.publishedYear?.toString(),
                        candidate.source
                    ).joinToString(" • ")
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Sélecteur rapide de format adapté au média
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(
                        if (inferredCategory == BookCategory.AUDIOBOOK) R.string.quick_add_audio_source
                        else R.string.pal_sheet_format_title
                    ),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (inferredCategory) {
                        BookCategory.BOOK -> {
                            listOf(
                                PhysicalFormat.POCHE,
                                PhysicalFormat.BROCHE,
                                PhysicalFormat.RELIE,
                                PhysicalFormat.GRAND_FORMAT
                            ).forEach { fmt ->
                                FilterChip(
                                    selected = selectedMediaType == MediaType.PHYSICAL && selectedPhysicalFormat == fmt,
                                    onClick = {
                                        selectedMediaType = MediaType.PHYSICAL
                                        selectedPhysicalFormat = fmt
                                    },
                                    label = { Text(fmt.localizedLabel()) }
                                )
                            }
                            FilterChip(
                                selected = selectedMediaType == MediaType.DIGITAL,
                                onClick = {
                                    selectedMediaType = MediaType.DIGITAL
                                    selectedDigitalFormat = candidate.digitalFormat ?: DigitalFormat.KINDLE_AZW
                                },
                                label = { Text(stringResource(R.string.digital_kindle)) }
                            )
                        }
                        BookCategory.COMIC -> {
                            FilterChip(
                                selected = selectedMediaType == MediaType.PHYSICAL,
                                onClick = {
                                    selectedMediaType = MediaType.PHYSICAL
                                    selectedPhysicalFormat = PhysicalFormat.BD_MANGA
                                },
                                label = { Text(stringResource(R.string.quick_add_comic_paper)) }
                            )
                            FilterChip(
                                selected = selectedMediaType == MediaType.DIGITAL,
                                onClick = {
                                    selectedMediaType = MediaType.DIGITAL
                                    selectedDigitalFormat = DigitalFormat.PDF
                                },
                                label = { Text(stringResource(R.string.media_type_digital)) }
                            )
                        }
                        BookCategory.AUDIOBOOK -> {
                            listOf("Audible", "MP3/M4B", "CD", "Apple Books").forEach { src ->
                                FilterChip(
                                    selected = selectedAudioSource.equals(src, ignoreCase = true),
                                    onClick = {
                                        selectedMediaType = if (src == "CD") MediaType.PHYSICAL else MediaType.DIGITAL
                                        selectedDigitalFormat = DigitalFormat.AUDIOBOOK
                                        selectedAudioSource = src
                                    },
                                    label = { Text(src) }
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.quick_add_reading_status), style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    quickStatuses.forEachIndexed { idx, status ->
                        val shortLabel = when (status) {
                            ReadingStatus.TO_READ -> stringResource(R.string.status_to_read)
                            ReadingStatus.READ -> stringResource(R.string.status_read)
                            ReadingStatus.WISHLIST -> stringResource(R.string.status_wishlist)
                            else -> status.localizedLabel()
                        }
                        SegmentedButton(
                            selected = selectedStatus == status,
                            onClick = { selectedStatus = status },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = quickStatuses.size)
                        ) {
                            Text(shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onConfirmQuickAdd(buildChoice()) },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.quick_add_saving))
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.quick_add_confirm))
                    }
                }

                OutlinedButton(
                    onClick = { onEditDetails(buildChoice()) },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.quick_add_edit_details))
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
