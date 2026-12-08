package org.opensanum.domain.health

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Vo2MaxSource {
    MEASURED,
    ESTIMATED_UTH,
}

enum class Vo2MaxCategory {
    POOR,
    FAIR,
    GOOD,
    EXCELLENT,
    SUPERIOR,
}

enum class AutonomicStatus {
    PRIMED,
    BALANCED,
    STRAINED,
    FATIGUED,
}

enum class AcwrZone {
    UNDERLOAD,
    OPTIMAL,
    CAUTION,
    OVERLOAD,
}

enum class WorkloadSource {
    STRAIN,
    ENERGY_BURNED,
}

enum class AnomalySignal {
    RHR_ELEVATED,
    HRV_SUPPRESSED,
    SKIN_TEMP_ELEVATED,
    RESP_RATE_ELEVATED,
    SPO2_LOW,
}

enum class AnomalySeverity {
    NONE,
    WATCH,
    ALERT,
}

enum class CardiometabolicRating {
    OPTIMAL,
    GOOD,
    MODERATE,
    ATTENTION,
}

enum class CardiometabolicPillar {
    RESTING_HR,
    VO2_MAX,
    WHTR,
}

data class HeartRateZone(
    val zone: Int,
    val minPct: Int,
    val maxPct: Int,
    val minBpm: Int,
    val maxBpm: Int,
)

data class PhysiologicalAnomalyFlag(
    val signal: AnomalySignal,
    val currentValue: Double,
    val baselineValue: Double,
    val delta: Double,
    val unit: String,
)

data class PillarScore(
    val pillar: CardiometabolicPillar,
    val score: Int,
)

data class CardiovascularSummary(
    val restingHrBpm: Double? = null,
    val restingHrBaselineBpm: Double? = null,
    val restingHrDeltaBpm: Double? = null,
    val maxHrBpm: Int? = null,
    val heartRateReserveBpm: Int? = null,
    val karvonenZones: List<HeartRateZone> = emptyList(),
    val vo2Max: Double? = null,
    val vo2MaxSource: Vo2MaxSource? = null,
    val vo2MaxCategory: Vo2MaxCategory? = null,
    val hrv7dAvgMs: Double? = null,
    val hrvBaselineMs: Double? = null,
    val hrvDeltaPct: Double? = null,
    val hrvCvPercent: Double? = null,
    val autonomicStatus: AutonomicStatus? = null,
    val acwr: Double? = null,
    val acwrZone: AcwrZone? = null,
    val acuteLoad7d: Double? = null,
    val chronicLoad28d: Double? = null,
    val workloadSource: WorkloadSource? = null,
    val anomalySeverity: AnomalySeverity = AnomalySeverity.NONE,
    val anomalyFlags: List<PhysiologicalAnomalyFlag> = emptyList(),
    val anomalySignalsEvaluated: Int = 0,
    val cardiometabolicScore: Int? = null,
    val cardiometabolicRating: CardiometabolicRating? = null,
    val cardiometabolicPillars: List<PillarScore> = emptyList(),
) {
    val hasAnyMetric: Boolean
        get() = vo2Max != null ||
            karvonenZones.isNotEmpty() ||
            hrv7dAvgMs != null ||
            acwr != null ||
            restingHrBpm != null ||
            cardiometabolicScore != null
}

/**
 * Pure-Kotlin cardiovascular & autonomic analytics engine.
 * Computes Uth-Sorensen VO2 max, Tanaka HRmax & Karvonen zones,
 * 7d vs 60d HRV baseline & CV%, ACWR (7d:28d), multi-signal
 * physiological anomaly watch, and cardiometabolic composite score.
 */
object CardiovascularAnalyticsCalculator {

    private const val DAY_MS = 86_400_000L

