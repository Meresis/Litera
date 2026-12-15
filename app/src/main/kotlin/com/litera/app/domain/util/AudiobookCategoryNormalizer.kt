package com.litera.app.domain.util

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType

/**
 * Garantit la cohérence entre la catégorie (onglet Romans / BD / Audio) et le format d'un livre audio.
 * - Un livre au format numérique « Livre audio » est toujours classé dans la catégorie AUDIOBOOK.
 * - Un livre de catégorie AUDIOBOOK est toujours numérique avec le format « Livre audio ».
 */
object AudiobookCategoryNormalizer {

    fun normalize(book: Book): Book = when {
        book.category == BookCategory.AUDIOBOOK &&
            (book.mediaType != MediaType.DIGITAL || book.digitalFormat != DigitalFormat.AUDIOBOOK) ->
            book.copy(
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.AUDIOBOOK,
                physicalFormat = null,
                condition = null
            )
        book.category != BookCategory.AUDIOBOOK &&
            book.mediaType == MediaType.DIGITAL &&
            book.digitalFormat == DigitalFormat.AUDIOBOOK ->
            book.copy(category = BookCategory.AUDIOBOOK)
        else -> book
    }
}
