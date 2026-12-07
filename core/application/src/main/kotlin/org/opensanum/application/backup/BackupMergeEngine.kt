package org.opensanum.application.backup

import java.util.UUID

data class MergeableRecord(
    val id: String,
    val contentHash: String,
    val parentId: String? = null,
)

data class MergeOutcome(
    val idMapping: Map<String, String>,
    val insertedIds: List<String>,
    val deduplicatedCount: Int,
    val conflictCount: Int,
)

object BackupMergeEngine {

    fun verifyRevisionUnchanged(previewRevision: Long, currentRevision: Long): Boolean =
        previewRevision == currentRevision

    /**
     * Deterministically resolves ID collisions between existing and incoming records.
     * - Same ID + same contentHash -> deduplicated (no duplicate inserted).
     * - Same ID + different contentHash -> assigned a deterministic UUID derived from (id + contentHash),
     *   preserving parent references and remaining idempotent if resumed after interruption.
     */
    fun resolveMerge(
        existing: List<MergeableRecord>,
        incoming: List<MergeableRecord>,
        priorMapping: Map<String, String> = emptyMap(),
    ): MergeOutcome {
        val existingById = existing.associateBy { it.id }
        val mapping = LinkedHashMap<String, String>(priorMapping)
        val inserted = mutableListOf<String>()
        var deduplicated = 0
        var conflicts = 0

        for (item in incoming) {
            val mappedId = mapping[item.id] ?: run {
                val current = existingById[item.id]
                when {
                    current == null -> item.id
                    current.contentHash == item.contentHash -> {
                        deduplicated++
                        item.id
                    }
                    else -> {
                        conflicts++
                        UUID.nameUUIDFromBytes("${item.id}:${item.contentHash}".toByteArray(Charsets.UTF_8)).toString()
                    }
                }
            }
            mapping[item.id] = mappedId
            val currentAtMapped = existingById[mappedId]
            if (currentAtMapped == null) {
                inserted += mappedId
            } else if (currentAtMapped.contentHash == item.contentHash && mappedId != item.id) {
                // Already inserted during an interrupted previous run -> idempotent skip
                deduplicated++
            }
        }
        return MergeOutcome(
            idMapping = mapping,
            insertedIds = inserted,
            deduplicatedCount = deduplicated,
            conflictCount = conflicts,
        )
    }
}
