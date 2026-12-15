package com.litera.app.domain.util

import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.PhysicalFormat
import java.util.Locale

object MediaCategoryClassifier {

    private val comicPublishers = listOf(
        "dupuis", "dargaud", "delcourt", "soleil", "glénat", "glenat",
        "casterman", "lombard", "le lombard", "bamboo", "kana", "ki-oon", "kioon",
        "pika", "panini", "urban comics", "kurokawa", "kazé", "kaze", "crunchyroll",
        "ankama", "futuropolis", "fluide glacial", "vents d'ouest", "akata",
        "nobi nobi", "komikku", "meian", "rue de sèvres", "rue de sevres",
        "sarbacane", "paquet", "humanoïdes", "humanoides", "grand angle",
        "drakoo", "marvel", "dc comics", "image comics", "dark horse",
        "albert rené", "albert rene", "moulinsart", "bamboo édition",
        "tonkam", "vega-dupuis", "noeud papillon", "mangetsu", "noeve",
        "mana books", "clair de lune", "tabou", "la boite à bulles", "la boîte à bulles",
        "l'association", "cornélius", "cornelius", "6 pieds sous terre"
    )

    private val comicKeywords = listOf(
        "bande dessinée", "bandes dessinées", "bande dessinee",
        "comics", "comic book", "graphic novel", "roman graphique",
        "manga", "shonen", "shojo", "seinen", "josei", "manhwa", "manhua", "webtoon",
        "bd / manga", "bd/manga", "bédéthèque", "bedetheque"
    )

    private val audioKeywords = listOf(
        "livre audio", "livres audio", "audiobook", "audible",
        "cd audio", "cd-audio", "mp3 cd", "mp3-cd", "version audio", "unabridged audio"
    )

    fun classify(
        title: String? = null,
        subtitle: String? = null,
        publisher: String? = null,
        genres: List<String> = emptyList(),
        physicalFormat: PhysicalFormat? = null,
        digitalFormat: DigitalFormat? = null,
        illustrator: String? = null,
        colorist: String? = null,
        narrator: String? = null,
        durationMinutes: Int? = null,
        audioSource: String? = null,
        rawFormatHint: String? = null
    ): BookCategory {
        val allText = buildString {
            title?.let { append(it).append(' ') }
            subtitle?.let { append(it).append(' ') }
            publisher?.let { append(it).append(' ') }
            genres.forEach { append(it).append(' ') }
            rawFormatHint?.let { append(it).append(' ') }
            audioSource?.let { append(it).append(' ') }
        }.lowercase(Locale.FRENCH)

        if (
            digitalFormat == DigitalFormat.AUDIOBOOK ||
            !narrator.isNullOrBlank() ||
            (durationMinutes != null && durationMinutes > 0) ||
            !audioSource.isNullOrBlank() ||
            audioKeywords.any { it in allText }
        ) {
            return BookCategory.AUDIOBOOK
        }

        val pubLower = publisher?.lowercase(Locale.FRENCH).orEmpty()
        if (
            physicalFormat == PhysicalFormat.BD_MANGA ||
            !illustrator.isNullOrBlank() ||
            !colorist.isNullOrBlank() ||
            comicPublishers.any { it in pubLower } ||
            comicKeywords.any { it in allText }
        ) {
            return BookCategory.COMIC
        }

        return BookCategory.BOOK
    }
}
