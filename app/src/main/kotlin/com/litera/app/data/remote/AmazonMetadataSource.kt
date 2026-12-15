package com.litera.app.data.remote

import com.google.gson.JsonParser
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

object AmazonHtmlParser {

    const val DESKTOP_USER_AGENT: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    const val WEBVIEW_EXTRACTION_JS: String = """
        (function() {
            function txt(sel) {
                var el = document.querySelector(sel);
                return el ? (el.innerText || el.textContent || '').trim() : '';
            }
            function firstTxt(selectors) {
                for (var i = 0; i < selectors.length; i++) {
                    var t = txt(selectors[i]);
                    if (t) return t;
                }
                return '';
            }
            var href = window.location.href || '';
            var domAsinEl = document.querySelector('input[name="ASIN"], input#ASIN');
            var domAsin = domAsinEl ? (domAsinEl.value || '').trim().toUpperCase() : '';
            if (!domAsin) {
                var dpEl = document.querySelector('#dp-container[data-asin], #ppd[data-asin], [data-asin][id*="detail"]');
                if (dpEl) domAsin = (dpEl.getAttribute('data-asin') || '').trim().toUpperCase();
            }
            var isProductUrl = /\/(dp|gp\/product|gp\/aw\/d|ebook\/dp)\/|amzn\.eu\/d\//i.test(href);
            var hasProductDom = !!(
                document.querySelector('#productTitle, #ebooksProductTitle, h1#title, #title, h1[data-automation-id="title"], #mas-title, input[name="ASIN"], input#ASIN, #buybox, #add-to-cart-button')
            );
            var isProductPage = isProductUrl || hasProductDom || !!domAsin;

            var title = firstTxt([
                '#productTitle',
                '#ebooksProductTitle',
                'h1#title span',
                'h1#title',
                '#title',
                'h1[data-automation-id="title"]',
                '#mas-title',
                '#ebooksTitle'
            ]);
            if (!title && isProductPage) {
                var ogTitle = document.querySelector('meta[property="og:title"]');
                title = (ogTitle ? ogTitle.getAttribute('content') : '') || document.title || '';
            }

            var authors = [];
            document.querySelectorAll('#bylineInfo .author a, #bylineInfo .contributorNameID, #bylineInfo a.a-link-normal, [data-feature-name="bylineInfo"] a, #authorName').forEach(function(a) {
                var t = (a.innerText || a.textContent || '').trim();
                if (t && !/^(Visiter|Découvrir|Suivre|format|Format)/i.test(t) && authors.indexOf(t) === -1) {
                    authors.push(t);
                }
            });

            var descEl = document.querySelector('#bookDescription_feature_div [data-a-expander-content], #bookDescription_feature_div noscript, #bookDescription_feature_div, [data-feature-name="bookDescription"], #productDescription');
            var description = descEl ? (descEl.innerText || descEl.textContent || '').trim() : '';

            var coverUrl = '';
            var imgEl = document.querySelector('#landingImage, #ebooksImgBlkFront, #imgBlkFront, #main-image, #imgTagWrapperId img, #image-block-immersive img, img[data-old-hires]');
            if (imgEl) {
                var dyn = imgEl.getAttribute('data-a-dynamic-image');
                if (dyn) {
                    try {
                        var map = JSON.parse(dyn);
                        var bestArea = 0;
                        Object.keys(map).forEach(function(u) {
                            var dims = map[u];
                            var area = (dims && dims.length >= 2) ? (dims[0] * dims[1]) : 1;
                            if (area >= bestArea) { bestArea = area; coverUrl = u; }
                        });
                    } catch (e) {}
                }
                if (!coverUrl) coverUrl = imgEl.getAttribute('data-old-hires') || imgEl.getAttribute('src') || '';
            }
            if (!coverUrl) {
                var ogImg = document.querySelector('meta[property="og:image"]');
                if (ogImg) coverUrl = ogImg.getAttribute('content') || '';
            }

            var detailEl = document.querySelector('#detailBullets_feature_div')
                || document.querySelector('#productDetails_feature_div')
                || document.querySelector('#productDetailsTable')
                || document.querySelector('[data-feature-name="detailBullets"]')
                || document.body;
            var bullets = detailEl ? (detailEl.innerText || detailEl.textContent || '') : '';
            var priceText = firstTxt([
                '#kindle-price',
                '#corePrice_feature_div .a-price .a-offscreen',
                '#corePriceDisplay_desktop_feature_div .a-price .a-offscreen',
                '#corePriceDisplay_mobile_feature_div .a-price .a-offscreen',
                '.priceToPay .a-offscreen',
                '.priceToPay',
                '.a-price .a-offscreen',
                '#price'
            ]);
            var formatText = firstTxt([
                '#tmmSwatches .swatchElement.selected',
                '#formats .selected',
                '#mediaMatrix .swatchElement.selected',
                '#productSubtitle'
            ]);
            return JSON.stringify({
                url: href,
                asin: domAsin,
                isProductPage: isProductPage,
                title: title,
                authors: authors,
                description: description,
                coverUrl: coverUrl,
                bullets: bullets,
                priceText: priceText,
                formatText: formatText
            });
        })();
    """

