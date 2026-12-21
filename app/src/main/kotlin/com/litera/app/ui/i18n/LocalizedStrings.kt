package com.litera.app.ui.i18n

import android.content.Context
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.litera.app.R
import com.litera.app.data.remote.kindle.KindlePortal
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.KindleSource
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.ResaleEstimate
import com.litera.app.domain.model.ResaleEstimateSourceKind
import com.litera.app.domain.model.ThemeMode
import com.litera.app.domain.model.VersionChangelogEntry
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.LibraryAnalytics
import com.litera.app.domain.util.LocaleFormatter
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.ui.screens.pal.PalFormatFilter
import com.litera.app.ui.screens.pal.PalLengthFilter
import com.litera.app.ui.screens.pal.PalSortMode
import com.litera.app.ui.screens.pal.PalStatusFilter
import com.litera.app.ui.screens.series.SeriesSortMode
import kotlin.math.floor

@StringRes
fun MediaType.labelRes(): Int = when (this) {
    MediaType.PHYSICAL -> R.string.media_type_physical
    MediaType.DIGITAL -> R.string.media_type_digital
}

@Composable
fun MediaType.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun BookCategory.labelRes(): Int = when (this) {
    BookCategory.BOOK -> R.string.category_book
    BookCategory.COMIC -> R.string.category_comic
    BookCategory.AUDIOBOOK -> R.string.category_audiobook
}

@StringRes
fun BookCategory.shortLabelRes(): Int = when (this) {
    BookCategory.BOOK -> R.string.category_book_short
    BookCategory.COMIC -> R.string.category_comic_short
    BookCategory.AUDIOBOOK -> R.string.category_audiobook_short
}

@Composable
fun BookCategory.localizedLabel(): String = stringResource(labelRes())

@Composable
fun BookCategory.localizedShortLabel(): String = stringResource(shortLabelRes())

@StringRes
fun PhysicalFormat.labelRes(): Int = when (this) {
    PhysicalFormat.POCHE -> R.string.format_poche
    PhysicalFormat.BROCHE -> R.string.format_broche
    PhysicalFormat.RELIE -> R.string.format_relie
    PhysicalFormat.GRAND_FORMAT -> R.string.format_grand_format
    PhysicalFormat.BD_MANGA -> R.string.format_bd_manga
    PhysicalFormat.COLLECTOR -> R.string.format_collector
    PhysicalFormat.AUTRE -> R.string.format_autre
}

@Composable
fun PhysicalFormat.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun BookCondition.labelRes(): Int = when (this) {
    BookCondition.NEW -> R.string.condition_new
    BookCondition.VERY_GOOD -> R.string.condition_very_good
    BookCondition.GOOD -> R.string.condition_good
    BookCondition.FAIR -> R.string.condition_fair
}

@Composable
fun BookCondition.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun DigitalFormat.labelRes(): Int = when (this) {
    DigitalFormat.EPUB -> R.string.digital_epub
    DigitalFormat.KINDLE_AZW -> R.string.digital_kindle
    DigitalFormat.PDF -> R.string.digital_pdf
    DigitalFormat.AUDIOBOOK -> R.string.digital_audiobook
    DigitalFormat.AUTRE -> R.string.digital_other
}

@Composable
fun DigitalFormat.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun ReadingStatus.labelRes(): Int = when (this) {
    ReadingStatus.TO_READ -> R.string.status_to_read
    ReadingStatus.READING -> R.string.status_reading
    ReadingStatus.READ -> R.string.status_read
    ReadingStatus.ABANDONED -> R.string.status_abandoned
    ReadingStatus.WISHLIST -> R.string.status_wishlist
}

@StringRes
fun ReadingStatus.badgeLabelRes(): Int = when (this) {
    ReadingStatus.TO_READ -> R.string.status_to_read_short
    ReadingStatus.READING -> R.string.status_reading
    ReadingStatus.READ -> R.string.status_read
    ReadingStatus.ABANDONED -> R.string.status_abandoned
    ReadingStatus.WISHLIST -> R.string.status_wishlist
}

@Composable
fun ReadingStatus.localizedLabel(): String = stringResource(labelRes())

@Composable
fun ReadingStatus.localizedBadgeLabel(): String = stringResource(badgeLabelRes())