    fun calculate(
        profile: UserHealthProfile,
        observations: List<HealthObservation>,
    ): CardiovascularSummary {
        val rhrSeries = extractSeries(observations, 30.0..130.0) { code, label ->
            code == "resting_heart_rate" || code == "rhr" || code == "resting_hr" ||
                "resting heart" in label || "resting hr" in label || "resting_hr" in label ||
                label in setOf("rhr", "rhr_bpm", "resting_bpm") ||
                "fc repos" in label || "fc repòs" in label || "fc reposo" in label ||
                "pols repos" in label || "pols repòs" in label || "pulso reposo" in label ||
                "ruhepuls" in label || "ruhe-hf" in label || "fc au repos" in label
        }
        val hrvSeries = extractSeries(observations, 5.0..300.0) { code, label ->
            code == "hrv" || code == "rmssd" ||
                "hrv" in label || "rmssd" in label || "vfc" in label
        }
        val vo2Series = extractSeries(observations, 15.0..95.0) { code, label ->
            code == "vo2_max" || code == "vo2max" || "vo2" in label
        }
        val strainSeries = extractSeries(observations, 0.0..25.0) { code, label ->
            code == "strain" || "strain" in label
        }
        val energySeries = extractSeries(observations, 200.0..10_000.0) { code, label ->
            code == "energy_burned" || "energy burned" in label || "calories" in label
        }
        val skinTempSeries = extractSeries(observations, 25.0..42.0) { code, label ->
            code == "skin_temp" || "skin temp" in label
        }
        val respSeries = extractSeries(observations, 6.0..40.0) { code, label ->
            code == "respiratory_rate" || "respirat" in label
        }
        val spo2Series = extractSeries(observations, 70.0..100.0) { code, label ->
            code == "spo2" || "spo2" in label || "oxygen" in label
        }

        val maxHrBpm = profile.ageYears?.takeIf { it in 10..110 }?.let { age ->
            (208.0 - 0.7 * age).roundToInt()
        }

        // 1. Resting HR (7d avg or latest) & 60d baseline
        val restingHrBpm: Double?
        val restingHrBaselineBpm: Double?
        val restingHrDeltaBpm: Double?
        if (rhrSeries.isNotEmpty()) {
            val latestTs = rhrSeries.last().first
            val recent7d = rhrSeries.filter { it.first >= latestTs - 7L * DAY_MS }.map { it.second }
            val rhrVal = if (recent7d.isNotEmpty()) recent7d.average() else rhrSeries.last().second
            restingHrBpm = rhrVal

            val base60d = rhrSeries.filter { it.first >= latestTs - 60L * DAY_MS }
            if (base60d.size >= 3 && (base60d.last().first - base60d.first().first) >= 2L * DAY_MS) {
                val baseAvg = base60d.map { it.second }.average()
                restingHrBaselineBpm = baseAvg
                restingHrDeltaBpm = rhrVal - baseAvg
            } else {
                restingHrBaselineBpm = null
                restingHrDeltaBpm = null
            }
        } else {
            restingHrBpm = null
            restingHrBaselineBpm = null
            restingHrDeltaBpm = null
        }

        // 2. VO2 Max (Measured or Estimated Uth-Sorensen)
        val vo2Max: Double?
        val vo2MaxSource: Vo2MaxSource?
        if (vo2Series.isNotEmpty()) {
            vo2Max = vo2Series.last().second
            vo2MaxSource = Vo2MaxSource.MEASURED
        } else if (maxHrBpm != null && restingHrBpm != null && restingHrBpm > 0.0) {
            val estimated = 15.3 * maxHrBpm / restingHrBpm
            if (estimated.isFinite() && estimated in 15.0..85.0) {
                vo2Max = estimated
                vo2MaxSource = Vo2MaxSource.ESTIMATED_UTH
            } else {
                vo2Max = null
                vo2MaxSource = null
            }
        } else {
            vo2Max = null
            vo2MaxSource = null
        }
        val vo2MaxCategory = if (vo2Max != null) {
            classifyVo2Max(profile.sex, profile.ageYears, vo2Max)
        } else {
            null
        }

        // 3. HRR & Karvonen Zones (Z1-Z5)
        val heartRateReserveBpm: Int?
        val karvonenZones: List<HeartRateZone>
        if (maxHrBpm != null && restingHrBpm != null) {
            val hrr = maxHrBpm - restingHrBpm.roundToInt()
            if (hrr >= 40) {
                heartRateReserveBpm = hrr
                val bands = listOf(
                    50 to 60,
                    60 to 70,
                    70 to 80,
                    80 to 90,
                    90 to 100,
                )
                karvonenZones = bands.mapIndexed { idx, (minPct, maxPct) ->
                    HeartRateZone(
                        zone = idx + 1,
                        minPct = minPct,
                        maxPct = maxPct,
                        minBpm = (restingHrBpm + (minPct / 100.0) * hrr).roundToInt(),
                        maxBpm = (restingHrBpm + (maxPct / 100.0) * hrr).roundToInt(),
                    )
                }
            } else {
                heartRateReserveBpm = null
                karvonenZones = emptyList()
            }
        } else {
            heartRateReserveBpm = null
            karvonenZones = emptyList()
        }

        // 4. Autonomic HRV Baseline (7d vs 60d + CV%)
        val hrv7dAvgMs: Double?
        val hrvBaselineMs: Double?
        val hrvDeltaPct: Double?
        val hrvCvPercent: Double?
        val autonomicStatus: AutonomicStatus?
        if (hrvSeries.isNotEmpty()) {
            val latestTs = hrvSeries.last().first
            val hrv7d = hrvSeries.filter { it.first >= latestTs - 7L * DAY_MS }.map { it.second }
            val avg7d = if (hrv7d.isNotEmpty()) hrv7d.average() else hrvSeries.last().second
            hrv7dAvgMs = avg7d

            if (hrv7d.size >= 3 && avg7d > 0.0) {
                hrvCvPercent = (stdDev(hrv7d) / avg7d) * 100.0
            } else {
                hrvCvPercent = null
            }

            val hrvBase = hrvSeries.filter { it.first >= latestTs - 60L * DAY_MS }
            if (hrvBase.size >= 3 && (hrvBase.last().first - hrvBase.first().first) >= 2L * DAY_MS) {
                val baseAvg = hrvBase.map { it.second }.average()
                hrvBaselineMs = baseAvg
                val deltaPct = if (baseAvg > 0.0) ((avg7d - baseAvg) / baseAvg) * 100.0 else null
                hrvDeltaPct = deltaPct
                autonomicStatus = if (deltaPct != null) {
                    when {
                        deltaPct < -12.0 -> AutonomicStatus.FATIGUED
                        deltaPct < -5.0 -> AutonomicStatus.STRAINED
                        deltaPct >= 5.0 && (hrvCvPercent == null || hrvCvPercent <= 12.0) -> AutonomicStatus.PRIMED
                        else -> AutonomicStatus.BALANCED
                    }
                } else {
                    null
                }
            } else {
                hrvBaselineMs = null
                hrvDeltaPct = null
                autonomicStatus = null
            }
        } else {
            hrv7dAvgMs = null
            hrvBaselineMs = null
            hrvDeltaPct = null
            hrvCvPercent = null
            autonomicStatus = null
        }

        // 5. ACWR (7d vs 28d)
        val workload = selectWorkloadSeries(strainSeries, energySeries)
        val acwr: Double?
        val acwrZone: AcwrZone?
        val acuteLoad7d: Double?
        val chronicLoad28d: Double?
        val workloadSource: WorkloadSource?
        if (workload != null) {
            val (series, source) = workload
            val latestTs = series.last().first
            val acute = series.filter { it.first >= latestTs - 7L * DAY_MS }.map { it.second }
            val chronic = series.filter { it.first >= latestTs - 28L * DAY_MS }.map { it.second }
            val acuteAvg = acute.average()
            val chronicAvg = chronic.average()
            if (chronicAvg > 0.0) {
                val ratio = acuteAvg / chronicAvg
                acwr = ratio
                acuteLoad7d = acuteAvg
                chronicLoad28d = chronicAvg
                workloadSource = source
                acwrZone = when {
                    ratio < 0.80 -> AcwrZone.UNDERLOAD
                    ratio <= 1.30 -> AcwrZone.OPTIMAL
                    ratio <= 1.50 -> AcwrZone.CAUTION
                    else -> AcwrZone.OVERLOAD
                }
            } else {
                acwr = null
                acwrZone = null
                acuteLoad7d = null
                chronicLoad28d = null
                workloadSource = null
            }
        } else {
            acwr = null
            acwrZone = null
            acuteLoad7d = null
            chronicLoad28d = null
            workloadSource = null
        }

        // 6. Physiological Anomaly Watch
        val flags = mutableListOf<PhysiologicalAnomalyFlag>()
        var signalsEvaluated = 0

        evaluateSignal(rhrSeries)?.let { (recent, base, sd) ->
            signalsEvaluated++
            val delta = recent - base
            if (delta >= max(3.5, 1.5 * sd)) {
                flags += PhysiologicalAnomalyFlag(AnomalySignal.RHR_ELEVATED, recent, base, delta, "bpm")
            }
        }
        evaluateSignal(hrvSeries)?.let { (recent, base, sd) ->
            signalsEvaluated++
            val delta = recent - base
            if (base > 0.0 && delta / base <= -0.15 && (sd == 0.0 || base - recent >= 1.2 * sd)) {
                flags += PhysiologicalAnomalyFlag(AnomalySignal.HRV_SUPPRESSED, recent, base, delta, "ms")
            }
        }
        evaluateSignal(skinTempSeries)?.let { (recent, base, _) ->
            signalsEvaluated++
            val delta = recent - base
            if (delta >= 0.5) {
                flags += PhysiologicalAnomalyFlag(AnomalySignal.SKIN_TEMP_ELEVATED, recent, base, delta, "°C")
            }
        }
        evaluateSignal(respSeries)?.let { (recent, base, _) ->
            signalsEvaluated++
            val delta = recent - base
            if (delta >= 1.5) {
                flags += PhysiologicalAnomalyFlag(AnomalySignal.RESP_RATE_ELEVATED, recent, base, delta, "rpm")
            }
        }
        evaluateSignal(spo2Series)?.let { (recent, base, _) ->
            signalsEvaluated++
            val delta = recent - base
            if (recent < 95.0 || base - recent >= 2.0) {
                flags += PhysiologicalAnomalyFlag(AnomalySignal.SPO2_LOW, recent, base, delta, "%")
            }
        }

        val anomalySeverity = when {
            flags.size >= 2 -> AnomalySeverity.ALERT
            flags.size == 1 -> AnomalySeverity.WATCH
            else -> AnomalySeverity.NONE
        }

        // 7. Cardiometabolic Composite Score (RHR + VO2 max + WHtR)
        val pillars = mutableListOf<PillarScore>()
        if (restingHrBpm != null) {
            val rhrScore = when {
                restingHrBpm < 55.0 -> 95
                restingHrBpm <= 65.0 -> 80
                restingHrBpm <= 75.0 -> 60
                restingHrBpm <= 85.0 -> 35
                else -> 15
            }
            pillars += PillarScore(CardiometabolicPillar.RESTING_HR, rhrScore)
        }
        if (vo2MaxCategory != null) {
            val vo2Score = when (vo2MaxCategory) {
                Vo2MaxCategory.SUPERIOR -> 98
                Vo2MaxCategory.EXCELLENT -> 85
                Vo2MaxCategory.GOOD -> 70
                Vo2MaxCategory.FAIR -> 48
                Vo2MaxCategory.POOR -> 25
            }
            pillars += PillarScore(CardiometabolicPillar.VO2_MAX, vo2Score)
        }
        profile.bodyComposition.waistToHeightBand?.let { band ->
            val whtrScore = when (band) {
                RiskBand.HEALTHY -> 92
                RiskBand.LOW -> 78
                RiskBand.MODERATE -> 52
                RiskBand.HIGH -> 25
            }
            pillars += PillarScore(CardiometabolicPillar.WHTR, whtrScore)
        }

        val cardiometabolicScore = if (pillars.size >= 2) {
            pillars.map { it.score }.average().roundToInt().coerceIn(0, 100)
        } else {
            null
        }
        val cardiometabolicRating = cardiometabolicScore?.let { score ->
            when {
                score >= 80 -> CardiometabolicRating.OPTIMAL
                score >= 65 -> CardiometabolicRating.GOOD
                score >= 45 -> CardiometabolicRating.MODERATE
                else -> CardiometabolicRating.ATTENTION
            }
        }

        return CardiovascularSummary(
            restingHrBpm = restingHrBpm,
            restingHrBaselineBpm = restingHrBaselineBpm,
            restingHrDeltaBpm = restingHrDeltaBpm,
            maxHrBpm = maxHrBpm,
            heartRateReserveBpm = heartRateReserveBpm,
            karvonenZones = karvonenZones,
            vo2Max = vo2Max,
            vo2MaxSource = vo2MaxSource,
            vo2MaxCategory = vo2MaxCategory,
            hrv7dAvgMs = hrv7dAvgMs,
            hrvBaselineMs = hrvBaselineMs,
            hrvDeltaPct = hrvDeltaPct,
            hrvCvPercent = hrvCvPercent,
            autonomicStatus = autonomicStatus,
            acwr = acwr,
            acwrZone = acwrZone,
            acuteLoad7d = acuteLoad7d,
            chronicLoad28d = chronicLoad28d,
            workloadSource = workloadSource,
            anomalySeverity = anomalySeverity,
            anomalyFlags = flags,
            anomalySignalsEvaluated = signalsEvaluated,
            cardiometabolicScore = cardiometabolicScore,
            cardiometabolicRating = cardiometabolicRating,
            cardiometabolicPillars = pillars,
        )
    }

