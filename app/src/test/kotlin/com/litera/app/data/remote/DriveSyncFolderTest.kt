package com.litera.app.data.remote.drive

import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.backup.BackupWorker
import com.litera.app.domain.model.Book
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSyncFolderTest {

    @Test
    fun `user root folder targets personal Litera folder with Couvertures and Sauvegardes subfolders`() {
        assertEquals("Litera", DriveSyncService.USER_ROOT_FOLDER_NAME)
        assertEquals("Couvertures", DriveSyncService.COVERS_FOLDER_NAME)
        assertEquals("Sauvegardes", DriveSyncService.BACKUPS_FOLDER_NAME)
        val query = DriveSyncService.buildUserRootFolderQuery()
        assertTrue(query.contains("'root' in parents"))
        assertTrue(query.contains("name = 'Litera'"))
        assertTrue(query.contains("mimeType = 'application/vnd.google-apps.folder'"))
        assertTrue(query.contains("trashed = false"))
        assertTrue(query.contains("'me' in owners"))
    }

    @Test
    fun `findOrphanedRemoteCovers deletes only jpg covers of deleted books`() {
        val remoteFiles = listOf(
            DriveFileItem(id = "f1", name = "book-active.jpg", size = "10240"),
            DriveFileItem(id = "f2", name = "book-deleted-1.jpg", size = "20480"),
            DriveFileItem(id = "f3", name = "book-deleted-2.JPG", size = "15000"),
            DriveFileItem(id = "f4", name = "readme.txt", size = "128")
        )
        val orphans = DriveSyncService.findOrphanedRemoteCovers(
            remoteFiles = remoteFiles,
            activeBookIds = setOf("book-active")
        )
        assertEquals(listOf("f2", "f3"), orphans.map { it.id })
    }

    @Test
    fun `sortDriveBackupCandidates orders master first then incrementals newest first and flags empty backups`() {
        val backupFolderFiles = listOf(
            DriveFileItem(id = "inc1", name = "litera_inc_20261129_183118.json", modifiedTime = "2026-11-29T17:31:18Z", size = "10800"),
            DriveFileItem(id = "inc2", name = "litera_inc_20261129_183322.json", modifiedTime = "2026-11-29T17:33:22Z", size = "71"),
            DriveFileItem(id = "master", name = "litera_master_backup.json", modifiedTime = "2026-11-29T17:33:26Z", size = "71")
        )
        val rootLegacyFiles = listOf(
            DriveFileItem(id = "inc0", name = "litera_inc_20261128_120000.json", modifiedTime = "2026-11-28T11:00:00Z", size = "9500"),
            DriveFileItem(id = "apk", name = "Litera_v3.7.apk", size = "76000000")
        )

        val candidates = DriveSyncService.sortDriveBackupCandidates(backupFolderFiles, rootLegacyFiles)

        assertEquals(listOf("master", "inc2", "inc1", "inc0"), candidates.map { it.id })
        assertTrue(candidates[0].isMaster)
        assertTrue(candidates[0].isLikelyEmpty)
        assertTrue(candidates[1].isLikelyEmpty)
        assertFalse(candidates[2].isLikelyEmpty)
        assertFalse(candidates[3].isLikelyEmpty)
    }

    @Test
    fun `selectAndDownloadNonEmptyBackup falls back from empty master to latest non-empty snapshot`() = runBlocking {
        val emptyJson = BackupSerializer.toJson(emptyList(), pretty = false)
        val validBook = Book(id = "b1", title = "Dune", authors = listOf("Frank Herbert"))
        val validJson = BackupSerializer.toJson(listOf(validBook), pretty = false)

        val candidates = DriveSyncService.sortDriveBackupCandidates(
            backupFolderFiles = listOf(
                DriveFileItem(id = "master", name = "litera_master_backup.json", size = emptyJson.length.toString()),
                DriveFileItem(id = "inc_empty", name = "litera_inc_20261129_183322.json", size = emptyJson.length.toString()),
                DriveFileItem(id = "inc_good", name = "litera_inc_20261129_183118.json", size = validJson.length.toString())
            ),
            rootLegacyFiles = emptyList()
        )

        val payloads = mapOf(
            "master" to emptyJson,
            "inc_empty" to emptyJson,
            "inc_good" to validJson
        )

        val selected = DriveSyncService.selectAndDownloadNonEmptyBackup(candidates) { fileId ->
            payloads.getValue(fileId)
        }

        assertNotNull(selected)
        assertEquals("inc_good", selected!!.first.id)
        assertEquals(1, selected.second.size)
        assertEquals("Dune", selected.second.first().title)
    }

    @Test
    fun `BackupWorker guards skip empty app-open backup and avoid flooding incrementals when empty`() {
        assertTrue(BackupWorker.shouldSkipAppOpenBackup(isAppOpen = true, booksCount = 0))
        assertFalse(BackupWorker.shouldSkipAppOpenBackup(isAppOpen = true, booksCount = 3))
        assertFalse(BackupWorker.shouldSkipAppOpenBackup(isAppOpen = false, booksCount = 0))

        assertFalse(BackupWorker.shouldCreateIncrementalSnapshot(booksCount = 0))
        assertTrue(BackupWorker.shouldCreateIncrementalSnapshot(booksCount = 1))
    }
}
