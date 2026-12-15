package com.litera.app.i18n

import com.litera.app.domain.util.LocaleFormatter
import com.litera.app.ui.i18n.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.time.YearMonth
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class TranslationCompletenessTest {

    private data class StringsResource(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>,
        val arrays: Map<String, List<String>>
    )

    private val expectedQuantities: Map<String, Set<String>> = mapOf(
        "values-en" to setOf("one", "other"),
        "values-de" to setOf("one", "other"),
        "values-tr" to setOf("one", "other"),
        "values-fr" to setOf("one", "many", "other"),
        "values-es" to setOf("one", "many", "other"),
        "values-pt" to setOf("one", "many", "other"),
        "values-it" to setOf("one", "many", "other"),
        "values-ru" to setOf("one", "few", "many", "other"),
        "values-zh-rCN" to setOf("other"),
        "values-ja" to setOf("other"),
        "values-ar" to setOf("zero", "one", "two", "few", "many", "other")
    )

    private val placeholderRegex = Regex("""%\d+\$(?:0?\d+)?[sd]""")

    private fun locateResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory && File(it, "values/strings.xml").isFile }
            ?: error("Could not locate app/src/main/res from working dir ${File(".").absolutePath}")
    }

    private fun parseStringsXml(file: File, includeNonTranslatable: Boolean): StringsResource {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val root = doc.documentElement
        val strings = linkedMapOf<String, String>()
        val plurals = linkedMapOf<String, Map<String, String>>()
        val arrays = linkedMapOf<String, List<String>>()

        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node !is Element) continue
            val name = node.getAttribute("name")
            when (node.tagName) {
                "string" -> {
                    val translatable = node.getAttribute("translatable")
                    if (!includeNonTranslatable && translatable == "false") continue
                    if (translatable == "false") continue
                    strings[name] = node.textContent
                }
                "plurals" -> {
                    val items = linkedMapOf<String, String>()
                    val itemNodes = node.getElementsByTagName("item")
                    for (j in 0 until itemNodes.length) {
                        val itemEl = itemNodes.item(j) as Element
                        items[itemEl.getAttribute("quantity")] = itemEl.textContent
                    }
                    plurals[name] = items
                }
                "string-array" -> {
                    val items = mutableListOf<String>()
                    val itemNodes = node.getElementsByTagName("item")
                    for (j in 0 until itemNodes.length) {
                        items += itemNodes.item(j).textContent
                    }
                    arrays[name] = items
                }
            }
        }
        return StringsResource(strings, plurals, arrays)
    }

    private fun placeholdersOf(value: String): List<String> =
        placeholderRegex.findAll(value).map { it.value }.sorted().toList()

    @Test
    fun `all 11 language resource directories contain zero missing keys plurals arrays or placeholder mismatches`() {
        val resDir = locateResDir()
        val masterFile = File(resDir, "values/strings.xml")
        val master = parseStringsXml(masterFile, includeNonTranslatable = false)

        assertTrue("Expected master strings to be non-empty", master.strings.isNotEmpty())
        assertTrue("Expected master plurals to be non-empty", master.plurals.isNotEmpty())
        assertTrue("Expected changelog arrays in master", master.arrays.containsKey("changelog_v5_9"))

        expectedQuantities.forEach { (dirName, requiredQuantities) ->
            val localeFile = File(resDir, "$dirName/strings.xml")
            assertTrue("Missing $dirName/strings.xml", localeFile.isFile)
            val parsed = parseStringsXml(localeFile, includeNonTranslatable = false)

            val missingStrings = master.strings.keys - parsed.strings.keys
            assertTrue("[$dirName] Missing strings: $missingStrings", missingStrings.isEmpty())

            val extraStrings = parsed.strings.keys - master.strings.keys
            assertTrue("[$dirName] Extra strings: $extraStrings", extraStrings.isEmpty())

            master.strings.forEach { (key, masterVal) ->
                val translated = parsed.strings.getValue(key)
                assertTrue("[$dirName] Blank string for '$key'", translated.isNotBlank())
                assertEquals(
                    "[$dirName] Placeholder mismatch on '$key'",
                    placeholdersOf(masterVal),
                    placeholdersOf(translated)
                )
            }

            val missingPlurals = master.plurals.keys - parsed.plurals.keys
            assertTrue("[$dirName] Missing plurals: $missingPlurals", missingPlurals.isEmpty())

            master.plurals.forEach { (key, masterItems) ->
                val items = parsed.plurals.getValue(key)
                val missingQ = requiredQuantities - items.keys
                assertTrue("[$dirName] Plural '$key' missing CLDR quantities: $missingQ", missingQ.isEmpty())
                val expectedPh = placeholdersOf(masterItems.getValue("other"))
                requiredQuantities.forEach { q ->
                    val valQ = items.getValue(q)
                    assertTrue("[$dirName] Blank plural $key[$q]", valQ.isNotBlank())
                    assertEquals(
                        "[$dirName] Plural placeholder mismatch in $key[$q]",
                        expectedPh,
                        placeholdersOf(valQ)
                    )
                }
            }

            val missingArrays = master.arrays.keys - parsed.arrays.keys
            assertTrue("[$dirName] Missing string-arrays: $missingArrays", missingArrays.isEmpty())

            master.arrays.forEach { (key, masterItems) ->
                val translatedItems = parsed.arrays.getValue(key)
                assertEquals(
                    "[$dirName] Array item count mismatch for '$key'",
                    masterItems.size,
                    translatedItems.size
                )
                translatedItems.forEachIndexed { index, item ->
                    assertTrue("[$dirName] Blank item at $key[$index]", item.isNotBlank())
                }
            }
        }
    }

    @Test
    fun `app language parser maps system and 11 locales cleanly`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromBcp47Tag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromBcp47Tag(""))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromBcp47Tag("fr"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromBcp47Tag("fr-FR"))
        assertEquals(AppLanguage.CHINESE_SIMPLIFIED, AppLanguage.fromBcp47Tag("zh-CN"))
        assertEquals(AppLanguage.CHINESE_SIMPLIFIED, AppLanguage.fromBcp47Tag("zh_Hans_CN"))
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromBcp47Tag("ja-JP"))
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromBcp47Tag("ar-EG"))
        assertEquals(AppLanguage.TURKISH, AppLanguage.fromBcp47Tag("tr"))
        assertEquals(12, AppLanguage.entries.size)
    }

    @Test
    fun `locale formatter formats currencies numbers dates and months per active locale`() {
        val frEur = LocaleFormatter.formatCurrency(19.9, Locale.FRANCE)
        val enEur = LocaleFormatter.formatCurrency(19.9, Locale.US)
        assertTrue("Expected euro sign or EUR in FR currency: $frEur", frEur.contains("€") || frEur.contains("EUR"))
        assertTrue("Expected decimal dot in US EUR currency: $enEur", enEur.contains("19.90"))
        assertTrue("Expected decimal comma in FR EUR currency: $frEur", frEur.contains("19,90"))

        assertEquals("19,9", LocaleFormatter.formatDecimal(19.9, 1, Locale.FRANCE))
        assertEquals("19.9", LocaleFormatter.formatDecimal(19.9, 1, Locale.US))

        val ym = YearMonth.of(2026, 7)
        val frMonth = LocaleFormatter.formatMonthShort(ym, Locale.FRANCE)
        val enMonth = LocaleFormatter.formatMonthShort(ym, Locale.ENGLISH)
        assertFalse(frMonth.isBlank())
        assertEquals("Jul", enMonth)

        val dateFr = LocaleFormatter.formatIsoDateMedium("2026-12-15", Locale.FRANCE)
        val dateEn = LocaleFormatter.formatIsoDateMedium("2026-12-15", Locale.US)
        assertTrue(dateFr.contains("2026"))
        assertTrue(dateEn.contains("2026"))
    }
}