@StringRes
fun PurchaseType.labelRes(): Int = when (this) {
    PurchaseType.NEW -> R.string.purchase_new
    PurchaseType.USED -> R.string.purchase_used
    PurchaseType.GIFT -> R.string.purchase_gift
    PurchaseType.BORROWED -> R.string.purchase_borrowed
}

@Composable
fun PurchaseType.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun BookSort.labelRes(): Int = when (this) {
    BookSort.DATE_ADDED_DESC -> R.string.sort_date_added_desc
    BookSort.TITLE_ASC -> R.string.sort_title_asc
    BookSort.AUTHOR_ASC -> R.string.sort_author_asc
    BookSort.YEAR_DESC -> R.string.sort_year_desc
    BookSort.RATING_DESC -> R.string.sort_rating_desc
    BookSort.PURCHASE_PRICE_DESC -> R.string.sort_purchase_price_desc
    BookSort.RESALE_VALUE_DESC -> R.string.sort_resale_value_desc
}

@Composable
fun BookSort.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun PalSortMode.labelRes(): Int = when (this) {
    PalSortMode.MANUAL_PRIORITY -> R.string.pal_sort_manual_priority
    PalSortMode.DATE_ADDED -> R.string.sort_date_added_desc
    PalSortMode.TITLE_ASC -> R.string.sort_title_asc
    PalSortMode.AUTHOR_ASC -> R.string.sort_author_asc
    PalSortMode.YEAR_DESC -> R.string.sort_year_desc
    PalSortMode.RATING_DESC -> R.string.sort_rating_desc
    PalSortMode.PURCHASE_PRICE_DESC -> R.string.sort_purchase_price_desc
    PalSortMode.RESALE_VALUE_DESC -> R.string.sort_resale_value_desc
    PalSortMode.PAGE_COUNT -> R.string.pal_sort_page_count
    PalSortMode.GENRE -> R.string.pal_sort_genre
    PalSortMode.SUPPORT -> R.string.pal_sort_support
}

@Composable
fun PalSortMode.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun PalStatusFilter.labelRes(): Int = when (this) {
    PalStatusFilter.DEFAULT -> R.string.pal_filter_status_default
    PalStatusFilter.AVAILABLE_ONLY -> R.string.pal_filter_status_available
    PalStatusFilter.INCLUDE_READING -> R.string.pal_filter_status_include_reading
    PalStatusFilter.READING_ONLY -> R.string.pal_filter_status_reading_only
    PalStatusFilter.LENT_ONLY -> R.string.pal_filter_status_lent_only
}

@Composable
fun PalStatusFilter.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun PalFormatFilter.labelRes(): Int = when (this) {
    PalFormatFilter.ALL -> R.string.pal_filter_format_all
    PalFormatFilter.PHYSICAL -> R.string.pal_filter_format_physical
    PalFormatFilter.EPUB -> R.string.pal_filter_format_epub
    PalFormatFilter.AUDIO -> R.string.pal_filter_format_audio
}

@Composable
fun PalFormatFilter.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun PalLengthFilter.labelRes(): Int = when (this) {
    PalLengthFilter.ALL -> R.string.pal_filter_length_all
    PalLengthFilter.SHORT -> R.string.pal_filter_length_short
    PalLengthFilter.MEDIUM -> R.string.pal_filter_length_medium
    PalLengthFilter.LONG -> R.string.pal_filter_length_long
}

@StringRes
fun PalLengthFilter.detailRes(): Int = when (this) {
    PalLengthFilter.ALL -> R.string.pal_filter_length_all_detail
    PalLengthFilter.SHORT -> R.string.pal_filter_length_short_detail
    PalLengthFilter.MEDIUM -> R.string.pal_filter_length_medium_detail
    PalLengthFilter.LONG -> R.string.pal_filter_length_long_detail
}

@Composable
fun PalLengthFilter.localizedLabel(): String = stringResource(labelRes())

@Composable
fun PalLengthFilter.localizedDetail(): String = stringResource(detailRes())

@StringRes
fun SeriesSortMode.labelRes(): Int = when (this) {
    SeriesSortMode.NAME_ASC -> R.string.series_sort_name_asc
    SeriesSortMode.NAME_DESC -> R.string.series_sort_name_desc
    SeriesSortMode.DATE_ADDED_DESC -> R.string.sort_date_added_desc
    SeriesSortMode.BOOK_COUNT_DESC -> R.string.series_sort_book_count
    SeriesSortMode.AUTHOR_ASC -> R.string.sort_author_asc
    SeriesSortMode.YEAR_DESC -> R.string.sort_year_desc
    SeriesSortMode.RATING_DESC -> R.string.sort_rating_desc
    SeriesSortMode.PURCHASE_PRICE_DESC -> R.string.sort_purchase_price_desc
    SeriesSortMode.RESALE_VALUE_DESC -> R.string.sort_resale_value_desc
    SeriesSortMode.READ_PROGRESS_DESC -> R.string.series_sort_progress
}

