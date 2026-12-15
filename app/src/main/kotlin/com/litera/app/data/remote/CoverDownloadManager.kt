package com.litera.app.data.remote

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CoverDownloadManager @Inject constructor(
    private val coverResolver: CoverResolver
) {
    suspend fun downloadAndSaveCover(
        bookId: String,
        primaryUrl: String?,
        fallbackUrls: List<String> = emptyList(),
        bnfArk: String? = null,
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null
    ): ResolvedCover? {
        return coverResolver.resolveAndSaveCover(
            bookId = bookId,
            primaryUrl = primaryUrl,
            fallbackUrls = fallbackUrls,
            bnfArk = bnfArk,
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = asin,
            title = title,
            author = author
        )
    }

    companion object {
        fun normalizeHttpsUrl(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            var url = raw.trim()
                .replace("http://", "https://")
                .replace("&edge=curl", "")
            if (url.contains("covers.openlibrary.org") && !url.contains("default=false")) {
                url += if (url.contains("?")) "&default=false" else "?default=false"
            }
            return url
        }
    }
}
