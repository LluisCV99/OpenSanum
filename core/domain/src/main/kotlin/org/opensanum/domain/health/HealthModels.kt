package org.opensanum.domain.health

import java.math.BigDecimal
import org.opensanum.domain.common.MedicationId
import org.opensanum.domain.common.MemoryId
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.common.ProposalId

enum class VerificationStatus {
    CONFIRMED,
    IMPORTED,
    UNVERIFIED_OCR,
}

enum class BiologicalSex {
    MALE,
    FEMALE,
    UNSPECIFIED,
}

enum class BodyFatMethodPreference {
    AUTO,
    JACKSON_POLLOCK_7,
    JACKSON_POLLOCK_3,
    BIA_HEALTH_CONNECT,
    TAPE_CONSENSUS,
    US_NAVY,
    COVERT_BAILEY,
    YMCA,
    RFM,
    REFERENCE_SCAN,
}

enum class BodyRegion {
    HEAD,
    NECK,
    CHEST,
    LEFT_SHOULDER,
    RIGHT_SHOULDER,
    LEFT_ARM,
    RIGHT_ARM,
    ABDOMEN,
    LOWER_BACK,
    PELVIS,
    LEFT_KNEE,
    RIGHT_KNEE,
    LEFT_FOOT,
    RIGHT_FOOT,
}

data class UserHealthProfile(
    val sex: BiologicalSex = BiologicalSex.UNSPECIFIED,
    val ageYears: Int? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val neckCm: Double? = null,
    val hipCm: Double? = null,
    val wristCm: Double? = null,
    val forearmCm: Double? = null,
    val skinfoldChestMm: Double? = null,
    val skinfoldAbdomenMm: Double? = null,
    val skinfoldThighMm: Double? = null,
    val skinfoldTricepsMm: Double? = null,
    val skinfoldSuprailiacMm: Double? = null,
    val skinfoldMidaxillaryMm: Double? = null,
    val skinfoldSubscapularMm: Double? = null,
    val referenceBodyFatPercent: Double? = null,
    val referenceBodyFatSource: String = "",
    val referenceBaselineEstimatePercent: Double? = null,
    val preferredBodyFatMethod: BodyFatMethodPreference = BodyFatMethodPreference.AUTO,
    val bloodType: String = "",
    val allergiesSummary: String = "",
    val conditionsSummary: String = "",
    val surgeriesHistory: String = "",
    val familyHistory: String = "",
    val updatedAt: Long = 0L,
) {
    val bmi: Double?
        get() = if (heightCm != null && heightCm > 50.0 && weightKg != null && weightKg > 10.0) {
            weightKg / ((heightCm / 100.0) * (heightCm / 100.0))
        } else {
            null
        }

    val bodyComposition: BodyCompositionSummary
        get() = BodyCompositionCalculator.calculate(this)
}

data class BodySymptomEntry(
    val region: BodyRegion,
    val severity: Int,
    val note: String,
    val updatedAt: Long,
)

data class HealthObservation(
    val id: ObservationId,
    val code: String,
    val label: String,
    val rawValue: String,
    val numericValue: BigDecimal? = null,
    val unit: String = "",
    val referenceRange: String = "",
    val source: String,
    val verificationStatus: VerificationStatus,
    val evidenceId: String? = null,
    val observedAt: Long,
)

enum class MedicationStatus {
    ACTIVE,
    PAUSED,
    STOPPED,
}

data class MedicationRecord(
    val id: MedicationId,
    val name: String,
    val dosage: String,
    val schedule: String,
    val source: String,
    val status: MedicationStatus,
    val userConfirmed: Boolean,
    val updatedAt: Long,
)

data class MemoryItem(
    val id: MemoryId,
    val category: String,
    val content: String,
    val source: String,
    val enabled: Boolean = true,
    val updatedAt: Long,
)

data class ConsentRecord(
    val purpose: String,
    val granted: Boolean,
    val updatedAt: Long,
)

enum class ProposalKind {
    HEALTH_OBSERVATION,
    MEDICATION,
    MEMORY_FACT,
    DOCUMENT_TAG,
    DOCUMENT_CLASSIFICATION,
    PROFILE_UPDATE,
}

data class BodyCompositionSnapshot(
    val id: String,
    val recordedAt: Long,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val neckCm: Double? = null,
    val hipCm: Double? = null,
    val wristCm: Double? = null,
    val forearmCm: Double? = null,
    val bodyFatPercent: Double? = null,
    val bodyFatMethod: String = "",
    val leanBodyMassKg: Double? = null,
    val fatMassKg: Double? = null,
    val ffmi: Double? = null,
    val source: String = "profile",
)

enum class ProposalStatus {
    PENDING,
    CONFIRMED,
    REJECTED,
    EXPIRED,
}

data class PendingProposal(
    val id: ProposalId,
    val principalLabel: String,
    val kind: ProposalKind,
    val title: String,
    val summary: String,
    val payloadJson: String,
    val payloadHash: String,
    val createdAt: Long,
    val expiresAt: Long,
    val status: ProposalStatus,
)

interface HealthRepository {
    suspend fun listObservations(labelFilter: String? = null, fromMillis: Long? = null, toMillis: Long? = null): List<HealthObservation>
    suspend fun addManualObservation(
        label: String,
        rawValue: String,
        unit: String = "",
        referenceRange: String = "",
        observedAt: Long? = null,
    ): HealthObservation
    suspend fun upsertImportedObservations(entries: List<HealthObservation>)
    suspend fun deleteObservation(id: ObservationId)
    suspend fun deleteImportedBySourcePrefix(prefix: String): Int

    suspend fun listBodyCompositionHistory(limit: Int = 90): List<BodyCompositionSnapshot> = emptyList()
    suspend fun recordBodyCompositionSnapshot(snapshot: BodyCompositionSnapshot) {}
    suspend fun deleteBodyCompositionSnapshot(id: String) {}

    suspend fun listMedications(): List<MedicationRecord>
    suspend fun upsertMedication(record: MedicationRecord)
    suspend fun deleteMedication(id: MedicationId)

    suspend fun getHealthProfile(): UserHealthProfile = UserHealthProfile()
    suspend fun upsertHealthProfile(profile: UserHealthProfile) {}
    suspend fun listBodySymptoms(): List<BodySymptomEntry> = emptyList()
    suspend fun upsertBodySymptom(entry: BodySymptomEntry) {}
    suspend fun deleteBodySymptom(region: BodyRegion) {}
}

interface MemoryRepository {
    suspend fun listMemoryItems(onlyEnabled: Boolean = false): List<MemoryItem>
    suspend fun upsertMemoryItem(item: MemoryItem)
    suspend fun deleteMemoryItem(id: MemoryId)
    suspend fun purgeAllMemory()
    suspend fun listConsents(): List<ConsentRecord>
    suspend fun setConsent(purpose: String, granted: Boolean, updatedAt: Long)
}

interface ProposalRepository {
    suspend fun listPendingProposals(nowMillis: Long): List<PendingProposal>
    suspend fun createProposal(proposal: PendingProposal)
    suspend fun updateProposalStatus(id: ProposalId, status: ProposalStatus)
}
