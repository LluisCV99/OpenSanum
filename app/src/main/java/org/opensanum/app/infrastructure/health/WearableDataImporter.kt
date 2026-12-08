package org.opensanum.app.infrastructure.health

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opensanum.app.infrastructure.preferences.AppPreferences
import org.opensanum.application.health.WearableExportParser
import org.opensanum.application.health.WearableProfileHint
import org.opensanum.application.health.WearableVendor
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.HealthRepository

internal class WearableDataImporter(
    private val context: Context,
    private val healthRepository: HealthRepository,
    private val preferences: AppPreferences,
) {
    internal data class ImportResult(
        val importedCount: Int,
        val vendorName: String,
        val filesParsed: Int,
    )

    internal data class FolderSyncResult(
        val importedCount: Int,
        val vendorName: String,
        val fileName: String?,
        val skipped: Boolean,
    )

    fun linkedFolderLabel(): String? {
        if (preferences.wearableSyncTreeUri.isNullOrBlank()) return null
        return preferences.wearableSyncFolderLabel.ifBlank { "Backup folder" }
    }

    fun lastSyncedAt(): Long = preferences.wearableSyncLastSyncedAt

    fun linkBackupFolder(treeUri: Uri): String {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val label = docId.substringAfterLast(':').substringAfterLast('/').ifBlank { "OpenStrap Backups" }
        preferences.wearableSyncTreeUri = treeUri.toString()
        preferences.wearableSyncFolderLabel = label
        preferences.wearableSyncLastFingerprint = ""
        return label
    }

    fun unlinkBackupFolder() {
        val rawUri = preferences.wearableSyncTreeUri
        if (!rawUri.isNullOrBlank()) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(rawUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        preferences.wearableSyncTreeUri = null
        preferences.wearableSyncFolderLabel = ""
        preferences.wearableSyncLastFingerprint = ""
        preferences.wearableSyncLastSyncedAt = 0L
    }

    suspend fun syncLinkedFolder(force: Boolean = false): FolderSyncResult = withContext(Dispatchers.IO) {
        val rawTree = preferences.wearableSyncTreeUri ?: return@withContext FolderSyncResult(
            importedCount = 0,
            vendorName = WearableVendor.OPENSTRAP.displayName,
            fileName = null,
            skipped = true,
        )
        val treeUri = Uri.parse(rawTree)
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext FolderSyncResult(0, WearableVendor.OPENSTRAP.displayName, null, skipped = true)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

        data class CandidateFile(
            val docId: String,
            val name: String,
            val lastModified: Long,
            val size: Long,
            val isDbBackup: Boolean,
        )

        val candidates = mutableListOf<CandidateFile>()
        runCatching {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null,
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue

                    val lower = name.lowercase(Locale.US)
                    if (lower.endsWith(".partial")) continue

                    val isDb = lower.endsWith(".db.gz") ||
                        lower.endsWith(".db") ||
                        lower.endsWith(".sqlite.gz") ||
                        lower.endsWith(".sqlite")
                    val isExport = lower.endsWith(".noopbak") ||
                        lower.endsWith(".zip") ||
                        lower.endsWith(".json") ||
                        lower.endsWith(".csv") ||
                        lower.endsWith(".tsv")
                    if (!isDb && !isExport) continue

                    val lastMod = if (c.isNull(3)) 0L else c.getLong(3)
                    val size = if (c.isNull(4)) 0L else c.getLong(4)
                    candidates += CandidateFile(docId, name, lastMod, size, isDb)
                }
            }
        }

        if (candidates.isEmpty()) {
            return@withContext FolderSyncResult(0, WearableVendor.OPENSTRAP.displayName, null, skipped = false)
        }

        val best = candidates.sortedWith(
            compareByDescending<CandidateFile> { it.isDbBackup }
                .thenByDescending { it.lastModified }
                .thenByDescending { it.name },
        ).first()

        val fingerprint = "${best.docId}|${best.size}|${best.lastModified}"
        if (!force && fingerprint == preferences.wearableSyncLastFingerprint) {
            return@withContext FolderSyncResult(0, WearableVendor.OPENSTRAP.displayName, best.name, skipped = true)
        }

        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, best.docId)
        val res = importUris(listOf(docUri))
        preferences.wearableSyncLastFingerprint = fingerprint
        preferences.wearableSyncLastSyncedAt = System.currentTimeMillis()

        FolderSyncResult(
            importedCount = res.importedCount,
            vendorName = res.vendorName,
            fileName = best.name,
            skipped = false,
        )
    }

    suspend fun importUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val allObservations = mutableListOf<HealthObservation>()
        var filesParsed = 0
        var detectedVendor = WearableVendor.GENERIC
        var mergedHint = WearableProfileHint()

        for (uri in uris) {
            val name = resolveDisplayName(uri) ?: "wearable-export"
            val bytes = readBytesCapped(uri) ?: continue
            val batch = if (OpenStrapSqliteReader.isSqliteOrGzipBackup(name, bytes)) {
                val sqliteBatch = OpenStrapSqliteReader.readFromBytes(context, name, bytes)
                if (sqliteBatch.observations.isNotEmpty() || sqliteBatch.profileHint != WearableProfileHint()) {
                    sqliteBatch
                } else {
                    WearableExportParser.parseBytes(fileName = name, bytes = bytes)
                }
            } else {
                WearableExportParser.parseBytes(fileName = name, bytes = bytes)
            }
            if (batch.observations.isNotEmpty() || batch.profileHint != WearableProfileHint()) {
                allObservations += batch.observations
                filesParsed += batch.filesParsed
                if (detectedVendor == WearableVendor.GENERIC && batch.vendor != WearableVendor.GENERIC) {
                    detectedVendor = batch.vendor
                }
                mergedHint = WearableProfileHint(
                    sex = batch.profileHint.sex ?: mergedHint.sex,
                    ageYears = batch.profileHint.ageYears ?: mergedHint.ageYears,
                    heightCm = batch.profileHint.heightCm ?: mergedHint.heightCm,
                    weightKg = batch.profileHint.weightKg ?: mergedHint.weightKg,
                )
            }
        }

        val deduped = allObservations.associateBy { it.id.value }.values.toList()
        if (deduped.isNotEmpty()) {
            healthRepository.upsertImportedObservations(deduped)
        }
        if (mergedHint != WearableProfileHint()) {
            val current = healthRepository.getHealthProfile()
            healthRepository.upsertHealthProfile(
                current.copy(
                    sex = if (current.sex != BiologicalSex.UNSPECIFIED) current.sex else (mergedHint.sex ?: current.sex),
                    ageYears = current.ageYears ?: mergedHint.ageYears,
                    heightCm = mergedHint.heightCm ?: current.heightCm,
                    weightKg = mergedHint.weightKg ?: current.weightKg,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }

        ImportResult(
            importedCount = deduped.size,
            vendorName = detectedVendor.displayName,
            filesParsed = filesParsed,
        )
    }

    suspend fun removeWearableImports(): Int =
        healthRepository.deleteImportedBySourcePrefix("wearable:")

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.take(120) else null
        }
    }.getOrNull()

    private fun readBytesCapped(uri: Uri): ByteArray? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buf)
                if (read < 0) break
                total += read
                if (total > MAX_IMPORT_BYTES) throw IOException("Wearable export exceeds 64 MB limit")
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }

    private companion object {
        const val MAX_IMPORT_BYTES = 64L * 1024 * 1024
    }
}
