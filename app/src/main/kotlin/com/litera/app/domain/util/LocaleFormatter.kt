package com.litera.app.domain.util

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Currency
import java.util.Locale

object LocaleFormatter {

    fun activeLocale(context: Context? = null): Locale {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        if (!appLocales.isEmpty) {
            appLocales[0]?.let { return it }
        }
        val cfgLocales = context?.resources?.configuration?.locales
        if (cfgLocales != null && !cfgLocales.isEmpty) {
            cfgLocales[0]?.let { return it }
        }
        return Locale.getDefault()
    }

    fun formatCurrency(amount: Double, locale: Locale = activeLocale()): String {
        val nf = NumberFormat.getCurrencyInstance(locale)
        runCatching { nf.currency = Currency.getInstance("EUR") }
        return nf.format(amount)
    }

    fun formatInteger(value: Int, locale: Locale = activeLocale()): String {
        return NumberFormat.getIntegerInstance(locale).format(value)
    }

    fun formatDecimal(value: Double, decimals: Int = 1, locale: Locale = activeLocale()): String {
        val nf = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
        }
        return nf.format(value)
    }

    fun formatDate(
        epochMillis: Long,
        locale: Locale = activeLocale(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val date = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
            .withLocale(locale)
            .format(date)
    }

    fun formatIsoDateMedium(
        isoDate: String,
        locale: Locale = activeLocale()
    ): String {
        return runCatching {
            val date = LocalDate.parse(isoDate)
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale)
                .format(date)
        }.getOrDefault(isoDate)
    }

    fun formatDateTime(
        epochMillis: Long,
        locale: Locale = activeLocale(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zoneId)
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
            .withLocale(locale)
            .format(zdt)
    }

    fun formatMonthShort(yearMonth: YearMonth, locale: Locale = activeLocale()): String {
        return yearMonth.month
            .getDisplayName(TextStyle.SHORT, locale)
            .trimEnd('.')
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    fun formatIsoTimestampLocal(iso: String, locale: Locale = activeLocale()): String? {
        return runCatching {
            val instant = runCatching { Instant.parse(iso) }.getOrElse {
                val cleaned = iso.substringBefore(".").removeSuffix("Z") + "Z"
                Instant.parse(cleaned)
            }
            formatDateTime(instant.toEpochMilli(), locale)
        }.getOrNull()
    }
}

fun Context.localizedContext(): Context {
    val appLocales = AppCompatDelegate.getApplicationLocales()
    val targetLocale = if (!appLocales.isEmpty) appLocales[0] else null
    targetLocale ?: return this
    val config = Configuration(resources.configuration)
    config.setLocale(targetLocale)
    config.setLayoutDirection(targetLocale)
    return createConfigurationContext(config)
}
