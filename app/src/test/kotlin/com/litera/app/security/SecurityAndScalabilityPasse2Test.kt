package com.litera.app.security

import com.litera.app.data.remote.audiobookshelf.AbsLibraryItem
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfBookIndex
import com.litera.app.data.remote.drive.DriveCoverIntegrity
import com.litera.app.data.remote.drive.DriveFileItem
import com.litera.app.data.remote.drive.OtaApkVerifier
import com.litera.app.data.remote.kindle.KindleWebSecurity
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.GitHubReleaseParser
import com.litera.app.domain.util.HttpsEnforcementPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecurityAndScalabilityPasse2Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `https policy allows https anywhere and http only on private local hosts`() {
        assertTrue(HttpsEnforcementPolicy.isUrlAllowed("https://abs.example.com:8443"))
        assertTrue(HttpsEnforcementPolicy.isUrlAllowed("http://localhost:13378"))
        assertTrue(HttpsEnforcementPolicy.isUrlAllowed("http://127.0.0.1:8080"))
        assertTrue(HttpsEnforcementPolicy.isUrlAllowed("http://192.168.1.42:13378"))
        assertTrue(HttpsEnforcementPolicy.isUrlAllowed("http://10.0.2.2:13378"))
        assertTrue(HttpsEnforcementPolicy.isUrlAllowed("http://172.16.4.12:8080"))
        assertTrue(HttpsEnforcementPolicy.isUrlAllowed("http://nas.local:13378"))

        assertFalse(HttpsEnforcementPolicy.isUrlAllowed("http://abs.example.com"))
        assertFalse(HttpsEnforcementPolicy.isUrlAllowed("http://8.8.8.8:13378"))
        assertFalse(HttpsEnforcementPolicy.isUrlAllowed("http://172.32.0.1:8080"))
        assertFalse(HttpsEnforcementPolicy.isUrlAllowed("file:///etc/passwd"))
        assertFalse(HttpsEnforcementPolicy.isUrlAllowed("javascript:alert(1)"))
    }

    @Test
    fun `ota verifier enforces host whitelist and apk metadata checks`() {
        assertTrue(
            OtaApkVerifier.isAllowedDownloadUrl(
                "https://github.com/Meresis/Litera/releases/download/v5.11/Litera_v5.11.apk"
            )
        )
        assertTrue(
            OtaApkVerifier.isAllowedDownloadUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/Litera_v5.11.apk"
            )
        )
        assertFalse(OtaApkVerifier.isAllowedDownloadUrl("http://github.com/Meresis/Litera/Litera.apk"))
        assertFalse(OtaApkVerifier.isAllowedDownloadUrl("https://github.com.attacker.tld/Litera.apk"))

        val valid = OtaApkVerifier.verifyDownloadedApkMetadata(
            actualSizeBytes = 1024L,
            expectedSizeBytes = 1024L,
            actualSha256Hex = "a".repeat(64),
            expectedSha256Hex = "A".repeat(64),
            archivePackageName = "com.litera.app",
            expectedPackageName = "com.litera.app",
            archiveVersionCode = 69L,
            currentVersionCode = 68L,
            archiveSignerSha1Hex = listOf("F29A28E54AA70983A1711F9461A75DF08126EAFA"),
            expectedSignerSha1Hex = "F2:9A:28:E5:4A:A7:09:83:A1:71:1F:94:61:A7:5D:F0:81:26:EA:FA"
        )
        assertNull(valid)

        val wrongPkg = OtaApkVerifier.verifyDownloadedApkMetadata(
            actualSizeBytes = 1024L,
            expectedSizeBytes = 1024L,
            actualSha256Hex = "a".repeat(64),
            expectedSha256Hex = null,
            archivePackageName = "com.fake.app",
            expectedPackageName = "com.litera.app",
            archiveVersionCode = 69L,
            currentVersionCode = 68L,
            archiveSignerSha1Hex = listOf("F29A28E54AA70983A1711F9461A75DF08126EAFA"),
            expectedSignerSha1Hex = "F2:9A:28:E5:4A:A7:09:83:A1:71:1F:94:61:A7:5D:F0:81:26:EA:FA"
        )
        assertNotNull(wrongPkg)

        val wrongSigner = OtaApkVerifier.verifyDownloadedApkMetadata(
            actualSizeBytes = 1024L,
            expectedSizeBytes = 1024L,
            actualSha256Hex = "a".repeat(64),
            expectedSha256Hex = null,
            archivePackageName = "com.litera.app",
            expectedPackageName = "com.litera.app",
            archiveVersionCode = 69L,
            currentVersionCode = 68L,
            archiveSignerSha1Hex = listOf("00".repeat(20)),
            expectedSignerSha1Hex = "F2:9A:28:E5:4A:A7:09:83:A1:71:1F:94:61:A7:5D:F0:81:26:EA:FA"
        )
        assertNotNull(wrongSigner)

        val downgrade = OtaApkVerifier.verifyDownloadedApkMetadata(
            actualSizeBytes = 1024L,
            expectedSizeBytes = 1024L,
            actualSha256Hex = "a".repeat(64),
            expectedSha256Hex = null,
            archivePackageName = "com.litera.app",
            expectedPackageName = "com.litera.app",
            archiveVersionCode = 68L,
            currentVersionCode = 68L,
            archiveSignerSha1Hex = listOf("F29A28E54AA70983A1711F9461A75DF08126EAFA"),
            expectedSignerSha1Hex = "F2:9A:28:E5:4A:A7:09:83:A1:71:1F:94:61:A7:5D:F0:81:26:EA:FA"
        )
        assertNotNull(downgrade)
    }

    @Test
    fun `github release parser extracts sha256 digest and enforces strict apk asset name`() {
        val digestHex = "0123456789abcdef".repeat(4)
        val json = """
            {
              "tag_name": "v5.11",
              "name": "Litera v5.11",
              "body": "Security hardening",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "untrusted-payload.apk",
                  "browser_download_url": "https://github.com/Meresis/Litera/releases/download/v5.11/untrusted-payload.apk",
                  "size": 100
                },
                {
                  "name": "Litera_v5.11.apk",
                  "browser_download_url": "https://github.com/Meresis/Litera/releases/download/v5.11/Litera_v5.11.apk",
                  "size": 90000,
                  "digest": "sha256:$digestHex"
                }
              ]
            }
        """.trimIndent()
        val parsed = GitHubReleaseParser.parseLatestReleaseJson(json)
        assertEquals("Litera_v5.11.apk", parsed?.apkAsset?.name)
        assertEquals(digestHex, parsed?.apkAsset?.sha256)
    }

    @Test
    fun `kindle web security restricts navigation and validates bridge payload`() {
        assertTrue(KindleWebSecurity.isAllowedNavigationUrl("https://lire.amazon.fr/"))
        assertTrue(KindleWebSecurity.isAllowedNavigationUrl("https://www.amazon.fr/hz/mycd/digital-console/contentlist/pdocs/dateDsc/"))
        assertTrue(KindleWebSecurity.isAmazonMycdUrl("https://www.amazon.fr/hz/mycd/digital-console/contentlist/pdocs/dateDsc"))

        assertFalse(KindleWebSecurity.isAllowedNavigationUrl("http://lire.amazon.fr/"))
        assertFalse(KindleWebSecurity.isAllowedNavigationUrl("https://amazon.fr.attacker.com/login"))
        assertFalse(KindleWebSecurity.isAllowedNavigationUrl("javascript:alert(1)"))
        assertFalse(KindleWebSecurity.isAmazonMycdUrl("https://lire.amazon.fr/hz/mycd"))

        assertTrue(KindleWebSecurity.validateBridgePayload("[{\"title\":\"Dune\"}]"))
        assertFalse(KindleWebSecurity.validateBridgePayload("not-json"))
        assertFalse(KindleWebSecurity.validateBridgePayload("\"scalar\""))
    }

    @Test
    fun `drive cover skip prefers md5 checksum over byte length`() {
        val f = tempFolder.newFile("book-1.jpg")
        f.writeBytes(byteArrayOf(1, 2, 3, 4))
        val realMd5 = DriveCoverIntegrity.computeMd5Hex(f)

        val sameMd5Remote = DriveFileItem(
            id = "id1",
            name = "book-1.jpg",
            size = "4",
            md5Checksum = realMd5.uppercase()
        )
        assertTrue(DriveCoverIntegrity.shouldSkipCoverUpload(f, sameMd5Remote))

        val diffMd5SameSizeRemote = DriveFileItem(
            id = "id2",
            name = "book-1.jpg",
            size = "4",
            md5Checksum = "0".repeat(32)
        )
        assertFalse(DriveCoverIntegrity.shouldSkipCoverUpload(f, diffMd5SameSizeRemote))

        val noMd5SameSizeRemote = DriveFileItem(
            id = "id3",
            name = "book-1.jpg",
            size = "4",
            md5Checksum = null
        )
        assertTrue(DriveCoverIntegrity.shouldSkipCoverUpload(f, noMd5SameSizeRemote))
    }

    @Test
    fun `audiobookshelf index performs O1 lookup by absItemId asin isbn and title`() {
        val b1 = Book(
            id = "b1",
            title = "Dune",
            authors = listOf("Frank Herbert"),
            mediaType = MediaType.DIGITAL,
            category = BookCategory.AUDIOBOOK,
            readingStatus = ReadingStatus.READING,
            purchaseType = PurchaseType.NEW,
            absItemId = "abs-1",
            asin = "B001ABCDEF"
        )
        val b2 = Book(
            id = "b2",
            title = "Fondation",
            authors = listOf("Isaac Asimov"),
            isbn13 = "9782070360536",
            mediaType = MediaType.DIGITAL,
            category = BookCategory.AUDIOBOOK,
            readingStatus = ReadingStatus.TO_READ,
            purchaseType = PurchaseType.NEW
        )
        val index = AudiobookshelfBookIndex(listOf(b1, b2))

        val byId = AbsLibraryItem(
            id = "abs-1",
            title = "Dune Renamed",
            subtitle = null,
            authors = emptyList(),
            narrators = emptyList(),
            description = null,
            publisher = null,
            publishedYear = null,
            durationSeconds = 36000.0,
            asin = null,
            isbn = null,
            genres = emptyList(),
            hasCover = true,
            series = emptyList()
        )
        assertEquals("b1", index.findMatchingBook(byId)?.id)

        val byIsbn = byId.copy(
            id = "abs-2-new",
            title = "Foundation Trilogy Vol 1",
            isbn = "978-2-07-036053-6"
        )
        assertEquals("b2", index.findMatchingBook(byIsbn)?.id)

        val byTitle = byId.copy(
            id = "abs-title-match",
            title = "Fondation",
            authors = listOf("Isaac Asimov"),
            isbn = null
        )
        assertEquals("b2", index.findMatchingBook(byTitle)?.id)
    }
}
