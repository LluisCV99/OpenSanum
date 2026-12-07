package org.opensanum.app.infrastructure.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.math.BigDecimal
import java.time.Instant
import java.time.temporal.ChronoUnit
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
    enum class Metric(val record: KClass<out Record>, val key: String) {
        WEIGHT(WeightRecord::class, "weight"),
        HEIGHT(HeightRecord::class, "height"),
        STEPS(StepsRecord::class, "steps");

        val permission: String get() = HealthPermission.getReadPermission(record)
    }

    fun available(): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    suspend fun import(metric: Metric): Int {
        check(available()) { "Health Connect unavailable" }
        val client = HealthConnectClient.getOrCreate(context)
        check(metric.permission in client.permissionController.getGrantedPermissions()) {
            "Health Connect permission not granted"
        }
        val now = Instant.now()
        val window = TimeRangeFilter.between(now.minus(30, ChronoUnit.DAYS), now)
        val observations = when (metric) {
            Metric.WEIGHT -> readAll(client, WeightRecord::class, window) { entry ->
                val kg = entry.weight.inKilograms
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = "$kg",
                    numeric = BigDecimal.valueOf(kg),
                    unit = "kg",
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
                        rawValue = "${cm.toInt()}",
                        numeric = BigDecimal.valueOf(cm),
                        unit = "cm",
                        at = entry.time,
                    )
                }
            }

            Metric.STEPS -> readAll(client, StepsRecord::class, window) { entry ->
                observation(
                    metric = metric,
                    id = entry.metadata.id,
                    origin = entry.metadata.dataOrigin.packageName,
                    rawValue = entry.count.toString(),
                    numeric = BigDecimal.valueOf(entry.count),
                    unit = "steps",
                    at = entry.endTime,
                )
            }
        }
        // Re-check permission before persisting (revocation defense)
        check(metric.permission in client.permissionController.getGrantedPermissions()) {
            "Health Connect permission revoked during import"
        }
        healthRepository.upsertImportedObservations(observations)
        val latest = observations.maxByOrNull { it.observedAt }
        if (latest?.numericValue != null && (metric == Metric.WEIGHT || metric == Metric.HEIGHT)) {
            val current = healthRepository.getHealthProfile()
            val updated = when (metric) {
                Metric.WEIGHT -> current.copy(weightKg = latest.numericValue!!.toDouble(), updatedAt = System.currentTimeMillis())
                Metric.HEIGHT -> current.copy(heightCm = latest.numericValue!!.toDouble(), updatedAt = System.currentTimeMillis())
                Metric.STEPS -> current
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
        unit: String,
        at: Instant,
    ): HealthObservation {
        val stable = UUID.nameUUIDFromBytes("health-connect:${metric.key}:$origin:$id".toByteArray(Charsets.UTF_8))
        return HealthObservation(
            id = ObservationId(stable.toString()),
            code = metric.key,
            label = metric.key,
            rawValue = rawValue,
            numericValue = numeric,
            unit = unit,
            referenceRange = "",
            source = "health-connect:$origin",
            verificationStatus = VerificationStatus.IMPORTED,
            evidenceId = null,
            observedAt = at.toEpochMilli(),
        )
    }
}
