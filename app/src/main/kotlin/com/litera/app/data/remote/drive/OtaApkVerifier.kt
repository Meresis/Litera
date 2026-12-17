package com.litera.app.data.remote.drive

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.domain.util.localizedContext
import java.io.File
import java.net.URI
import java.security.MessageDigest

object OtaApkVerifier {

    private val allowedDownloadHosts = listOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com"
    )

    fun isAllowedDownloadUrl(rawUrl: String?): Boolean {
        val uri = runCatching { URI(rawUrl?.trim().orEmpty()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
        return allowedDownloadHosts.any { allowed ->
            host == allowed || host.endsWith(".$allowed")
        }
    }

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun normalizeHex(raw: String): String =
        raw.filter { it.isLetterOrDigit() }.uppercase()

    fun verifyDownloadedApkMetadata(
        actualSizeBytes: Long,
        expectedSizeBytes: Long,
        actualSha256Hex: String,
        expectedSha256Hex: String?,
        archivePackageName: String?,
        expectedPackageName: String,
        archiveVersionCode: Long,
        currentVersionCode: Long,
        archiveSignerSha1Hex: List<String>,
        expectedSignerSha1Hex: String
    ): String? {
        if (actualSizeBytes <= 0L) {
            return "Empty APK file"
        }
        if (expectedSizeBytes > 0L && actualSizeBytes != expectedSizeBytes) {
            return "Unexpected APK file size ($actualSizeBytes vs $expectedSizeBytes)"
        }
        if (!expectedSha256Hex.isNullOrBlank() &&
            !actualSha256Hex.equals(expectedSha256Hex.trim(), ignoreCase = true)
        ) {
            return "APK SHA-256 checksum mismatch"
        }
        if (archivePackageName != expectedPackageName) {
            return "Invalid APK package ($archivePackageName)"
        }
        if (archiveVersionCode <= currentVersionCode) {
            return "APK versionCode ($archiveVersionCode) is not newer than installed ($currentVersionCode)"
        }
        val expectedNorm = normalizeHex(expectedSignerSha1Hex)
        val matchedSig = archiveSignerSha1Hex.isEmpty() ||
            archiveSignerSha1Hex.any { normalizeHex(it) == expectedNorm }
        if (!matchedSig) {
            return "APK signing certificate mismatch"
        }
        return null
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSizeBytes: Long,
        expectedSha256Hex: String?
    ): Result<Unit> {
        val ctx = context.localizedContext()
        if (!apkFile.isFile || apkFile.length() < 4L) {
            return Result.failure(IllegalStateException(ctx.getString(R.string.update_verify_failed)))
        }
        val magicHeader = ByteArray(4)
        val readLen = runCatching {
            apkFile.inputStream().use { it.read(magicHeader) }
        }.getOrDefault(0)
        if (readLen < 4 ||
            magicHeader[0] != 0x50.toByte() ||
            magicHeader[1] != 0x4B.toByte() ||
            magicHeader[2] != 0x03.toByte() ||
            magicHeader[3] != 0x04.toByte()
        ) {
            return Result.failure(IllegalStateException(ctx.getString(R.string.update_verify_failed)))
        }
        val actualSha256 = runCatching { computeSha256Hex(apkFile) }.getOrNull().orEmpty()
        val pm = context.packageManager
        val archiveInfo = readPackageArchiveInfo(pm, apkFile.absolutePath)
            ?: return Result.failure(IllegalStateException(ctx.getString(R.string.update_verify_failed)))

        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode.toLong()
        }
        val signerSha1s = extractSignerSha1s(archiveInfo)
        val reason = verifyDownloadedApkMetadata(
            actualSizeBytes = apkFile.length(),
            expectedSizeBytes = expectedSizeBytes,
            actualSha256Hex = actualSha256,
            expectedSha256Hex = expectedSha256Hex,
            archivePackageName = archiveInfo.packageName,
            expectedPackageName = BuildConfig.APPLICATION_ID,
            archiveVersionCode = archiveVersionCode,
            currentVersionCode = BuildConfig.VERSION_CODE.toLong(),
            archiveSignerSha1Hex = signerSha1s,
            expectedSignerSha1Hex = BuildConfig.SIGNING_SHA1
        )
        return if (reason == null) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(ctx.getString(R.string.update_verify_failed_detail, reason)))
        }
    }

    @Suppress("DEPRECATION")
    private fun readPackageArchiveInfo(pm: PackageManager, archivePath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(archivePath, flags)
            }
        } else {
            pm.getPackageArchiveInfo(archivePath, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSignerSha1s(pkgInfo: PackageInfo): List<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
            } else {
                pkgInfo.signatures
            }
        } else {
            pkgInfo.signatures
        } ?: return emptyList()

        val md = MessageDigest.getInstance("SHA-1")
        return signatures.mapNotNull { sig ->
            runCatching {
                md.reset()
                md.digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
            }.getOrNull()
        }
    }
}
