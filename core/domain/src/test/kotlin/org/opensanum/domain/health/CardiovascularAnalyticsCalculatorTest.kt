package org.opensanum.domain.health

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.domain.common.ObservationId

class CardiovascularAnalyticsCalculatorTest {

    private val dayMs = 86_400_000L
    private val baseTs = 1_700_000_000_000L

    private fun obs(
        code: String,
        label: String,
        value: Double,
        dayOffset: Int,
        unit: String = "",
    ): HealthObservation = HealthObservation(
        id = ObservationId("$code-$dayOffset-$value"),
        code = code,
        label = label,
        rawValue = value.toString(),
        numericValue = BigDecimal.valueOf(value),
        unit = unit,
        source = "wearable:whoop",
        verificationStatus = VerificationStatus.IMPORTED,
        observedAt = baseTs + dayOffset * dayMs,
    )

    @Test
    fun calculatesVo2MaxUthSorensenKarvonenZonesAndCardiometabolicScore() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 76.0,
            waistCm = 80.0,
        )
        val observations = (0..6).map { day ->
            obs("resting_heart_rate", "Resting Heart Rate", 52.0, day, "bpm")
        }

        val summary = CardiovascularAnalyticsCalculator.calculate(profile, observations)

        assertEquals(187, summary.maxHrBpm)
        assertEquals(52.0, summary.restingHrBpm!!, 0.1)
        assertEquals(135, summary.heartRateReserveBpm)
        assertEquals(Vo2MaxSource.ESTIMATED_UTH, summary.vo2MaxSource)
        assertEquals(55.02, summary.vo2Max!!, 0.2)
        assertEquals(Vo2MaxCategory.SUPERIOR, summary.vo2MaxCategory)

        assertEquals(5, summary.karvonenZones.size)
        val z2 = summary.karvonenZones[1]
        assertEquals(2, z2.zone)
        assertEquals(133, z2.minBpm)
        assertEquals(147, z2.maxBpm)

        assertNotNull(summary.cardiometabolicScore)
        assertEquals(CardiometabolicRating.OPTIMAL, summary.cardiometabolicRating)
        assertEquals(3, summary.cardiometabolicPillars.size)
    }

    @Test
    fun prefersMeasuredVo2MaxOverEstimate() {
        val profile = UserHealthProfile(sex = BiologicalSex.FEMALE, ageYears = 28)
        val observations = listOf(
            obs("resting_heart_rate", "Resting Heart Rate", 60.0, 0, "bpm"),
            obs("vo2_max", "VO2 Max", 44.5, 1, "mL/kg/min"),
        )
        val summary = CardiovascularAnalyticsCalculator.calculate(profile, observations)
        assertEquals(Vo2MaxSource.MEASURED, summary.vo2MaxSource)
        assertEquals(44.5, summary.vo2Max!!, 0.01)
        assertEquals(Vo2MaxCategory.EXCELLENT, summary.vo2MaxCategory)
    }

    @Test
    fun detectsHrvAutonomicStatusesAndCv() {
        val profile = UserHealthProfile(sex = BiologicalSex.MALE, ageYears = 30)
        // Baseline ~70 ms over days 0..20, then suppressed ~55 ms over days 24..30
        val fatiguedObs = (0..20).map { obs("hrv", "HRV", 70.0, it, "ms") } +
            (24..30).map { obs("hrv", "HRV", 55.0, it, "ms") }

        val fatigued = CardiovascularAnalyticsCalculator.calculate(profile, fatiguedObs)
        assertEquals(AutonomicStatus.FATIGUED, fatigued.autonomicStatus)
        assertTrue(fatigued.hrvDeltaPct!! < -12.0)

        // Primed: baseline ~60 ms, recent 7d ~72 ms with low variance
        val primedObs = (0..20).map { obs("hrv", "HRV", 60.0, it, "ms") } +
            (24..30).map { obs("hrv", "HRV", 72.0, it, "ms") }
        val primed = CardiovascularAnalyticsCalculator.calculate(profile, primedObs)
        assertEquals(AutonomicStatus.PRIMED, primed.autonomicStatus)
        assertTrue(primed.hrvCvPercent!! < 5.0)
    }

    @Test
    fun calculatesAcwrZonesForStrainAndEnergyFallback() {
        val profile = UserHealthProfile()
        // Days 0..20 strain 10.0, days 21..27 strain 16.0 -> acute ~16, chronic ~11.5 -> ACWR ~1.39 (CAUTION)
        val cautionObs = (0..20).map { obs("strain", "Day Strain", 10.0, it) } +
            (21..27).map { obs("strain", "Day Strain", 16.0, it) }

        val caution = CardiovascularAnalyticsCalculator.calculate(profile, cautionObs)
        assertEquals(WorkloadSource.STRAIN, caution.workloadSource)
        assertEquals(AcwrZone.CAUTION, caution.acwrZone)
        assertEquals(1.33, caution.acwr!!, 0.05)

        // Fallback to energy_burned when strain is absent
        val optimalEnergy = (0..27).map { obs("energy_burned", "Energy Burned", 2400.0, it, "kcal") }
        val optimal = CardiovascularAnalyticsCalculator.calculate(profile, optimalEnergy)
        assertEquals(WorkloadSource.ENERGY_BURNED, optimal.workloadSource)
        assertEquals(AcwrZone.OPTIMAL, optimal.acwrZone)
        assertEquals(1.0, optimal.acwr!!, 0.01)
    }

    @Test
    fun flagsMultiSignalPhysiologicalAnomalies() {
        val profile = UserHealthProfile()
        val normalBaseline = (0..20).flatMap { d ->
            listOf(
                obs("resting_heart_rate", "Resting Heart Rate", 54.0, d, "bpm"),
                obs("hrv", "HRV", 72.0, d, "ms"),
                obs("skin_temp", "Skin Temp", 36.2, d, "°C"),
                obs("respiratory_rate", "Respiratory Rate", 14.5, d, "rpm"),
                obs("spo2", "SpO2", 98.0, d, "%"),
            )
        }
        val shiftedRecent = (25..26).flatMap { d ->
            listOf(
                obs("resting_heart_rate", "Resting Heart Rate", 64.0, d, "bpm"),
                obs("hrv", "HRV", 48.0, d, "ms"),
                obs("skin_temp", "Skin Temp", 37.3, d, "°C"),
                obs("respiratory_rate", "Respiratory Rate", 17.5, d, "rpm"),
                obs("spo2", "SpO2", 94.0, d, "%"),
            )
        }

        val summary = CardiovascularAnalyticsCalculator.calculate(profile, normalBaseline + shiftedRecent)
        assertEquals(5, summary.anomalySignalsEvaluated)
        assertEquals(AnomalySeverity.ALERT, summary.anomalySeverity)
        assertEquals(5, summary.anomalyFlags.size)
    }

    @Test
    fun recognizesRhrVariantsAndPopulatesMaxHrWithoutRhr() {
        val ageOnly = CardiovascularAnalyticsCalculator.calculate(
            UserHealthProfile(ageYears = 30),
            emptyList(),
        )
        assertEquals(187, ageOnly.maxHrBpm)
        assertNull(ageOnly.restingHrBpm)
        assertTrue(ageOnly.karvonenZones.isEmpty())

        val localizedRhr = CardiovascularAnalyticsCalculator.calculate(
            UserHealthProfile(ageYears = 30),
            listOf(obs("custom", "Pols repòs", 56.0, 0, "bpm")),
        )
        assertEquals(56.0, localizedRhr.restingHrBpm!!, 0.1)
        assertEquals(5, localizedRhr.karvonenZones.size)
    }

    @Test
    fun handlesEmptyObservationsSafely() {
        val summary = CardiovascularAnalyticsCalculator.calculate(UserHealthProfile(), emptyList())
        assertFalse(summary.hasAnyMetric)
        assertNull(summary.vo2Max)
        assertNull(summary.acwr)
        assertTrue(summary.karvonenZones.isEmpty())
        assertEquals(AnomalySeverity.NONE, summary.anomalySeverity)
    }
}
