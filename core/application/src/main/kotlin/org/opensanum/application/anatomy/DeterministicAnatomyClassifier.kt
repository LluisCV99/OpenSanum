package org.opensanum.application.anatomy

import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneOffset
import org.opensanum.domain.anatomy.AnatomicalTaxonomy
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId as NodeId
import org.opensanum.domain.documents.HealthDocument

data class DeterministicAnatomyMatch(
    val nodeId: NodeId,
    val laterality: Laterality,
    val lateralityAmbiguous: Boolean,
    val score: Float,
    val matchedAlias: String,
)

data class DeterministicClassificationCandidate(
    val suggestedTitle: String?,
    val documentType: ClinicalDocumentType,
    val studyDateMillis: Long?,
    val anatomyMatches: List<DeterministicAnatomyMatch>,
    val overallConfidence: Float,
)

/**
 * Zero-GPU, multilingual deterministic pre-classifier across all 7 supported locales
 * (ca, es, en, fr, de, it, pt). Used both as an instant baseline and as a fallback
 * when the local LLM is unavailable or returns low-confidence/malformed output.
 */
object DeterministicAnatomyClassifier {

    private val isoDateRegex = Regex("""(?<![\p{L}\p{N}])(19[5-9]\d|20[0-3]\d)[-/](0?[1-9]|1[0-2])[-/](0?[1-9]|[12]\d|3[01])(?![\p{L}\p{N}])""")
    private val euDateRegex = Regex("""(?<![\p{L}\p{N}])(0?[1-9]|[12]\d|3[01])[./-](0?[1-9]|1[0-2])[./-](19[5-9]\d|20[0-3]\d)(?![\p{L}\p{N}])""")

    private val rightTokens = setOf(
        "right", "rt", "dret", "dreta", "drete", "derecho", "derecha", "dcho", "dcha",
        "droit", "droite", "rechts", "rechte", "rechter", "destro", "destra", "direito", "direita", "dx",
    )
    private val leftTokens = setOf(
        "left", "lt", "esquerre", "esquerra", "izquierdo", "izquierda", "izdo", "izda",
        "gauche", "links", "linke", "linker", "sinistro", "sinistra", "esquerdo", "esquerda", "sx",
    )
    private val bilateralTokens = setOf(
        "bilateral", "bilaterals", "bilaterales", "bilateraux", "beidseitig", "both", "ambos", "ambdues", "ambas",
    )

    private val docTypeKeywords: List<Pair<ClinicalDocumentType, Set<String>>> = listOf(
        ClinicalDocumentType.ULTRASOUND to setOf(
            "ultrasound", "sonography", "sonogram", "ecografia", "ecografico", "ecografica",
            "eco ", "echographie", "ultraschall", "sonographie", "ecotomografia", "ecodoppler",
        ),
        ClinicalDocumentType.MRI to setOf(
            "mri", "magnetic resonance", "ressonancia", "resonancia", "irm", "mrt",
            "risonanza", "rm ", "rmn", "ressonancia magnetica", "resonancia magnetica",
        ),
        ClinicalDocumentType.CT_SCAN to setOf(
            "ct scan", "computed tomography", "tomografia", "tomographie", "computertomographie",
            "tac ", "tc ", "tdm", "angiotac",
        ),
        ClinicalDocumentType.XRAY to setOf(
            "x-ray", "xray", "radiograph", "radiografia", "radiographie", "rontgen",
            "roentgen", "rx ", "radiologia", "radiografia", "telemetria",
        ),
        ClinicalDocumentType.LAB_REPORT to setOf(
            "lab", "laboratory", "analitica", "analisis", "hemograma", "hematologia",
            "bioquimica", "blood test", "cbc", "laboratoire", "laborbericht", "esami del sangue",
            "analise", "analisi", "urinanalisis", "urinalysis",
        ),
        ClinicalDocumentType.DISCHARGE_SUMMARY to setOf(
            "discharge", "alta hospitalaria", "informe d'alta", "informe de alta",
            "sortie", "entlassungsbericht", "dimissione", "alta medica",
        ),
        ClinicalDocumentType.PRESCRIPTION to setOf(
            "prescription", "recepta", "receta", "ordonnance", "rezept", "ricetta", "receita", "posologia",
        ),
        ClinicalDocumentType.PATHOLOGY to setOf(
            "pathology", "biopsy", "biopsia", "biopsie", "anatomia patologica", "histolog", "cytolog",
        ),
        ClinicalDocumentType.VACCINATION to setOf(
            "vaccine", "vaccination", "vacuna", "vacunacio", "vaccin", "impfung", "vaccinazione", "vacinacao",
        ),
        ClinicalDocumentType.SPECIALIST_REPORT to setOf(
            "traumatolog", "cardiolog", "neurolog", "gastroenterolog", "urolog", "oftalmolog",
            "dermatolog", "neumolog", "pneumolog", "otorrino", "ginecolog", "reumatolog", "endocrin",
        ),
        ClinicalDocumentType.MEDICAL_REPORT to setOf(
            "informe", "report", "compte rendu", "befund", "referto", "relatorio", "consulta", "visit", "visita",
        ),
    )

