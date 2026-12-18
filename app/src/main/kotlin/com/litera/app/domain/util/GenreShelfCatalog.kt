package com.litera.app.domain.util

import com.litera.app.domain.model.BookCategory

/**
 * Catalogue des genres littéraires courants (FR) et des étagères par défaut alignées sur ces styles.
 * Permet de normaliser un genre brut issu des API (Google Books, BnF, Open Library...) et de
 * proposer automatiquement l'étagère correspondante.
 */
object GenreShelfCatalog {

    const val GENRE_ROMANCE = "Romance"
    const val GENRE_DARK_ROMANCE = "Dark Romance"
    const val GENRE_NEW_ROMANCE = "New Romance"
    const val GENRE_ROMANCE_NOEL = "Romance de Noël"
    const val GENRE_ROMANTASY = "Romantasy"
    const val GENRE_FANTASY = "Fantasy"
    const val GENRE_FANTASTIQUE = "Fantastique"
    const val GENRE_SF = "Science-Fiction"
    const val GENRE_THRILLER = "Thriller / Policier"
    const val GENRE_CONTEMPORAIN = "Contemporain"
    const val GENRE_HISTORIQUE = "Historique"
    const val GENRE_YOUNG_ADULT = "Young Adult"
    const val GENRE_BIOGRAPHIE = "Biographie"
    const val GENRE_DEV_PERSO = "Développement personnel"
    const val GENRE_BD_MANGA = "BD / Manga"
    const val GENRE_JEUNESSE = "Jeunesse"
    const val GENRE_CLASSIQUE = "Classique"
    const val GENRE_AUTRE = "Autre"

    val DEFAULT_GENRES: List<String> = listOf(
        GENRE_ROMANCE,
        GENRE_DARK_ROMANCE,
        GENRE_NEW_ROMANCE,
        GENRE_ROMANCE_NOEL,
        GENRE_ROMANTASY,
        GENRE_FANTASY,
        GENRE_FANTASTIQUE,
        GENRE_SF,
        GENRE_THRILLER,
        GENRE_CONTEMPORAIN,
        GENRE_HISTORIQUE,
        GENRE_YOUNG_ADULT,
        GENRE_BIOGRAPHIE,
        GENRE_DEV_PERSO,
        GENRE_BD_MANGA,
        GENRE_JEUNESSE,
        GENRE_CLASSIQUE,
        GENRE_AUTRE
    )

    const val SHELF_FANTASY_ROMANTASY = "Fantasy / Romantasy"
    const val SHELF_CLASSIQUES = "Classiques"
    const val SHELF_DIVERS = "Divers"

    val DEFAULT_SHELVES: List<String> = listOf(
        GENRE_ROMANCE,
        GENRE_DARK_ROMANCE,
        GENRE_NEW_ROMANCE,
        GENRE_ROMANCE_NOEL,
        SHELF_FANTASY_ROMANTASY,
        GENRE_FANTASTIQUE,
        GENRE_SF,
        GENRE_THRILLER,
        GENRE_CONTEMPORAIN,
        GENRE_HISTORIQUE,
        GENRE_YOUNG_ADULT,
        GENRE_BIOGRAPHIE,
        GENRE_DEV_PERSO,
        GENRE_BD_MANGA,
        GENRE_JEUNESSE,
        SHELF_CLASSIQUES,
        SHELF_DIVERS
    )

