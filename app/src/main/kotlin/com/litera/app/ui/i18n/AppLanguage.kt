package com.litera.app.ui.i18n

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import com.litera.app.R

enum class AppLanguage(
    val bcp47Tag: String,
    val nativeLabel: String?
) {
    SYSTEM("", null),
    FRENCH("fr", "Français"),
    ENGLISH("en", "English"),
    GERMAN("de", "Deutsch"),
    SPANISH("es", "Español"),
    PORTUGUESE("pt", "Português"),
    ITALIAN("it", "Italiano"),
    RUSSIAN("ru", "Русский"),
    CHINESE_SIMPLIFIED("zh-CN", "简体中文"),
    JAPANESE("ja", "日本語"),
    TURKISH("tr", "Türkçe"),
    ARABIC("ar", "العربية");

    @Composable
    fun displayName(): String = nativeLabel ?: stringResource(R.string.language_system)

    companion object {
        fun fromBcp47Tag(tag: String?): AppLanguage {
            val clean = tag?.trim().orEmpty()
            if (clean.isEmpty()) return SYSTEM
            val lower = clean.lowercase().replace('_', '-')
            if (lower.startsWith("zh")) return CHINESE_SIMPLIFIED
            val base = lower.substringBefore('-')
            return entries.firstOrNull { it != SYSTEM && it.bcp47Tag.lowercase() == lower }
                ?: entries.firstOrNull { it != SYSTEM && it.bcp47Tag.lowercase() == base }
                ?: SYSTEM
        }

        fun current(): AppLanguage {
            val locales = AppCompatDelegate.getApplicationLocales()
            if (locales.isEmpty) return SYSTEM
            return fromBcp47Tag(locales[0]?.toLanguageTag())
        }

        fun apply(language: AppLanguage) {
            val target = if (language == SYSTEM) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(language.bcp47Tag)
            }
            AppCompatDelegate.setApplicationLocales(target)
        }
    }
}
