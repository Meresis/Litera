package com.litera.app.ui.screens.bookedit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.ui.components.AmazonWebImportDialog
import com.litera.app.ui.components.BookCoverImage
import com.litera.app.ui.components.CoverPickerSheet
import com.litera.app.ui.components.FullScreenCoverDialog
import com.litera.app.ui.components.GenreSelectorField
import com.litera.app.ui.components.LiteraTopAppBar
import com.litera.app.ui.components.QuickAddBookSheet
import com.litera.app.ui.components.ShelfSelectorField
import com.litera.app.ui.components.StarRatingBar
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookEditScreen(
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    onOpenDuplicate: (String) -> Unit,
    viewModel: BookEditViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val existingSagas by viewModel.existingSagas.collectAsStateWithLifecycle()
    val availableShelves by viewModel.availableShelves.collectAsStateWithLifecycle()

    var showSearchDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showCoverSheet by remember { mutableStateOf(false) }
    var showFullScreenCover by remember { mutableStateOf(false) }
    var showAmazonWebImport by remember { mutableStateOf(false) }
    var quickAddSearchCandidate by remember { mutableStateOf<MetadataSearchCandidate?>(null) }

    // Accordéons repliés par défaut lors d'un ajout (ouvert à la demande)
    var expandEdition by remember { mutableStateOf(false) }
    var expandConditionPrice by remember { mutableStateOf(false) }
    var expandSynopsisNotes by remember { mutableStateOf(false) }
    var showSubtitleField by remember { mutableStateOf(false) }

    val localCover = state.localCoverPath
    val hasCover = (!localCover.isNullOrBlank() && File(localCover).exists()) ||
        !state.coverUrl.isNullOrBlank()

    Scaffold(
        topBar = {
            LiteraTopAppBar(
                subtitle = if (state.isEditing) "Modifier le livre" else "Nouveau livre",
                onNavigateBack = onBack
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Button(
                    onClick = { viewModel.saveBook(onSaved) },
                    enabled = state.title.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .height(50.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (state.isEditing) "Enregistrer les modifications" else "Enregistrer le livre")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Alerte doublon intelligent
            state.duplicateBook?.let { dup ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Doublon détecté",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "« ${dup.title} » (${dup.mediaType.label})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        TextButton(onClick = { onOpenDuplicate(dup.id) }) {
                            Text("Voir")
                        }
                    }
                }
            }

            // SECTION 1 — L'ESSENTIEL
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Bloc compact Couverture + Changer
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BookCoverImage(
                            title = state.title.ifBlank { "Couverture" },
                            coverUrl = state.coverUrl,
                            localCoverPath = state.localCoverPath,
                            modifier = Modifier
                                .width(78.dp)
                                .height(114.dp)
                                .clickable(enabled = hasCover) { showFullScreenCover = true },
                            cornerRadius = 12.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showCoverSheet = true },
                                shape = RoundedCornerShape(50)
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (hasCover) "Changer" else "Ajouter couverture")
                            }
                            Text(
                                text = "Multi-sources, photo ou galerie",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Barre compacte d'import (ISBN/ASIN, Recherche, Amazon Web)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = state.isbn,
                            onValueChange = viewModel::onIdentifierInputChanged,
                            label = { Text("ISBN / ASIN ou lien Amazon") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { viewModel.fetchByIsbn() },
                            enabled = state.isbn.isNotBlank() && !state.isLookingUp,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (state.isLookingUp) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remplir")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                searchQuery = state.title
                                showSearchDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Rechercher", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { showAmazonWebImport = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Amazon.fr", maxLines = 1)
                        }
                    }

                    state.lookupMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    Text("Type de média", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        BookCategory.entries.forEachIndexed { idx, cat ->
                            SegmentedButton(
                                selected = state.bookCategory == cat,
                                onClick = { viewModel.setBookCategory(cat) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = BookCategory.entries.size)
                            ) {
                                Text(cat.shortLabel, maxLines = 1)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = state.title,
                        onValueChange = { v -> viewModel.updateState { it.copy(title = v) } },
                        label = { Text("Titre *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.subtitle.isNotBlank() || showSubtitleField) {
                        OutlinedTextField(
                            value = state.subtitle,
                            onValueChange = { v -> viewModel.updateState { it.copy(subtitle = v) } },
                            label = { Text("Sous-titre (optionnel)") },
                            singleLine = true,
                            trailingIcon = if (state.title.isNotBlank() && state.subtitle.isNotBlank()) {
                                {
                                    IconButton(onClick = viewModel::swapTitleAndSubtitle) {
                                        Icon(
                                            imageVector = Icons.Rounded.SwapVert,
                                            contentDescription = "Inverser titre et sous-titre"
                                        )
                                    }
                                }
                            } else null,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        TextButton(
                            onClick = { showSubtitleField = true },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Ajouter un sous-titre")
                        }
                    }
                    OutlinedTextField(
                        value = state.authorsText,
                        onValueChange = { v -> viewModel.updateState { it.copy(authorsText = v) } },
                        label = {
                            Text(
                                if (state.bookCategory == BookCategory.COMIC) "Scénariste(s) / Auteur(s)"
                                else "Auteur(s)"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (state.bookCategory == BookCategory.COMIC) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.illustrator,
                                onValueChange = { v -> viewModel.updateState { it.copy(illustrator = v) } },
                                label = { Text("Dessinateur") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = state.colorist,
                                onValueChange = { v -> viewModel.updateState { it.copy(colorist = v) } },
                                label = { Text("Coloriste") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else if (state.bookCategory == BookCategory.AUDIOBOOK) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.narrator,
                                onValueChange = { v -> viewModel.updateState { it.copy(narrator = v) } },
                                label = { Text("Narrateur / Lecteur") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = state.durationMinutes,
                                onValueChange = { v -> viewModel.updateState { it.copy(durationMinutes = v.filter(Char::isDigit)) } },
                                label = { Text("Durée (min)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(116.dp)
                            )
                        }
                        SagaNameNormalizer.formatDurationMinutes(state.durationMinutes.toIntOrNull())?.let { formatted ->
                            Text(
                                text = "Durée formatée : $formatted",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        val audioSources = remember { listOf("Audible", "MP3/M4B", "CD", "Audiobookshelf") }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            audioSources.forEach { src ->
                                FilterChip(
                                    selected = state.audioSource.equals(src, ignoreCase = true),
                                    onClick = { viewModel.updateState { it.copy(audioSource = src, platform = src) } },
                                    label = { Text(src) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = state.audioSource,
                            onValueChange = { v -> viewModel.updateState { it.copy(audioSource = v) } },
                            label = { Text("Source audio (Audible, MP3/M4B...)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = state.seriesName,
                            onValueChange = { v ->
                                viewModel.updateState {
                                    it.copy(
                                        seriesName = v,
                                        sagaId = if (v.isBlank()) null else it.sagaId
                                    )
                                }
                            },
                            label = { Text("Saga / Série") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = state.seriesVolume,
                            onValueChange = { v -> viewModel.updateState { it.copy(seriesVolume = v) } },
                            label = { Text("Tome") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(88.dp)
                        )
                    }
                    val matchingSagas = remember(existingSagas, state.seriesName) {
                        val q = state.seriesName.trim()
                        val list = if (q.isEmpty()) existingSagas else existingSagas.filter {
                            it.name.contains(q, ignoreCase = true)
                        }
                        list.take(5)
                    }
                    if (matchingSagas.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            matchingSagas.forEach { saga ->
                                FilterChip(
                                    selected = state.sagaId == saga.id || state.seriesName.equals(saga.name, ignoreCase = true),
                                    onClick = { viewModel.selectExistingSaga(saga) },
                                    label = { Text(saga.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        MediaType.entries.forEachIndexed { idx, type ->
                            SegmentedButton(
                                selected = state.mediaType == type,
                                onClick = { viewModel.setMediaType(type) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = MediaType.entries.size)
                            ) {
                                Text(type.label)
                            }
                        }
                    }

                    Text("Statut de lecture", style = MaterialTheme.typography.labelLarge)
                    val orderedStatuses = remember {
                        listOf(
                            ReadingStatus.TO_READ,
                            ReadingStatus.READ,
                            ReadingStatus.WISHLIST,
                            ReadingStatus.READING,
                            ReadingStatus.ABANDONED
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        orderedStatuses.forEach { status ->
                            FilterChip(
                                selected = state.readingStatus == status,
                                onClick = { viewModel.updateState { it.copy(readingStatus = status) } },
                                label = { Text(status.label) }
                            )
                        }
                    }

                    val parsedGenres = remember(state.genresText) {
                        GenreShelfCatalog.parseGenres(state.genresText)
                    }
                    GenreSelectorField(
                        genres = parsedGenres,
                        onGenresChange = viewModel::setGenres,
                        modifier = Modifier.fillMaxWidth()
                    )

                    ShelfSelectorField(
                        selectedShelf = state.location,
                        availableShelves = availableShelves,
                        suggestedShelf = remember(parsedGenres, state.bookCategory) {
                            GenreShelfCatalog.suggestShelf(parsedGenres, state.bookCategory)
                        },
                        onShelfSelected = viewModel::setLocation,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // SECTION 2 — ACCORDÉONS REPLIABLES
            val editionSummary = remember(
                state.mediaType,
                state.physicalFormat,
                state.digitalFormat,
                state.pageCount,
                state.publisher,
                state.asin
            ) {
                val formatLbl = if (state.mediaType == MediaType.PHYSICAL) {
                    state.physicalFormat.label
                } else {
                    state.digitalFormat.label
                }
                listOfNotNull(
                    formatLbl,
                    state.pageCount.takeIf { it.isNotBlank() }?.let { "$it p." },
                    state.publisher.takeIf { it.isNotBlank() },
                    state.asin.takeIf { it.isNotBlank() }?.let { "ASIN $it" }
                ).joinToString(" • ")
            }
            ExpandableFormSection(
                title = "Détails de l'édition",
                summary = editionSummary,
                expanded = expandEdition,
                onToggle = { expandEdition = !expandEdition }
            ) {
                if (state.mediaType == MediaType.PHYSICAL) {
                    Text("Format physique", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PhysicalFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = state.physicalFormat == fmt,
                                onClick = { viewModel.setPhysicalFormat(fmt) },
                                label = { Text(fmt.label) }
                            )
                        }
                    }
                } else {
                    Text("Support numérique", style = MaterialTheme.typography.labelLarge)
                    if (state.bookCategory != BookCategory.AUDIOBOOK) {
                        FilterChip(
                            selected = state.platform.equals("Kindle", ignoreCase = true) || state.platform.isBlank(),
                            onClick = {
                                viewModel.updateState {
                                    it.copy(digitalFormat = DigitalFormat.KINDLE_AZW, platform = "Kindle")
                                }
                            },
                            label = { Text("Kindle (par défaut)") }
                        )
                    }
                    OutlinedTextField(
                        value = state.platform,
                        onValueChange = { v -> viewModel.updateState { it.copy(platform = v) } },
                        label = { Text("Plateforme numérique") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.publisher,
                        onValueChange = { v -> viewModel.updateState { it.copy(publisher = v) } },
                        label = { Text("Éditeur") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = state.publishedYear,
                        onValueChange = { v -> viewModel.updateState { it.copy(publishedYear = v.filter(Char::isDigit)) } },
                        label = { Text("Année") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(96.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.pageCount,
                        onValueChange = { v -> viewModel.updateState { it.copy(pageCount = v.filter(Char::isDigit)) } },
                        label = { Text("Pages") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = state.language,
                        onValueChange = { v -> viewModel.updateState { it.copy(language = v) } },
                        label = { Text("Langue") },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = state.asin,
                    onValueChange = { v -> viewModel.updateState { it.copy(asin = v.trim().uppercase()) } },
                    label = { Text("ASIN Amazon (optionnel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.customTagsText,
                    onValueChange = { v -> viewModel.updateState { it.copy(customTagsText = v) } },
                    label = { Text("Tags personnels") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val conditionPriceSummary = remember(
                state.mediaType,
                state.condition,
                state.location,
                state.purchasePrice,
                state.publisherPrice
            ) {
                listOfNotNull(
                    if (state.mediaType == MediaType.PHYSICAL) state.condition.label else null,
                    state.location.takeIf { it.isNotBlank() },
                    state.purchasePrice.takeIf { it.isNotBlank() }?.let { "Payé $it €" }
                        ?: state.publisherPrice.takeIf { it.isNotBlank() }?.let { "Neuf $it €" }
                ).joinToString(" • ").ifBlank { "Optionnel" }
            }
            ExpandableFormSection(
                title = "État, Rangement & Prix",
                summary = conditionPriceSummary,
                expanded = expandConditionPrice,
                onToggle = { expandConditionPrice = !expandConditionPrice }
            ) {
                if (state.mediaType == MediaType.PHYSICAL) {
                    Text("État", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BookCondition.entries.forEach { cond ->
                            FilterChip(
                                selected = state.condition == cond,
                                onClick = { viewModel.updateState { it.copy(condition = cond) } },
                                label = { Text(cond.label) }
                            )
                        }
                    }
                }
                Text("Mode d'acquisition", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PurchaseType.entries.forEach { type ->
                        FilterChip(
                            selected = state.purchaseType == type,
                            onClick = {
                                viewModel.updateState {
                                    val autoPaid = when (type) {
                                        PurchaseType.GIFT, PurchaseType.BORROWED -> "0"
                                        PurchaseType.NEW -> it.publisherPrice.ifBlank { it.purchasePrice }
                                        PurchaseType.USED -> it.purchasePrice
                                    }
                                    it.copy(purchaseType = type, purchasePrice = autoPaid)
                                }
                            },
                            label = { Text(type.label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.purchasePrice,
                        onValueChange = { v -> viewModel.updateState { it.copy(purchasePrice = v) } },
                        label = { Text("Prix payé (€)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = state.publisherPrice,
                        onValueChange = { v ->
                            viewModel.updateState {
                                it.copy(publisherPrice = v, isPublisherPriceEstimated = false)
                            }
                        },
                        label = {
                            Text(if (state.isPublisherPriceEstimated) "Prix neuf (€) · estimé" else "Prix neuf (€)")
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                val retailWarning = remember(
                    state.publisherPrice,
                    state.mediaType,
                    state.physicalFormat,
                    state.bookCategory,
                    state.genresText,
                    state.title,
                    state.publisher
                ) {
                    val entered = state.publisherPrice.replace(',', '.').toDoubleOrNull()
                    RetailPriceDefaults.retailPriceWarning(
                        price = entered,
                        mediaType = state.mediaType,
                        physicalFormat = if (state.mediaType == MediaType.PHYSICAL) state.physicalFormat else null,
                        category = state.bookCategory,
                        genres = GenreShelfCatalog.parseGenres(state.genresText),
                        title = state.title,
                        publisher = state.publisher
                    )
                }
                if (retailWarning != null) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = retailWarning,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            TextButton(
                                onClick = viewModel::applyFormatDefaultRetailPrice,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("Appliquer le prix du format")
                            }
                        }
                    }
                }
                if (state.mediaType == MediaType.PHYSICAL) {
                    OutlinedTextField(
                        value = state.estimatedResalePrice,
                        onValueChange = { v -> viewModel.updateState { it.copy(estimatedResalePrice = v) } },
                        label = { Text("Revente estimée (€ - auto si vide)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Livre actuellement prêté", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = state.isLent,
                            onCheckedChange = { checked -> viewModel.updateState { it.copy(isLent = checked) } }
                        )
                    }
                    if (state.isLent) {
                        OutlinedTextField(
                            value = state.lentTo,
                            onValueChange = { v -> viewModel.updateState { it.copy(lentTo = v) } },
                            label = { Text("Prêté à") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            val notesSummary = remember(state.rating, state.description, state.personalNotes) {
                listOfNotNull(
                    if (state.rating > 0f) "${state.rating} ★" else null,
                    if (state.description.isNotBlank()) "Résumé présent" else null,
                    if (state.personalNotes.isNotBlank()) "Notes" else null
                ).joinToString(" • ").ifBlank { "Note, résumé, citations" }
            }
            ExpandableFormSection(
                title = "Résumé & Notes personnelles",
                summary = notesSummary,
                expanded = expandSynopsisNotes,
                onToggle = { expandSynopsisNotes = !expandSynopsisNotes }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Note", style = MaterialTheme.typography.labelLarge)
                    StarRatingBar(
                        rating = state.rating,
                        starSize = 26.dp,
                        onRatingChanged = { r -> viewModel.updateState { it.copy(rating = r) } }
                    )
                }
                OutlinedTextField(
                    value = state.description,
                    onValueChange = { v -> viewModel.updateState { it.copy(description = v) } },
                    label = { Text("Résumé") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.personalNotes,
                    onValueChange = { v -> viewModel.updateState { it.copy(personalNotes = v) } },
                    label = { Text("Avis personnel & Citations") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showSearchDialog) {
        AlertDialog(
            onDismissRequest = {
                showSearchDialog = false
                viewModel.clearSearchResults()
            },
            title = { Text("Rechercher un livre") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Titre ou Auteur") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { viewModel.searchByTitleOrAuthor(searchQuery) },
                            enabled = searchQuery.isNotBlank() && !state.isSearching
                        ) {
                            Text("OK")
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = state.includeAmazonSearch,
                            onClick = { viewModel.toggleIncludeAmazonSearch(!state.includeAmazonSearch) },
                            label = { Text("Inclure Amazon") }
                        )
                        TextButton(
                            onClick = {
                                showSearchDialog = false
                                showAmazonWebImport = true
                            }
                        ) {
                            Text("Ouvrir Amazon.fr")
                        }
                    }
                    if (state.isSearching) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                    } else {
                        LazyColumn(
                            modifier = Modifier.height(260.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.searchResults) { candidate ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showSearchDialog = false
                                            viewModel.clearSearchResults()
                                            if (state.isEditing) {
                                                viewModel.applyCandidate(candidate)
                                            } else {
                                                quickAddSearchCandidate = candidate
                                            }
                                        },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        BookCoverImage(
                                            title = candidate.title,
                                            coverUrl = candidate.coverUrl,
                                            localCoverPath = null,
                                            modifier = Modifier
                                                .width(44.dp)
                                                .height(64.dp),
                                            cornerRadius = 6.dp
                                        )
                                        Column {
                                            Text(candidate.title, style = MaterialTheme.typography.titleSmall)
                                            if (candidate.authors.isNotEmpty()) {
                                                Text(
                                                    candidate.authors.joinToString(", "),
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            Text(
                                                buildString {
                                                    append(candidate.source)
                                                    candidate.publishedYear?.let { append(" • $it") }
                                                    candidate.asin?.let { append(" • ASIN $it") }
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSearchDialog = false
                    viewModel.clearSearchResults()
                }) {
                    Text("Fermer")
                }
            }
        )
    }

    quickAddSearchCandidate?.let { candidate ->
        QuickAddBookSheet(
            candidate = candidate,
            initialStatus = state.readingStatus,
            preferredCategory = state.bookCategory,
            isSaving = false,
            onConfirmQuickAdd = { choice ->
                quickAddSearchCandidate = null
                viewModel.quickSaveCandidate(candidate, choice, onSaved)
            },
            onEditDetails = { choice ->
                viewModel.applyQuickAddChoice(candidate, choice)
                quickAddSearchCandidate = null
            },
            onDismiss = { quickAddSearchCandidate = null }
        )
    }

    if (showCoverSheet) {
        CoverPickerSheet(
            bookId = state.id,
            isSearchingProposals = state.isSearchingCovers,
            proposals = state.coverProposals,
            hasSearchedOnce = state.hasSearchedCovers,
            onSearchProposals = viewModel::searchAlternativeCovers,
            onSelectProposal = viewModel::selectProposedCover,
            onPhotoCaptured = viewModel::setCapturedCoverPath,
            onImagePicked = viewModel::importCoverFromUri,
            onDismiss = { showCoverSheet = false }
        )
    }

    if (showFullScreenCover) {
        FullScreenCoverDialog(
            title = state.title.ifBlank { "Couverture" },
            coverUrl = state.coverUrl,
            localCoverPath = state.localCoverPath,
            onDismiss = { showFullScreenCover = false }
        )
    }

    if (showAmazonWebImport) {
        AmazonWebImportDialog(
            initialCodeOrQuery = state.asin.ifBlank { state.isbn.ifBlank { state.title } },
            preferredCategory = state.bookCategory,
            onCandidateImported = { candidate ->
                viewModel.applyCandidate(candidate)
                viewModel.updateState {
                    it.copy(lookupMessage = "Fiche importée depuis ${candidate.source}")
                }
                showAmazonWebImport = false
            },
            onDismiss = { showAmazonWebImport = false }
        )
    }
}

@Composable
private fun ExpandableFormSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!expanded && summary.isNotBlank()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Replier" else "Déplier",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
            }
        }
    }
}