@Composable
fun SeriesSortMode.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_mode_system
    ThemeMode.LIGHT -> R.string.theme_mode_light
    ThemeMode.DARK -> R.string.theme_mode_dark
}

@Composable
fun ThemeMode.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun AppColorTheme.labelRes(): Int = when (this) {
    AppColorTheme.DEFAULT -> R.string.color_theme_default
    AppColorTheme.NEUTRAL -> R.string.color_theme_neutral
    AppColorTheme.MASCULINE -> R.string.color_theme_masculine
    AppColorTheme.ANTHRACITE_AMBER -> R.string.color_theme_anthracite
    AppColorTheme.PAPER -> R.string.color_theme_paper
    AppColorTheme.FOREST -> R.string.color_theme_forest
    AppColorTheme.OCEAN -> R.string.color_theme_ocean
    AppColorTheme.IRIS -> R.string.color_theme_iris
}

@StringRes
fun AppColorTheme.subtitleRes(): Int = when (this) {
    AppColorTheme.DEFAULT -> R.string.color_theme_default_sub
    AppColorTheme.NEUTRAL -> R.string.color_theme_neutral_sub
    AppColorTheme.MASCULINE -> R.string.color_theme_masculine_sub
    AppColorTheme.ANTHRACITE_AMBER -> R.string.color_theme_anthracite_sub
    AppColorTheme.PAPER -> R.string.color_theme_paper_sub
    AppColorTheme.FOREST -> R.string.color_theme_forest_sub
    AppColorTheme.OCEAN -> R.string.color_theme_ocean_sub
    AppColorTheme.IRIS -> R.string.color_theme_iris_sub
}

@Composable
fun AppColorTheme.localizedLabel(): String = stringResource(labelRes())

@Composable
fun AppColorTheme.localizedSubtitle(): String = stringResource(subtitleRes())

@StringRes
fun AppFontStyle.labelRes(): Int = when (this) {
    AppFontStyle.DEFAULT -> R.string.font_style_default
    AppFontStyle.MODERN -> R.string.font_style_modern
    AppFontStyle.CLASSIC -> R.string.font_style_classic
    AppFontStyle.STUDIO -> R.string.font_style_studio
}

@StringRes
fun AppFontStyle.subtitleRes(): Int = when (this) {
    AppFontStyle.DEFAULT -> R.string.font_style_default_sub
    AppFontStyle.MODERN -> R.string.font_style_modern_sub
    AppFontStyle.CLASSIC -> R.string.font_style_classic_sub
    AppFontStyle.STUDIO -> R.string.font_style_studio_sub
}

@Composable
fun AppFontStyle.localizedLabel(): String = stringResource(labelRes())

@Composable
fun AppFontStyle.localizedSubtitle(): String = stringResource(subtitleRes())

@StringRes
fun KindlePortal.labelRes(): Int = when (this) {
    KindlePortal.KINDLE_CLOUD -> R.string.kindle_portal_cloud
    KindlePortal.AMAZON_PDOCS -> R.string.kindle_portal_amazon_content
}

@Composable
fun KindlePortal.localizedLabel(): String = stringResource(labelRes())

@StringRes
fun KindleSource.badgeRes(): Int = when (this) {
    KindleSource.KINDLE_STORE -> R.string.kindle_badge_store
    KindleSource.KINDLE_PDOC -> R.string.kindle_badge_cloud
}

@Composable
fun KindleSource.localizedBadgeLabel(): String = stringResource(badgeRes())

