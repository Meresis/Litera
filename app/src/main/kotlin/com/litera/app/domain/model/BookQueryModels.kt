package com.litera.app.domain.model

enum class BookSort(val label: String) {
    DATE_ADDED_DESC("Ajout récent"),
    TITLE_ASC("Titre (A-Z)"),
    AUTHOR_ASC("Auteur (A-Z)"),
    YEAR_DESC("Année (récent)"),
    RATING_DESC("Note (meilleure)"),
    PURCHASE_PRICE_DESC("Prix d'achat"),
    RESALE_VALUE_DESC("Valeur de revente")
}

data class BookFilter(
    val query: String = "",
    val bookCategory: BookCategory? = null,
    val mediaType: MediaType? = null,
    val physicalFormat: PhysicalFormat? = null,
    val digitalFormat: DigitalFormat? = null,
    val genre: String? = null,
    val publishedYear: Int? = null,
    val minRating: Float? = null,
    val readingStatus: ReadingStatus? = null,
    val isLentOnly: Boolean = false,
    val seriesName: String? = null,
    val location: String? = null,
    val excludeWishlistByDefault: Boolean = true
) {
    val activeFilterCount: Int
        get() = listOfNotNull(
            bookCategory,
            mediaType,
            physicalFormat,
            digitalFormat,
            genre,
            publishedYear,
            minRating,
            readingStatus,
            if (isLentOnly) true else null,
            seriesName,
            location
        ).size
}

enum class LibraryViewMode {
    GRID,
    LIST
}

enum class ThemeMode(val label: String) {
    SYSTEM("Système"),
    LIGHT("Clair"),
    DARK("Sombre")
}

enum class AppColorTheme(val label: String, val subtitle: String) {
    DEFAULT("Défaut", "Rose poudré & sauge éditorial"),
    NEUTRAL("Neutre", "Ardoise douce & lin minéral"),
    MASCULINE("Bleu Nuit", "Bleu marine, acier & cognac"),
    ANTHRACITE_AMBER("Anthracite", "Charbon anthracite & jaune orangé"),
    PAPER("Papier", "Ivoire, sépia et terre cuite"),
    FOREST("Forêt", "Vert pin, sauge et ocre"),
    OCEAN("Océan", "Bleu profond, lagon et corail"),
    IRIS("Iris", "Violet, lavande et prune")
}

enum class AppFontStyle(val label: String, val subtitle: String) {
    DEFAULT("Défaut", "Playfair Display + Plus Jakarta Sans"),
    MODERN("Moderne", "Plus Jakarta Sans intégrale"),
    CLASSIC("Classique", "Titres Playfair + Corps Serif"),
    STUDIO("Studio", "Titres Monospace + Corps Jakarta")
}