    private val genreToShelf: Map<String, String> = mapOf(
        GENRE_ROMANCE to GENRE_ROMANCE,
        GENRE_DARK_ROMANCE to GENRE_DARK_ROMANCE,
        GENRE_NEW_ROMANCE to GENRE_NEW_ROMANCE,
        GENRE_ROMANCE_NOEL to GENRE_ROMANCE_NOEL,
        GENRE_ROMANTASY to SHELF_FANTASY_ROMANTASY,
        GENRE_FANTASY to SHELF_FANTASY_ROMANTASY,
        GENRE_FANTASTIQUE to GENRE_FANTASTIQUE,
        GENRE_SF to GENRE_SF,
        GENRE_THRILLER to GENRE_THRILLER,
        GENRE_CONTEMPORAIN to GENRE_CONTEMPORAIN,
        GENRE_HISTORIQUE to GENRE_HISTORIQUE,
        GENRE_YOUNG_ADULT to GENRE_YOUNG_ADULT,
        GENRE_BIOGRAPHIE to GENRE_BIOGRAPHIE,
        GENRE_DEV_PERSO to GENRE_DEV_PERSO,
        GENRE_BD_MANGA to GENRE_BD_MANGA,
        GENRE_JEUNESSE to GENRE_JEUNESSE,
        GENRE_CLASSIQUE to SHELF_CLASSIQUES,
        GENRE_AUTRE to SHELF_DIVERS
    )

    /** Règles ordonnées (du plus spécifique au plus générique) : mots-clés normalisés → genre du catalogue. */
    private val keywordRules: List<Pair<List<String>, String>> = listOf(
        listOf("dark romance") to GENRE_DARK_ROMANCE,
        listOf("new romance", "new adult") to GENRE_NEW_ROMANCE,
        listOf("romance de noel", "roman de noel", "romance noel", "noel romance", "christmas romance", "holiday romance") to GENRE_ROMANCE_NOEL,
        listOf("romantasy", "romance fantasy", "fantasy romance", "romance fantastique") to GENRE_ROMANTASY,
        listOf("bande dessinee", "bandes dessinees", "manga", "comics", "comic", "roman graphique", "graphic novel", "webtoon") to GENRE_BD_MANGA,
        listOf("science fiction", "sci fi", "space opera", "dystopie", "dystopia", "anticipation", "cyberpunk") to GENRE_SF,
        listOf("fantasy", "heroic fantasy", "fantasy fiction") to GENRE_FANTASY,
        listOf("fantastique", "horreur", "horror", "paranormal", "vampire", "bit lit", "surnaturel") to GENRE_FANTASTIQUE,
        listOf("thriller", "policier", "polar", "crime", "suspense", "mystery", "detective", "roman noir", "espionnage", "enquete") to GENRE_THRILLER,
        listOf("romance", "romantic", "sentimental", "love stor", "amour") to GENRE_ROMANCE,
        listOf("young adult", "adolescent", "teen") to GENRE_YOUNG_ADULT,
        listOf("jeunesse", "juvenile", "enfant", "children", "album jeunesse") to GENRE_JEUNESSE,
        listOf("biographie", "biography", "autobiographie", "autobiography", "memoires", "memoir", "temoignage") to GENRE_BIOGRAPHIE,
        listOf("developpement personnel", "self help", "psychologie", "bien etre", "personal development", "spiritualite") to GENRE_DEV_PERSO,
        listOf("historique", "historical", "history", "histoire") to GENRE_HISTORIQUE,
        listOf("classique", "classic", "classics") to GENRE_CLASSIQUE,
        listOf("contemporain", "contemporary", "litterature francaise", "roman francais", "litterature generale", "general fiction") to GENRE_CONTEMPORAIN
    )

    private val excludedFormatTokens = setOf(
        "audiobook",
        "audiobooks",
        "audio book",
        "audio books",
        "livre audio",
        "livres audio",
        "audible",
        "audiobookshelf",
        "epub",
        "ebook",
        "ebooks",
        "e book",
        "kindle",
        "pdf",
        "mp3",
        "m4b",
        "poche",
        "broche",
        "relie",
        "papier",
        "numerique",
        "livre",
        "livres",
        "book",
        "books",
        "roman",
        "romans"
    )

    private fun cleanSeparatorKey(raw: String?): String {
        val spaced = raw.orEmpty()
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return SagaNameNormalizer.normalizeKey(spaced)
    }

    fun isExcludedFormatGenre(raw: String?): Boolean {
        val key = cleanSeparatorKey(raw)
        if (key.isBlank()) return false
        return key in excludedFormatTokens
    }

