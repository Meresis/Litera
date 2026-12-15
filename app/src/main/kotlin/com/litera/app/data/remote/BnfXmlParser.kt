package com.litera.app.data.remote

import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.util.DescriptionSanitizer
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.MediaCategoryClassifier
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.SeriesNameGuard
import com.litera.app.domain.util.TitleSubtitleNormalizer
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

object BnfXmlParser {

    fun parseUnimarc(
        xml: String,
        queriedIsbn: String? = null,
        sourceName: String = "BnF"
    ): MetadataSearchCandidate? {
        return parseUnimarcList(xml, queriedIsbn, sourceName, maxItems = 1).firstOrNull()
    }

    fun parseUnimarcList(
        xml: String,
        queriedIsbn: String? = null,
        sourceName: String = "BnF",
        maxItems: Int = 5
    ): List<MetadataSearchCandidate> {
        if (xml.isBlank()) return emptyList()
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(xml)))

            val records = doc.getElementsByTagNameNS("*", "record")
            val recordElems = mutableListOf<Element>()
            for (i in 0 until records.length) {
                val candidate = records.item(i) as? Element ?: continue
                if (candidate.getElementsByTagNameNS("*", "datafield").length > 0) {
                    recordElems.add(candidate)
                    if (recordElems.size >= maxItems) break
                }
            }
            if (recordElems.isEmpty()) {
                val recordData = doc.getElementsByTagNameNS("*", "recordData")
                for (i in 0 until recordData.length) {
                    val elem = recordData.item(i) as? Element ?: continue
                    recordElems.add(elem)
                    if (recordElems.size >= maxItems) break
                }
            }
            val singleXmlArk = if (recordElems.size == 1 && sourceName == "BnF") extractArkFromXml(xml) else null
            recordElems.mapNotNull { recordElem ->
                parseSingleUnimarcRecord(recordElem, queriedIsbn, sourceName, singleXmlArk)
            }
        }.getOrDefault(emptyList())
    }

    private fun parseSingleUnimarcRecord(
        recordElem: Element,
        queriedIsbn: String?,
        sourceName: String,
        fallbackArk: String?
    ): MetadataSearchCandidate? {

            val f200a = extractUnimarcSubfields(recordElem, "200", "a").firstOrNull()?.trim().orEmpty()
            if (f200a.isEmpty()) return null
            val f200e = extractUnimarcSubfields(recordElem, "200", "e").firstOrNull()?.trim()
                ?.takeIf { it.isNotEmpty() }
            val f200i = extractUnimarcSubfields(recordElem, "200", "i").firstOrNull()?.trim()
                ?.takeIf { it.isNotEmpty() }
            val f200h = extractUnimarcSubfields(recordElem, "200", "h").firstOrNull()?.trim()
                ?.takeIf { it.isNotEmpty() }
            val rawSubtitleCandidate = f200e ?: listOfNotNull(f200h, f200i).joinToString(" - ").takeIf { it.isNotEmpty() }
            val normalizedTitlePair = TitleSubtitleNormalizer.normalize(f200a, rawSubtitleCandidate)
            val rawTitle = normalizedTitlePair.title
            val subtitle = normalizedTitlePair.subtitle

            val contributorFields = extractDatafields(recordElem, "700") +
                extractDatafields(recordElem, "701") +
                extractDatafields(recordElem, "702")

            val authorsFrom70x = mutableListOf<String>()
            val illustrators = mutableListOf<String>()
            val colorists = mutableListOf<String>()
            val narrators = mutableListOf<String>()

            for (df in contributorFields) {
                val a = extractSubfield(df, "a")?.trim().orEmpty()
                val b = extractSubfield(df, "b")?.trim().orEmpty()
                val name = when {
                    b.isNotEmpty() && a.isNotEmpty() -> "$b $a"
                    a.isNotEmpty() -> cleanBnfAuthor(a)
                    else -> ""
                }.trim()
                if (name.isEmpty()) continue
                val roleCode = extractSubfield(df, "4")?.trim()?.lowercase().orEmpty()
                when (roleCode) {
                    "440", "ill" -> illustrators.add(name)
                    "212", "col" -> colorists.add(name)
                    "590", "600", "723", "nrt" -> narrators.add(name)
                    "070", "" -> authorsFrom70x.add(name)
                    else -> {
                        if (authorsFrom70x.isEmpty()) authorsFrom70x.add(name)
                    }
                }
            }

            val authors = if (authorsFrom70x.isNotEmpty()) {
                authorsFrom70x.distinct()
            } else {
                extractUnimarcSubfields(recordElem, "200", "f")
                    .map { it.substringBefore(";").trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
            }

            val publisher = (extractUnimarcSubfields(recordElem, "214", "c") +
                extractUnimarcSubfields(recordElem, "210", "c"))
                .firstOrNull { it.isNotBlank() }
                ?.trim()

            val yearFrom21x = (extractUnimarcSubfields(recordElem, "214", "d") +
                extractUnimarcSubfields(recordElem, "210", "d"))
                .firstNotNullOfOrNull { extractYear(it) }
            val yearFrom100 = extractUnimarcSubfields(recordElem, "100", "a")
                .firstOrNull()
                ?.takeIf { it.length >= 13 }
                ?.substring(9, 13)
                ?.let { extractYear(it) }
            val year = yearFrom21x ?: yearFrom100

            val f215a = extractUnimarcSubfields(recordElem, "215", "a")
            val f215d = extractUnimarcSubfields(recordElem, "215", "d")
            val f010b = extractUnimarcSubfields(recordElem, "010", "b")
            val pageCount = f215a.firstNotNullOfOrNull { extractPageCount(it) }

            val f330a = extractUnimarcSubfields(recordElem, "330", "a")
            val cleanDescription = f330a
                .mapNotNull { DescriptionSanitizer.sanitizeOrNull(it) }
                .distinct()
                .joinToString("\n\n")
                .takeIf { it.isNotBlank() }

            val detectedFormat = detectPhysicalFormat(
                f010b + f215d + f215a + listOf(rawTitle, cleanDescription.orEmpty())
            )

            val publisherPrice = extractUnimarcSubfields(recordElem, "010", "d")
                .firstNotNullOfOrNull { parseEuroPrice(it) }

            val rawLang = extractUnimarcSubfields(recordElem, "101", "a").firstOrNull()?.trim()?.lowercase()
            val language = when (rawLang) {
                "fre", "fra" -> "fr"
                "eng" -> "en"
                "spa" -> "es"
                "ger", "deu" -> "de"
                "ita" -> "it"
                null, "" -> "fr"
                else -> rawLang.take(2)
            }

            val genres = (extractUnimarcSubfields(recordElem, "606", "a") +
                extractUnimarcSubfields(recordElem, "608", "a"))
                .map { it.trim() }
                .filter { it.isNotBlank() && it.length <= 40 }
                .distinct()
                .take(5)

            val rawSeries461 = extractUnimarcSubfields(recordElem, "461", "t").firstOrNull()?.trim()
            val rawSeriesVolStr = extractUnimarcSubfields(recordElem, "461", "v").firstOrNull()
            val titleSeriesHint = SagaNameNormalizer.extractSeriesFromTitle(rawTitle, subtitle)
            val seriesName = SeriesNameGuard.sanitize(rawSeries461, publisher)
                ?: SeriesNameGuard.sanitize(titleSeriesHint?.seriesName, publisher)
            val seriesVolume = if (seriesName != null) {
                rawSeriesVolStr
                    ?.let { Regex("""(\d+(?:[.,]\d+)?)""").find(it)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() }
                    ?: titleSeriesHint?.volumeNumber
            } else {
                null
            }

            val cleanQueried = queriedIsbn?.let { IsbnUtils.sanitize(it) }
            val f010a = extractUnimarcSubfields(recordElem, "010", "a").map { IsbnUtils.sanitize(it) }
            val f073a = extractUnimarcSubfields(recordElem, "073", "a").map { IsbnUtils.sanitize(it) }
            val allIsbns = (listOfNotNull(cleanQueried) + f010a + f073a).distinct()
            val isbn13 = cleanQueried?.takeIf { it.length == 13 }
                ?: allIsbns.firstOrNull { IsbnUtils.isValidIsbn13(it) }
            val isbn10 = cleanQueried?.takeIf { it.length == 10 }
                ?: allIsbns.firstOrNull { IsbnUtils.isValidIsbn10(it) }

            val srwWrapper = (recordElem.parentNode?.parentNode as? Element) ?: recordElem
            val ark = if (sourceName == "BnF") {
                extractArkIdentifier(srwWrapper)
                    ?: extractUnimarcSubfields(recordElem, "003", "a").firstOrNull { it.contains("ark:/12148/") }
                    ?: fallbackArk
            } else {
                null
            }
            val illustratorStr = illustrators.distinct().joinToString(", ").takeIf { it.isNotBlank() }
            val coloristStr = colorists.distinct().joinToString(", ").takeIf { it.isNotBlank() }
            val narratorStr = narrators.distinct().joinToString(", ").takeIf { it.isNotBlank() }
            val classifiedCategory = MediaCategoryClassifier.classify(
                title = rawTitle,
                subtitle = subtitle,
                publisher = publisher,
                genres = genres,
                physicalFormat = detectedFormat,
                illustrator = illustratorStr,
                colorist = coloristStr,
                narrator = narratorStr,
                rawFormatHint = (f010b + f215d + f215a).joinToString(" ")
            )

            return MetadataSearchCandidate(
                source = sourceName,
                isbn13 = isbn13,
                isbn10 = isbn10,
                title = rawTitle,
                subtitle = subtitle,
                authors = authors,
                publisher = publisher,
                publishedYear = year,
                pageCount = pageCount,
                language = language,
                description = cleanDescription,
                coverUrl = ark?.let { buildBnfCoverUrl(it) },
                bnfArk = ark,
                genres = genres,
                publisherPrice = publisherPrice,
                mediaType = if (classifiedCategory == BookCategory.AUDIOBOOK) MediaType.DIGITAL else null,
                physicalFormat = if (classifiedCategory == BookCategory.COMIC && detectedFormat == null) PhysicalFormat.BD_MANGA else detectedFormat,
                digitalFormat = if (classifiedCategory == BookCategory.AUDIOBOOK) DigitalFormat.AUDIOBOOK else null,
                seriesName = seriesName,
                seriesVolume = seriesVolume,
                bookCategory = classifiedCategory,
                illustrator = illustratorStr,
                colorist = coloristStr,
                narrator = narratorStr
            )
    }

    fun parseDublinCore(xml: String, queriedIsbn: String? = null): MetadataSearchCandidate? {
        if (xml.isBlank()) return null
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(xml)))
            val records = doc.getElementsByTagNameNS("*", "recordData")
            if (records.length == 0) return null

            val recordElem = records.item(0) as? Element ?: return null
            val titles = extractTagValues(recordElem, "title")
            val rawTitle = titles.firstOrNull()?.trim().orEmpty()
            if (rawTitle.isEmpty()) return null

            val titleParts = rawTitle.split(":", limit = 2)
            val mainTitle = titleParts[0].trim()
            val subtitle = titleParts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

            val authors = extractTagValues(recordElem, "creator")
                .map { cleanBnfAuthor(it) }
                .filter { it.isNotBlank() }
                .distinct()

            val publishers = extractTagValues(recordElem, "publisher")
                .map { it.substringAfter(":").trim().ifBlank { it.trim() } }
                .filter { it.isNotBlank() }

            val dates = extractTagValues(recordElem, "date")
            val year = dates.firstNotNullOfOrNull { extractYear(it) }

            // Filtrage strict des notes techniques ("code à barres commercial", dépôt légal, etc.)
            val cleanDcDescriptions = extractTagValues(recordElem, "description")
                .mapNotNull { DescriptionSanitizer.sanitizeOrNull(it) }
            val unimarc330a = extractUnimarcField330a(recordElem)
                .mapNotNull { DescriptionSanitizer.sanitizeOrNull(it) }
            val cleanDescription = (unimarc330a + cleanDcDescriptions)
                .distinct()
                .joinToString("\n\n")
                .takeIf { it.isNotBlank() }

            val formats = extractTagValues(recordElem, "format")
            val pageCount = formats.firstNotNullOfOrNull { extractPageCount(it) }
            val detectedFormat = detectPhysicalFormat(formats + titles + cleanDescription.orEmpty())

            val subjects = extractTagValues(recordElem, "subject")
                .flatMap { it.split("--", ";", ",") }
                .map { it.trim() }
                .filter { it.isNotBlank() && it.length <= 40 }
                .distinct()
                .take(5)

            val languages = extractTagValues(recordElem, "language")
            val language = languages.firstOrNull()?.trim()?.take(3)

            val recordWrapper = recordElem.parentNode as? Element
            val ark = extractArkIdentifier(recordWrapper ?: recordElem)

            MetadataSearchCandidate(
                source = "BnF",
                isbn13 = queriedIsbn?.takeIf { it.length == 13 },
                isbn10 = queriedIsbn?.takeIf { it.length == 10 },
                title = mainTitle,
                subtitle = subtitle,
                authors = authors,
                publisher = publishers.firstOrNull(),
                publishedYear = year,
                pageCount = pageCount,
                language = language ?: "fr",
                description = cleanDescription,
                coverUrl = ark?.let { buildBnfCoverUrl(it) },
                bnfArk = ark,
                genres = subjects,
                physicalFormat = detectedFormat
            )
        }.getOrNull()
    }

    fun extractArkFromXml(xml: String): String? {
        return Regex("""(ark:/12148/[a-zA-Z0-9]+)""").find(xml)?.groupValues?.get(1)
    }

    fun buildBnfCoverUrl(ark: String): String {
        return "https://catalogue.bnf.fr/couverture?appName=NE&idArk=$ark&couverture=1"
    }

    private fun extractArkIdentifier(root: Element): String? {
        val candidates = extractTagValues(root, "recordIdentifier") +
            extractTagValues(root, "identifier")
        val arkRegex = Regex("""(ark:/12148/[a-zA-Z0-9]+)""")
        return candidates.firstNotNullOfOrNull { arkRegex.find(it)?.groupValues?.get(1) }
    }

    private fun extractUnimarcField330a(parent: Element): List<String> {
        return extractUnimarcSubfields(parent, "330", "a")
    }

    private fun extractDatafields(parent: Element, tag: String): List<Element> {
        val datafields = parent.getElementsByTagNameNS("*", "datafield")
        val results = mutableListOf<Element>()
        for (i in 0 until datafields.length) {
            val df = datafields.item(i) as? Element ?: continue
            if (df.getAttribute("tag") == tag) {
                results.add(df)
            }
        }
        return results
    }

    private fun extractSubfield(datafield: Element, code: String): String? {
        val subfields = datafield.getElementsByTagNameNS("*", "subfield")
        for (j in 0 until subfields.length) {
            val sf = subfields.item(j) as? Element ?: continue
            if (sf.getAttribute("code") == code) {
                return sf.textContent?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    private fun extractUnimarcSubfields(parent: Element, tag: String, code: String): List<String> {
        val datafields = extractDatafields(parent, tag)
        val results = mutableListOf<String>()
        for (df in datafields) {
            val subfields = df.getElementsByTagNameNS("*", "subfield")
            for (j in 0 until subfields.length) {
                val sf = subfields.item(j) as? Element ?: continue
                if (sf.getAttribute("code") == code) {
                    sf.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { results.add(it) }
                }
            }
        }
        return results
    }

    private fun parseEuroPrice(raw: String): Double? {
        val match = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*(?:EUR|€)""", RegexOption.IGNORE_CASE).find(raw)
            ?: return null
        return match.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.5..500.0 }
    }

    private fun extractTagValues(parent: Element, localName: String): List<String> {
        val nodes = parent.getElementsByTagNameNS("*", localName)
        val values = mutableListOf<String>()
        for (i in 0 until nodes.length) {
            val text = nodes.item(i)?.textContent?.trim()
            if (!text.isNullOrEmpty()) values.add(text)
        }
        return values
    }

    private fun cleanBnfAuthor(raw: String): String {
        val withoutDates = raw.replace(Regex("\\(\\d{4}[^)]*\\)"), "")
            .replace(Regex("\\.?\\s*Auteur.*$"), "")
            .trim()
        val parts = withoutDates.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size == 2) "${parts[1]} ${parts[0]}" else withoutDates
    }

    private fun extractYear(raw: String): Int? {
        return Regex("""(1[89]\d{2}|20[0-3]\d)""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun extractPageCount(raw: String): Int? {
        return Regex("""(\d{2,4})\s*p\.""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun detectPhysicalFormat(hints: List<String>): PhysicalFormat? {
        val merged = hints.joinToString(" ").lowercase()
        return when {
            "poche" in merged || "folio" in merged || "18 cm" in merged -> PhysicalFormat.POCHE
            "bande dessin" in merged || "manga" in merged -> PhysicalFormat.BD_MANGA
            "relié" in merged || "rel." in merged -> PhysicalFormat.RELIE
            "broché" in merged || "br." in merged -> PhysicalFormat.BROCHE
            else -> null
        }
    }
}