private val canonicalGenreRes: Map<String, Int> = mapOf(
    GenreShelfCatalog.GENRE_ROMANCE to R.string.genre_romance,
    GenreShelfCatalog.GENRE_DARK_ROMANCE to R.string.genre_dark_romance,
    GenreShelfCatalog.GENRE_NEW_ROMANCE to R.string.genre_new_romance,
    GenreShelfCatalog.GENRE_ROMANCE_NOEL to R.string.genre_romance_noel,
    GenreShelfCatalog.GENRE_ROMANTASY to R.string.genre_romantasy,
    GenreShelfCatalog.GENRE_FANTASY to R.string.genre_fantasy,
    GenreShelfCatalog.GENRE_FANTASTIQUE to R.string.genre_fantastique,
    GenreShelfCatalog.GENRE_SF to R.string.genre_sf,
    GenreShelfCatalog.GENRE_THRILLER to R.string.genre_thriller,
    GenreShelfCatalog.GENRE_CONTEMPORAIN to R.string.genre_contemporain,
    GenreShelfCatalog.GENRE_HISTORIQUE to R.string.genre_historique,
    GenreShelfCatalog.GENRE_YOUNG_ADULT to R.string.genre_ya,
    GenreShelfCatalog.GENRE_BIOGRAPHIE to R.string.genre_biographie,
    GenreShelfCatalog.GENRE_DEV_PERSO to R.string.genre_dev_perso,
    GenreShelfCatalog.GENRE_BD_MANGA to R.string.genre_bd_manga,
    GenreShelfCatalog.GENRE_JEUNESSE to R.string.genre_jeunesse,
    GenreShelfCatalog.GENRE_CLASSIQUE to R.string.genre_classique,
    GenreShelfCatalog.GENRE_AUTRE to R.string.genre_autre,
    LibraryAnalytics.UNCLASSIFIED_GENRE_LABEL to R.string.genre_unclassified
)

private val canonicalShelfRes: Map<String, Int> = canonicalGenreRes + mapOf(
    GenreShelfCatalog.SHELF_FANTASY_ROMANTASY to R.string.shelf_fantasy_romantasy,
    GenreShelfCatalog.SHELF_CLASSIQUES to R.string.shelf_classiques,
    GenreShelfCatalog.SHELF_DIVERS to R.string.shelf_divers,
    LibraryAnalytics.UNASSIGNED_SHELF_LABEL to R.string.shelf_unassigned
)

@Composable
fun localizedGenre(raw: String): String {
    val exactRes = canonicalGenreRes[raw] ?: canonicalGenreRes.entries.firstOrNull {
        SagaNameNormalizer.normalizeKey(it.key) == SagaNameNormalizer.normalizeKey(raw)
    }?.value
    return if (exactRes != null) stringResource(exactRes) else raw
}

@Composable
fun localizedShelf(raw: String): String {
    val exactRes = canonicalShelfRes[raw] ?: canonicalShelfRes.entries.firstOrNull {
        SagaNameNormalizer.normalizeKey(it.key) == SagaNameNormalizer.normalizeKey(raw)
    }?.value
    return if (exactRes != null) stringResource(exactRes) else raw
}

@Composable
fun localizedStatFormat(raw: String): String = when (raw) {
    "Audio" -> stringResource(R.string.category_audiobook_short)
    "EPUB" -> stringResource(R.string.digital_epub)
    "Papier" -> stringResource(R.string.format_paper)
    else -> raw
}

@Composable
fun localizedStatSource(raw: String): String = when (raw) {
    "Ajout manuel" -> stringResource(R.string.stats_source_manual)
    else -> raw
}

@Composable
fun localizedStatMediaCategory(raw: String): String = when (raw) {
    "Romans" -> stringResource(R.string.category_book_short)
    "BD / Manga" -> stringResource(R.string.format_bd_manga)
    "Livres audio" -> stringResource(R.string.library_type_audiobooks)
    else -> raw
}

@Composable
fun Book.localizedDisplayFormat(): String = when {
    category == BookCategory.AUDIOBOOK ->
        audioSource?.takeIf { it.isNotBlank() } ?: DigitalFormat.AUDIOBOOK.localizedLabel()
    category == BookCategory.COMIC && mediaType == MediaType.PHYSICAL ->
        physicalFormat?.localizedLabel() ?: PhysicalFormat.BD_MANGA.localizedLabel()
    mediaType == MediaType.PHYSICAL ->
        physicalFormat?.localizedLabel() ?: PhysicalFormat.BROCHE.localizedLabel()
    else ->
        digitalFormat?.localizedLabel() ?: DigitalFormat.EPUB.localizedLabel()
}

@Composable
fun Book.localizedCardFormatBadge(): String = when {
    category == BookCategory.AUDIOBOOK -> stringResource(R.string.category_audiobook_short)
    mediaType == MediaType.DIGITAL -> stringResource(R.string.digital_epub)
    else -> physicalFormat?.localizedLabel() ?: stringResource(R.string.format_paper)
}