    /** Associe un genre brut (API ou saisie libre) à un genre du catalogue, ou `null` si inconnu / format technique. */
    fun normalizeGenre(raw: String?): String? {
        val spaced = raw.orEmpty()
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        val key = SagaNameNormalizer.normalizeKey(spaced)
        if (key.isBlank() || isExcludedFormatGenre(spaced)) return null
        DEFAULT_GENRES.firstOrNull { SagaNameNormalizer.normalizeKey(it) == key }?.let { return it }
        if (key == "bd" || key.split(" ").contains("bd")) return GENRE_BD_MANGA
        if (key == "sf" || key == "ya") return if (key == "sf") GENRE_SF else GENRE_YOUNG_ADULT
        val padded = " ${cleanSeparatorKey(spaced)} "
        for ((keywords, genre) in keywordRules) {
            if (keywords.any { kw -> padded.contains(" $kw ") || padded.contains(" $kw") }) return genre
        }
        return null
    }

    /**
     * Nettoie un genre à l'import ou en base :
     * - exclut les tags de format technique (`audiobook`, `livre_audio`, `epub`, etc.)
     * - unifie les synonymes vers le catalogue standard
     * - conserve proprement un genre personnalisé valide en évitant les doublons de casse/séparateurs.
     */
    fun sanitizeGenre(raw: String?): String? {
        val trimmed = raw.orEmpty()
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (trimmed.isBlank() || isExcludedFormatGenre(trimmed)) return null
        normalizeGenre(trimmed)?.let { return it }
        val lowercaseConnectors = setOf("de", "du", "des", "la", "le", "les", "et", "pour", "en", "au", "aux", "par", "sur", "dans")
        return trimmed
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()
            .split(" ")
            .filter { it.isNotBlank() }
            .mapIndexed { idx, word ->
                if (idx > 0 && word in lowercaseConnectors) {
                    word
                } else {
                    word.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase() else c.toString() }
                }
            }
            .joinToString(" ")
            .takeIf { it.isNotBlank() }
    }

    fun normalizeGenreList(rawGenres: Collection<String>): List<String> {
        val result = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        rawGenres.forEach { raw ->
            val sanitized = sanitizeGenre(raw) ?: return@forEach
            val dedupKey = cleanSeparatorKey(sanitized)
            if (dedupKey.isNotBlank() && seen.add(dedupKey)) {
                result.add(sanitized)
            }
        }
        return result
    }

    /** Premier genre de la liste qui correspond au catalogue. */
    fun primaryGenre(genres: List<String>): String? = genres.firstNotNullOfOrNull { normalizeGenre(it) }

    /** Étagère correspondant à un genre (catalogue ou brut), ou `null`. */
    fun shelfForGenre(genre: String?): String? {
        val normalized = normalizeGenre(genre) ?: return null
        return genreToShelf[normalized]
    }

    /** Étagère suggérée pour un livre selon ses genres et sa catégorie de média. */
    fun suggestShelf(genres: List<String>, category: BookCategory? = null): String? {
        genres.firstNotNullOfOrNull { shelfForGenre(it) }?.let { return it }
        return if (category == BookCategory.COMIC) GENRE_BD_MANGA else null
    }

    /** Liste des étagères disponibles : étagères par défaut + étagères déjà utilisées (sans doublon). */
    fun availableShelves(existing: Collection<String?>): List<String> {
        val cleaned = existing.mapNotNull { it?.trim()?.takeIf { s -> s.isNotEmpty() } }
        val result = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        (DEFAULT_SHELVES + cleaned.sortedBy { it.lowercase() }).forEach { shelf ->
            if (seen.add(SagaNameNormalizer.normalizeKey(shelf))) result.add(shelf)
        }
        return result
    }

    fun parseGenres(text: String): List<String> =
        text.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    /** Place [genre] en premier dans la liste (genre principal), sans doublon. */
    fun withPrimaryGenre(genres: List<String>, genre: String): List<String> {
        val clean = genre.trim()
        if (clean.isEmpty()) return genres
        val key = SagaNameNormalizer.normalizeKey(clean)
        return listOf(clean) + genres.filterNot { SagaNameNormalizer.normalizeKey(it) == key }
    }

    fun removeGenre(genres: List<String>, genre: String): List<String> {
        val key = SagaNameNormalizer.normalizeKey(genre)
        return genres.filterNot { SagaNameNormalizer.normalizeKey(it) == key }
    }
}

