package com.litera.app.ui.screens.series

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.litera.app.R
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.Saga
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.SagaRepository
import com.litera.app.domain.util.LibraryAnalytics
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.localizedContext
import com.litera.app.ui.components.BookCategoryBadge
import com.litera.app.ui.components.BookCoverImage
import com.litera.app.ui.components.LiteraTopAppBar
import com.litera.app.ui.components.PillBadge
import com.litera.app.ui.components.ReadingStatusBadge
import com.litera.app.ui.i18n.localizedDuration
import com.litera.app.ui.i18n.localizedShortLabel
import com.litera.app.ui.i18n.localizedVolumeLabel
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SagaDetailUiState(
    val saga: Saga? = null,
    val books: List<Book> = emptyList(),
    val missingVolumes: List<Int> = emptyList(),
    val addingWishlistVolumes: Set<Int> = emptySet(),
    val wishlistMissingVolumes: Set<Int> = emptySet(),
    val availableOtherBooks: List<Book> = emptyList(),
    val readCount: Int = 0
)

@HiltViewModel
class SagaDetailViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val sagaRepository: SagaRepository,
    private val bookRepository: BookRepository
) : ViewModel() {

    private val sagaId: Long = checkNotNull(savedStateHandle.get<Long>("sagaId"))

    private val _feedback = MutableSharedFlow<String>()
    val feedback: SharedFlow<String> = _feedback

    private val _addingVolumes = MutableStateFlow(emptySet<Int>())
    val uiState: StateFlow<SagaDetailUiState> = combine(
        sagaRepository.observeSagaById(sagaId),
        bookRepository.observeAllBooks()
    ) { saga, allBooks ->
        if (saga == null) {
            SagaDetailUiState()
        } else {
            val summaries = LibraryAnalytics.groupBySeries(allBooks, listOf(saga))
            val summary = summaries.firstOrNull { it.sagaId == saga.id }
            val attachedBooks = summary?.books.orEmpty()
            val attachedIds = attachedBooks.map { it.id }.toSet()
            val sagaKey = SagaNameNormalizer.normalizeKey(saga.name)
            val wishlistVols = allBooks
                .filter { b ->
                    b.readingStatus == ReadingStatus.WISHLIST &&
                        (b.sagaId == saga.id || b.seriesName?.let { SagaNameNormalizer.normalizeKey(it) == sagaKey } == true)
                }
                .mapNotNull { book ->
                    book.seriesVolume?.let { value ->
                        kotlin.math.round(value).toInt().takeIf { kotlin.math.abs(value - it) < 1e-6 }
                    }
                }
                .toSet()
            SagaDetailUiState(
                saga = saga,
                books = attachedBooks,
                missingVolumes = summary?.missingIntegerVolumes.orEmpty(),
                wishlistMissingVolumes = wishlistVols,
                availableOtherBooks = allBooks
                    .filter { it.readingStatus != ReadingStatus.WISHLIST && it.id !in attachedIds }
                    .sortedBy { it.title.lowercase() },
                readCount = attachedBooks.count { it.readingStatus == ReadingStatus.READ }
            )
        }
    }
        .flowOn(Dispatchers.Default)
        .combine(_addingVolumes) { state, adding -> state.copy(addingWishlistVolumes = adding) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SagaDetailUiState())

    fun updateSaga(
        name: String,
        mediaType: BookCategory,
        totalExpected: Int?,
        description: String?,
        onMerged: () -> Unit = {}
    ) {
        val current = uiState.value.saga ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            val result = sagaRepository.updateSaga(
                current.copy(
                    name = name.trim(),
                    mediaType = mediaType,
                    totalExpectedVolumes = totalExpected?.takeIf { it > 0 },
                    description = description?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
            val lCtx = context.localizedContext()
            if (result.id != current.id) {
                _feedback.emit(lCtx.getString(R.string.saga_merged_feedback, result.name))
                onMerged()
            } else {
                _feedback.emit(lCtx.getString(R.string.saga_updated_feedback))
            }
        }
    }

    fun attachBooks(selected: List<Pair<String, Double?>>) {
        if (selected.isEmpty()) return
        viewModelScope.launch {
            sagaRepository.attachBooksToSaga(sagaId, selected)
            val lCtx = context.localizedContext()
            _feedback.emit(
                lCtx.resources.getQuantityString(R.plurals.attached_books_to_saga, selected.size, selected.size)
            )
        }
    }

    fun removeBookFromSaga(bookId: String) {
        viewModelScope.launch {
            sagaRepository.removeBookFromSaga(bookId)
            _feedback.emit(context.localizedContext().getString(R.string.saga_book_removed_feedback))
        }
    }

    fun addMissingToWishlist(volumeNumber: Int) {
        _addingVolumes.update { if (volumeNumber in it) return else it + volumeNumber }
        viewModelScope.launch {
            try {
                val added = sagaRepository.addMissingVolumeToWishlist(sagaId, volumeNumber)
                _feedback.emit(
                    context.localizedContext().getString(R.string.saga_missing_added_wishlist_feedback, added.title)
                )
            } finally {
                _addingVolumes.update { it - volumeNumber }
            }
        }
    }

    fun addAllMissingToWishlist(numbers: List<Int>) {
        val volumes = numbers.toSet()
        _addingVolumes.update { active -> if (volumes.any { it in active }) return else active + volumes }
        viewModelScope.launch {
            try {
                sagaRepository.addMissingVolumesToWishlist(sagaId, numbers)
            } finally {
                _addingVolumes.update { it - volumes }
            }
        }
    }

    fun deleteSaga(onDeleted: () -> Unit) {
        viewModelScope.launch {
            sagaRepository.deleteSaga(sagaId)
            onDeleted()
        }
    }
}

@Composable
fun SagaDetailScreen(
    onBack: () -> Unit,
    onOpenBook: (String) -> Unit,
    viewModel: SagaDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAttachDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.feedback.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val saga = state.saga
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LiteraTopAppBar(
                subtitle = saga?.name ?: stringResource(R.string.saga_detail_fallback_subtitle),
                onNavigateBack = onBack,
                actions = {
                    if (saga != null) {
                        IconButton(onClick = { showEditDialog = true }) {
                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.saga_edit_cd))
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.saga_delete_cd))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (saga == null) {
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

        val totalExpected = saga.totalExpectedVolumes
        val readPart = pluralStringResource(R.plurals.read_volume_count, state.readCount, state.readCount)
        val progressText = if (totalExpected != null && totalExpected > 0) {
            stringResource(R.string.saga_detail_progress_expected, state.books.size, totalExpected, readPart)
        } else {
            stringResource(
                R.string.saga_detail_progress_open,
                pluralStringResource(R.plurals.volume_count, state.books.size, state.books.size),
                readPart
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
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
                        Text(
                            text = saga.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = LocalLiteraDisplayFont.current
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BookCategoryBadge(category = saga.mediaType)
                            PillBadge(
                                text = progressText,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (totalExpected != null && totalExpected > 0) {
                            LinearProgressIndicator(
                                progress = { (state.books.size.toFloat() / totalExpected.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (!saga.description.isNullOrBlank()) {
                            Text(
                                text = saga.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { showAttachDialog = true },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.saga_add_existing_books))
                        }
                    }
                }
            }

            if (state.books.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.saga_volumes_in_library, state.books.size),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(state.books, key = { it.id }) { book ->
                    SagaVolumeCard(
                        book = book,
                        onOpen = { onOpenBook(book.id) },
                        onRemove = { viewModel.removeBookFromSaga(book.id) }
                    )
                }
            }

            if (state.missingVolumes.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.saga_missing_volumes_header, state.missingVolumes.size),
                        style = MaterialTheme.typography.titleMedium
                    )
                    val pending = state.missingVolumes.filterNot { it in state.wishlistMissingVolumes }
                    if (pending.size >= 2) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { viewModel.addAllMissingToWishlist(pending) },
                            enabled = state.addingWishlistVolumes.isEmpty()
                        ) {
                            Text(stringResource(R.string.saga_add_all_missing_wishlist_btn, pending.size))
                        }
                    }
                }
                items(state.missingVolumes, key = { "missing_$it" }) { missingVol ->
                    MissingVolumeCard(
                        volumeNumber = missingVol,
                        isAdding = missingVol in state.addingWishlistVolumes,
                        alreadyInWishlist = missingVol in state.wishlistMissingVolumes,
                        onAddWishlist = { viewModel.addMissingToWishlist(missingVol) }
                    )
                }
            }
        }
    }

    if (showAttachDialog) {
        AttachExistingBooksDialog(
            books = state.availableOtherBooks,
            onDismiss = { showAttachDialog = false },
            onConfirm = { selected ->
                showAttachDialog = false
                viewModel.attachBooks(selected)
            }
        )
    }

    if (showEditDialog && saga != null) {
        EditSagaDialog(
            saga = saga,
            onDismiss = { showEditDialog = false },
            onSave = { name, mediaType, expected, desc ->
                showEditDialog = false
                viewModel.updateSaga(name, mediaType, expected, desc, onMerged = onBack)
            }
        )
    }

    if (showDeleteDialog && saga != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.saga_delete_confirm_title)) },
            text = { Text(stringResource(R.string.saga_delete_confirm_body, saga.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteSaga(onBack)
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun SagaVolumeCard(
    book: Book,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverImage(
                title = book.title,
                coverUrl = book.coverUrl,
                localCoverPath = book.localCoverPath,
                modifier = Modifier
                    .width(56.dp)
                    .height(84.dp),
                cornerRadius = 10.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                localizedVolumeLabel(book.seriesVolume)?.let { vol ->
                    Text(
                        text = vol,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = LocalLiteraDisplayFont.current,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReadingStatusBadge(status = book.readingStatus)
                    localizedDuration(book.durationMinutes)?.let { dur ->
                        PillBadge(
                            text = dur,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.saga_remove_book_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MissingVolumeCard(
    volumeNumber: Int,
    isAdding: Boolean,
    alreadyInWishlist: Boolean,
    onAddWishlist: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.saga_missing_vol_title, volumeNumber),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(
                        if (alreadyInWishlist) R.string.saga_missing_in_wishlist else R.string.saga_missing_not_owned
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onAddWishlist,
                enabled = !alreadyInWishlist && !isAdding,
                shape = RoundedCornerShape(50)
            ) {
                if (isAdding) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    stringResource(if (alreadyInWishlist) R.string.saga_in_wishlist_btn else R.string.saga_wishlist_btn),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AttachExistingBooksDialog(
    books: List<Book>,
    onDismiss: () -> Unit,
    onConfirm: (List<Pair<String, Double?>>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val selectedVolumes = remember { mutableStateMapOf<String, String>() }
    val filtered = remember(books, query) {
        val q = query.trim()
        if (q.isEmpty()) books else books.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.authors.any { a -> a.contains(q, ignoreCase = true) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.saga_add_existing_books)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.series_search_book_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.saga_no_other_books),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    filtered.take(30).forEach { book ->
                        val isChecked = book.id in selectedVolumes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isChecked) selectedVolumes.remove(book.id)
                                    else selectedVolumes[book.id] = book.seriesVolume?.let {
                                        if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                                    }.orEmpty()
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        selectedVolumes[book.id] = book.seriesVolume?.let {
                                            if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                                        }.orEmpty()
                                    } else {
                                        selectedVolumes.remove(book.id)
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(book.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (book.authors.isNotEmpty()) {
                                    Text(
                                        book.authors.joinToString(", "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isChecked) {
                                OutlinedTextField(
                                    value = selectedVolumes[book.id].orEmpty(),
                                    onValueChange = { selectedVolumes[book.id] = it },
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
                    val result = selectedVolumes.entries.map { (id, volStr) ->
                        id to volStr.replace(',', '.').toDoubleOrNull()
                    }
                    onConfirm(result)
                },
                enabled = selectedVolumes.isNotEmpty()
            ) {
                Text(stringResource(R.string.saga_add_selected_count, selectedVolumes.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSagaDialog(
    saga: Saga,
    onDismiss: () -> Unit,
    onSave: (String, BookCategory, Int?, String?) -> Unit
) {
    var name by remember { mutableStateOf(saga.name) }
    var mediaType by remember { mutableStateOf(saga.mediaType) }
    var expected by remember { mutableStateOf(saga.totalExpectedVolumes?.toString().orEmpty()) }
    var description by remember { mutableStateOf(saga.description.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.saga_edit_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.series_saga_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = expected,
                    onValueChange = { expected = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.saga_expected_volumes_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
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
                    label = { Text(stringResource(R.string.saga_description_label)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name.trim(),
                        mediaType,
                        expected.toIntOrNull(),
                        description.trim().takeIf { it.isNotEmpty() }
                    )
                },
                enabled = name.isNotBlank()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
