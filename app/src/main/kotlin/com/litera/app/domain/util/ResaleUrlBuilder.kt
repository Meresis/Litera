package com.litera.app.domain.util

import com.litera.app.domain.model.Book
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class ResaleMarketplace(val label: String) {
    VINTED("Vinted"),
    LEBONCOIN("Leboncoin"),
    MOMOX("Momox"),
    RECYCLIVRE("Recyclivre"),
    CHASSE_AUX_LIVRES("Chasse-aux-livres")
}

object ResaleUrlBuilder {

    fun buildSearchQuery(book: Book): String {
        val isbn = book.primaryIsbn
        if (!isbn.isNullOrBlank()) return isbn
        val firstAuthor = book.authors.firstOrNull().orEmpty()
        return listOf(book.title, firstAuthor)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
    }

    fun buildUrl(marketplace: ResaleMarketplace, book: Book): String {
        val query = buildSearchQuery(book)
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.toString())
        val isbn = book.primaryIsbn
        return when (marketplace) {
            ResaleMarketplace.VINTED ->
                "https://www.vinted.fr/catalog?search_text=$encoded"
            ResaleMarketplace.LEBONCOIN ->
                "https://www.leboncoin.fr/recherche?category=27&text=$encoded"
            ResaleMarketplace.MOMOX ->
                if (!isbn.isNullOrBlank()) {
                    "https://www.momox.fr/offer/$isbn"
                } else {
                    "https://www.momox.fr/livres/?q=$encoded"
                }
            ResaleMarketplace.RECYCLIVRE ->
                if (!isbn.isNullOrBlank()) {
                    "https://www.recyclivre.com/recherche?q=$isbn"
                } else {
                    "https://www.recyclivre.com/recherche?q=$encoded"
                }
            ResaleMarketplace.CHASSE_AUX_LIVRES ->
                if (!isbn.isNullOrBlank()) {
                    "https://www.chasse-aux-livres.fr/prix/$isbn"
                } else {
                    "https://www.chasse-aux-livres.fr/recherche?q=$encoded"
                }
        }
    }
}