    fun classify(
        document: HealthDocument,
        extractedText: String,
        taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
        nowMillis: Long = System.currentTimeMillis(),
    ): DeterministicClassificationCandidate {
        val pathHint = document.tags
            .filter { it.startsWith("path:") }
            .joinToString(" ") { it.removePrefix("path:") }
        val headerSource = normalize("${document.displayName} $pathHint")
        val bodySource = normalize(extractedText.take(6_000))
        val combined = "$headerSource $bodySource".trim()

        val docType = detectDocumentType(headerSource, bodySource, document.mime)
        val studyDate = extractDateMillis(extractedText, nowMillis) ?: extractDateMillis(document.displayName, nowMillis)

        val matches = mutableListOf<DeterministicAnatomyMatch>()
        for (node in taxonomy.allNodes()) {
            if (node.aliases.isEmpty()) continue
            var bestAlias: String? = null
            var bestScore = 0f
            for (rawAlias in node.aliases) {
                val alias = normalize(rawAlias)
                if (alias.length < 3) continue
                val inHeader = containsTerm(headerSource, alias)
                val inBody = containsTerm(bodySource, alias)
                val score = when {
                    inHeader && inBody -> 0.90f
                    inHeader -> 0.80f
                    inBody -> 0.65f
                    else -> 0f
                }
                if (score > bestScore) {
                    bestScore = score
                    bestAlias = alias
                }
            }
            if (bestAlias != null && bestScore > 0f) {
                val (lat, ambiguous) = detectLateralityForNode(
                    nodeId = node.id,
                    alias = bestAlias,
                    headerSource = headerSource,
                    bodySource = bodySource,
                    taxonomy = taxonomy,
                )
                matches += DeterministicAnatomyMatch(
                    nodeId = node.id,
                    laterality = lat,
                    lateralityAmbiguous = ambiguous,
                    score = if (ambiguous) (bestScore * 0.75f) else bestScore,
                    matchedAlias = bestAlias,
                )
            }
        }

        // Prefer more specific leaf nodes over generic parent regions when both match
        val sortedMatches = matches
            .sortedWith(
                compareByDescending<DeterministicAnatomyMatch> {
                    val kind = taxonomy.get(it.nodeId)?.kind
                    when (kind) {
                        org.opensanum.domain.anatomy.AnatomicalNodeKind.ORGAN -> 3
                        org.opensanum.domain.anatomy.AnatomicalNodeKind.BODY_PART -> 2
                        else -> 1
                    }
                }.thenByDescending { it.score },
            )
            .distinctBy { it.nodeId to it.laterality }
            .take(4)

        val topScore = sortedMatches.firstOrNull()?.score ?: 0f
        val typeBoost = if (docType != ClinicalDocumentType.OTHER) 0.1f else 0f
        val overallConfidence = (topScore * 0.9f + typeBoost).coerceIn(0f, 0.95f)

        val suggestedTitle = buildCleanTitle(document.displayName, docType, sortedMatches.firstOrNull())

        return DeterministicClassificationCandidate(
            suggestedTitle = suggestedTitle,
            documentType = docType,
            studyDateMillis = studyDate,
            anatomyMatches = sortedMatches,
            overallConfidence = if (sortedMatches.isEmpty() && docType == ClinicalDocumentType.OTHER) 0.1f else overallConfidence,
        )
    }

    private fun detectDocumentType(header: String, body: String, mime: String): ClinicalDocumentType {
        for ((type, keywords) in docTypeKeywords) {
            if (keywords.any { containsTerm(header, it.trim()) }) return type
        }
        for ((type, keywords) in docTypeKeywords) {
            if (keywords.any { containsTerm(body, it.trim()) }) return type
        }
        return if (mime.startsWith("image/")) ClinicalDocumentType.CLINICAL_PHOTO else ClinicalDocumentType.OTHER
    }

