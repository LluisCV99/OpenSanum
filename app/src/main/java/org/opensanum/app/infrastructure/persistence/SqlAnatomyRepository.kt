package org.opensanum.app.infrastructure.persistence

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.opensanum.domain.anatomy.AnatomyRepository
import org.opensanum.domain.anatomy.ClassificationSource
import org.opensanum.domain.anatomy.ClassificationStatus
import org.opensanum.domain.anatomy.ClinicalConditionKind
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.anatomy.ClinicalEpisode
import org.opensanum.domain.anatomy.ClinicalEpisodeStatus
import org.opensanum.domain.anatomy.ClinicalSeverity
import org.opensanum.domain.anatomy.DocumentAnatomyLink
import org.opensanum.domain.anatomy.DocumentClinicalMetadata
import org.opensanum.domain.anatomy.DocumentEpisodeLink
import org.opensanum.domain.anatomy.EpisodeRepository
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.anatomy.RegionAiSummary
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.AnatomyLinkId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.EpisodeId

internal class SqlAnatomyRepository(
    private val dbHelper: OpenSanumDatabase,
) : AnatomyRepository, EpisodeRepository {

    override suspend fun getDocumentMetadata(documentId: DocumentId): DocumentClinicalMetadata? =
        withContext(Dispatchers.IO) {
            dbHelper.readableDatabase.query(
                "documents",
                META_COLS,
                "id = ?",
                arrayOf(documentId.value),
                null,
                null,
                null,
            ).use { c -> if (c.moveToFirst()) c.toDocumentMetadata() else null }
        }

    override suspend fun listAllDocumentMetadata(): List<DocumentClinicalMetadata> =
        withContext(Dispatchers.IO) {
            dbHelper.readableDatabase.query(
                "documents",
                META_COLS,
                null,
                null,
                null,
                null,
                "created_at DESC",
            ).use { c -> buildList { while (c.moveToNext()) add(c.toDocumentMetadata()) } }
        }

    override suspend fun upsertDocumentMetadata(metadata: DocumentClinicalMetadata) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                val values = ContentValues().apply {
                    put("clinical_title", metadata.clinicalTitle?.take(180))
                    put("document_type", metadata.documentType.name)
                    if (metadata.studyDateMillis != null) put("study_date", metadata.studyDateMillis) else putNull("study_date")
                    put("ai_summary", metadata.aiSummary?.take(4000))
                    if (metadata.aiSummaryUpdatedAt != null) put("ai_summary_updated_at", metadata.aiSummaryUpdatedAt) else putNull("ai_summary_updated_at")
                    put("classification_status", metadata.classificationStatus.name)
                    val conf = metadata.classificationConfidence
                    if (conf != null) {
                        put("classification_confidence", conf.toDouble())
                    } else {
                        putNull("classification_confidence")
                    }
                    put("classification_source", metadata.classificationSource.name)
                    put("user_locked_fields_json", JSONArray(metadata.userLockedFields.toList()).toString())
                }
                db.update("documents", values, "id = ?", arrayOf(metadata.documentId.value))
                dbHelper.bumpLocalRevision(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    override suspend fun listAnatomyLinks(documentId: DocumentId?): List<DocumentAnatomyLink> =
        withContext(Dispatchers.IO) {
            val where = if (documentId != null) "document_id = ?" else null
            val args = if (documentId != null) arrayOf(documentId.value) else null
            dbHelper.readableDatabase.query(
                "document_anatomy_links",
                LINK_COLS,
                where,
                args,
                null,
                null,
                "is_primary DESC, created_at ASC",
            ).use { c -> buildList { while (c.moveToNext()) add(c.toAnatomyLink()) } }
        }

    override suspend fun listAnatomyLinksForNode(
        nodeId: AnatomicalNodeId,
        laterality: Laterality?,
    ): List<DocumentAnatomyLink> = withContext(Dispatchers.IO) {
        val where = if (laterality != null && laterality != Laterality.NOT_APPLICABLE) {
            "node_id = ? AND (laterality = ? OR laterality = 'BILATERAL' OR laterality = 'NOT_APPLICABLE')"
        } else {
            "node_id = ?"
        }
        val args = if (laterality != null && laterality != Laterality.NOT_APPLICABLE) {
            arrayOf(nodeId.value, laterality.name)
        } else {
            arrayOf(nodeId.value)
        }
        dbHelper.readableDatabase.query(
            "document_anatomy_links",
            LINK_COLS,
            where,
            args,
            null,
            null,
            "is_primary DESC, created_at DESC",
        ).use { c -> buildList { while (c.moveToNext()) add(c.toAnatomyLink()) } }
    }

    override suspend fun replaceAnatomyLinks(documentId: DocumentId, links: List<DocumentAnatomyLink>) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                db.delete("document_anatomy_links", "document_id = ?", arrayOf(documentId.value))
                for (link in links) {
                    db.insertWithOnConflict(
                        "document_anatomy_links",
                        null,
                        link.toContentValues(),
                        SQLiteDatabase.CONFLICT_REPLACE,
                    )
                }
                dbHelper.bumpLocalRevision(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    override suspend fun upsertAnatomyLink(link: DocumentAnatomyLink) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "document_anatomy_links",
                null,
                link.toContentValues(),
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteAnatomyLink(id: AnatomyLinkId) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("document_anatomy_links", "id = ?", arrayOf(id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun getRegionAiSummary(nodeId: AnatomicalNodeId, laterality: Laterality): RegionAiSummary? =
        withContext(Dispatchers.IO) {
            val key = regionKey(nodeId, laterality)
            dbHelper.readableDatabase.query(
                "region_ai_summaries",
                arrayOf("node_id", "laterality", "summary_markdown", "source_fingerprint", "generated_at"),
                "region_key = ?",
                arrayOf(key),
                null,
                null,
                null,
            ).use { c ->
                if (!c.moveToFirst()) return@use null
                RegionAiSummary(
                    nodeId = AnatomicalNodeId(c.getString(0)),
                    laterality = runCatching { Laterality.valueOf(c.getString(1)) }.getOrDefault(Laterality.NOT_APPLICABLE),
                    summaryMarkdown = c.getString(2),
                    sourceFingerprint = c.getString(3),
                    generatedAt = c.getLong(4),
                )
            }
        }

    override suspend fun upsertRegionAiSummary(summary: RegionAiSummary) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "region_ai_summaries",
                null,
                ContentValues().apply {
                    put("region_key", regionKey(summary.nodeId, summary.laterality))
                    put("node_id", summary.nodeId.value)
                    put("laterality", summary.laterality.name)
                    put("summary_markdown", summary.summaryMarkdown)
                    put("source_fingerprint", summary.sourceFingerprint)
                    put("generated_at", summary.generatedAt)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteRegionAiSummary(nodeId: AnatomicalNodeId, laterality: Laterality) =
        withContext(Dispatchers.IO) {
            dbHelper.writableDatabase.delete(
                "region_ai_summaries",
                "region_key = ?",
                arrayOf(regionKey(nodeId, laterality)),
            )
            Unit
        }

    override suspend fun listEpisodes(
        nodeId: AnatomicalNodeId?,
        laterality: Laterality?,
        includeArchived: Boolean,
    ): List<ClinicalEpisode> = withContext(Dispatchers.IO) {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (!includeArchived) {
            clauses += "status != 'ARCHIVED'"
        }
        if (nodeId != null) {
            clauses += "primary_node_id = ?"
            args += nodeId.value
        }
        if (laterality != null && laterality != Laterality.NOT_APPLICABLE) {
            clauses += "(laterality = ? OR laterality = 'BILATERAL' OR laterality = 'NOT_APPLICABLE')"
            args += laterality.name
        }
        val where = if (clauses.isEmpty()) null else clauses.joinToString(" AND ")
        dbHelper.readableDatabase.query(
            "clinical_episodes",
            EPISODE_COLS,
            where,
            if (args.isEmpty()) null else args.toTypedArray(),
            null,
            null,
            "updated_at DESC",
        ).use { c -> buildList { while (c.moveToNext()) add(c.toEpisode()) } }
    }

    override suspend fun getEpisode(id: EpisodeId): ClinicalEpisode? = withContext(Dispatchers.IO) {
        dbHelper.readableDatabase.query(
            "clinical_episodes",
            EPISODE_COLS,
            "id = ?",
            arrayOf(id.value),
            null,
            null,
            null,
        ).use { c -> if (c.moveToFirst()) c.toEpisode() else null }
    }

    override suspend fun upsertEpisode(episode: ClinicalEpisode) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "clinical_episodes",
                null,
                episode.toContentValues(),
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteEpisode(id: EpisodeId) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("clinical_episodes", "id = ?", arrayOf(id.value))
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun listEpisodeLinks(
        documentId: DocumentId?,
        episodeId: EpisodeId?,
    ): List<DocumentEpisodeLink> = withContext(Dispatchers.IO) {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (documentId != null) {
            clauses += "document_id = ?"
            args += documentId.value
        }
        if (episodeId != null) {
            clauses += "episode_id = ?"
            args += episodeId.value
        }
        val where = if (clauses.isEmpty()) null else clauses.joinToString(" AND ")
        dbHelper.readableDatabase.query(
            "document_episode_links",
            EP_LINK_COLS,
            where,
            if (args.isEmpty()) null else args.toTypedArray(),
            null,
            null,
            "created_at DESC",
        ).use { c -> buildList { while (c.moveToNext()) add(c.toEpisodeLink()) } }
    }

    override suspend fun upsertEpisodeLink(link: DocumentEpisodeLink) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "document_episode_links",
                null,
                ContentValues().apply {
                    put("document_id", link.documentId.value)
                    put("episode_id", link.episodeId.value)
                    put("source", link.source.name)
                    put("confidence", link.confidence.toDouble())
                    put("user_confirmed", if (link.userConfirmed) 1 else 0)
                    put("created_at", link.createdAt)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            dbHelper.bumpLocalRevision(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override suspend fun deleteEpisodeLink(documentId: DocumentId, episodeId: EpisodeId) =
        withContext(Dispatchers.IO) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                db.delete(
                    "document_episode_links",
                    "document_id = ? AND episode_id = ?",
                    arrayOf(documentId.value, episodeId.value),
                )
                dbHelper.bumpLocalRevision(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

    private fun regionKey(nodeId: AnatomicalNodeId, laterality: Laterality): String =
        "${nodeId.value}:${laterality.name}"

    private fun Cursor.toDocumentMetadata(): DocumentClinicalMetadata {
        val locked = runCatching {
            val arr = JSONArray(getString(9))
            buildSet {
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
        }.getOrDefault(emptySet())
        return DocumentClinicalMetadata(
            documentId = DocumentId(getString(0)),
            clinicalTitle = if (isNull(1)) null else getString(1),
            documentType = runCatching { ClinicalDocumentType.valueOf(getString(2)) }.getOrDefault(ClinicalDocumentType.OTHER),
            studyDateMillis = if (isNull(3)) null else getLong(3),
            aiSummary = if (isNull(4)) null else getString(4),
            aiSummaryUpdatedAt = if (isNull(5)) null else getLong(5),
            classificationStatus = runCatching { ClassificationStatus.valueOf(getString(6)) }.getOrDefault(ClassificationStatus.UNCLASSIFIED),
            classificationConfidence = if (isNull(7)) null else getFloat(7),
            classificationSource = runCatching { ClassificationSource.valueOf(getString(8)) }.getOrDefault(ClassificationSource.MANUAL),
            userLockedFields = locked,
        )
    }

    private fun Cursor.toAnatomyLink() = DocumentAnatomyLink(
        id = AnatomyLinkId(getString(0)),
        documentId = DocumentId(getString(1)),
        nodeId = AnatomicalNodeId(getString(2)),
        laterality = runCatching { Laterality.valueOf(getString(3)) }.getOrDefault(Laterality.NOT_APPLICABLE),
        isPrimary = getInt(4) != 0,
        source = runCatching { ClassificationSource.valueOf(getString(5)) }.getOrDefault(ClassificationSource.MANUAL),
        confidence = getFloat(6),
        userConfirmed = getInt(7) != 0,
        createdAt = getLong(8),
    )

    private fun DocumentAnatomyLink.toContentValues() = ContentValues().apply {
        put("id", id.value)
        put("document_id", documentId.value)
        put("node_id", nodeId.value)
        put("laterality", laterality.name)
        put("is_primary", if (isPrimary) 1 else 0)
        put("source", source.name)
        put("confidence", confidence.toDouble())
        put("user_confirmed", if (userConfirmed) 1 else 0)
        put("created_at", createdAt)
    }

    private fun Cursor.toEpisode() = ClinicalEpisode(
        id = EpisodeId(getString(0)),
        title = getString(1),
        pathologyLabel = getString(2),
        conditionKind = runCatching { ClinicalConditionKind.valueOf(getString(3)) }.getOrDefault(ClinicalConditionKind.DISCOMFORT),
        severity = runCatching { ClinicalSeverity.valueOf(getString(4)) }.getOrDefault(ClinicalSeverity.MODERATE),
        status = runCatching { ClinicalEpisodeStatus.valueOf(getString(5)) }.getOrDefault(ClinicalEpisodeStatus.ACTIVE),
        primaryNodeId = AnatomicalNodeId(getString(6)),
        laterality = runCatching { Laterality.valueOf(getString(7)) }.getOrDefault(Laterality.NOT_APPLICABLE),
        onsetDateMillis = if (isNull(8)) null else getLong(8),
        resolvedDateMillis = if (isNull(9)) null else getLong(9),
        userNotes = getString(10),
        aiSummary = if (isNull(11)) null else getString(11),
        aiSummaryUpdatedAt = if (isNull(12)) null else getLong(12),
        createdAt = getLong(13),
        updatedAt = getLong(14),
    )

    private fun ClinicalEpisode.toContentValues() = ContentValues().apply {
        put("id", id.value)
        put("title", title.trim().take(160))
        put("pathology_label", pathologyLabel.trim().take(160))
        put("condition_kind", conditionKind.name)
        put("severity", severity.name)
        put("status", status.name)
        put("primary_node_id", primaryNodeId.value)
        put("laterality", laterality.name)
        if (onsetDateMillis != null) put("onset_date", onsetDateMillis) else putNull("onset_date")
        if (resolvedDateMillis != null) put("resolved_date", resolvedDateMillis) else putNull("resolved_date")
        put("user_notes", userNotes.trim().take(1000))
        put("ai_summary", aiSummary?.take(4000))
        if (aiSummaryUpdatedAt != null) put("ai_summary_updated_at", aiSummaryUpdatedAt) else putNull("ai_summary_updated_at")
        put("created_at", createdAt)
        put("updated_at", updatedAt)
    }

    private fun Cursor.toEpisodeLink() = DocumentEpisodeLink(
        documentId = DocumentId(getString(0)),
        episodeId = EpisodeId(getString(1)),
        source = runCatching { ClassificationSource.valueOf(getString(2)) }.getOrDefault(ClassificationSource.MANUAL),
        confidence = getFloat(3),
        userConfirmed = getInt(4) != 0,
        createdAt = getLong(5),
    )

    private companion object {
        val META_COLS = arrayOf(
            "id", "clinical_title", "document_type", "study_date", "ai_summary", "ai_summary_updated_at",
            "classification_status", "classification_confidence", "classification_source", "user_locked_fields_json",
        )
        val LINK_COLS = arrayOf(
            "id", "document_id", "node_id", "laterality", "is_primary", "source", "confidence", "user_confirmed", "created_at",
        )
        val EPISODE_COLS = arrayOf(
            "id", "title", "pathology_label", "condition_kind", "severity", "status", "primary_node_id", "laterality",
            "onset_date", "resolved_date", "user_notes", "ai_summary", "ai_summary_updated_at", "created_at", "updated_at",
        )
        val EP_LINK_COLS = arrayOf("document_id", "episode_id", "source", "confidence", "user_confirmed", "created_at")
    }
}