    private fun extractSeries(
        observations: List<HealthObservation>,
        bounds: ClosedFloatingPointRange<Double>,
        matcher: (codeLower: String, labelLower: String) -> Boolean,
    ): List<Pair<Long, Double>> {
        return observations
            .asSequence()
            .filter { obs ->
                val codeLower = obs.code.lowercase(Locale.US)
                val labelLower = obs.label.lowercase(Locale.US)
                matcher(codeLower, labelLower)
            }
            .mapNotNull { obs ->
                val num = obs.numericValue?.toDouble() ?: return@mapNotNull null
                if (!num.isFinite() || num !in bounds) return@mapNotNull null
                obs.observedAt to num
            }
            .sortedBy { it.first }
            .toList()
    }

    private fun selectWorkloadSeries(
        strainSeries: List<Pair<Long, Double>>,
        energySeries: List<Pair<Long, Double>>,
    ): Pair<List<Pair<Long, Double>>, WorkloadSource>? {
        if (hasWorkloadCoverage(strainSeries)) {
            return strainSeries to WorkloadSource.STRAIN
        }
        if (hasWorkloadCoverage(energySeries)) {
            return energySeries to WorkloadSource.ENERGY_BURNED
        }
        return null
    }

    private fun hasWorkloadCoverage(series: List<Pair<Long, Double>>): Boolean {
        if (series.size < 5) return false
        val latestTs = series.last().first
        val span = latestTs - series.first().first
        if (span < 10L * DAY_MS) return false
        val acuteCount = series.count { it.first >= latestTs - 7L * DAY_MS }
        return acuteCount >= 2
    }

