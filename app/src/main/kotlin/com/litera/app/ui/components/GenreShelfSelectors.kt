package com.litera.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.litera.app.R
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.ui.i18n.localizedGenre
import com.litera.app.ui.i18n.localizedShelf

/**
 * Sélecteur de genre : menu déroulant des genres courants + saisie libre d'un genre personnalisé.
 * Le premier genre de la liste est le genre principal (il pilote l'étagère suggérée).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GenreSelectorField(
    genres: List<String>,
    onGenresChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val queryKey = SagaNameNormalizer.normalizeKey(query)
    val selectedKeys = genres.map { SagaNameNormalizer.normalizeKey(it) }.toSet()
    val translatedOptions = GenreShelfCatalog.DEFAULT_GENRES.associateWith { localizedGenre(it) }
    val options = GenreShelfCatalog.DEFAULT_GENRES.filter {
        queryKey.isBlank() ||
            SagaNameNormalizer.normalizeKey(it).contains(queryKey) ||
            SagaNameNormalizer.normalizeKey(translatedOptions[it].orEmpty()).contains(queryKey)
    }
    val canAddCustom = query.isNotBlank() &&
        GenreShelfCatalog.DEFAULT_GENRES.none {
            SagaNameNormalizer.normalizeKey(it) == queryKey ||
                SagaNameNormalizer.normalizeKey(translatedOptions[it].orEmpty()) == queryKey
        }

    fun select(genre: String) {
        onGenresChange(GenreShelfCatalog.withPrimaryGenre(genres, genre))
        query = ""
        expanded = false
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it }
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    expanded = true
                },
                label = { Text(stringResource(R.string.library_genre)) },
                placeholder = {
                    val primary = genres.firstOrNull()?.let { localizedGenre(it) }
                    Text(primary ?: stringResource(R.string.genre_selector_placeholder))
                },
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryEditable, enabled = true)
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                if (canAddCustom) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.genre_selector_add_custom, query.trim()),
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = { select(query.trim()) }
                    )
                }
                options.forEach { genre ->
                    val isSelected = SagaNameNormalizer.normalizeKey(genre) in selectedKeys
                    val displayGenre = localizedGenre(genre)
                    DropdownMenuItem(
                        text = { Text(displayGenre) },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Rounded.Check, contentDescription = null) }
                        } else null,
                        onClick = { select(genre) }
                    )
                }
            }
        }

        if (genres.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                genres.forEachIndexed { index, genre ->
                    val displayGenre = localizedGenre(genre)
                    InputChip(
                        selected = index == 0,
                        onClick = { if (index != 0) select(genre) },
                        label = {
                            Text(
                                if (index == 0) {
                                    stringResource(R.string.genre_selector_primary_chip, displayGenre)
                                } else {
                                    displayGenre
                                }
                            )
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.genre_selector_remove_cd, displayGenre),
                                modifier = Modifier
                                    .size(InputChipDefaults.IconSize)
                                    .clickable { onGenresChange(GenreShelfCatalog.removeGenre(genres, genre)) }
                            )
                        },
                        colors = InputChipDefaults.inputChipColors()
                    )
                }
            }
            Text(
                text = stringResource(R.string.genre_selector_help),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Sélecteur d'étagère : étagères par défaut (alignées sur les genres) + étagères existantes,
 * création d'une nouvelle étagère et suggestion automatique selon le genre.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfSelectorField(
    selectedShelf: String,
    availableShelves: List<String>,
    suggestedShelf: String?,
    onShelfSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val queryKey = SagaNameNormalizer.normalizeKey(query)
    val translatedShelves = availableShelves.associateWith { localizedShelf(it) }
    val options = availableShelves.filter { shelf ->
        queryKey.isBlank() ||
            SagaNameNormalizer.normalizeKey(shelf).contains(queryKey) ||
            SagaNameNormalizer.normalizeKey(translatedShelves[shelf].orEmpty()).contains(queryKey)
    }
    val canCreate = query.isNotBlank() &&
        availableShelves.none {
            SagaNameNormalizer.normalizeKey(it) == queryKey ||
                SagaNameNormalizer.normalizeKey(translatedShelves[it].orEmpty()) == queryKey
        }

    fun select(shelf: String) {
        onShelfSelected(shelf)
        query = ""
        expanded = false
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it }
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    expanded = true
                },
                label = { Text(stringResource(R.string.library_shelf)) },
                placeholder = {
                    val currentDisplay = selectedShelf.takeIf { it.isNotBlank() }?.let { localizedShelf(it) }
                    Text(currentDisplay ?: stringResource(R.string.shelf_selector_placeholder))
                },
                leadingIcon = { Icon(Icons.Rounded.CollectionsBookmark, contentDescription = null) },
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryEditable, enabled = true)
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                if (canCreate) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.shelf_selector_create_custom, query.trim()),
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = { select(query.trim()) }
                    )
                }
                if (selectedShelf.isNotBlank() && query.isBlank()) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.shelf_selector_none)) },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                        onClick = { select("") }
                    )
                }
                options.forEach { shelf ->
                    val isSelected = shelf.equals(selectedShelf, ignoreCase = true)
                    val isSuggested = shelf.equals(suggestedShelf, ignoreCase = true)
                    val displayShelf = localizedShelf(shelf)
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (isSuggested) {
                                    stringResource(R.string.shelf_selector_suggested_suffix, displayShelf)
                                } else {
                                    displayShelf
                                }
                            )
                        },
                        leadingIcon = when {
                            isSelected -> { { Icon(Icons.Rounded.Check, contentDescription = null) } }
                            isSuggested -> { { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) } }
                            else -> null
                        },
                        onClick = { select(shelf) }
                    )
                }
            }
        }

        if (selectedShelf.isNotBlank()) {
            Text(
                text = stringResource(R.string.shelf_selector_current, localizedShelf(selectedShelf)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (!suggestedShelf.isNullOrBlank() && !suggestedShelf.equals(selectedShelf, ignoreCase = true)) {
            AssistChip(
                onClick = { select(suggestedShelf) },
                label = { Text(stringResource(R.string.shelf_selector_suggested_chip, localizedShelf(suggestedShelf))) },
                leadingIcon = {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            )
        }
    }
}
