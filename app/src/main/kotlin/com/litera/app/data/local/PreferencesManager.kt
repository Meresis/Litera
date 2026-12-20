package com.litera.app.data.local

import com.litera.app.domain.model.BackupStatusCode
import com.litera.app.domain.model.AbsSyncCounts
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.litera.app.BuildConfig
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.AudiobookshelfConfig
import com.litera.app.domain.model.AudiobookshelfLibrary
import com.litera.app.domain.model.BackupStatusInfo
import com.litera.app.domain.model.KindleSyncConfig
import com.litera.app.domain.model.LibraryViewMode
import com.litera.app.domain.model.SavedLibraryFilter
import com.litera.app.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.literaDataStore: DataStore<Preferences> by preferencesDataStore(name = "litera_prefs")

@Singleton
class PreferencesManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_THEME = stringPreferencesKey("color_theme")
        val FONT_STYLE = stringPreferencesKey("font_style")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val DRIVE_CONNECTED = booleanPreferencesKey("drive_connected")
        val DRIVE_EMAIL = stringPreferencesKey("drive_email")
        val USER_DRIVE_FOLDER_ID = stringPreferencesKey("user_drive_folder_id")
        val LAST_LOCAL_BACKUP_AT = longPreferencesKey("last_local_backup_at")
        val LAST_DRIVE_BACKUP_AT = longPreferencesKey("last_drive_backup_at")
        val BACKUP_STATUS_CODE = stringPreferencesKey("backup_status_code")
        val BACKUP_STATUS_BOOK_COUNT = intPreferencesKey("backup_status_book_count")
        val BACKUP_STATUS_DELETED_COVERS = intPreferencesKey("backup_status_deleted_covers")
        val BACKUP_STATUS_LAST_KNOWN_COUNT = intPreferencesKey("backup_status_last_known_count")
        val BACKUP_STATUS_ERROR_DETAIL = stringPreferencesKey("backup_status_error_detail")
        val BACKUP_STATUS_MSG = stringPreferencesKey("backup_status_msg")
        val IS_SYNCING = booleanPreferencesKey("is_syncing")
        val DRIVE_SYNC_PENDING = booleanPreferencesKey("drive_sync_pending")
        val LAST_KNOWN_DRIVE_MASTER_MODIFIED = stringPreferencesKey("last_known_drive_master_modified")
        val LAST_KNOWN_DRIVE_BOOK_COUNT = intPreferencesKey("last_known_drive_book_count")
        val DRIVE_CONFLICT_MESSAGE = stringPreferencesKey("drive_conflict_message")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ABS_SERVER_URL = stringPreferencesKey("abs_server_url")
        val ABS_HAS_API_KEY = booleanPreferencesKey("abs_has_api_key")
        val ABS_AUTO_SYNC_ON_LAUNCH = booleanPreferencesKey("abs_auto_sync_on_launch")
        val ABS_SELECTED_LIBRARY_IDS = stringPreferencesKey("abs_selected_library_ids")
        val ABS_AVAILABLE_LIBRARIES = stringPreferencesKey("abs_available_libraries")
        val ABS_CONNECTED_USERNAME = stringPreferencesKey("abs_connected_username")
        val ABS_LAST_SYNC_RECEIVED = intPreferencesKey("abs_last_sync_received")
        val ABS_LAST_SYNC_SYNCED = intPreferencesKey("abs_last_sync_synced")
        val ABS_LAST_SYNC_ADDED = intPreferencesKey("abs_last_sync_added")
        val ABS_LAST_SYNC_UPDATED = intPreferencesKey("abs_last_sync_updated")
        val ABS_LAST_SYNC_SKIPPED = intPreferencesKey("abs_last_sync_skipped")
        val ABS_LAST_SYNC_SKIPPED_MISSING_TITLE = intPreferencesKey("abs_last_sync_skipped_missing_title")
        val ABS_LAST_SYNC_AT = longPreferencesKey("abs_last_sync_at")
        val ABS_LAST_SYNC_SUMMARY = stringPreferencesKey("abs_last_sync_summary")
        val KINDLE_LAST_SYNC_AT = longPreferencesKey("kindle_last_sync_at")
        val KINDLE_LAST_BOOK_COUNT = intPreferencesKey("kindle_last_book_count")
        val KINDLE_LAST_SYNC_SUMMARY = stringPreferencesKey("kindle_last_sync_summary")
        val KINDLE_EXCLUDED_KEYS = stringSetPreferencesKey("kindle_excluded_keys")
        val KINDLE_SYNC_STORE = booleanPreferencesKey("kindle_sync_store")
        val KINDLE_SYNC_PDOCS = booleanPreferencesKey("kindle_sync_pdocs")
        val PREFERRED_MEDIA_CATEGORIES = stringSetPreferencesKey("preferred_media_categories")
        val UPDATE_LAST_AUTO_CHECK_AT = longPreferencesKey("update_last_auto_check_at")
        val UPDATE_POSTPONED_UNTIL_AT = longPreferencesKey("update_postponed_until_at")
        val UPDATE_AVAILABLE_VERSION = stringPreferencesKey("update_available_version")
        val SAVED_LIBRARY_FILTERS = stringPreferencesKey("saved_library_filters")
        val HEALTH_IGNORED_DUPLICATE_KEYS = stringSetPreferencesKey("health_ignored_duplicate_keys")
    }

    private val gson = Gson()
    private val libraryListType = object : TypeToken<List<AudiobookshelfLibrary>>() {}.type
    private val stringSetType = object : TypeToken<Set<String>>() {}.type
    private val savedFilterListType = object : TypeToken<List<SavedLibraryFilter>>() {}.type

    val onboardingCompleted: Flow<Boolean> = context.literaDataStore.data.map { prefs ->
        prefs[Keys.ONBOARDING_COMPLETED] ?: false
    }

    val audiobookshelfConfig: Flow<AudiobookshelfConfig> = context.literaDataStore.data.map { prefs ->
        val libraries = prefs[Keys.ABS_AVAILABLE_LIBRARIES]?.let { raw ->
            runCatching { gson.fromJson<List<AudiobookshelfLibrary>>(raw, libraryListType) }.getOrNull()
        }.orEmpty()
        val selectedIds = prefs[Keys.ABS_SELECTED_LIBRARY_IDS]?.let { raw ->
            runCatching { gson.fromJson<Set<String>>(raw, stringSetType) }.getOrNull()
        }.orEmpty()
        AudiobookshelfConfig(
            serverUrl = prefs[Keys.ABS_SERVER_URL].orEmpty(),
            hasApiKey = prefs[Keys.ABS_HAS_API_KEY] ?: false,
            autoSyncOnLaunch = prefs[Keys.ABS_AUTO_SYNC_ON_LAUNCH] ?: true,
            selectedLibraryIds = selectedIds,
            availableLibraries = libraries,
            connectedUsername = prefs[Keys.ABS_CONNECTED_USERNAME],
            lastSyncAt = prefs[Keys.ABS_LAST_SYNC_AT],
            lastSyncSummary = prefs[Keys.ABS_LAST_SYNC_SUMMARY],
            lastSyncCounts = prefs[Keys.ABS_LAST_SYNC_RECEIVED]?.let { received ->
                AbsSyncCounts(
                    received, prefs[Keys.ABS_LAST_SYNC_SYNCED] ?: 0,
                    prefs[Keys.ABS_LAST_SYNC_ADDED] ?: 0, prefs[Keys.ABS_LAST_SYNC_UPDATED] ?: 0,
                    prefs[Keys.ABS_LAST_SYNC_SKIPPED] ?: 0, prefs[Keys.ABS_LAST_SYNC_SKIPPED_MISSING_TITLE] ?: 0
                )
            }
        )
    }

    val kindleSyncConfig: Flow<KindleSyncConfig> = context.literaDataStore.data.map { prefs ->
        KindleSyncConfig(
            lastSyncAt = prefs[Keys.KINDLE_LAST_SYNC_AT],
            lastBookCount = prefs[Keys.KINDLE_LAST_BOOK_COUNT] ?: 0,
            lastSyncSummary = prefs[Keys.KINDLE_LAST_SYNC_SUMMARY],
            syncStoreBooks = prefs[Keys.KINDLE_SYNC_STORE] ?: true,
            syncPersonalDocs = prefs[Keys.KINDLE_SYNC_PDOCS] ?: true
        )
    }

    val kindleExcludedKeys: Flow<Set<String>> = context.literaDataStore.data.map { prefs ->
        prefs[Keys.KINDLE_EXCLUDED_KEYS] ?: emptySet()
    }

    val themeMode: Flow<ThemeMode> = context.literaDataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE]
        ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    val colorTheme: Flow<AppColorTheme> = context.literaDataStore.data.map { prefs ->
        val raw = prefs[Keys.COLOR_THEME]
        AppColorTheme.entries.firstOrNull { it.name == raw } ?: AppColorTheme.ANTHRACITE_AMBER
    }

    val fontStyle: Flow<AppFontStyle> = context.literaDataStore.data.map { prefs ->
        val raw = prefs[Keys.FONT_STYLE]
        AppFontStyle.entries.firstOrNull { it.name == raw } ?: AppFontStyle.MODERN
    }

    val preferredMediaCategories: Flow<Set<String>> = context.literaDataStore.data.map { prefs ->
        prefs[Keys.PREFERRED_MEDIA_CATEGORIES] ?: setOf("BOOK", "COMIC", "AUDIOBOOK")
    }

    val availableUpdateVersion: Flow<String?> = context.literaDataStore.data.map { prefs ->
        val raw = prefs[Keys.UPDATE_AVAILABLE_VERSION]
        raw?.takeIf { com.litera.app.domain.util.AppVersionComparator.isNewer(it, BuildConfig.VERSION_NAME) }
    }

    val viewMode: Flow<LibraryViewMode> = context.literaDataStore.data.map { prefs ->
        val raw = prefs[Keys.VIEW_MODE]
        LibraryViewMode.entries.firstOrNull { it.name == raw } ?: LibraryViewMode.GRID
    }

    val backupStatus: Flow<BackupStatusInfo> = context.literaDataStore.data.map { prefs ->
        BackupStatusInfo(
            isDriveConnected = prefs[Keys.DRIVE_CONNECTED] ?: false,
            connectedEmail = prefs[Keys.DRIVE_EMAIL],
            userDriveFolderId = prefs[Keys.USER_DRIVE_FOLDER_ID],
            lastLocalBackupAt = prefs[Keys.LAST_LOCAL_BACKUP_AT],
            lastDriveBackupAt = prefs[Keys.LAST_DRIVE_BACKUP_AT],
            statusCode = BackupStatusCode.entries.firstOrNull { it.name == prefs[Keys.BACKUP_STATUS_CODE] },
            bookCount = prefs[Keys.BACKUP_STATUS_BOOK_COUNT] ?: 0,
            deletedCovers = prefs[Keys.BACKUP_STATUS_DELETED_COVERS] ?: 0,
            lastKnownCount = prefs[Keys.BACKUP_STATUS_LAST_KNOWN_COUNT] ?: 0,
            errorDetail = prefs[Keys.BACKUP_STATUS_ERROR_DETAIL],
            lastStatusMessage = prefs[Keys.BACKUP_STATUS_MSG] ?: "",
            isSyncing = prefs[Keys.IS_SYNCING] ?: false,
            isDriveSyncPending = prefs[Keys.DRIVE_SYNC_PENDING] ?: false,
            driveConflictMessage = prefs[Keys.DRIVE_CONFLICT_MESSAGE]
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.literaDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setColorTheme(theme: AppColorTheme) {
        context.literaDataStore.edit { it[Keys.COLOR_THEME] = theme.name }
    }

    suspend fun setFontStyle(font: AppFontStyle) {
        context.literaDataStore.edit { it[Keys.FONT_STYLE] = font.name }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.literaDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setPreferredMediaCategories(categories: Set<String>) {
        context.literaDataStore.edit { prefs ->
            prefs[Keys.PREFERRED_MEDIA_CATEGORIES] = categories
        }
    }

    suspend fun setViewMode(mode: LibraryViewMode) {
        context.literaDataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    suspend fun setDriveAccount(connected: Boolean, email: String?) {
        context.literaDataStore.edit { prefs ->
            val previousEmail = prefs[Keys.DRIVE_EMAIL]
            prefs[Keys.DRIVE_CONNECTED] = connected
            if (email != null) {
                prefs[Keys.DRIVE_EMAIL] = email
            } else {
                prefs.remove(Keys.DRIVE_EMAIL)
            }
            if (!connected || (email != null && previousEmail != null && !previousEmail.equals(email, ignoreCase = true))) {
                prefs.remove(Keys.USER_DRIVE_FOLDER_ID)
            }
        }
    }

    suspend fun getUserDriveFolderId(): String? {
        return context.literaDataStore.data.map { it[Keys.USER_DRIVE_FOLDER_ID] }.first()
    }

    suspend fun setUserDriveFolderId(folderId: String?) {
        context.literaDataStore.edit { prefs ->
            if (folderId != null) {
                prefs[Keys.USER_DRIVE_FOLDER_ID] = folderId
            } else {
                prefs.remove(Keys.USER_DRIVE_FOLDER_ID)
            }
        }
    }

    suspend fun isDriveConnectedOnce(): Boolean {
        return context.literaDataStore.data.map { it[Keys.DRIVE_CONNECTED] ?: false }.first()
    }

    data class DriveSyncMetadata(
        val lastKnownMasterModified: String? = null,
        val lastKnownBookCount: Int = 0,
        val isSyncPending: Boolean = false,
        val conflictMessage: String? = null
    )

    suspend fun getDriveSyncMetadata(): DriveSyncMetadata {
        val prefs = context.literaDataStore.data.first()
        return DriveSyncMetadata(
            lastKnownMasterModified = prefs[Keys.LAST_KNOWN_DRIVE_MASTER_MODIFIED],
            lastKnownBookCount = prefs[Keys.LAST_KNOWN_DRIVE_BOOK_COUNT] ?: 0,
            isSyncPending = prefs[Keys.DRIVE_SYNC_PENDING] ?: false,
            conflictMessage = prefs[Keys.DRIVE_CONFLICT_MESSAGE]
        )
    }

    suspend fun updateDriveSyncMetadata(
        masterModified: String? = null,
        bookCount: Int? = null,
        isPending: Boolean? = null,
        conflictMessage: String? = null,
        clearConflict: Boolean = false
    ) {
        context.literaDataStore.edit { prefs ->
            if (masterModified != null) prefs[Keys.LAST_KNOWN_DRIVE_MASTER_MODIFIED] = masterModified
            if (bookCount != null) prefs[Keys.LAST_KNOWN_DRIVE_BOOK_COUNT] = bookCount
            if (isPending != null) prefs[Keys.DRIVE_SYNC_PENDING] = isPending
            if (clearConflict) {
                prefs.remove(Keys.DRIVE_CONFLICT_MESSAGE)
            } else if (conflictMessage != null) {
                prefs[Keys.DRIVE_CONFLICT_MESSAGE] = conflictMessage
            }
        }
    }

    suspend fun clearDriveSyncMetadata() {
        context.literaDataStore.edit { prefs ->
            prefs.remove(Keys.DRIVE_SYNC_PENDING)
            prefs.remove(Keys.LAST_KNOWN_DRIVE_MASTER_MODIFIED)
            prefs.remove(Keys.LAST_KNOWN_DRIVE_BOOK_COUNT)
            prefs.remove(Keys.DRIVE_CONFLICT_MESSAGE)
        }
    }

    suspend fun updateBackupProgress(
        isSyncing: Boolean,
        message: String? = null,
        localAt: Long? = null,
        driveAt: Long? = null,
        code: BackupStatusCode? = null,
        bookCount: Int = 0,
        deletedCovers: Int = 0,
        lastKnownCount: Int = 0,
        errorDetail: String? = null
    ) {
        context.literaDataStore.edit { prefs ->
            prefs[Keys.IS_SYNCING] = isSyncing
            if (code != null) {
                prefs.remove(Keys.BACKUP_STATUS_MSG)
                prefs[Keys.BACKUP_STATUS_CODE] = code.name
                prefs[Keys.BACKUP_STATUS_BOOK_COUNT] = bookCount
                prefs[Keys.BACKUP_STATUS_DELETED_COVERS] = deletedCovers
                prefs[Keys.BACKUP_STATUS_LAST_KNOWN_COUNT] = lastKnownCount
                if (errorDetail == null) prefs.remove(Keys.BACKUP_STATUS_ERROR_DETAIL)
                else prefs[Keys.BACKUP_STATUS_ERROR_DETAIL] = errorDetail
            } else if (message != null) {
                prefs.remove(Keys.BACKUP_STATUS_CODE)
                prefs[Keys.BACKUP_STATUS_MSG] = message
            }
            if (localAt != null) prefs[Keys.LAST_LOCAL_BACKUP_AT] = localAt
            if (driveAt != null) prefs[Keys.LAST_DRIVE_BACKUP_AT] = driveAt
        }
    }

    suspend fun getAudiobookshelfConfigOnce(): AudiobookshelfConfig = audiobookshelfConfig.first()

    suspend fun setAbsServerUrl(serverUrl: String) {
        val clean = normalizeServerUrl(serverUrl)
        context.literaDataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(Keys.ABS_SERVER_URL) else prefs[Keys.ABS_SERVER_URL] = clean
        }
    }

    suspend fun setAbsHasApiKey(hasKey: Boolean) {
        context.literaDataStore.edit { prefs ->
            prefs[Keys.ABS_HAS_API_KEY] = hasKey
            if (hasKey && prefs[Keys.ABS_AUTO_SYNC_ON_LAUNCH] == null) {
                prefs[Keys.ABS_AUTO_SYNC_ON_LAUNCH] = true
            }
        }
    }

    suspend fun setAbsAutoSyncOnLaunch(enabled: Boolean) {
        context.literaDataStore.edit { it[Keys.ABS_AUTO_SYNC_ON_LAUNCH] = enabled }
    }

    suspend fun setAbsConnectionInfo(
        serverUrl: String,
        username: String?,
        libraries: List<AudiobookshelfLibrary>,
        selectedIds: Set<String>
    ) {
        val clean = normalizeServerUrl(serverUrl)
        context.literaDataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(Keys.ABS_SERVER_URL) else prefs[Keys.ABS_SERVER_URL] = clean
            if (!username.isNullOrBlank()) prefs[Keys.ABS_CONNECTED_USERNAME] = username else prefs.remove(Keys.ABS_CONNECTED_USERNAME)
            prefs[Keys.ABS_AVAILABLE_LIBRARIES] = gson.toJson(libraries)
            prefs[Keys.ABS_SELECTED_LIBRARY_IDS] = gson.toJson(selectedIds)
            prefs[Keys.ABS_HAS_API_KEY] = true
            if (prefs[Keys.ABS_AUTO_SYNC_ON_LAUNCH] == null) {
                prefs[Keys.ABS_AUTO_SYNC_ON_LAUNCH] = true
            }
        }
    }

    suspend fun setAbsSelectedLibraryIds(selectedIds: Set<String>) {
        context.literaDataStore.edit { it[Keys.ABS_SELECTED_LIBRARY_IDS] = gson.toJson(selectedIds) }
    }

    suspend fun updateAbsLastSync(syncedAt: Long, counts: AbsSyncCounts) {
        context.literaDataStore.edit { prefs ->
            prefs[Keys.ABS_LAST_SYNC_AT] = syncedAt
            prefs.remove(Keys.ABS_LAST_SYNC_SUMMARY)
            prefs[Keys.ABS_LAST_SYNC_RECEIVED] = counts.received
            prefs[Keys.ABS_LAST_SYNC_SYNCED] = counts.synced
            prefs[Keys.ABS_LAST_SYNC_ADDED] = counts.added
            prefs[Keys.ABS_LAST_SYNC_UPDATED] = counts.updated
            prefs[Keys.ABS_LAST_SYNC_SKIPPED] = counts.skipped
            prefs[Keys.ABS_LAST_SYNC_SKIPPED_MISSING_TITLE] = counts.missingTitle
        }
    }

    suspend fun clearAbsConnection() {
        context.literaDataStore.edit { prefs ->
            prefs.remove(Keys.ABS_HAS_API_KEY)
            prefs.remove(Keys.ABS_CONNECTED_USERNAME)
            prefs.remove(Keys.ABS_AVAILABLE_LIBRARIES)
            prefs.remove(Keys.ABS_SELECTED_LIBRARY_IDS)
        }
    }

    suspend fun updateKindleLastSync(syncedAt: Long, bookCount: Int, summary: String) {
        context.literaDataStore.edit { prefs ->
            prefs[Keys.KINDLE_LAST_SYNC_AT] = syncedAt
            prefs[Keys.KINDLE_LAST_BOOK_COUNT] = bookCount
            prefs[Keys.KINDLE_LAST_SYNC_SUMMARY] = summary
        }
    }

    suspend fun clearKindleSyncState() {
        context.literaDataStore.edit { prefs ->
            prefs.remove(Keys.KINDLE_LAST_SYNC_AT)
            prefs.remove(Keys.KINDLE_LAST_BOOK_COUNT)
            prefs.remove(Keys.KINDLE_LAST_SYNC_SUMMARY)
        }
    }

    suspend fun setKindleSyncStoreBooks(enabled: Boolean) {
        context.literaDataStore.edit { it[Keys.KINDLE_SYNC_STORE] = enabled }
    }

    suspend fun setKindleSyncPersonalDocs(enabled: Boolean) {
        context.literaDataStore.edit { it[Keys.KINDLE_SYNC_PDOCS] = enabled }
    }

    suspend fun getKindleExcludedKeysOnce(): Set<String> = kindleExcludedKeys.first()

    suspend fun setKindleExcludedKeys(keys: Set<String>) {
        val cleaned = keys.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        context.literaDataStore.edit { prefs ->
            prefs[Keys.KINDLE_EXCLUDED_KEYS] = cleaned
        }
    }

    suspend fun setKindleBookExcluded(key: String, excluded: Boolean) {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return
        context.literaDataStore.edit { prefs ->
            val current = prefs[Keys.KINDLE_EXCLUDED_KEYS] ?: emptySet()
            prefs[Keys.KINDLE_EXCLUDED_KEYS] = if (excluded) {
                current + cleanKey
            } else {
                current - cleanKey
            }
        }
    }

    suspend fun getUpdateTimingState(): Pair<Long, Long> {
        val prefs = context.literaDataStore.data.first()
        val lastAutoCheckAt = prefs[Keys.UPDATE_LAST_AUTO_CHECK_AT] ?: 0L
        val postponedUntilAt = prefs[Keys.UPDATE_POSTPONED_UNTIL_AT] ?: 0L
        return lastAutoCheckAt to postponedUntilAt
    }

    suspend fun recordAutoUpdateCheckAt(timestampMillis: Long) {
        context.literaDataStore.edit { prefs ->
            prefs[Keys.UPDATE_LAST_AUTO_CHECK_AT] = timestampMillis
        }
    }

    suspend fun postponeUpdateUntil(version: String, postponedUntilMillis: Long) {
        context.literaDataStore.edit { prefs ->
            prefs[Keys.UPDATE_POSTPONED_UNTIL_AT] = postponedUntilMillis
            prefs[Keys.UPDATE_AVAILABLE_VERSION] = version
        }
    }

    suspend fun setAvailableUpdateVersion(version: String?) {
        context.literaDataStore.edit { prefs ->
            if (version.isNullOrBlank()) {
                prefs.remove(Keys.UPDATE_AVAILABLE_VERSION)
                prefs.remove(Keys.UPDATE_POSTPONED_UNTIL_AT)
            } else {
                prefs[Keys.UPDATE_AVAILABLE_VERSION] = version
            }
        }
    }

    val savedLibraryFilters: Flow<List<SavedLibraryFilter>> = context.literaDataStore.data.map { prefs ->
        val raw = prefs[Keys.SAVED_LIBRARY_FILTERS] ?: return@map emptyList()
        runCatching {
            gson.fromJson<List<SavedLibraryFilter>>(raw, savedFilterListType).orEmpty()
        }.getOrDefault(emptyList())
    }

    suspend fun saveLibraryFilter(item: SavedLibraryFilter) {
        val cleanName = item.name.trim()
        if (cleanName.isEmpty()) return
        val normalizedItem = item.copy(name = cleanName)
        context.literaDataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_LIBRARY_FILTERS]?.let { raw ->
                runCatching {
                    gson.fromJson<List<SavedLibraryFilter>>(raw, savedFilterListType).orEmpty()
                }.getOrDefault(emptyList())
            }.orEmpty().toMutableList()

            val existingIdx = current.indexOfFirst {
                it.name.equals(cleanName, ignoreCase = true) || it.id == normalizedItem.id
            }
            if (existingIdx >= 0) {
                current[existingIdx] = normalizedItem
            } else {
                current.add(0, normalizedItem)
            }
            prefs[Keys.SAVED_LIBRARY_FILTERS] = gson.toJson(current.take(12))
        }
    }

    suspend fun deleteLibraryFilter(id: String) {
        context.literaDataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_LIBRARY_FILTERS]?.let { raw ->
                runCatching {
                    gson.fromJson<List<SavedLibraryFilter>>(raw, savedFilterListType).orEmpty()
                }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = current.filterNot { it.id == id }
            prefs[Keys.SAVED_LIBRARY_FILTERS] = gson.toJson(updated)
        }
    }

    val healthIgnoredDuplicateKeys: Flow<Set<String>> = context.literaDataStore.data.map { prefs ->
        prefs[Keys.HEALTH_IGNORED_DUPLICATE_KEYS] ?: emptySet()
    }

    suspend fun ignoreDuplicateGroup(matchKey: String) {
        val cleanKey = matchKey.trim()
        if (cleanKey.isEmpty()) return
        context.literaDataStore.edit { prefs ->
            val current = prefs[Keys.HEALTH_IGNORED_DUPLICATE_KEYS] ?: emptySet()
            prefs[Keys.HEALTH_IGNORED_DUPLICATE_KEYS] = current + cleanKey
        }
    }

    suspend fun clearIgnoredDuplicateGroups() {
        context.literaDataStore.edit { prefs ->
            prefs.remove(Keys.HEALTH_IGNORED_DUPLICATE_KEYS)
        }
    }

    companion object {
        fun normalizeServerUrl(raw: String): String = raw.trim().trimEnd('/')
    }
}
