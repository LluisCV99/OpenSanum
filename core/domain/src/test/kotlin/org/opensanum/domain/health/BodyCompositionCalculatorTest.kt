package org.opensanum.domain.health

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.domain.common.ObservationId

class BodyCompositionCalculatorTest {

    @Test
    fun calculatesMaleUsNavyBodyFatAndDerivedMetrics() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 78.0,
            waistCm = 85.0,
            neckCm = 38.0,
        )
        val summary = profile.bodyComposition
        assertEquals(BodyFatMethod.US_NAVY, summary.bodyFatMethod)
        assertNotNull(summary.bodyFatPercent)
        assertEquals(16.1, summary.bodyFatPercent!!, 0.3)
        assertEquals(BodyFatCategory.FITNESS, summary.bodyFatCategory)
        assertEquals(65.4, summary.leanBodyMassKg!!, 0.4)
        assertEquals(12.6, summary.fatMassKg!!, 0.4)
        assertEquals(20.2, summary.ffmi!!, 0.2)
        assertEquals(0.472, summary.waistToHeightRatio!!, 0.005)
        assertEquals(RiskBand.HEALTHY, summary.waistToHeightBand)
        assertEquals(BmrMethod.KATCH_MCARDLE, summary.bmrMethod)
        assertFalse(summary.bmiLikelyOverestimatesFat)
    }

    @Test
    fun detectsMuscularAthleteWhereBmiOverestimatesFat() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 28,
            heightCm = 180.0,
            weightKg = 90.0,
            waistCm = 80.0,
            neckCm = 41.0,
        )
        val summary = profile.bodyComposition
        assertEquals(BmiCategory.OVERWEIGHT, summary.bmiCategory)
        assertEquals(27.8, summary.bmi!!, 0.1)
        assertEquals(BodyFatMethod.US_NAVY, summary.bodyFatMethod)
        assertEquals(9.4, summary.bodyFatPercent!!, 0.4)
        assertEquals(BodyFatCategory.ATHLETIC, summary.bodyFatCategory)
        assertEquals(81.5, summary.leanBodyMassKg!!, 0.5)
        assertEquals(25.2, summary.ffmi!!, 0.3)
        assertEquals(FfmiCategory.SUPERIOR, summary.ffmiCategory)
        assertEquals(BmrMethod.KATCH_MCARDLE, summary.bmrMethod)
        assertEquals(2131.0, summary.bmrKcal!!.toDouble(), 15.0)
        assertTrue(summary.bmiLikelyOverestimatesFat)
    }

    @Test
    fun detectsMuscularAcceptableBodyFatWhereBmiOverestimatesFat() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 178.0,
            weightKg = 84.0,
            waistCm = 89.0,
            neckCm = 39.0,
        )
        val summary = profile.bodyComposition
        assertEquals(BmiCategory.OVERWEIGHT, summary.bmiCategory)
        assertEquals(BodyFatCategory.ACCEPTABLE, summary.bodyFatCategory)
        assertEquals(FfmiCategory.ABOVE_AVERAGE, summary.ffmiCategory)
        assertTrue(summary.bmiLikelyOverestimatesFat)
    }

    @Test
    fun detectsTallMuscularAcceptableBuildWhereBmiOverestimatesFat() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 195.0,
            weightKg = 96.0,
            waistCm = 95.0,
            neckCm = 42.0,
        )
        val summary = profile.bodyComposition
        assertEquals(BmiCategory.OVERWEIGHT, summary.bmiCategory)
        assertEquals(BodyFatCategory.ACCEPTABLE, summary.bodyFatCategory)
        assertTrue(summary.bmiLikelyOverestimatesFat)
    }

    @Test
    fun doesNotFlagBmiOverestimateForHigherAcceptableFatWithoutHighMuscle() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 35,
            heightCm = 180.0,
            weightKg = 85.0,
            waistCm = 96.0,
            neckCm = 38.0,
        )
        val summary = profile.bodyComposition
        assertEquals(BmiCategory.OVERWEIGHT, summary.bmiCategory)
        assertEquals(BodyFatCategory.ACCEPTABLE, summary.bodyFatCategory)
        assertEquals(RiskBand.MODERATE, summary.waistToHeightBand)
        assertFalse(summary.bmiLikelyOverestimatesFat)
    }

    @Test
    fun calculatesFemaleUsNavyBodyFatAndWhr() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.FEMALE,
            ageYears = 32,
            heightCm = 165.0,
            weightKg = 60.0,
            waistCm = 70.0,
            neckCm = 32.0,
            hipCm = 96.0,
        )
        val summary = profile.bodyComposition
        assertEquals(BodyFatMethod.US_NAVY, summary.bodyFatMethod)
        assertEquals(25.4, summary.bodyFatPercent!!, 0.4)
        assertEquals(BodyFatCategory.ACCEPTABLE, summary.bodyFatCategory)
        assertEquals(44.8, summary.leanBodyMassKg!!, 0.4)
        assertEquals(16.4, summary.ffmi!!, 0.2)
        assertEquals(0.729, summary.waistToHipRatio!!, 0.01)
        assertEquals(RiskBand.HEALTHY, summary.waistToHipBand)
    }

    @Test
    fun fallsBackToRfmWhenNeckOrHipMissing() {
        val maleProfile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            heightCm = 180.0,
            waistCm = 85.0,
        )
        val maleSummary = maleProfile.bodyComposition
        assertEquals(BodyFatMethod.RFM, maleSummary.bodyFatMethod)
        assertEquals(21.65, maleSummary.bodyFatPercent!!, 0.1)

        val femaleProfile = UserHealthProfile(
            sex = BiologicalSex.FEMALE,
            heightCm = 165.0,
            waistCm = 70.0,
        )
        val femaleSummary = femaleProfile.bodyComposition
        assertEquals(BodyFatMethod.RFM, femaleSummary.bodyFatMethod)
        assertEquals(28.86, femaleSummary.bodyFatPercent!!, 0.1)
    }

    @Test
    fun fallsBackToMifflinStJeorWhenBodyFatUnavailable() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 80.0,
        )
        val summary = profile.bodyComposition
        assertNull(summary.bodyFatPercent)
        assertEquals(BmrMethod.MIFFLIN_ST_JEOR, summary.bmrMethod)
        assertEquals(1780, summary.bmrKcal)
    }

    @Test
    fun classifiesWhtrNiceBands() {
        assertEquals(
            RiskBand.LOW,
            UserHealthProfile(heightCm = 180.0, waistCm = 68.0).bodyComposition.waistToHeightBand,
        )
        assertEquals(
            RiskBand.HEALTHY,
            UserHealthProfile(heightCm = 180.0, waistCm = 81.0).bodyComposition.waistToHeightBand,
        )
        assertEquals(
            RiskBand.MODERATE,
            UserHealthProfile(heightCm = 180.0, waistCm = 99.0).bodyComposition.waistToHeightBand,
        )
        assertEquals(
            RiskBand.HIGH,
            UserHealthProfile(heightCm = 180.0, waistCm = 117.0).bodyComposition.waistToHeightBand,
        )
    }

    @Test
    fun handlesInvalidAndUnspecifiedInputsSafely() {
        val invalid = UserHealthProfile(
            sex = BiologicalSex.MALE,
            heightCm = 180.0,
            weightKg = 80.0,
            waistCm = 35.0,
            neckCm = 40.0,
        ).bodyComposition
        assertNull(invalid.bodyFatPercent)
        assertNull(invalid.leanBodyMassKg)

        val unspecified = UserHealthProfile(
            sex = BiologicalSex.UNSPECIFIED,
            heightCm = 180.0,
            weightKg = 80.0,
            waistCm = 85.0,
            neckCm = 38.0,
        ).bodyComposition
        assertNull(unspecified.bodyFatPercent)
        assertNull(unspecified.bmrKcal)
        assertNotNull(unspecified.bmi)
        assertNotNull(unspecified.waistToHeightRatio)
    }

    @Test
    fun calculatesJacksonPollock3And7SiteSkinfolds() {
        val jp3Male = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 82.0,
            skinfoldChestMm = 10.0,
            skinfoldAbdomenMm = 18.0,
            skinfoldThighMm = 14.0,
        ).bodyComposition
        assertEquals(BodyFatMethod.JACKSON_POLLOCK_3, jp3Male.bodyFatMethod)
        assertNotNull(jp3Male.bodyFatPercent)
        assertTrue(jp3Male.bodyFatPercent!! in 11.0..15.0)

        val jp7Female = UserHealthProfile(
            sex = BiologicalSex.FEMALE,
            ageYears = 29,
            heightCm = 165.0,
            weightKg = 60.0,
            skinfoldChestMm = 12.0,
            skinfoldMidaxillaryMm = 13.0,
            skinfoldTricepsMm = 16.0,
            skinfoldSubscapularMm = 14.0,
            skinfoldAbdomenMm = 18.0,
            skinfoldSuprailiacMm = 15.0,
            skinfoldThighMm = 20.0,
        ).bodyComposition
        assertEquals(BodyFatMethod.JACKSON_POLLOCK_7, jp7Female.bodyFatMethod)
        assertNotNull(jp7Female.bodyFatPercent)
        assertTrue(jp7Female.bodyFatPercent!! in 18.0..24.0)
    }

    @Test
    fun calculatesBia7DayAverageAndIgnoresManualOrStaleObservations() {
        val now = 1_750_000_000_000L
        val day = 86_400_000L
        val obs = listOf(
            HealthObservation(
                id = ObservationId("hc-1"),
                code = "body_fat",
                label = "Body Fat",
                rawValue = "16.0",
                numericValue = BigDecimal("16.0"),
                unit = "%",
                source = "health-connect:com.samsung.shealth",
                verificationStatus = VerificationStatus.IMPORTED,
                observedAt = now - day,
            ),
            HealthObservation(
                id = ObservationId("hc-2"),
                code = "body_fat",
                label = "Body Fat",
                rawValue = "17.0",
                numericValue = BigDecimal("17.0"),
                unit = "%",
                source = "health-connect:com.withings",
                verificationStatus = VerificationStatus.IMPORTED,
                observedAt = now - 3 * day,
            ),
            // Outside 7-day window relative to latest (now - 1d)
            HealthObservation(
                id = ObservationId("hc-old"),
                code = "body_fat",
                label = "Body Fat",
                rawValue = "25.0",
                numericValue = BigDecimal("25.0"),
                unit = "%",
                source = "health-connect:com.withings",
                verificationStatus = VerificationStatus.IMPORTED,
                observedAt = now - 20 * day,
            ),
            // Manual log must be ignored by BIA aggregation
            HealthObservation(
                id = ObservationId("man-1"),
                code = "body_fat",
                label = "Body Fat",
                rawValue = "30.0",
                numericValue = BigDecimal("30.0"),
                unit = "%",
                source = "manual",
                verificationStatus = VerificationStatus.CONFIRMED,
                observedAt = now,
            ),
        )
        val summary = BodyCompositionCalculator.calculate(
            profile = UserHealthProfile(sex = BiologicalSex.MALE, heightCm = 180.0, weightKg = 80.0),
            observations = obs,
            nowMillis = now,
        )
        assertEquals(BodyFatMethod.BIA_HEALTH_CONNECT, summary.bodyFatMethod)
        assertEquals(16.5, summary.bodyFatPercent!!, 0.05)
        assertEquals(2, summary.bodyFatEstimates.first { it.method == BodyFatMethod.BIA_HEALTH_CONNECT }.sampleCount)

        // Stale >60d should be ignored
        val staleSummary = BodyCompositionCalculator.calculate(
            profile = UserHealthProfile(sex = BiologicalSex.MALE, heightCm = 180.0, weightKg = 80.0),
            observations = obs,
            nowMillis = now + 90 * day,
        )
        assertNull(staleSummary.bodyFatPercent)
    }

    @Test
    fun calculatesCovertBaileyYmcaAndTapeConsensus() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 85.0,
            waistCm = 86.0,
            neckCm = 40.0,
            hipCm = 98.0,
            wristCm = 17.5,
            forearmCm = 30.5,
        )
        val summary = BodyCompositionCalculator.calculate(profile)
        assertEquals(BodyFatMethod.TAPE_CONSENSUS, summary.bodyFatMethod)
        assertTrue(summary.bodyFatEstimates.any { it.method == BodyFatMethod.US_NAVY })
        assertTrue(summary.bodyFatEstimates.any { it.method == BodyFatMethod.COVERT_BAILEY })
        assertTrue(summary.bodyFatEstimates.any { it.method == BodyFatMethod.YMCA })
        assertNotNull(summary.bodyFatRangeMin)
        assertNotNull(summary.bodyFatRangeMax)
        assertTrue(summary.bodyFatRangeMax!! >= summary.bodyFatRangeMin!!)
    }

    @Test
    fun appliesPersonalDexaCalibrationOffsetAndPreferredMethodOverride() {
        val baseProfile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 178.0,
            weightKg = 84.0,
            waistCm = 89.0,
            neckCm = 39.0,
            skinfoldChestMm = 12.0,
            skinfoldAbdomenMm = 20.0,
            skinfoldThighMm = 15.0,
        )
        val uncalibrated = BodyCompositionCalculator.calculate(
            baseProfile.copy(preferredBodyFatMethod = BodyFatMethodPreference.US_NAVY),
        )
        val navyRaw = uncalibrated.bodyFatPercent!!

        // Calibrate with DEXA = 15.6% when Navy was ~18.7%
        val calibrated = BodyCompositionCalculator.calculate(
            baseProfile.copy(
                preferredBodyFatMethod = BodyFatMethodPreference.US_NAVY,
                referenceBodyFatPercent = 15.6,
                referenceBodyFatSource = "DEXA",
                referenceBaselineEstimatePercent = navyRaw,
            ),
        )
        assertEquals(BodyFatMethod.US_NAVY, calibrated.bodyFatMethod)
        assertEquals(15.6, calibrated.bodyFatPercent!!, 0.05)
        assertEquals("DEXA", calibrated.calibrationSource)
        assertEquals(15.6 - navyRaw, calibrated.calibrationOffsetPercent!!, 0.05)

        // When waist drops later, calibrated estimate tracks the drop
        val leaner = BodyCompositionCalculator.calculate(
            baseProfile.copy(
                waistCm = 85.0,
                preferredBodyFatMethod = BodyFatMethodPreference.US_NAVY,
                referenceBodyFatPercent = 15.6,
                referenceBodyFatSource = "DEXA",
                referenceBaselineEstimatePercent = navyRaw,
            ),
        )
        assertTrue(leaner.bodyFatPercent!! < 15.6)

        // Offset clamp check (±10%)
        val clamped = BodyCompositionCalculator.calculate(
            baseProfile.copy(
                preferredBodyFatMethod = BodyFatMethodPreference.US_NAVY,
                referenceBodyFatPercent = 5.0,
                referenceBodyFatSource = "DEXA",
                referenceBaselineEstimatePercent = 25.0,
            ),
        )
        assertEquals(-10.0, clamped.calibrationOffsetPercent!!, 0.001)
    }
}
