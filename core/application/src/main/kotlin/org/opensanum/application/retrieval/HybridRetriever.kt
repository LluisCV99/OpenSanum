package org.opensanum.application.retrieval

import java.text.Normalizer
import kotlin.math.sqrt
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.conversation.CitationRef
import org.opensanum.domain.documents.DocumentIndexPort
import org.opensanum.domain.documents.EvidenceSpan

object LocalTextVectorizer {
    private const val BUCKETS = 512

    fun embed(text: String): FloatArray {
        val vec = FloatArray(BUCKETS)
        val normalized = normalize(text)
        if (normalized.isBlank()) return vec
        val tokens = normalized.split(Regex("\\s+")).filter { it.length >= 2 }
        for (token in tokens) {
            addFeature(vec, token, 1.5f)
            if (token.length >= 3) {
                for (i in 0..token.length - 3) {
                    addFeature(vec, token.substring(i, i + 3), 1.0f)
                }
            }
        }
        var normSq = 0.0
        for (v in vec) normSq += v * v
        if (normSq > 0.0) {
            val inv = (1.0 / sqrt(normSq)).toFloat()
            for (i in vec.indices) vec[i] *= inv
        }
        return vec
    }

    fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        for (i in a.indices) dot += a[i] * b[i]
        return dot
    }

    private fun addFeature(vec: FloatArray, feature: String, weight: Float) {
        val idx = (feature.hashCode() and 0x7fffffff) % BUCKETS
        vec[idx] += weight
    }

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace("·", "")
            .replace("ß", "ss")
            .replace("œ", "oe")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
    }
}

class HybridRetriever(
    private val documentIndex: DocumentIndexPort,
) {
    suspend fun retrieve(
        query: String,
        allowedDocumentIds: Set<DocumentId>? = null,
        maxSpans: Int = 6,
    ): List<EvidenceSpan> {
        if (query.isBlank() || maxSpans <= 0) return emptyList()
        if (allowedDocumentIds != null && allowedDocumentIds.isEmpty()) return emptyList()

        val allSpans = documentIndex.listAllEvidenceSpans(limit = 500)
            .filter { allowedDocumentIds == null || it.documentId in allowedDocumentIds }
        if (allSpans.isEmpty()) return emptyList()

        val lexicalMatches = documentIndex.searchLexical(query, limit = 25)
            .filter { allowedDocumentIds == null || it.documentId in allowedDocumentIds }

        val rrfScores = linkedMapOf<String, Double>()
        val k = 60.0

        // Lexical rank contribution
        val spansByDocPage = allSpans.groupBy { it.documentId to it.pageNumber }
        lexicalMatches.forEachIndexed { rank, match ->
            val matchingSpans = spansByDocPage[match.documentId to match.pageNumber].orEmpty()
            val score = 1.0 / (k + rank + 1)
            for (span in matchingSpans) {
                rrfScores[span.id] = (rrfScores[span.id] ?: 0.0) + score
            }
        }

        // Vector cosine rank contribution
        val queryVec = LocalTextVectorizer.embed(query)
        val vectorRanked = allSpans
            .map { span -> span to LocalTextVectorizer.cosine(queryVec, LocalTextVectorizer.embed(span.excerpt)) }
            .filter { it.second > 0.02 }
            .sortedByDescending { it.second }

        vectorRanked.forEachIndexed { rank, (span, _) ->
            val score = 1.0 / (k + rank + 1)
            rrfScores[span.id] = (rrfScores[span.id] ?: 0.0) + score
        }

        val spanById = allSpans.associateBy { it.id }
        return rrfScores.entries
            .sortedByDescending { it.value }
            .take(maxSpans)
            .mapNotNull { spanById[it.key] }
    }
}

object EvidenceResolver {
    private val citationPattern = Regex("""\[(E\d+)\]""")

    data class Resolution(
        val verifiedCitations: List<CitationRef>,
        val unverifiedIds: List<String>,
    )

    fun resolve(
        modelOutput: String,
        providedSpans: Map<String, EvidenceSpan>,
    ): Resolution {
        val citedAliases = citationPattern.findAll(modelOutput)
            .map { it.groupValues[1] }
            .distinct()
            .toList()

        val verified = mutableListOf<CitationRef>()
        val unverified = mutableListOf<String>()

        for (alias in citedAliases) {
            val span = providedSpans[alias]
            if (span == null) {
                unverified += alias
            } else {
                verified += CitationRef(
                    evidenceId = alias,
                    documentId = span.documentId,
                    documentName = span.documentName,
                    pageNumber = span.pageNumber,
                    excerpt = span.excerpt.take(160),
                    verified = true,
                )
            }
        }
        return Resolution(verifiedCitations = verified, unverifiedIds = unverified)
    }
}
