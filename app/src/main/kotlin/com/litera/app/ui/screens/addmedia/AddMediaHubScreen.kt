package com.litera.app.ui.screens.addmedia

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.ui.components.AmazonWebImportDialog
import com.litera.app.ui.components.BookCategoryBadge
import com.litera.app.ui.components.BookCoverImage
import com.litera.app.ui.components.LiteraTopAppBar
import com.litera.app.ui.components.QuickAddBookSheet
import com.litera.app.ui.components.buildAmazonStartUrl
import com.litera.app.ui.theme.LocalLiteraDisplayFont

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddMediaHubScreen(
    onBack: () -> Unit,
    onOpenScanner: (BookCategory, ReadingStatus) -> Unit,
    onOpenManualEdit: (BookCategory, MediaType, ReadingStatus) -> Unit,
    onOpenBookDetail: (String) -> Unit,
    viewModel: AddMediaHubViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var showAmazonDialog by remember { mutableStateOf(false) }
    var amazonInitialQuery by remember { mutableStateOf("") }

    fun openAmazonInApp(queryOrUrl: String) {
        amazonInitialQuery = queryOrUrl
        showAmazonDialog = true
    }

    fun openAmazonExternal(queryOrUrl: String) {
        val targetUrl = buildAmazonStartUrl(queryOrUrl, state.selectedCategory)
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
        }
    }

    Scaffold(
        topBar = {
            LiteraTopAppBar(
                subtitle = "Ajouter à votre bibliothèque",
                onNavigateBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Étape 1 : Sélection du média en priorité
            item {
                Text(
                    text = "1. Choisissez le type de média",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MediaSelectorCard(
                        category = BookCategory.BOOK,
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = "Roman",
                        subtitle = "Poche, broché, ebook",
                        selected = state.selectedCategory == BookCategory.BOOK,
                        onClick = { viewModel.selectCategory(BookCategory.BOOK) },
                        modifier = Modifier.weight(1f)
                    )
                    MediaSelectorCard(
                        category = BookCategory.COMIC,
                        icon = Icons.Rounded.ChatBubbleOutline,
                        title = "BD",
                        subtitle = "BD, Comics, Manga",
                        selected = state.selectedCategory == BookCategory.COMIC,
                        onClick = { viewModel.selectCategory(BookCategory.COMIC) },
                        modifier = Modifier.weight(1f)
                    )
                    MediaSelectorCard(
                        category = BookCategory.AUDIOBOOK,
                        icon = Icons.Rounded.Headphones,
                        title = "Audio",
                        subtitle = "Audible, M4B, CD",
                        selected = state.selectedCategory == BookCategory.AUDIOBOOK,
                        onClick = { viewModel.selectCategory(BookCategory.AUDIOBOOK) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Étape 2 : Recherche par titre avec suggestions en direct + collage URL Amazon / ISBN / ASIN
            item {
                Text(
                    text = "2. Recherchez un titre ou collez un lien / code",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                val searchHint = when (state.selectedCategory) {
                    BookCategory.BOOK -> "Titre, auteur, ISBN ou lien Amazon..."
                    BookCategory.COMIC -> "Titre BD / manga, série, ISBN ou lien Amazon..."
                    BookCategory.AUDIOBOOK -> "Titre audio, auteur, ASIN ou lien Audible..."
                }
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChanged,
                    placeholder = {
                        Text(searchHint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                    },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onQueryChanged("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Effacer")
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            viewModel.triggerImmediateSearch()
                        }
                    ),
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = state.includeAmazon,
                        onClick = viewModel::toggleIncludeAmazon,
                        label = { Text("Inclure Amazon.fr") }
                    )
                    if (state.query.trim().length >= 2) {
                        FilterChip(
                            selected = false,
                            onClick = { openAmazonInApp(state.query.trim()) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Chercher sur Amazon.fr") }
                        )
                    }
                }
            }

            // Détection URL Amazon / ISBN / ASIN collé directement
            val parsed = state.parsedIdentifier
            if (parsed.isAmazonUrl || parsed.isbn13 != null || parsed.isbn10 != null || parsed.asin != null) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val codeLabel = parsed.isbn13 ?: parsed.asin ?: parsed.isbn10.orEmpty()
                            Text(
                                text = if (parsed.isAmazonUrl) {
                                    "Lien Amazon détecté ($codeLabel)"
                                } else {
                                    "Identifiant détecté : $codeLabel"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = viewModel::fetchDirectIdentifier,
                                    enabled = !state.isSearching,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Importer auto", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { openAmazonInApp(state.query.trim()) },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Ouvrir sur Amazon", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (state.isSearching) {
                item {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            state.statusMessage?.let { msg ->
                item {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Suggestions en direct (titres proches ou identiques)
            if (state.suggestions.isNotEmpty()) {
                item {
                    Text(
                        text = "Suggestions correspondantes (${state.suggestions.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(
                    items = state.suggestions,
                    key = { "${it.source}|${it.asin ?: it.isbn13 ?: it.title}|${it.authors.firstOrNull().orEmpty()}" }
                ) { candidate ->
                    SuggestionCandidateCard(
                        candidate = candidate,
                        onSelect = { viewModel.onSuggestionClicked(candidate) },
                        onOpenAmazon = {
                            val q = candidate.asin ?: candidate.isbn13 ?: "${candidate.title} ${candidate.authors.firstOrNull().orEmpty()}".trim()
                            openAmazonInApp(q)
                        },
                        onOpenAmazonExternal = {
                            val q = candidate.asin ?: candidate.isbn13 ?: "${candidate.title} ${candidate.authors.firstOrNull().orEmpty()}".trim()
                            openAmazonExternal(q)
                        }
                    )
                }
            } else if (state.hasSearchedOnce && !state.isSearching && state.query.trim().length >= 2) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Aucun résultat satisfaisant pour « ${state.query.trim()} » ?",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { openAmazonInApp(state.query.trim()) },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Voir sur Amazon.fr", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val defMedia = if (state.selectedCategory == BookCategory.AUDIOBOOK) MediaType.DIGITAL else MediaType.PHYSICAL
                                        onOpenManualEdit(state.selectedCategory, defMedia, state.defaultReadingStatus)
                                    },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Saisie manuelle", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Étape 3 : Méthodes d'ajout adaptées au média choisi
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Méthodes adaptées (${state.selectedCategory.label})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                MediaSpecificActionsBlock(
                    category = state.selectedCategory,
                    currentQuery = state.query.trim(),
                    onScan = { onOpenScanner(state.selectedCategory, state.defaultReadingStatus) },
                    onOpenAmazon = { openAmazonInApp(state.query.trim()) },
                    onOpenAmazonExternal = { openAmazonExternal(state.query.trim()) },
                    onManual = { defMedia ->
                        onOpenManualEdit(state.selectedCategory, defMedia, state.defaultReadingStatus)
                    }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        if (state.isEnrichingSelection) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Récupération des détails...", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }

    if (showAmazonDialog) {
        AmazonWebImportDialog(
            initialCodeOrQuery = amazonInitialQuery,
            preferredCategory = state.selectedCategory,
            onCandidateImported = { candidate ->
                showAmazonDialog = false
                viewModel.onAmazonImported(candidate)
            },
            onDismiss = { showAmazonDialog = false }
        )
    }

    state.quickAddCandidate?.let { candidate ->
        QuickAddBookSheet(
            candidate = candidate,
            initialStatus = state.defaultReadingStatus,
            preferredCategory = state.selectedCategory,
            isSaving = state.isSavingQuickAdd,
            onConfirmQuickAdd = { choice ->
                viewModel.confirmQuickAdd(choice, onOpenBookDetail)
            },
            onEditDetails = { choice ->
                viewModel.prepareEditFromQuickAdd(choice) { cat, mediaType, status ->
                    onOpenManualEdit(cat, mediaType, status)
                }
            },
            onDismiss = viewModel::dismissQuickAdd
        )
    }

    state.duplicateAlertBook?.let { dup ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDuplicateDialog,
            title = { Text("Livre déjà dans la bibliothèque") },
            text = {
                Text("« ${dup.title} » (${dup.category.label}) est déjà présent. Ouvrir sa fiche ou l'ajouter quand même ?")
            },
            confirmButton = {
                Button(onClick = {
                    val id = dup.id
                    viewModel.dismissDuplicateDialog()
                    onOpenBookDetail(id)
                }) {
                    Text("Voir la fiche")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = viewModel::forceOpenDuplicateInQuickAdd) {
                    Text("Ajouter quand même")
                }
            }
        )
    }
}

@Composable
private fun MediaSelectorCard(
    category: BookCategory,
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = category.label,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SuggestionCandidateCard(
    candidate: MetadataSearchCandidate,
    onSelect: () -> Unit,
    onOpenAmazon: () -> Unit,
    onOpenAmazonExternal: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverImage(
                title = candidate.title,
                coverUrl = candidate.coverUrl,
                localCoverPath = null,
                modifier = Modifier
                    .width(50.dp)
                    .height(74.dp),
                cornerRadius = 8.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = LocalLiteraDisplayFont.current,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (candidate.authors.isNotEmpty()) {
                    Text(
                        text = candidate.authors.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    candidate.bookCategory?.takeIf { it != BookCategory.BOOK }?.let { cat ->
                        BookCategoryBadge(
                            category = cat,
                            durationLabel = SagaNameNormalizer.formatDurationMinutes(candidate.durationMinutes)
                        )
                    }
                    Text(
                        text = listOfNotNull(
                            candidate.source,
                            candidate.publishedYear?.toString(),
                            candidate.seriesName?.let { s ->
                                val vol = SagaNameNormalizer.formatVolumeLabel(candidate.seriesVolume)
                                listOfNotNull(s, vol).joinToString(" • ")
                            }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onOpenAmazon, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = "Importer depuis Amazon.fr",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onOpenAmazonExternal, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Ouvrir le lien Amazon externe",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaSpecificActionsBlock(
    category: BookCategory,
    currentQuery: String,
    onScan: () -> Unit,
    onOpenAmazon: () -> Unit,
    onOpenAmazonExternal: () -> Unit,
    onManual: (MediaType) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (category) {
            BookCategory.BOOK -> {
                ActionCardRow(
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "Scanner un code-barres ou ISBN",
                    subtitle = "Reconnaissance rapide + modes Rafale et Unitaire",
                    onClick = onScan
                )
                ActionCardRow(
                    icon = Icons.Rounded.Public,
                    title = "Ouvrir Amazon.fr (Livres & Kindle)",
                    subtitle = if (currentQuery.isNotBlank()) "Rechercher « $currentQuery » et importer" else "Naviguer et importer une fiche en 1 clic",
                    onClick = onOpenAmazon,
                    trailingAction = onOpenAmazonExternal
                )
                ActionCardRow(
                    icon = Icons.Rounded.EditNote,
                    title = "Saisie manuelle (Roman / Kindle)",
                    subtitle = "Poche, Broché, Relié, Grand format, Kindle",
                    onClick = { onManual(MediaType.PHYSICAL) }
                )
            }
            BookCategory.COMIC -> {
                ActionCardRow(
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "Scanner une BD / un Manga",
                    subtitle = "Détection auto série, tome, scénario, dessin et couleurs",
                    onClick = onScan
                )
                ActionCardRow(
                    icon = Icons.Rounded.Public,
                    title = "Ouvrir Amazon.fr (BD & Manga)",
                    subtitle = if (currentQuery.isNotBlank()) "Chercher la BD « $currentQuery » sur Amazon" else "Importer une BD ou un manga depuis Amazon",
                    onClick = onOpenAmazon,
                    trailingAction = onOpenAmazonExternal
                )
                ActionCardRow(
                    icon = Icons.Rounded.EditNote,
                    title = "Saisie manuelle BD / Manga",
                    subtitle = "Renseigner Série, Tome, Scénario, Dessin et Couleurs",
                    onClick = { onManual(MediaType.PHYSICAL) }
                )
            }
            BookCategory.AUDIOBOOK -> {
                ActionCardRow(
                    icon = Icons.Rounded.Public,
                    title = "Ouvrir Amazon.fr / Audible",
                    subtitle = if (currentQuery.isNotBlank()) "Chercher « $currentQuery » sur Audible / Amazon" else "Importer un livre audio (ASIN Audible ou lien)",
                    onClick = onOpenAmazon,
                    trailingAction = onOpenAmazonExternal
                )
                ActionCardRow(
                    icon = Icons.Rounded.EditNote,
                    title = "Saisie manuelle Livre audio",
                    subtitle = "Narrateur, durée d'écoute et source (Audible, MP3/M4B, CD...)",
                    onClick = { onManual(MediaType.DIGITAL) }
                )
                ActionCardRow(
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "Scanner un CD audio / code-barres",
                    subtitle = "Pour vos livres audio sur support physique",
                    onClick = onScan
                )
            }
        }
    }
}

@Composable
private fun ActionCardRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailingAction: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (trailingAction != null) {
                IconButton(onClick = trailingAction) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Ouvrir dans le navigateur",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