    internal fun isAmazonProductUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("/dp/") ||
            lower.contains("/gp/product/") ||
            lower.contains("/gp/aw/d/") ||
            lower.contains("/ebook/dp/") ||
            lower.contains("amzn.eu/d/")
    }

    private val titleRegex = Regex(
        """<span[^>]*id\s*=\s*["'](?:productTitle|ebooksProductTitle)["'][^>]*>(.*?)</span>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val authorBlockRegex = Regex(
        """<span[^>]*class\s*=\s*["'][^"']*author[^"']*["'][^>]*>.*?<a[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val contributorRegex = Regex(
        """<a[^>]*class\s*=\s*["'][^"']*contributorNameID[^"']*["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val bookDescDivRegex = Regex(
        """<div[^>]*id\s*=\s*["']bookDescription_feature_div["'][^>]*>(.*?)(?:<div[^>]*id\s*=\s*["'][a-zA-Z0-9_-]+_feature_div["']|</div>\s*</div>\s*</div>)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val dynamicImageAttrRegex = Regex(
        """data-a-dynamic-image\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val landingImgSrcRegex = Regex(
        """<img[^>]*id\s*=\s*["'](?:landingImage|ebooksImgBlkFront|imgBlkFront)["'][^>]*\bsrc\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val priceOffscreenRegex = Regex(
        """(?:id\s*=\s*["']kindle-price["']|class\s*=\s*["'][^"']*a-offscreen[^"']*["'])[^>]*>([^<]*\d+[.,]\d{2}\s*€[^<]*)<""",
        RegexOption.IGNORE_CASE
    )
    private val metaTagRegex = Regex("""<meta\b[^>]+>""", RegexOption.IGNORE_CASE)
    private val euroPriceRegex = Regex("""(\d{1,3}(?:[.,]\d{2})?)\s*€""")
    private val yearRegex = Regex("""(1[89]\d{2}|20[0-3]\d)""")

    fun isBlockedOrCaptcha(html: String): Boolean {
        if (html.isBlank()) return true
        val lower = html.lowercase()
        val hasChallenge = lower.contains("validatecaptcha") ||
            lower.contains("opfcaptcha") ||
            lower.contains("api-services-support@amazon") ||
            lower.contains("robot check") ||
            lower.contains("enter the characters you see below") ||
            lower.contains("type the characters you see in this image") ||
            lower.contains("saisissez les caractères que vous voyez")
        if (hasChallenge) return true
        val hasRealContent = lower.contains("producttitle") ||
            lower.contains("ebooksproducttitle") ||
            lower.contains("s-search-result")
        return html.length < 2_500 && !hasRealContent
    }

    fun extractBestCoverFromHtml(html: String): String? {
        if (html.isBlank()) return null

        var bestUrl: String? = null
        var bestArea = 0L
        dynamicImageAttrRegex.findAll(html).forEach { m ->
            val decoded = DescriptionSanitizer.decodeHtmlEntities(m.groupValues[1])
            runCatching { JsonParser.parseString(decoded).asJsonObject }.getOrNull()?.let { obj ->
                obj.entrySet().forEach { (url, dimsElem) ->
                    val area = if (dimsElem.isJsonArray && dimsElem.asJsonArray.size() >= 2) {
                        val w = dimsElem.asJsonArray[0].asLong
                        val h = dimsElem.asJsonArray[1].asLong
                        w * h
                    } else 1L
                    if (area >= bestArea && url.startsWith("http", ignoreCase = true)) {
                        bestArea = area
                        bestUrl = url
                    }
                }
            }
        }
        if (bestUrl != null) {
            return CoverDownloadManager.normalizeHttpsUrl(bestUrl)
        }

        landingImgSrcRegex.find(html)?.groupValues?.get(1)?.let { src ->
            if (src.startsWith("http", ignoreCase = true) && !src.contains("transparent-pixel")) {
                return CoverDownloadManager.normalizeHttpsUrl(src)
            }
        }

        return extractMetaContent(html, "og:image")
            ?.takeIf { !it.contains("amazon-icon", ignoreCase = true) }
            ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }
    }

    fun parseProductHtml(html: String, queriedCode: String): MetadataSearchCandidate? {
        if (html.isBlank() || isBlockedOrCaptcha(html)) return null

        val rawTitle = titleRegex.find(html)?.groupValues?.get(1)
            ?.let { cleanInlineText(it) }
            ?: extractMetaContent(html, "og:title")
                ?.let { cleanInlineText(it) }
                ?.replace(Regex("""\s*[:|-]\s*Amazon\.fr.*$""", RegexOption.IGNORE_CASE), "")
        val normalizedTitles = TitleSubtitleNormalizer.normalize(rawTitle.orEmpty(), null)
        val title = normalizedTitles.title.takeIf { it.isNotBlank() } ?: return null
        val subtitle = normalizedTitles.subtitle

        val authors = (contributorRegex.findAll(html).map { cleanInlineText(it.groupValues[1]) }.toList() +
            authorBlockRegex.findAll(html).map { cleanInlineText(it.groupValues[1]) }.toList())
            .filter {
                it.isNotBlank() &&
                    !it.equals("Visiter la page", ignoreCase = true) &&
                    !it.equals(title, ignoreCase = true)
            }
            .distinct()

        val rawDesc = bookDescDivRegex.find(html)?.groupValues?.get(1)
            ?: extractMetaContent(html, "og:description")
            ?: extractMetaContent(html, "description")
        val cleanDescription = DescriptionSanitizer.sanitizeOrNull(rawDesc)

        val coverUrl = extractBestCoverFromHtml(html)

        val parsedDetails = parseDetailsText(cleanTextBlock(html))
        val parsedCode = IsbnUtils.parseIdentifier(queriedCode)
        val finalAsin = parsedDetails.asin ?: parsedCode.asin
        val finalIsbn13 = parsedDetails.isbn13 ?: parsedCode.isbn13
        val finalIsbn10 = parsedDetails.isbn10 ?: parsedCode.isbn10

        val isAudio = html.contains("Livre audio", ignoreCase = true) ||
            html.contains("Audible", ignoreCase = true) ||
            html.contains("Durée d'écoute", ignoreCase = true) ||
            html.contains("Listening Length", ignoreCase = true)
        val isKindle = !isAudio && (
            html.contains("Format Kindle", ignoreCase = true) ||
                html.contains("Kindle Edition", ignoreCase = true) ||
                (finalAsin?.startsWith("B0") == true && finalIsbn13 == null &&
                    !html.contains("Broché", ignoreCase = true) &&
                    !html.contains("Relié", ignoreCase = true))
            )

        val physicalFormat = if (!isKindle && !isAudio) detectPhysicalFormatFromText("$title ${parsedDetails.rawText}") else null
        val durationMinutes = extractAudioDurationMinutes(parsedDetails.rawText)
        val narrator = extractNarratorFromText(parsedDetails.rawText)
        val extractedSeries = SagaNameNormalizer.extractSeriesFromTitle(title)
        val safeSeries = SeriesNameGuard.sanitize(extractedSeries?.seriesName, parsedDetails.publisher)
        val category = MediaCategoryClassifier.classify(
            title = title,
            publisher = parsedDetails.publisher,
            physicalFormat = physicalFormat,
            digitalFormat = if (isAudio) DigitalFormat.AUDIOBOOK else if (isKindle) DigitalFormat.KINDLE_AZW else null,
            narrator = narrator,
            durationMinutes = durationMinutes,
            audioSource = if (isAudio) "Audible" else null,
            rawFormatHint = parsedDetails.rawText
        )

        val price = priceOffscreenRegex.findAll(html)
            .mapNotNull { m -> parseEuroAmount(m.groupValues[1]) }
            .firstOrNull()

        return MetadataSearchCandidate(
            source = "Amazon.fr",
            isbn13 = finalIsbn13,
            isbn10 = finalIsbn10,
            asin = finalAsin,
            title = title,
            subtitle = subtitle,
            authors = authors,
            publisher = parsedDetails.publisher,
            publishedYear = parsedDetails.publishedYear,
            pageCount = parsedDetails.pageCount,
            language = parsedDetails.language ?: "fr",
            description = cleanDescription,
            coverUrl = coverUrl,
            publisherPrice = price,
            mediaType = if (isAudio || isKindle) MediaType.DIGITAL else null,
            physicalFormat = if (category == BookCategory.COMIC && physicalFormat == null && !isAudio && !isKindle) PhysicalFormat.BD_MANGA else physicalFormat,
            digitalFormat = when {
                isAudio -> DigitalFormat.AUDIOBOOK
                isKindle -> DigitalFormat.KINDLE_AZW
                else -> null
            },
            platform = when {
                isAudio -> "Audible"
                isKindle -> "Kindle"
                else -> null
            },
            seriesName = safeSeries,
            seriesVolume = if (safeSeries != null) extractedSeries?.volumeNumber else null,
            bookCategory = category,
            narrator = narrator,
            durationMinutes = durationMinutes,
            audioSource = if (isAudio) "Audible" else null
        )
    }

    fun parseSearchResultsHtml(
        html: String,
        limit: Int = 8,
        categoryHint: BookCategory? = null
    ): List<MetadataSearchCandidate> {
        if (html.isBlank() || isBlockedOrCaptcha(html)) return emptyList()

        val cardStartRegex = Regex("""data-asin\s*=\s*["']([A-Z0-9]{10})["'][^>]*data-index""", RegexOption.IGNORE_CASE)
        val matches = cardStartRegex.findAll(html).toList()
        if (matches.isEmpty()) return emptyList()

        val candidates = mutableListOf<MetadataSearchCandidate>()
        for (i in matches.indices) {
            if (candidates.size >= limit) break
            val asin = matches[i].groupValues[1].uppercase()
            if (asin.isBlank()) continue
            val start = matches[i].range.first
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else (start + 15_000).coerceAtMost(html.length)
            val block = html.substring(start, end.coerceAtMost(start + 15_000))

            val title = Regex("""<h2[^>]*>.*?<span[^>]*>(.*?)</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(block)?.groupValues?.get(1)?.let { cleanInlineText(it) }
                ?.takeIf { it.isNotBlank() }
                ?: continue

            val authorText = Regex("""\bde\s*</span>\s*<a[^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(block)?.groupValues?.get(1)?.let { cleanInlineText(it) }
                ?.takeIf { it.isNotBlank() }

            val rawImg = Regex("""<img[^>]*class\s*=\s*["'][^"']*s-image[^"']*["'][^>]*\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.get(1)
                ?.replace(Regex("""\._AC_[A-Z0-9_,]+_\."""), "._SL600_.")
                ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }

            val price = priceOffscreenRegex.find(block)?.groupValues?.get(1)?.let { parseEuroAmount(it) }
            val isAudio = categoryHint == BookCategory.AUDIOBOOK ||
                block.contains("Livre audio", ignoreCase = true) ||
                block.contains("Audible", ignoreCase = true)
            val isKindle = !isAudio && (block.contains("Format Kindle", ignoreCase = true) || asin.startsWith("B0"))

            val parsedAsinOrIsbn = if (IsbnUtils.isValidIsbn10(asin)) {
                IsbnUtils.isbn10ToIsbn13(asin) to asin
            } else {
                null to null
            }

            val seriesHint = SagaNameNormalizer.extractSeriesFromTitle(title)
            val resolvedCategory = when {
                isAudio -> BookCategory.AUDIOBOOK
                categoryHint == BookCategory.COMIC -> BookCategory.COMIC
                else -> MediaCategoryClassifier.classify(
                    title = title,
                    digitalFormat = if (isKindle) DigitalFormat.KINDLE_AZW else null,
                    rawFormatHint = block
                )
            }

            val safeSearchSeries = SeriesNameGuard.sanitize(seriesHint?.seriesName)
            candidates.add(
                MetadataSearchCandidate(
                    source = if (isAudio) "Amazon / Audible" else "Amazon.fr",
                    isbn13 = parsedAsinOrIsbn.first,
                    isbn10 = parsedAsinOrIsbn.second,
                    asin = asin,
                    title = title,
                    authors = listOfNotNull(authorText),
                    language = "fr",
                    coverUrl = rawImg,
                    publisherPrice = price,
                    mediaType = if (isAudio || isKindle) MediaType.DIGITAL else MediaType.PHYSICAL,
                    physicalFormat = if (resolvedCategory == BookCategory.COMIC && !isAudio && !isKindle) PhysicalFormat.BD_MANGA else null,
                    digitalFormat = when {
                        isAudio -> DigitalFormat.AUDIOBOOK
                        isKindle -> DigitalFormat.KINDLE_AZW
                        else -> null
                    },
                    platform = when {
                        isAudio -> "Audible"
                        isKindle -> "Kindle"
                        else -> null
                    },
                    seriesName = safeSearchSeries,
                    seriesVolume = if (safeSearchSeries != null) seriesHint?.volumeNumber else null,
                    bookCategory = resolvedCategory,
                    audioSource = if (isAudio) "Audible" else null
                )
            )
        }
        return candidates
    }

    fun parseWebViewJson(rawEvaluateJsResult: String): MetadataSearchCandidate? {
        val trimmed = rawEvaluateJsResult.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null

        val unwrappedJson = runCatching {
            val elem = JsonParser.parseString(trimmed)
            if (elem.isJsonPrimitive && elem.asJsonPrimitive.isString) {
                elem.asString
            } else {
                trimmed
            }
        }.getOrDefault(trimmed)

        val obj = runCatching { JsonParser.parseString(unwrappedJson).asJsonObject }.getOrNull()
            ?: return null

        val rawTitle = obj.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val cleanedWebTitle = rawTitle
            .replace(Regex("""\s*[:|\-–]\s*Amazon\.[a-z.]{2,6}.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val normalizedWebTitles = TitleSubtitleNormalizer.normalize(cleanedWebTitle, null)
        val title = normalizedWebTitles.title.takeIf { it.isNotEmpty() } ?: return null
        val subtitle = normalizedWebTitles.subtitle

        val authors = obj.getAsJsonArray("authors")?.mapNotNull { elem ->
            if (elem.isJsonPrimitive) elem.asString.trim().takeIf { it.isNotEmpty() } else null
        }?.distinct().orEmpty()

        val url = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val domAsin = obj.get("asin")?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.uppercase()
            ?.takeIf { IsbnUtils.isValidAsin(it) || IsbnUtils.isValidIsbn10(it) }
        val bullets = obj.get("bullets")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val formatText = obj.get("formatText")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val priceText = obj.get("priceText")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val rawDesc = obj.get("description")?.takeIf { it.isJsonPrimitive }?.asString
        val rawCover = obj.get("coverUrl")?.takeIf { it.isJsonPrimitive }?.asString

        val details = parseDetailsText(bullets)
        val urlAsin = IsbnUtils.extractAsinFromUrl(url)
        val finalAsin = domAsin ?: details.asin ?: urlAsin
        val finalIsbn13 = details.isbn13
        val finalIsbn10 = details.isbn10
            ?: finalAsin?.takeIf { IsbnUtils.isValidIsbn10(it) }

        val isAudio = formatText.contains("Livre audio", ignoreCase = true) ||
            formatText.contains("Audible", ignoreCase = true) ||
            bullets.contains("Durée d'écoute", ignoreCase = true) ||
            bullets.contains("Livre audio", ignoreCase = true)
        val isKindle = !isAudio && (
            formatText.contains("Kindle", ignoreCase = true) ||
                bullets.contains("Format Kindle", ignoreCase = true) ||
                (finalAsin?.startsWith("B0") == true && finalIsbn13 == null &&
                    !formatText.contains("Broché", ignoreCase = true) &&
                    !formatText.contains("Relié", ignoreCase = true) &&
                    !formatText.contains("Poche", ignoreCase = true))
            )

        val physicalFormat = if (!isKindle && !isAudio) detectPhysicalFormatFromText("$formatText $title $bullets") else null
        val durationMinutes = extractAudioDurationMinutes(bullets)
        val narrator = extractNarratorFromText(bullets)
        val extractedSeries = SagaNameNormalizer.extractSeriesFromTitle(title)
        val safeWebSeries = SeriesNameGuard.sanitize(extractedSeries?.seriesName, details.publisher)
        val category = MediaCategoryClassifier.classify(
            title = title,
            publisher = details.publisher,
            physicalFormat = physicalFormat,
            digitalFormat = if (isAudio) DigitalFormat.AUDIOBOOK else if (isKindle) DigitalFormat.KINDLE_AZW else null,
            narrator = narrator,
            durationMinutes = durationMinutes,
            audioSource = if (isAudio) "Audible" else null,
            rawFormatHint = "$formatText $bullets"
        )
        val cleanDesc = DescriptionSanitizer.sanitizeOrNull(rawDesc)
            ?: rawDesc?.trim()?.takeIf { it.isNotEmpty() }

        return MetadataSearchCandidate(
            source = "Amazon.fr (Web)",
            isbn13 = finalIsbn13 ?: finalIsbn10?.let { IsbnUtils.isbn10ToIsbn13(it) },
            isbn10 = finalIsbn10,
            asin = finalAsin,
            title = title,
            subtitle = subtitle,
            authors = authors,
            publisher = details.publisher,
            publishedYear = details.publishedYear,
            pageCount = details.pageCount,
            language = details.language ?: "fr",
            description = cleanDesc,
            coverUrl = CoverDownloadManager.normalizeHttpsUrl(rawCover),
            publisherPrice = parseEuroAmount(priceText),
            mediaType = if (isAudio || isKindle) MediaType.DIGITAL else MediaType.PHYSICAL,
            physicalFormat = if (category == BookCategory.COMIC && physicalFormat == null && !isAudio && !isKindle) PhysicalFormat.BD_MANGA else physicalFormat,
            digitalFormat = when {
                isAudio -> DigitalFormat.AUDIOBOOK
                isKindle -> DigitalFormat.KINDLE_AZW
                else -> null
            },
            platform = when {
                isAudio -> "Audible"
                isKindle -> "Kindle"
                else -> null
            },
            seriesName = safeWebSeries,
            seriesVolume = if (safeWebSeries != null) extractedSeries?.volumeNumber else null,
            bookCategory = category,
            narrator = narrator,
            durationMinutes = durationMinutes,
            audioSource = if (isAudio) "Audible" else null
        )
    }

    private data class AmazonDetails(
        val asin: String? = null,
        val isbn13: String? = null,
        val isbn10: String? = null,
        val publisher: String? = null,
        val publishedYear: Int? = null,
        val pageCount: Int? = null,
        val language: String? = null,
        val rawText: String = ""
    )

    private fun parseDetailsText(text: String): AmazonDetails {
        if (text.isBlank()) return AmazonDetails()
        val asin = Regex("""\bASIN\s*[:\u200E\u200F\s]*([A-Z0-9]{10})\b""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.uppercase()
        val isbn13 = Regex("""ISBN-13\s*[:\u200E\u200F\s]*([0-9\-\s]{13,17})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.let { IsbnUtils.normalizeToIsbn13(it) }
        val isbn10 = Regex("""ISBN-10\s*[:\u200E\u200F\s]*([0-9Xx\-\s]{10,13})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.let { raw ->
                IsbnUtils.sanitize(raw).takeIf { IsbnUtils.isValidIsbn10(it) }
            }
        val publisherRaw = Regex("""(?:Éditeur|Editeur|Publisher)\s*[:\u200E\u200F\s]*([^\n\r;(]{2,60})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotBlank() }
        val pubDateLine = Regex("""(?:Date de publication|Publication date)\s*[:\u200E\u200F\s]*([^\n\r]{4,40})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)
            ?: Regex("""(?:Éditeur|Editeur|Publisher)\s*[:\u200E\u200F\s]*[^\n\r]{2,80}\(([^)]+)\)""", RegexOption.IGNORE_CASE)
                .find(text)?.groupValues?.get(1)
        val year = pubDateLine?.let { yearRegex.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        val pages = Regex("""(\d{2,4})\s*pages\b""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
        val language = when {
            Regex("""Langue\s*[:\u200E\u200F\s]*Fran[cç]ais""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "fr"
            Regex("""Langue\s*[:\u200E\u200F\s]*(?:Anglais|English)""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "en"
            else -> null
        }

        return AmazonDetails(
            asin = asin,
            isbn13 = isbn13,
            isbn10 = isbn10,
            publisher = publisherRaw,
            publishedYear = year,
            pageCount = pages,
            language = language,
            rawText = text.take(4_000)
        )
    }

    private fun detectPhysicalFormatFromText(raw: String): PhysicalFormat? {
        val lower = raw.lowercase()
        return when {
            "poche" in lower -> PhysicalFormat.POCHE
            "bande dessin" in lower || "manga" in lower -> PhysicalFormat.BD_MANGA
            "relié" in lower || "relie" in lower || "hardcover" in lower -> PhysicalFormat.RELIE
            "broché" in lower || "broche" in lower || "paperback" in lower -> PhysicalFormat.BROCHE
            else -> null
        }
    }

    private fun parseEuroAmount(raw: String): Double? {
        val match = euroPriceRegex.find(raw) ?: return null
        return match.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.5..500.0 }
    }

    private fun extractAudioDurationMinutes(text: String): Int? {
        val hmMatch = Regex(
            """(\d{1,3})\s*(?:heures?|h)\s*(?:et\s*)?(\d{1,2})?\s*(?:minutes?|min)?""",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (hmMatch != null && (text.contains("Durée", ignoreCase = true) || text.contains("Listening", ignoreCase = true) || text.contains("heure", ignoreCase = true))) {
            val h = hmMatch.groupValues[1].toIntOrNull() ?: 0
            val m = hmMatch.groupValues[2].toIntOrNull() ?: 0
            val total = h * 60 + m
            if (total > 0) return total
        }
        val minOnly = Regex("""(?:Durée d'écoute|Listening Length)\s*[:\u200E\u200F\s]*(\d{1,4})\s*min""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
        return minOnly?.takeIf { it > 0 }
    }

    private fun extractNarratorFromText(text: String): String? {
        return Regex(
            """(?:Lu par|Narrateur\s*(?:\/Lecteur)?|Narrated by)\s*[:\u200E\u200F\s]*([^\n\r|;•]{2,80})""",
            RegexOption.IGNORE_CASE
        ).find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractMetaContent(html: String, key: String): String? {
        val keyAttrRegex = Regex("""(?:property|name)\s*=\s*["']${Regex.escape(key)}["']""", RegexOption.IGNORE_CASE)
        val contentAttrRegex = Regex("""content\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        metaTagRegex.findAll(html).forEach { tagMatch ->
            val tag = tagMatch.value
            if (keyAttrRegex.containsMatchIn(tag)) {
                val content = contentAttrRegex.find(tag)?.groupValues?.get(1)?.trim()
                if (!content.isNullOrBlank()) return DescriptionSanitizer.decodeHtmlEntities(content)
            }
        }
        return null
    }

    private fun cleanInlineText(raw: String): String {
        return DescriptionSanitizer.decodeHtmlEntities(raw)
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cleanTextBlock(html: String): String {
        val bulletsStart = html.indexOf("detailBullets_feature_div", ignoreCase = true)
        val detailsSlice = if (bulletsStart >= 0) {
            html.substring(bulletsStart, (bulletsStart + 18_000).coerceAtMost(html.length))
        } else {
            html
        }
        return DescriptionSanitizer.decodeHtmlEntities(detailsSlice)
            .replace(Regex("</(?:li|tr|p|div|br)>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("[ \\t]+"), " ")
    }
}

@Singleton
class AmazonMetadataSource @Inject constructor(
    okHttpClient: OkHttpClient
) {
    private val amazonClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchByIdentifier(rawCode: String): MetadataSearchCandidate? = withContext(Dispatchers.IO) {
        val parsed = IsbnUtils.parseIdentifier(rawCode)
        val directDpCode = parsed.asin ?: parsed.isbn10
        if (!directDpCode.isNullOrBlank()) {
            val html = fetchHtml("https://www.amazon.fr/dp/$directDpCode")
            if (html != null) {
                AmazonHtmlParser.parseProductHtml(html, directDpCode)?.let { return@withContext it }
            }
        }

        val searchTerm = parsed.isbn13 ?: parsed.asin ?: parsed.isbn10
        if (!searchTerm.isNullOrBlank()) {
            val searchHtml = fetchHtml("https://www.amazon.fr/s?k=$searchTerm&i=stripbooks")
            if (searchHtml != null) {
                val hits = AmazonHtmlParser.parseSearchResultsHtml(searchHtml, limit = 3)
                val firstHit = hits.firstOrNull()
                if (firstHit?.asin != null) {
                    val dpHtml = fetchHtml("https://www.amazon.fr/dp/${firstHit.asin}")
                    if (dpHtml != null) {
                        AmazonHtmlParser.parseProductHtml(dpHtml, firstHit.asin)?.let { return@withContext it }
                    }
                    return@withContext firstHit
                }
            }
        }

        null
    }

    suspend fun searchByTitleOrAuthor(
        query: String,
        limit: Int = 8,
        categoryHint: BookCategory? = null
    ): List<MetadataSearchCandidate> = withContext(Dispatchers.IO) {
        if (categoryHint == BookCategory.AUDIOBOOK) {
            return@withContext searchAudiobooks(query, limit)
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val effectiveQuery = if (categoryHint == BookCategory.COMIC) "$trimmed BD" else trimmed
        val encoded = URLEncoder.encode(effectiveQuery, StandardCharsets.UTF_8.toString())
        val html = fetchHtml("https://www.amazon.fr/s?k=$encoded&i=stripbooks") ?: return@withContext emptyList()
        AmazonHtmlParser.parseSearchResultsHtml(html, limit = limit, categoryHint = categoryHint)
    }

    suspend fun searchAudiobooks(query: String, limit: Int = 8): List<MetadataSearchCandidate> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.toString())
        val html = fetchHtml("https://www.amazon.fr/s?k=$encoded&i=audible") ?: return@withContext emptyList()
        AmazonHtmlParser.parseSearchResultsHtml(html, limit = limit, categoryHint = BookCategory.AUDIOBOOK)
    }

    suspend fun fetchCoverUrl(rawCode: String): String? {
        return fetchByIdentifier(rawCode)?.coverUrl
    }

    private fun fetchHtml(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", AmazonHtmlParser.DESKTOP_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.5")
                .build()
            amazonClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }
}
