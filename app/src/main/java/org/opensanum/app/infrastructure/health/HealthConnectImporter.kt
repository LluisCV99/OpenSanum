package org.opensanum.app.infrastructure.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlin.reflect.KClass
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.HealthRepository
import org.opensanum.domain.health.VerificationStatus

internal class HealthConnectImporter(
    private val context: Context,
    private val healthRepository: HealthRepository,
) {
    enum class Metric(
        val record: KClass<out Record>,
        val key: String,
        val displayLabel: String,
        val unit: String,
    ) {
        RESTING_HEART_RATE(RestingHeartRateRecord::class, "resting_heart_rate", "Resting Heart Rate", "bpm"),
        HRV(HeartRateVariabilityRmssdRecord::class, "hrv", "HRV", "ms"),
        SLEEP(SleepSessionRecord::class, "sleep", "Sleep", "h"),
        OXYGEN_SATURATION(OxygenSaturationRecord::class, "spo2", "SpO2", "%"),
        RESPIRATORY_RATE(RespiratoryRateRecord::class, "respiratory_rate", "Respiratory Rate", "rpm"),
        VO2_MAX(Vo2MaxRecord::class, "vo2_max", "VO2 Max", "mL/kg/min"),
        ENERGY_BURNED(TotalCaloriesBurnedRecord::class, "energy_burned", "Energy Burned", "kcal"),
        WEIGHT(WeightRecord::class, "weight", "Weight", "kg"),
        HEIGHT(HeightRecord::class, "height", "Height", "cm"),
        BODY_FAT(BodyFatRecord::class, "body_fat", "Body Fat", "%"),
        STEPS(StepsRecord::class, "steps", "Steps", "steps");

        val permission: String get() = HealthPermission.getReadPermission(record)
    }

    val allPermissions: Set<String>
        get() = Metric.entries.map { it.permission }.toSet()

    fun available(): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    suspend fun grantedMetricsCount(): Int {
        if (!available()) return 0
        val client = HealthConnectClient.getOrCreate(context)
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        return Metric.entries.count { it.permission in granted }
    }

    suspend fun syncAllGranted(): Int {
        if (!available()) return 0
        val client = HealthConnectClient.getOrCreate(context)
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        var total = 0
        for (metric in Metric.entries) {
            if (metric.permission in granted) {
                total += runCatching { import(metric) }.getOrDefault(0)
            }
        }
        return total
    }

    suspend fun import(metric: Metric): Int {
        check(available()) { "Health Connect unavailable" }
        val client = HealthConnectClient.getOrCreate(context)
        check(metric.permission in client.permissionController.getGrantedPermissions()) {
            "Health Connect permission not granted"
        }
        val now = Instant.now()
        val window = TimeRangeFilter.between(now.minus(60, ChronoUnit.DAYS), now)
        val observations = when (metric) {
            Metric.RESTING_HEART_RATE -> readAll(client, RestingHeartRateRecord::class, window) { entry ->
                val bpm = entry.beatsPerMinute.toDouble()
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = entry.beatsPerMinute.toString(),
                    numeric = BigDecimal.valueOf(bpm),
                    at = entry.time,
                )
            }

            Metric.HRV -> readAll(client, HeartRateVariabilityRmssdRecord::class, window) { entry ->
                val ms = entry.heartRateVariabilityMillis
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = formatOneDecimal(ms),
                    numeric = BigDecimal.valueOf(ms).setScale(1, RoundingMode.HALF_UP),
                    at = entry.time,
                )
            }

            Metric.SLEEP -> readAll(client, SleepSessionRecord::class, window) { entry ->
                val hours = Duration.between(entry.startTime, entry.endTime).toMinutes() / 60.0
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = formatOneDecimal(hours),
                    numeric = BigDecimal.valueOf(hours).setScale(2, RoundingMode.HALF_UP),
                    at = entry.endTime,
                )
            }

            Metric.OXYGEN_SATURATION -> readAll(client, OxygenSaturationRecord::class, window) { entry ->
                val pct = entry.percentage.value
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = formatOneDecimal(pct),
                    numeric = BigDecimal.valueOf(pct).setScale(1, RoundingMode.HALF_UP),
                    at = entry.time,
                )
            }

            Metric.RESPIRATORY_RATE -> readAll(client, RespiratoryRateRecord::class, window) { entry ->
                val rate = entry.rate
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = formatOneDecimal(rate),
                    numeric = BigDecimal.valueOf(rate).setScale(1, RoundingMode.HALF_UP),
                    at = entry.time,
                )
            }

            Metric.VO2_MAX -> readAll(client, Vo2MaxRecord::class, window) { entry ->
                val vo2 = entry.vo2MillilitersPerMinuteKilogram
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = formatOneDecimal(vo2),
                    numeric = BigDecimal.valueOf(vo2).setScale(1, RoundingMode.HALF_UP),
                    at = entry.time,
                )
            }

            Metric.ENERGY_BURNED -> readAll(client, TotalCaloriesBurnedRecord::class, window) { entry ->
                val kcal = entry.energy.inKilocalories
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = Math.round(kcal).toString(),
                    numeric = BigDecimal.valueOf(kcal).setScale(0, RoundingMode.HALF_UP),
                    at = entry.endTime,
                )
            }

            Metric.WEIGHT -> readAll(client, WeightRecord::class, window) { entry ->
                val kg = entry.weight.inKilograms
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = formatOneDecimal(kg),
                    numeric = BigDecimal.valueOf(kg).setScale(1, RoundingMode.HALF_UP),
                    at = entry.time,
                )
            }

            Metric.HEIGHT -> {
                val heightWindow = TimeRangeFilter.between(now.minus(3650, ChronoUnit.DAYS), now)
                readAll(client, HeightRecord::class, heightWindow) { entry ->
                    val cm = Math.round(entry.height.inMeters * 100.0).toDouble()
                    observation(
                        metric = metric,
                        id = entry.metadata.id,
                        origin = entry.metadata.dataOrigin.packageName,
                        rawValue = cm.toInt().toString(),
                        numeric = BigDecimal.valueOf(cm),
                        at = entry.time,
                    )
                }
            }

            Metric.BODY_FAT -> readAll(client, BodyFatRecord::class, window) { entry ->
                val pct = entry.percentage.value
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = formatOneDecimal(pct),
                    numeric = BigDecimal.valueOf(pct).setScale(1, RoundingMode.HALF_UP),
                    at = entry.time,
                )
            }

            Metric.STEPS -> readAll(client, StepsRecord::class, window) { entry ->
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = entry.count.toString(),
                    numeric = BigDecimal.valueOf(entry.count),
                    at = entry.endTime,
                )
            }
        }
        // Re-check permission before persisting (revocation defense)
        check(metric.permission in client.permissionController.getGrantedPermissions()) {
            "Health Connect permission revoked during import"
        }
        if (observations.isNotEmpty()) {
            healthRepository.upsertImportedObservations(observations)
        }
        val latest = observations.maxByOrNull { it.observedAt }
        if (latest?.numericValue != null && (metric == Metric.WEIGHT || metric == Metric.HEIGHT)) {
            val current = healthRepository.getHealthProfile()
            val updated = when (metric) {
                Metric.WEIGHT -> current.copy(weightKg = latest.numericValue!!.toDouble(), updatedAt = System.currentTimeMillis())
                Metric.HEIGHT -> current.copy(heightCm = latest.numericValue!!.toDouble(), updatedAt = System.currentTimeMillis())
                else -> current
            }
            healthRepository.upsertHealthProfile(updated)
        }
        return observations.size
    }

    suspend fun removeImportedRecords(): Int =
        healthRepository.deleteImportedBySourcePrefix("health-connect:")

    private suspend fun <T : Record> readAll(
        client: HealthConnectClient,
        type: KClass<T>,
        window: TimeRangeFilter,
        map: (T) -> HealthObservation,
    ): List<HealthObservation> = buildList {
        var next: String? = null
        val tokens = mutableSetOf<String>()
        do {
            val page = client.readRecords(ReadRecordsRequest(type, window, pageSize = 500, pageToken = next))
            addAll(page.records.map(map))
            next = page.pageToken
            check(size <= 10_000 && (next == null || tokens.add(next)))
        } while (next != null)
    }

    private fun observation(
        metric: Metric,
        id: String,
        origin: String,
        rawValue: String,
        numeric: BigDecimal,
        at: Instant,
    ): HealthObservation {
        val stable = UUID.nameUUIDFromBytes("health-connect:${metric.key}:$origin:$id".toByteArray(Charsets.UTF_8))
        return HealthObservation(
            id = ObservationId(stable.toString()),
            code = metric.key,
            label = metric.displayLabel,
            rawValue = rawValue,
            numericValue = numeric,
            unit = metric.unit,
            referenceRange = "",
            source = "health-connect:$origin",
            verificationStatus = VerificationStatus.IMPORTED,
            evidenceId = null,
            observedAt = at.toEpochMilli(),
        )
    }

    private fun formatOneDecimal(value: Double): String {
        val str = String.format(Locale.US, "%.1f", value)
        return if (str.endsWith(".0")) str.dropLast(2) else str
    }
}
