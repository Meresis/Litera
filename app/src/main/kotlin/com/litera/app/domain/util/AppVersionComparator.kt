package com.litera.app.domain.util

import com.litera.app.data.remote.drive.DriveFileItem
import kotlin.math.max

data class RemoteApkRelease(
    val version: String,
    val fileId: String,
    val fileName: String,
    val sizeBytes: Long
)

object AppVersionComparator {

    private val apkNameRegex = Regex("""^Litera_v(\d+(?:\.\d+)*)\.apk$""")

    fun extractVersion(fileName: String): String? {
        val match = apkNameRegex.matchEntire(fileName.trim()) ?: return null
        return match.groupValues[1]
    }

    fun compareVersions(v1: String, v2: String): Int {
        val segs1 = parseSegments(v1)
        val segs2 = parseSegments(v2)
        val maxLen = max(segs1.size, segs2.size)
        for (i in 0 until maxLen) {
            val a = segs1.getOrElse(i) { 0 }
            val b = segs2.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    fun isNewer(candidateVersion: String, currentVersion: String): Boolean {
        return compareVersions(candidateVersion, currentVersion) > 0
    }

    fun findLatestUpdate(
        files: List<DriveFileItem>,
        currentVersion: String
    ): RemoteApkRelease? {
        val candidates = files.mapNotNull { item ->
            val version = extractVersion(item.name) ?: return@mapNotNull null
            if (!isNewer(version, currentVersion)) return@mapNotNull null
            RemoteApkRelease(
                version = version,
                fileId = item.id,
                fileName = item.name,
                sizeBytes = item.size?.toLongOrNull() ?: 0L
            )
        }
        return candidates.maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
    }

    private fun parseSegments(version: String): List<Int> {
        return version.trim()
            .removePrefix("v")
            .split('.')
            .map { it.toIntOrNull() ?: 0 }
    }
}
