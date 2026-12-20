package com.litera.app.data.remote.audiobookshelf

import com.litera.app.domain.model.AbsSyncCounts
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.litera.app.R
import com.litera.app.data.backup.BackupScheduler
import com.litera.app.domain.util.localizedContext
import com.litera.app.data.local.AudiobookshelfOriginNormalizer
import com.litera.app.data.local.AudiobookshelfSecretStore
import com.litera.app.data.local.PreferencesManager
import com.litera.app.domain.model.AudiobookshelfConfig
import com.litera.app.domain.model.AudiobookshelfConnectionResult
import com.litera.app.domain.model.AudiobookshelfLibrary
import com.litera.app.domain.model.AudiobookshelfSyncResult
import com.litera.app.domain.model.AudiobookshelfSyncState
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.SagaRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudiobookshelfSyncManager private constructor(
    private val client: AudiobookshelfClient,
    private val secretStore: AudiobookshelfSecretStore,
    private val bookRepository: BookRepository,
    private val sagaRepository: SagaRepository,
    private val coversDirProvider: () -> File,
    private val isNetworkAvailableProvider: () -> Boolean,
    private val readConfig: suspend () -> AudiobookshelfConfig,
    private val saveConnectionInfo: suspend (String, String?, List<AudiobookshelfLibrary>, Set<String>) -> Unit,
    private val saveLastSync: suspend (Long, String, AbsSyncCounts) -> Unit,
    private val triggerDriveAndLocalBackup: () -> Unit,
    private val appContext: Context? = null
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        client: AudiobookshelfClient,
        secretStore: AudiobookshelfSecretStore,
        preferencesManager: PreferencesManager,
        bookRepository: BookRepository,
        sagaRepository: SagaRepository,
        backupScheduler: BackupScheduler
    ) : this(
        client = client,
        secretStore = secretStore,
        bookRepository = bookRepository,
        sagaRepository = sagaRepository,
        coversDirProvider = { File(context.filesDir, "covers").apply { mkdirs() } },
        isNetworkAvailableProvider = { checkNetworkAvailable(context) },
        readConfig = { preferencesManager.getAudiobookshelfConfigOnce() },
        saveConnectionInfo = { url, username, libs, selectedIds ->
            preferencesManager.setAbsConnectionInfo(url, username, libs, selectedIds)
        },
        saveLastSync = { at, _, counts -> preferencesManager.updateAbsLastSync(at, counts) },
        triggerDriveAndLocalBackup = { backupScheduler.scheduleIncrementalBackup() },
        appContext = context
    )

    companion object {
        private const val ITEMS_PAGE_LIMIT = 100

        fun forTesting(
            client: AudiobookshelfClient,
            secretStore: AudiobookshelfSecretStore,
            bookRepository: BookRepository,
            sagaRepository: SagaRepository,
            coversDir: File,
            configProvider: suspend () -> AudiobookshelfConfig,
            saveConnectionInfo: suspend (String, String?, List<AudiobookshelfLibrary>, Set<String>) -> Unit = { _, _, _, _ -> },
            saveLastSync: suspend (Long, String) -> Unit = { _, _ -> },
            isNetworkAvailable: () -> Boolean = { true },
            onBackup: () -> Unit = {}
        ): AudiobookshelfSyncManager = AudiobookshelfSyncManager(
            client = client,
            secretStore = secretStore,
            bookRepository = bookRepository,
            sagaRepository = sagaRepository,
            coversDirProvider = { coversDir.apply { mkdirs() } },
            isNetworkAvailableProvider = isNetworkAvailable,
            readConfig = configProvider,
            saveConnectionInfo = saveConnectionInfo,
            saveLastSync = { at, text, _ -> saveLastSync(at, text) },
            triggerDriveAndLocalBackup = onBackup
        )

        private fun checkNetworkAvailable(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
    }

    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow(AudiobookshelfSyncState())
    val syncState: StateFlow<AudiobookshelfSyncState> = _syncState

    fun syncOnAppLaunch(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            runCatching { sync(isAutoLaunch = true) }
        }
    }

    private fun str(resId: Int, fallback: String, vararg args: Any): String {
        val ctx = appContext?.localizedContext() ?: return fallback
        return if (args.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *args)
    }

    suspend fun testConnection(
        serverUrl: String,
        apiKey: String
    ): Result<AudiobookshelfConnectionResult> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = PreferencesManager.normalizeServerUrl(serverUrl)
            val prevConfig = readConfig()
            val targetOrigin = AudiobookshelfOriginNormalizer.extractOrigin(cleanUrl)
            val storedOrigin = secretStore.getBoundOrigin()
                ?: AudiobookshelfOriginNormalizer.extractOrigin(prevConfig.serverUrl)
            val typedKey = apiKey.trim()
            if (typedKey.isEmpty() && storedOrigin != null && targetOrigin != null && storedOrigin != targetOrigin) {
                error(
                    str(
                        R.string.abs_err_origin_changed,
                        "Server address changed. Please re-enter your API key."
                    )
                )
            }
            val effectiveKey = typedKey.ifBlank { secretStore.getApiKey().orEmpty() }
            if (cleanUrl.isBlank()) error(str(R.string.abs_sync_enter_url, "Renseignez l'URL du serveur Audiobookshelf."))
            if (effectiveKey.isBlank()) error(str(R.string.abs_sync_enter_key, "Renseignez votre clé API (Token Bearer)."))

            val me = client.fetchMe(cleanUrl, effectiveKey)
            val libraries = client.fetchBookLibraries(cleanUrl, effectiveKey)
            secretStore.setApiKeyForOrigin(effectiveKey, targetOrigin).getOrThrow()

            val availableIds = libraries.map { it.id }.toSet()
            val keptSelected = prevConfig.selectedLibraryIds.intersect(availableIds)
            val nextSelected = if (keptSelected.isNotEmpty()) keptSelected else availableIds

            saveConnectionInfo(cleanUrl, me.username, libraries, nextSelected)
            Result.success(AudiobookshelfConnectionResult(username = me.username, libraries = libraries))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun sync(isAutoLaunch: Boolean = false): Result<AudiobookshelfSyncResult> = withContext(Dispatchers.IO) {
        if (isAutoLaunch && syncMutex.isLocked) {
            return@withContext Result.failure(IllegalStateException(str(R.string.abs_sync_already_running, "Synchronisation déjà en cours")))
        }
        syncMutex.withLock {
            try {
                val config = readConfig()
                val cleanUrl = PreferencesManager.normalizeServerUrl(config.serverUrl)
                val apiKey = secretStore.getApiKey()?.trim().orEmpty()

                if (cleanUrl.isBlank() || apiKey.isEmpty()) {
                    if (isAutoLaunch) {
                        return@withLock Result.failure(IllegalStateException(str(R.string.abs_sync_not_configured, "Audiobookshelf non configuré")))
                    }
                    error(str(R.string.abs_sync_configure_first, "Configurez d'abord l'URL et la clé API Audiobookshelf."))
                }

                val targetOrigin = AudiobookshelfOriginNormalizer.extractOrigin(cleanUrl)
                val boundOrigin = secretStore.getBoundOrigin()
                if (boundOrigin != null && targetOrigin != null && boundOrigin != targetOrigin) {
                    error(
                        str(
                            R.string.abs_err_origin_changed,
                            "Server address changed. Please re-enter your API key."
                        )
                    )
                }

                if (isAutoLaunch && (!config.autoSyncOnLaunch || !isNetworkAvailableProvider())) {
                    return@withLock Result.failure(IllegalStateException(str(R.string.abs_sync_auto_skipped, "Synchro auto ignorée (désactivée ou hors-ligne)")))
                }

                _syncState.value = AudiobookshelfSyncState(
                    isSyncing = true,
                    progressMessage = str(R.string.abs_sync_connecting, "Connexion à Audiobookshelf...")
                )

                val me = client.fetchMe(cleanUrl, apiKey)
                val progressByItemId = me.mediaProgress.associateBy { it.libraryItemId }

                val bookLibraries = config.availableLibraries.ifEmpty {
                    client.fetchBookLibraries(cleanUrl, apiKey)
                }
                val targetLibraryIds = config.selectedLibraryIds
                    .intersect(bookLibraries.map { it.id }.toSet())
                    .ifEmpty { bookLibraries.map { it.id }.toSet() }

                if (targetLibraryIds.isEmpty()) {
                    error(str(R.string.abs_sync_no_book_libs, "Aucune bibliothèque de livres audio trouvée sur ce serveur Audiobookshelf."))
                }

                val collection = AbsPageCollection()
                for (libraryId in targetLibraryIds) {
                    var page = 0
                    while (true) {
                        val pageResp = client.fetchLibraryItemsPage(
                            serverUrl = cleanUrl,
                            apiKey = apiKey,
                            libraryId = libraryId,
                            page = page,
                            limit = ITEMS_PAGE_LIMIT
                        )
                        collection.add(pageResp)
                        val fetchedCount = (page + 1) * pageResp.limit
                        if (pageResp.rawResultsCount == 0 || fetchedCount >= pageResp.total || pageResp.rawResultsCount < pageResp.limit) {
                            break
                        }
                        page++
                    }
                }

                val itemsList = collection.items.values.toList()
                val totalCount = itemsList.size
                val syncingMsg = appContext?.localizedContext()?.resources?.getQuantityString(
                    R.plurals.abs_syncing_books,
                    totalCount,
                    totalCount
                ) ?: "Synchronisation de $totalCount livre(s) audio..."
                _syncState.value = AudiobookshelfSyncState(
                    isSyncing = true,
                    progressMessage = syncingMsg,
                    progressCurrent = 0,
                    progressTotal = totalCount
                )

                val existingBooks = bookRepository.observeAllBooks().first()
                val bookIndex = AudiobookshelfBookIndex(existingBooks)
                val coversDir = coversDirProvider()
                val now = System.currentTimeMillis()
                var addedCount = 0
                var updatedCount = 0
                var coversDownloaded = 0
                val booksToUpsert = mutableListOf<com.litera.app.domain.model.Book>()

                itemsList.forEachIndexed { index, item ->
                    _syncState.value = AudiobookshelfSyncState(
                        isSyncing = true,
                        progressMessage = str(
                            R.string.abs_sync_importing_item,
                            "Importation ${index + 1}/$totalCount : ${item.title}",
                            index + 1,
                            totalCount,
                            item.title
                        ),
                        progressCurrent = index + 1,
                        progressTotal = totalCount
                    )

                    val existing = bookIndex.findMatchingBook(item)
                    val targetBookId = existing?.id ?: UUID.randomUUID().toString()

                    // Sagas depuis ABS (sans jamais utiliser l'éditeur comme nom de saga)
                    val safeSeries = AudiobookshelfSyncMapper.extractSafeSeries(item)
                    var resolvedSagaId: Long? = null
                    var resolvedSagaName: String? = null
                    var resolvedVolume: Double? = safeSeries?.sequence
                    if (safeSeries != null) {
                        val saga = sagaRepository.findOrCreateSaga(
                            name = safeSeries.name,
                            mediaType = BookCategory.AUDIOBOOK
                        )
                        resolvedSagaId = saga.id
                        resolvedSagaName = saga.name
                        if (resolvedVolume == null) {
                            resolvedVolume = existing?.seriesVolume
                        }
                    }

                    // Réparation éventuelle d'une ancienne couverture ABS nommée avec un UUID différent
                    var localCoverPath: String? = existing?.localCoverPath
                    var coverUrl: String? = existing?.coverUrl
                    val canonicalCoverFile = File(coversDir, "$targetBookId.jpg")
                    if (existing != null && !localCoverPath.isNullOrBlank()) {
                        val currentCoverFile = File(localCoverPath)
                        if (currentCoverFile.exists() && currentCoverFile.length() > 100L && currentCoverFile.name != canonicalCoverFile.name) {
                            runCatching {
                                if (!canonicalCoverFile.exists() || canonicalCoverFile.length() <= 100L) {
                                    currentCoverFile.copyTo(canonicalCoverFile, overwrite = true)
                                }
                                if (canonicalCoverFile.exists() && canonicalCoverFile.length() > 100L) {
                                    localCoverPath = canonicalCoverFile.absolutePath
                                    if (!bookIndex.isCoverPathUsedByOther(existing.id, currentCoverFile.absolutePath)) {
                                        currentCoverFile.delete()
                                    }
                                }
                            }
                        }
                    }

                    // Couverture ABS téléchargée avec le token Bearer (uniquement si manquante ou URL modifiée)
                    if (item.hasCover) {
                        val absCoverUrl = "$cleanUrl/api/items/${item.id}/cover"
                        val hasValidLocalCover = !localCoverPath.isNullOrBlank() &&
                            File(localCoverPath!!).let { it.exists() && it.length() > 100L }
                        val coverChanged = existing?.coverUrl != absCoverUrl
                        coverUrl = absCoverUrl
                        if (!hasValidLocalCover || coverChanged) {
                            val coverBytes = client.downloadItemCover(cleanUrl, apiKey, item.id)
                            if (coverBytes != null && coverBytes.isNotEmpty()) {
                                runCatching {
                                    val tmpFile = File(coversDir, ".${targetBookId}.${UUID.randomUUID()}.tmp")
                                    tmpFile.writeBytes(coverBytes)
                                    if (!tmpFile.renameTo(canonicalCoverFile)) {
                                        tmpFile.copyTo(canonicalCoverFile, overwrite = true)
                                        tmpFile.delete()
                                    }
                                    localCoverPath = canonicalCoverFile.absolutePath
                                    coversDownloaded++
                                }
                            }
                        }
                    }

                    val merged = AudiobookshelfSyncMapper.mergeAbsItem(
                        item = item,
                        progress = progressByItemId[item.id],
                        existing = existing,
                        resolvedSagaId = resolvedSagaId,
                        resolvedSagaName = resolvedSagaName,
                        resolvedSeriesVolume = resolvedVolume,
                        localCoverPath = localCoverPath,
                        coverUrl = coverUrl,
                        now = now,
                        bookId = targetBookId
                    )

                    val hasChanged = existing == null ||
                        merged.copy(lastAbsSyncAt = existing.lastAbsSyncAt) != existing
                    if (hasChanged) {
                        booksToUpsert.add(merged)
                        if (existing == null) {
                            addedCount++
                        } else {
                            updatedCount++
                        }
                        bookIndex.indexBook(merged)
                    }
                }

                if (booksToUpsert.isNotEmpty()) {
                    bookRepository.upsertBooks(booksToUpsert, triggerBackup = false)
                    triggerDriveAndLocalBackup()
                }

                val counts = collection.counts(addedCount, updatedCount)
                val summary = buildSummaryText(totalCount, addedCount, updatedCount, counts)
                saveLastSync(now, summary, counts)
                _syncState.value = AudiobookshelfSyncState(
                    isSyncing = false,
                    progressMessage = summary,
                    progressCurrent = totalCount,
                    progressTotal = totalCount
                )

                Result.success(
                    AudiobookshelfSyncResult(
                        totalSynced = totalCount,
                        addedCount = addedCount,
                        updatedCount = updatedCount,
                        coversDownloaded = coversDownloaded,
                        syncedAt = now,
                        summaryText = summary,
                        receivedCount = counts.received,
                        skippedCount = counts.skipped,
                        skippedMissingTitleCount = counts.missingTitle,
                        skippedMalformedCount = counts.skipped - counts.missingTitle
                    )
                )
            } catch (ce: CancellationException) {
                _syncState.value = AudiobookshelfSyncState(isSyncing = false)
                throw ce
            } catch (t: Throwable) {
                val err = t.localizedMessage ?: str(R.string.abs_sync_failed, "Erreur lors de la synchronisation Audiobookshelf.")
                _syncState.value = AudiobookshelfSyncState(
                    isSyncing = false,
                    lastError = if (isAutoLaunch) null else err
                )
                Result.failure(t)
            }
        }
    }

    private fun buildSummaryText(total: Int, added: Int, updated: Int, counts: AbsSyncCounts): String {
        val ctx = appContext?.localizedContext()
        if (ctx != null) {
            if (counts.skipped > 0) return ctx.getString(
                R.string.abs_sync_summary_with_skipped, counts.received, total, added, updated,
                counts.skipped, counts.missingTitle
            )
            return ctx.getString(R.string.abs_sync_summary_text, total, added, updated)
        }
        val totalLabel = if (total > 1) "livres synchronisés" else "livre synchronisé"
        val addedLabel = if (added > 1) "ajoutés" else "ajouté"
        val updatedLabel = "mis à jour"
        return "$total $totalLabel • $added $addedLabel • $updated $updatedLabel"
    }
}

internal class AbsPageCollection {
    val items = linkedMapOf<String, AbsLibraryItem>()
    private val rejected = mutableMapOf<String, AbsSkipReason>()
    private var missingIds = 0

    fun add(page: AbsLibraryItemsPage) {
        page.results.forEach { items[it.id] = it }
        page.skippedItems.forEach {
            if (it.rawId == null) missingIds++ else rejected[it.rawId] = it.reason
        }
    }

    fun counts(added: Int, updated: Int): AbsSyncCounts {
        // A valid copy on another page wins over an incomplete one.
        val skipped = rejected.filterKeys { it !in items }.values
        val ignored = skipped.size + missingIds
        return AbsSyncCounts(items.size + ignored, items.size, added, updated, ignored,
            skipped.count { it == AbsSkipReason.MISSING_TITLE })
    }
}
