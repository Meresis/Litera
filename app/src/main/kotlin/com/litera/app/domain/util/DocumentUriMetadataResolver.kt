package com.litera.app.domain.util

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

data class DocumentUriMetadata(val displayName: String, val sizeBytes: Long?, val lastModifiedAt: Long?)

object DocumentUriMetadataResolver {
    private val opaque = Regex("""\d+|(?:msf|raw|document|primary|home):.*""", RegexOption.IGNORE_CASE)

    fun sanitizeDisplayName(queriedDisplayName: String?, lastPathSegment: String?, fallbackLabel: String): String =
        listOfNotNull(queriedDisplayName, lastPathSegment?.substringAfterLast('/'))
            .map { it.trim() }.firstOrNull { it.isNotEmpty() && !opaque.matches(it) } ?: fallbackLabel

    fun resolve(context: Context, uri: Uri, fallbackLabel: String): DocumentUriMetadata {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        fun query(projection: Array<String>?) = runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                fun value(key: String) = cursor.getColumnIndex(key).takeIf { it >= 0 && !cursor.isNull(it) }
                    ?.let(cursor::getString)
                DocumentUriMetadata(
                    sanitizeDisplayName(value(columns[0]), uri.lastPathSegment, fallbackLabel),
                    value(columns[1])?.toLongOrNull()?.takeIf { it >= 0 },
                    value(columns[2])?.toLongOrNull()?.takeIf { it > 0 }
                )
            }
        }.getOrNull()
        return query(columns) ?: query(null)
            ?: DocumentUriMetadata(sanitizeDisplayName(null, uri.lastPathSegment, fallbackLabel), null, null)
    }
}
