package org.opensanum.app.infrastructure.health

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opensanum.application.health.WearableExportParser
import org.opensanum.application.health.WearableProfileHint
import org.opensanum.application.health.WearableVendor
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.HealthRepository

internal class WearableDataImporter(
    private val context: Context,
    private val healthRepository: HealthRepository,
) {
    internal data class ImportResult(
        val importedCount: Int,
        val vendorName: String,
        val filesParsed: Int,
    )

    suspend fun importUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val allObservations = mutableListOf<HealthObservation>()
        var filesParsed = 0
        var detectedVendor = WearableVendor.GENERIC
        var mergedHint = WearableProfileHint()

        for (uri in uris) {
            val name = resolveDisplayName(uri) ?: "wearable-export"
            val bytes = readBytesCapped(uri) ?: continue
            val batch = WearableExportParser.parseBytes(
                fileName = name,
                bytes = bytes,
            )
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
