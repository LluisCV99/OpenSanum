package org.opensanum.domain.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