@Composable
fun localizedDuration(minutes: Int?): String? {
    val total = minutes?.takeIf { it > 0 } ?: return null
    val hours = total / 60
    val mins = total % 60
    return when {
        hours > 0 && mins > 0 -> stringResource(R.string.label_duration_hours_mins, hours, mins)
        hours > 0 -> stringResource(R.string.label_duration_hours_only, hours)
        else -> stringResource(R.string.label_duration_mins_only, mins)
    }
}

@Composable
fun Book.localizedDuration(): String? = localizedDuration(durationMinutes)

@Composable
fun Book.localizedRemainingDuration(): String? {
    val total = durationMinutes?.takeIf { it > 0 } ?: return null
    val pct = clampedProgressPercent ?: return null
    val remaining = kotlin.math.round((total * (100f - pct)) / 100f).toInt().coerceAtLeast(0)
    return localizedDuration(remaining)
}

@Composable
fun localizedVolumeLabel(volume: Double?): String? {
    val v = volume ?: return null
    return if (floor(v) == v) {
        stringResource(R.string.label_volume_int, v.toInt())
    } else {
        stringResource(R.string.label_volume_str, v.toString())
    }
}

@Composable
fun ResaleEstimate.localizedSourceDescription(): String = when (sourceKind) {
    ResaleEstimateSourceKind.DIGITAL_NOT_RESALABLE -> stringResource(R.string.detail_digital_not_resalable)
    ResaleEstimateSourceKind.NO_LISTINGS -> stringResource(R.string.detail_resale_no_listings)
    ResaleEstimateSourceKind.LISTING_MEDIAN -> pluralStringResource(R.plurals.resale_listings_median, sampleCount, sampleCount)
    ResaleEstimateSourceKind.MARKET_DISCOUNT -> {
        val pct = conditionDiscountPercent ?: 45
        stringResource(R.string.detail_resale_market_discount, pct)
    }
}

@Composable
fun localizedRetailPriceWarning(info: RetailPriceDefaults.RetailPriceWarningInfo): String {
    val formatName = when (info.formatKey) {
        "AUDIOBOOK" -> stringResource(R.string.category_audiobook)
        "KINDLE" -> stringResource(R.string.digital_kindle)
        "COMIC" -> stringResource(R.string.format_bd_manga)
        "BOOK" -> stringResource(R.string.add_media_novel_title)
        else -> info.physicalFormat?.localizedLabel() ?: stringResource(R.string.add_media_novel_title)
    }
    val locale = LocaleFormatter.activeLocale(LocalContext.current)
    return stringResource(
        R.string.edit_retail_warning,
        formatName,
        LocaleFormatter.formatCurrency(info.minPrice, locale),
        LocaleFormatter.formatCurrency(info.maxPrice, locale),
        LocaleFormatter.formatCurrency(info.refPrice, locale)
    )
}

fun formatFileSizeLocalized(bytes: Long, context: Context, emptyAsUnknown: Boolean = false): String {
    if (bytes <= 0L) {
        return if (emptyAsUnknown) context.getString(R.string.unit_unknown_size) else ""
    }
    val locale = LocaleFormatter.activeLocale(context)
    if (bytes < 1024L) {
        return context.getString(R.string.unit_bytes, bytes.toInt())
    }
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return context.getString(R.string.unit_kb, LocaleFormatter.formatDecimal(kb, 1, locale))
    }
    val mb = kb / 1024.0
    return context.getString(R.string.unit_mb, LocaleFormatter.formatDecimal(mb, 1, locale))
}

private data class ChangelogVersionDef(
    val version: String,
    val date: String,
    @ArrayRes val changesRes: Int
)

