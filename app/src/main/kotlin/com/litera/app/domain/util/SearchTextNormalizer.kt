package com.litera.app.domain.util

import java.text.Normalizer
import java.util.Locale

object SearchTextNormalizer {
    private val marks = Regex("""\p{Mn}+""")
    private val separators = Regex("""[^\p{L}\p{N}]+""")

    fun normalizeForFts(raw: String?): String =
        Normalizer.normalize(raw.orEmpty(), Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase(Locale.ROOT)
            .replace("œ", "oe").replace("æ", "ae").replace("ß", "ss")
            .replace(separators, " ").trim()

    fun normalizeToken(token: String): String = normalizeForFts(token)

    fun buildBookSearchIndex(vararg fields: String?): String =
        normalizeForFts(fields.filterNotNull().joinToString(" "))
}
