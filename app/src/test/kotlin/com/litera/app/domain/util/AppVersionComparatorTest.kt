package com.litera.app.domain.util

import com.litera.app.data.remote.drive.DriveFileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionComparatorTest {

    @Test
    fun `compares semantic version segments numerically`() {
        assertTrue(AppVersionComparator.isNewer("3.6", "3.5"))
        assertTrue(AppVersionComparator.isNewer("v3.10", "v3.9"))
        assertFalse(AppVersionComparator.isNewer("v3.6", "3.6"))
        assertEquals(0, AppVersionComparator.compareVersions("v3.6", "3.6"))

        assertTrue(AppVersionComparator.isNewer("1.1", "1.0"))
        assertTrue(AppVersionComparator.isNewer("1.10", "1.2"))
        assertTrue(AppVersionComparator.isNewer("2.0", "1.9"))
        assertTrue(AppVersionComparator.isNewer("3.0", "2.9.9"))
        assertFalse(AppVersionComparator.isNewer("2.0", "2.0.0"))
        assertFalse(AppVersionComparator.isNewer("1.2", "1.10"))
    }

    @Test
    fun `extracts version only from valid Litera apk filenames`() {
        assertEquals("1.0", AppVersionComparator.extractVersion("Litera_v1.0.apk"))
        assertEquals("1.10", AppVersionComparator.extractVersion("Litera_v1.10.apk"))
        assertEquals("3.0.1", AppVersionComparator.extractVersion("Litera_v3.0.1.apk"))

        assertNull(AppVersionComparator.extractVersion("Litera_v.apk"))
        assertNull(AppVersionComparator.extractVersion("Litera_v1..2.apk"))
        assertNull(AppVersionComparator.extractVersion("Litera_v1.0.zip"))
        assertNull(AppVersionComparator.extractVersion("Litera_v2.0_old.apk"))
        assertNull(AppVersionComparator.extractVersion("other_v9.0.apk"))
    }

    @Test
    fun `finds highest update above current version`() {
        val driveFiles = listOf(
            DriveFileItem(id = "id1", name = "Litera_v1.0.apk", size = "79000000"),
            DriveFileItem(id = "id2", name = "Litera_v1.2.apk", size = "80000000"),
            DriveFileItem(id = "id3", name = "Litera_v1.10.apk", size = "81000000"),
            DriveFileItem(id = "id4", name = "litera_master_backup.json", size = "5000")
        )

        val updateFrom10 = AppVersionComparator.findLatestUpdate(driveFiles, "1.0")
        assertEquals("1.10", updateFrom10?.version)
        assertEquals("id3", updateFrom10?.fileId)

        val updateFrom110 = AppVersionComparator.findLatestUpdate(driveFiles, "1.10")
        assertNull(updateFrom110)

        val updateFrom20 = AppVersionComparator.findLatestUpdate(driveFiles, "2.0")
        assertNull(updateFrom20)
    }

    @Test
    fun `parses github latest release json and selects first apk asset when newer`() {
        val releaseJson = """
            {
              "tag_name": "v3.10",
              "name": "Litera v3.10",
              "body": "- Nouveau module de statistiques\n- Correctifs divers",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/Meresis/Litera/releases/download/v3.10/checksums.txt",
                  "size": 128
                },
                {
                  "name": "Litera_v3.10.apk",
                  "browser_download_url": "https://github.com/Meresis/Litera/releases/download/v3.10/Litera_v3.10.apk",
                  "size": 80836692
                }
              ]
            }
        """.trimIndent()

        val parsed = GitHubReleaseParser.parseLatestReleaseJson(releaseJson)
        assertNotNull(parsed)
        assertEquals("v3.10", parsed?.tagName)
        assertEquals("3.10", parsed?.version)
        assertEquals("- Nouveau module de statistiques\n- Correctifs divers", parsed?.changelog)
        assertEquals("Litera_v3.10.apk", parsed?.apkAsset?.name)
        assertEquals(
            "https://github.com/Meresis/Litera/releases/download/v3.10/Litera_v3.10.apk",
            parsed?.apkAsset?.downloadUrl
        )
        assertEquals(80836692L, parsed?.apkAsset?.sizeBytes)

        assertNotNull(GitHubReleaseParser.findAvailableUpdate(parsed, "3.9"))
        assertNull(GitHubReleaseParser.findAvailableUpdate(parsed, "3.10"))
        assertNull(GitHubReleaseParser.findAvailableUpdate(parsed, "4.0"))
    }

    @Test
    fun `ignores draft prerelease or release without apk asset`() {
        val draftJson = """
            {"tag_name": "v9.0", "draft": true, "assets": [{"name": "Litera_v9.0.apk", "browser_download_url": "https://example.com/app.apk", "size": 100}]}
        """.trimIndent()
        assertNull(GitHubReleaseParser.parseLatestReleaseJson(draftJson))

        val noApkJson = """
            {"tag_name": "v9.0", "draft": false, "assets": [{"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt", "size": 10}]}
        """.trimIndent()
        val parsedNoApk = GitHubReleaseParser.parseLatestReleaseJson(noApkJson)
        assertNotNull(parsedNoApk)
        assertNull(parsedNoApk?.apkAsset)
        assertNull(GitHubReleaseParser.findAvailableUpdate(parsedNoApk, "1.0"))
    }
}
