package org.opensanum.domain.documents

import org.opensanum.domain.anatomy.ClassificationSource
import org.opensanum.domain.anatomy.ClassificationStatus
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.common.DocumentId

enum class DocumentOcrStatus {
    PENDING,
    INDEXING,
    INDEXED,
    FAILED,
}

data class HealthDocument(
    val id: DocumentId,
    val displayName: String,
    val mime: String,
    val sizeBytes: Long,
    val sha256: String,
    val pageCount: Int,
    val ocrStatus: DocumentOcrStatus,
    val tags: List<String> = emptyList(),
    val createdAt: Long,
    val clinicalTitle: String? = null,
    val documentType: ClinicalDocumentType = ClinicalDocumentType.OTHER,
    val studyDateMillis: Long? = null,
    val aiSummary: String? = null,
    val aiSummaryUpdatedAt: Long? = null,
    val classificationStatus: ClassificationStatus = ClassificationStatus.UNCLASSIFIED,
    val classificationConfidence: Float? = null,
    val classificationSource: ClassificationSource = ClassificationSource.MANUAL,
    val userLockedFields: Set<String> = emptySet(),
) {
    val effectiveTitle: String
        get() = clinicalTitle?.takeIf { it.isNotBlank() } ?: displayName

    val effectiveDateMillis: Long
        get() = studyDateMillis ?: createdAt
}

data class DocumentPage(
    val documentId: DocumentId,
    val pageNumber: Int,
    val extractedText: String,
    val extractorVersion: String,
)

data class EvidenceSpan(
    val id: String,
    val documentId: DocumentId,
    val documentName: String,
    val pageNumber: Int,
    val startOffset: Int,
    val endOffset: Int,
    val excerpt: String,
    val sourceSha256: String,
    val extractorVersion: String,
)

data class DocumentSearchMatch(
    val documentId: DocumentId,
    val documentName: String,
    val pageNumber: Int,
    val excerpt: String,
    val score: Double = 1.0,
)

interface DocumentRepository {
    suspend fun listDocuments(): List<HealthDocument>
    suspend fun getDocument(id: DocumentId): HealthDocument?
    suspend fun updateOcrStatus(id: DocumentId, status: DocumentOcrStatus, pageCount: Int? = null)
    suspend fun renameDocument(id: DocumentId, newDisplayName: String) {}
    suspend fun addTag(id: DocumentId, tag: String)
    suspend fun deleteDocument(id: DocumentId)
}

interface DocumentIndexPort {
    suspend fun getPages(documentId: DocumentId): List<DocumentPage>
    suspend fun getEvidenceSpans(documentId: DocumentId): List<EvidenceSpan>
    suspend fun listAllEvidenceSpans(limit: Int = 500): List<EvidenceSpan>
    suspend fun searchLexical(query: String, limit: Int = 20): List<DocumentSearchMatch>
}