    private fun evaluateSignal(series: List<Pair<Long, Double>>): Triple<Double, Double, Double>? {
        if (series.size < 5) return null
        val latestTs = series.last().first
        val window60 = series.filter { it.first >= latestTs - 60L * DAY_MS }
        if (window60.size < 5) return null
        val recentPts = window60.filter { it.first >= latestTs - 2L * DAY_MS }.map { it.second }
        val recent = if (recentPts.isNotEmpty()) recentPts.average() else window60.last().second
        val baseVals = window60.map { it.second }
        val baseline = baseVals.average()
        val sd = stdDev(baseVals)
        return Triple(recent, baseline, sd)
    }

    private fun stdDev(values: List<Double>): Double {
        if (values.size < 2) return 0.0
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size
        return sqrt(abs(variance))
    }

    private fun classifyVo2Max(
        sex: BiologicalSex,
        ageYears: Int?,
        vo2: Double,
    ): Vo2MaxCategory? {
        if (sex == BiologicalSex.UNSPECIFIED) return null
        val age = ageYears ?: 35
        val cutoffs = when (sex) {
            BiologicalSex.MALE -> when {
                age < 30 -> listOf(38.0, 44.0, 51.0, 56.0)
                age < 40 -> listOf(35.0, 41.0, 48.0, 53.0)
                age < 50 -> listOf(32.0, 38.0, 45.0, 50.0)
                age < 60 -> listOf(29.0, 35.0, 41.0, 46.0)
                else -> listOf(26.0, 32.0, 37.0, 42.0)
            }
            BiologicalSex.FEMALE -> when {
                age < 30 -> listOf(32.0, 37.0, 43.0, 49.0)
                age < 40 -> listOf(30.0, 35.0, 41.0, 46.0)
                age < 50 -> listOf(28.0, 33.0, 38.0, 43.0)
                age < 60 -> listOf(25.0, 30.0, 35.0, 40.0)
                else -> listOf(22.0, 27.0, 32.0, 36.0)
            }
            BiologicalSex.UNSPECIFIED -> return null
        }
        return when {
            vo2 < cutoffs[0] -> Vo2MaxCategory.POOR
            vo2 < cutoffs[1] -> Vo2MaxCategory.FAIR
            vo2 < cutoffs[2] -> Vo2MaxCategory.GOOD
            vo2 < cutoffs[3] -> Vo2MaxCategory.EXCELLENT
            else -> Vo2MaxCategory.SUPERIOR
        }
    }
}
