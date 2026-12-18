package com.litera.app.domain.util

import com.litera.app.domain.model.MetadataSearchCandidate

data class NormalizedTitlePair(
    val title: String,
    val subtitle: String?
)

/**
 * Normalise et sépare proprement Titre / Sous-titre pour éviter qu'un sous-titre
 * ou descripteur générique ne prenne la place du titre principal d'un roman.
 */
object TitleSubtitleNormalizer {

    private val genericTitleSet: Set<String> = setOf(
        "roman", "romans", "thriller", "policier", "polar", "recit", "nouvelle", "nouvelles",
        "essai", "biographie", "memoires", "chronique", "fable", "conte", "poesie",
        "edition collector", "nouvelle edition", "edition revue et augmentee",
        "edition illustree", "version integrale", "integrale", "grand format", "poche",
        "romance", "dark romance", "new romance", "romance de noel", "roman de noel", "romantasy", "fantasy", "science fiction"
    )

    private val technicalNoiseRegex = Regex(
        """^(?:broch[ée]|reli[ée]|poche|format kindle|livre audio|amazon\.fr)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val pureTomeRegex = Regex(
        """^(?:tome|tom|t\.?|vol\.?|volume|livre|#)\s*\d+(?:[.,]\d+)?$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Nettoie les séparateurs bruts fréquents dans les fichiers/imports (ex. `_`, `--`)
     * sans altérer les titres normaux ni les traits d'union composés.
     */
    fun cleanImportedSeparators(raw: String): String {
        return raw
            .replace(Regex("""\s*--\s*"""), " - ")
            .replace(Regex("""_+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun normalize(rawTitle: String, rawSubtitle: String? = null): NormalizedTitlePair {
        val cleanTitle = rawTitle.replace(Regex("\\s+"), " ").trim()
        val cleanSub = rawSubtitle
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !technicalNoiseRegex.matches(it) }

        if (cleanTitle.isEmpty()) {
            return NormalizedTitlePair(title = cleanSub.orEmpty(), subtitle = null)
        }

        // Si le titre est un descripteur générique (ex. "Roman") alors que le sous-titre porte le vrai titre
        if (cleanSub != null && isGenericTitle(cleanTitle) && !isGenericTitle(cleanSub)) {
            return NormalizedTitlePair(title = cleanSub, subtitle = null)
        }

        // Si le sous-titre est vide et le titre contient " : ", séparer titre principal et sous-titre
        var resolvedTitle = cleanTitle
        var resolvedSub = cleanSub
        if (resolvedSub == null && resolvedTitle.contains(" : ")) {
            val idx = resolvedTitle.indexOf(" : ")
            val left = resolvedTitle.substring(0, idx).trim()
            val right = resolvedTitle.substring(idx + 3).trim()
            if (left.length >= 2 && right.length >= 2 && !pureTomeRegex.matches(left)) {
                if (isGenericTitle(left) && !isGenericTitle(right)) {
                    resolvedTitle = right
                    resolvedSub = null
                } else {
                    resolvedTitle = left
                    resolvedSub = right
                }
            }
        }

        // Déduplication si titre et sous-titre sont identiques
        if (resolvedSub != null) {
            val titleKey = SagaNameNormalizer.normalizeKey(resolvedTitle)
            val subKey = SagaNameNormalizer.normalizeKey(resolvedSub)
            if (subKey.isBlank() || titleKey == subKey) {
                resolvedSub = null
            } else if (resolvedTitle.endsWith(" : $resolvedSub", ignoreCase = true) ||
                resolvedTitle.endsWith(": $resolvedSub", ignoreCase = true)
            ) {
                resolvedTitle = resolvedTitle
                    .substring(0, resolvedTitle.length - resolvedSub.length)
                    .trimEnd(' ', ':', '-', '–')
                    .trim()
                    .ifBlank { resolvedTitle }
            }
        }

        return NormalizedTitlePair(title = resolvedTitle, subtitle = resolvedSub)
    }

    fun resolveMergedTitle(candidates: List<MetadataSearchCandidate>): NormalizedTitlePair {
        if (candidates.isEmpty()) return NormalizedTitlePair("", null)
        val first = normalize(candidates.first().title, candidates.first().subtitle)
        val firstTitleKey = SagaNameNormalizer.normalizeKey(first.title)

        // Si le titre de la 1re source correspond en fait au sous-titre d'une autre source plus complète
        val matchingOwner = candidates.drop(1).firstOrNull { other ->
            val otherNorm = normalize(other.title, other.subtitle)
            val otherSubKey = SagaNameNormalizer.normalizeKey(otherNorm.subtitle.orEmpty())
            val otherTitleKey = SagaNameNormalizer.normalizeKey(otherNorm.title)
            otherSubKey.isNotBlank() &&
                firstTitleKey == otherSubKey &&
                otherTitleKey.isNotBlank() &&
                otherTitleKey != firstTitleKey &&
                !isGenericTitle(otherNorm.title)
        }
        if (matchingOwner != null) {
            return normalize(matchingOwner.title, matchingOwner.subtitle)
        }

        // Si le titre du 1er candidat est générique, prendre le premier vrai titre
        val chosenBase = if (isGenericTitle(first.title)) {
            candidates.firstOrNull { !isGenericTitle(it.title) }?.let { normalize(it.title, it.subtitle) } ?: first
        } else {
            first
        }

        val mergedSub = chosenBase.subtitle
            ?: candidates.firstNotNullOfOrNull { normalize(it.title, it.subtitle).subtitle }
        return normalize(chosenBase.title, mergedSub)
    }

    private fun isGenericTitle(value: String): Boolean {
        val key = SagaNameNormalizer.normalizeKey(value)
        if (key in genericTitleSet) return true
        return pureTomeRegex.matches(value.trim())
    }
}