    fun detectAnatomyFromQuery(
        query: String,
        taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
    ): List<DeterministicAnatomyMatch> {
        val normQuery = normalize(query)
        if (normQuery.isBlank()) return emptyList()

        val matches = mutableListOf<DeterministicAnatomyMatch>()
        for (node in taxonomy.allNodes()) {
            if (node.aliases.isEmpty()) continue
            var bestAlias: String? = null
            var bestScore = 0f
            for (rawAlias in node.aliases) {
                val alias = normalize(rawAlias)
                if (alias.length < 3) continue
                if (containsTerm(normQuery, alias)) {
                    val score = 0.92f
                    if (score > bestScore) {
                        bestScore = score
                        bestAlias = alias
                    }
                }
            }
            if (bestAlias != null) {
                val (lat, ambiguous) = detectLateralityForNode(
                    nodeId = node.id,
                    alias = bestAlias,
                    headerSource = normQuery,
                    bodySource = "",
                    taxonomy = taxonomy,
                )
                matches += DeterministicAnatomyMatch(
                    nodeId = node.id,
                    laterality = lat,
                    lateralityAmbiguous = ambiguous,
                    score = if (ambiguous) 0.72f else bestScore,
                    matchedAlias = bestAlias,
                )
            }
        }
        return matches
            .sortedWith(
                compareByDescending<DeterministicAnatomyMatch> {
                    val kind = taxonomy.get(it.nodeId)?.kind
                    when (kind) {
                        org.opensanum.domain.anatomy.AnatomicalNodeKind.ORGAN -> 3
                        org.opensanum.domain.anatomy.AnatomicalNodeKind.BODY_PART -> 2
                        else -> 1
                    }
                }.thenByDescending { it.score },
            )
            .distinctBy { it.nodeId to it.laterality }
            .take(4)
    }

    private fun detectLateralityForNode(
        nodeId: NodeId,
        alias: String,
        headerSource: String,
        bodySource: String,
        taxonomy: AnatomicalTaxonomy,
    ): Pair<Laterality, Boolean> {
        if (!taxonomy.isPaired(nodeId)) {
            return Laterality.NOT_APPLICABLE to false
        }
        val combined = "$headerSource $bodySource"
        // Look in a local window around the alias first
        val windows = buildList {
            var idx = combined.indexOf(alias)
            while (idx >= 0) {
                val start = (idx - 40).coerceAtLeast(0)
                val end = (idx + alias.length + 40).coerceAtMost(combined.length)
                add(combined.substring(start, end))
                idx = combined.indexOf(alias, idx + alias.length)
            }
        }
        for (window in windows) {
            val tokens = window.split(Regex("\\s+")).toSet()
            val hasBi = tokens.any { it in bilateralTokens }
            val hasRight = tokens.any { it in rightTokens }
            val hasLeft = tokens.any { it in leftTokens }
            if (hasBi || (hasRight && hasLeft)) return Laterality.BILATERAL to false
            if (hasRight) return Laterality.RIGHT to false
            if (hasLeft) return Laterality.LEFT to false
        }
        // Fallback to header-wide tokens
        val headerTokens = headerSource.split(Regex("\\s+")).toSet()
        val headerRight = headerTokens.any { it in rightTokens }
        val headerLeft = headerTokens.any { it in leftTokens }
        val headerBi = headerTokens.any { it in bilateralTokens }
        return when {
            headerBi || (headerRight && headerLeft) -> Laterality.BILATERAL to false
            headerRight -> Laterality.RIGHT to false
            headerLeft -> Laterality.LEFT to false
            else -> Laterality.NOT_APPLICABLE to true
        }
    }

    fun extractDateMillis(text: String, nowMillis: Long): Long? {
        isoDateRegex.find(text)?.let { m ->
            val y = m.groupValues[1].toIntOrNull() ?: return@let
            val mo = m.groupValues[2].toIntOrNull() ?: return@let
            val d = m.groupValues[3].toIntOrNull() ?: return@let
            toValidEpochMillis(y, mo, d, nowMillis)?.let { return it }
        }
        euDateRegex.find(text)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return@let
            val mo = m.groupValues[2].toIntOrNull() ?: return@let
            val y = m.groupValues[3].toIntOrNull() ?: return@let
            toValidEpochMillis(y, mo, d, nowMillis)?.let { return it }
        }
        return null
    }

    private fun toValidEpochMillis(year: Int, month: Int, day: Int, nowMillis: Long): Long? {
        return runCatching {
            val millis = LocalDate.of(year, month, day)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
            if (millis in 0L..(nowMillis + 86_400_000L)) millis else null
        }.getOrNull()
    }

    private fun buildCleanTitle(
        displayName: String,
        docType: ClinicalDocumentType,
        primaryMatch: DeterministicAnatomyMatch?,
    ): String? {
        val stem = displayName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
        if (stem.length >= 6 && !stem.all { it.isDigit() }) {
            return stem.take(120)
        }
        if (primaryMatch == null && docType == ClinicalDocumentType.OTHER) return null
        return stem.takeIf { it.isNotBlank() }?.take(120)
    }

    private fun containsTerm(haystack: String, term: String): Boolean {
        if (haystack.isBlank() || term.isBlank()) return false
        return if (term.contains(' ')) {
            haystack.contains(term)
        } else {
            Regex("""(?<![\p{L}\p{N}])${Regex.escape(term)}(?![\p{L}\p{N}])""").containsMatchIn(haystack)
        }
    }

    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace("·", "")
            .replace("'", " ")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