/**
 * Garde-fou empêchant qu'un nom d'éditeur, de collection éditoriale ou de genre générique
 * ne soit utilisé comme nom de saga.
 */
object SeriesNameGuard {

    private val blacklist: Set<String> = setOf(
        "pocket", "pocket jeunesse", "pocket sf", "pocket thriller", "pocket imaginaire",
        "j ai lu", "j ai lu pour elle", "j ai lu romance", "j ai lu imaginaire",
        "hugo", "hugo roman", "hugo poche", "hugo new romance", "hugo publishing", "hugo et cie",
        "le livre de poche", "livre de poche", "le livre de poche jeunesse", "ldp",
        "folio", "folio sf", "folio policier", "folio junior", "folio classique",
        "points", "points seuil", "10 18", "babel", "harlequin", "milady", "milady romance",
        "bragelonne", "gallimard", "gallimard jeunesse", "albin michel", "flammarion",
        "robert laffont", "fleuve editions", "fleuve noir", "michel lafon", "le masque",
        "actes sud", "seuil", "grasset", "fayard", "stock", "plon", "calmann levy",
        "presses de la cite", "editions addictives", "addictives", "bmr", "hachette",
        "hachette romans", "nathan", "casterman", "dargaud", "glenat", "delcourt", "dupuis",
        "kana", "ki oon", "pika", "marabout", "la martiniere", "denoel", "presence du futur",
        "lunes d encre", "l atalante", "mnemos", "chatterley", "black ink", "black moon",
        "bloom", "harper collins", "harpercollins", "harpercollins poche", "city editions",
        "archipel", "l archipel", "archipoche", "bibliotheque rose", "bibliotheque verte",
        "collection r", "j ai lu nouvelles voix", "pocket fantasy", "le cherche midi",
        "editions du rocher", "de saxus", "editions de saxus", "lumen", "akata", "kurokawa",
        "litterature", "litterature francaise", "litterature etrangere", "roman", "romans",
        "roman francais", "fiction", "bestseller", "best seller", "grands romans", "grand format",
        "poche", "edition collector", "collector", "new romance", "dark romance", "romance de noel", "romance",
        "thriller", "policier", "fantasy", "young adult", "jeunesse", "science fiction",
        "imaginaire", "domaine etranger", "domaine francais", "nouvelles voix"
    )

    private val genericPatterns: List<Regex> = listOf(
        Regex("""^collection\b"""),
        Regex("""\beditions?\b"""),
        Regex("""\bpublishing\b"""),
        Regex("""\bpoche$"""),
        Regex("""^(?:la |le |les )?(?:bibliotheque|domaine)\b""")
    )

    /** `true` si [name] ne doit jamais servir de nom de saga (éditeur, collection, genre générique). */
    fun isBlacklisted(name: String?, publisher: String? = null): Boolean {
        val key = SagaNameNormalizer.normalizeKey(name.orEmpty())
        if (key.length < 2) return true
        if (key in blacklist) return true
        if (genericPatterns.any { it.containsMatchIn(key) }) return true
        val pubKey = SagaNameNormalizer.normalizeKey(publisher.orEmpty())
        if (pubKey.length >= 3) {
            if (key == pubKey) return true
            if (pubKey.startsWith("$key ") || key.startsWith("$pubKey ")) return true
        }
        return false
    }

    /** Retourne un nom de saga fiable, ou `null` s'il est vide ou correspond à un éditeur / une collection. */
    fun sanitize(name: String?, publisher: String? = null): String? {
        val clean = name?.let { SagaNameNormalizer.cleanSeriesName(it) }?.takeIf { it.isNotBlank() } ?: return null
        return if (isBlacklisted(clean, publisher)) null else clean
    }
}