private val changelogDefinitions = listOf(
    ChangelogVersionDef("v6.0", "2026-12-21", R.array.changelog_v6_0),
    ChangelogVersionDef("v5.15", "2026-12-18", R.array.changelog_v5_15),
    ChangelogVersionDef("v5.14", "2026-12-18", R.array.changelog_v5_14),
    ChangelogVersionDef("v5.13", "2026-12-17", R.array.changelog_v5_13),
    ChangelogVersionDef("v5.12", "2026-12-17", R.array.changelog_v5_12),
    ChangelogVersionDef("v5.11", "2026-12-17", R.array.changelog_v5_11),
    ChangelogVersionDef("v5.10", "2026-12-17", R.array.changelog_v5_10),
    ChangelogVersionDef("v5.9", "2026-12-15", R.array.changelog_v5_9),
    ChangelogVersionDef("v5.8", "2026-12-15", R.array.changelog_v5_8),
    ChangelogVersionDef("v5.7", "2026-12-15", R.array.changelog_v5_7),
    ChangelogVersionDef("v5.6", "2026-12-14", R.array.changelog_v5_6),
    ChangelogVersionDef("v5.5", "2026-12-14", R.array.changelog_v5_5),
    ChangelogVersionDef("v5.4", "2026-12-14", R.array.changelog_v5_4),
    ChangelogVersionDef("v5.3", "2026-12-14", R.array.changelog_v5_3),
    ChangelogVersionDef("v5.2", "2026-12-14", R.array.changelog_v5_2),
    ChangelogVersionDef("v5.1", "2026-12-14", R.array.changelog_v5_1),
    ChangelogVersionDef("v5.0", "2026-12-14", R.array.changelog_v5_0),
    ChangelogVersionDef("v4.18", "2026-12-14", R.array.changelog_v4_18),
    ChangelogVersionDef("v4.17", "2026-12-09", R.array.changelog_v4_17),
    ChangelogVersionDef("v4.16", "2026-12-09", R.array.changelog_v4_16),
    ChangelogVersionDef("v4.15", "2026-12-09", R.array.changelog_v4_15),
    ChangelogVersionDef("v4.14", "2026-12-09", R.array.changelog_v4_14),
    ChangelogVersionDef("v4.13", "2026-12-09", R.array.changelog_v4_13),
    ChangelogVersionDef("v4.12", "2026-12-09", R.array.changelog_v4_12),
    ChangelogVersionDef("v4.11", "2026-12-07", R.array.changelog_v4_11),
    ChangelogVersionDef("v4.10", "2026-12-07", R.array.changelog_v4_10),
    ChangelogVersionDef("v4.9", "2026-12-07", R.array.changelog_v4_9),
    ChangelogVersionDef("v4.8", "2026-12-07", R.array.changelog_v4_8),
    ChangelogVersionDef("v4.7", "2026-12-07", R.array.changelog_v4_7),
    ChangelogVersionDef("v4.6", "2026-12-06", R.array.changelog_v4_6),
    ChangelogVersionDef("v4.5", "2026-12-06", R.array.changelog_v4_5),
    ChangelogVersionDef("v4.4", "2026-12-06", R.array.changelog_v4_4),
    ChangelogVersionDef("v4.3", "2026-12-06", R.array.changelog_v4_3),
    ChangelogVersionDef("v4.2", "2026-12-06", R.array.changelog_v4_2),
    ChangelogVersionDef("v4.1", "2026-12-01", R.array.changelog_v4_1),
    ChangelogVersionDef("v4.0", "2026-11-29", R.array.changelog_v4_0),
    ChangelogVersionDef("v3.8", "2026-11-29", R.array.changelog_v3_8),
    ChangelogVersionDef("v3.7", "2026-11-29", R.array.changelog_v3_7),
    ChangelogVersionDef("v3.6", "2026-11-29", R.array.changelog_v3_6),
    ChangelogVersionDef("v3.5", "2026-11-28", R.array.changelog_v3_5),
    ChangelogVersionDef("v3.4", "2026-11-28", R.array.changelog_v3_4),
    ChangelogVersionDef("v3.3", "2026-11-28", R.array.changelog_v3_3),
    ChangelogVersionDef("v3.2", "2026-11-28", R.array.changelog_v3_2),
    ChangelogVersionDef("v3.1", "2026-11-28", R.array.changelog_v3_1),
    ChangelogVersionDef("v3.0", "2026-11-28", R.array.changelog_v3_0),
    ChangelogVersionDef("v2.0", "2026-11-28", R.array.changelog_v2_0),
    ChangelogVersionDef("v1.0", "2026-11-28", R.array.changelog_v1_0)
)

@Composable
fun localizedChangelogEntries(): List<VersionChangelogEntry> {
    val locale = LocaleFormatter.activeLocale(LocalContext.current)
    return changelogDefinitions.map { def ->
        VersionChangelogEntry(
            version = def.version,
            date = LocaleFormatter.formatIsoDateMedium(def.date, locale),
            changes = stringArrayResource(def.changesRes).toList()
        )
    }
}
