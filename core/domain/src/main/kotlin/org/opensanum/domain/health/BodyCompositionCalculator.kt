package org.opensanum.domain.health

import kotlin.math.log10
import kotlin.math.roundToInt

enum class BodyFatMethod {
    US_NAVY,
    RFM,
}

enum class BodyFatCategory {
    ESSENTIAL,
    ATHLETIC,
    FITNESS,
    ACCEPTABLE,
    HIGH,
}

enum class FfmiCategory {
    BELOW_AVERAGE,
    AVERAGE,
    ABOVE_AVERAGE,
    ATHLETIC,
    SUPERIOR,
}

enum class RiskBand {
    LOW,
    HEALTHY,
    MODERATE,
    HIGH,
}

enum class BmrMethod {
    KATCH_MCARDLE,
    MIFFLIN_ST_JEOR,
}

enum class BmiCategory {
    UNDERWEIGHT,
    NORMAL,
    OVERWEIGHT,
    OBESE,
}

data class BodyCompositionSummary(
    val bodyFatPercent: Double? = null,
    val bodyFatMethod: BodyFatMethod? = null,
    val bodyFatCategory: BodyFatCategory? = null,
    val rfmPercent: Double? = null,
    val leanBodyMassKg: Double? = null,
    val fatMassKg: Double? = null,
    val ffmi: Double? = null,
    val normalizedFfmi: Double? = null,
    val ffmiCategory: FfmiCategory? = null,
    val waistToHeightRatio: Double? = null,
    val waistToHeightBand: RiskBand? = null,
    val waistToHipRatio: Double? = null,
    val waistToHipBand: RiskBand? = null,
    val bmrKcal: Int? = null,
    val bmrMethod: BmrMethod? = null,
    val bmi: Double? = null,
    val bmiCategory: BmiCategory? = null,
    val bmiLikelyOverestimatesFat: Boolean = false,
) {
    val hasAnyMetric: Boolean
        get() = bodyFatPercent != null ||
            waistToHeightRatio != null ||
            waistToHipRatio != null ||
            bmrKcal != null ||
            bmi != null
}

/**
 * Pure-Kotlin anthropometric body composition calculator.
 * Uses metric (cm, kg) equations: U.S. Navy (Hodgdon & Beckett 1984),
 * Relative Fat Mass (Woolcott & Bergman 2018), FFMI, WHtR (NICE 2022),
 * WHR (WHO), Katch-McArdle BMR, and Mifflin-St Jeor BMR.
 */
object BodyCompositionCalculator {

    fun calculate(profile: UserHealthProfile): BodyCompositionSummary {
        val sex = profile.sex
        val heightCm = profile.heightCm?.takeIf { it.isFinite() }
        val weightKg = profile.weightKg?.takeIf { it.isFinite() }
        val waistCm = profile.waistCm?.takeIf { it.isFinite() }
        val neckCm = profile.neckCm?.takeIf { it.isFinite() }
        val hipCm = profile.hipCm?.takeIf { it.isFinite() }
        val ageYears = profile.ageYears

        val bmi = profile.bmi?.takeIf { it.isFinite() }
        val bmiCategory = bmi?.let(::classifyBmi)

        val navyBf = computeUsNavyBodyFat(sex, heightCm, waistCm, neckCm, hipCm)
        val rfmBf = computeRfm(sex, heightCm, waistCm)

        val bodyFatPercent: Double?
        val bodyFatMethod: BodyFatMethod?
        if (navyBf != null) {
            bodyFatPercent = navyBf
            bodyFatMethod = BodyFatMethod.US_NAVY
        } else if (rfmBf != null) {
            bodyFatPercent = rfmBf
            bodyFatMethod = BodyFatMethod.RFM
        } else {
            bodyFatPercent = null
            bodyFatMethod = null
        }

        val bodyFatCategory = bodyFatPercent?.let { classifyBodyFat(sex, it) }

        val validWeightKg = weightKg?.takeIf { it > 10.0 }
        val fatMassKg = if (bodyFatPercent != null && validWeightKg != null) {
            validWeightKg * (bodyFatPercent / 100.0)
        } else {
            null
        }
        val leanBodyMassKg = if (fatMassKg != null && validWeightKg != null) {
            validWeightKg - fatMassKg
        } else {
            null
        }

        val validHeightCm = heightCm?.takeIf { it in 100.0..250.0 }
        val ffmi: Double?
        val normalizedFfmi: Double?
        val ffmiCategory: FfmiCategory?
        if (leanBodyMassKg != null && validHeightCm != null) {
            val hM = validHeightCm / 100.0
            val rawFfmi = leanBodyMassKg / (hM * hM)
            val normFfmi = rawFfmi + 6.1 * (1.80 - hM)
            ffmi = rawFfmi
            normalizedFfmi = normFfmi
            ffmiCategory = classifyFfmi(sex, normFfmi)
        } else {
            ffmi = null
            normalizedFfmi = null
            ffmiCategory = null
        }

        val validWaistCm = waistCm?.takeIf { it in 40.0..220.0 }
        val validHipCm = hipCm?.takeIf { it in 50.0..220.0 }

        val waistToHeightRatio = if (validWaistCm != null && validHeightCm != null) {
            validWaistCm / validHeightCm
        } else {
            null
        }
        val waistToHeightBand = waistToHeightRatio?.let(::classifyWhtr)

        val waistToHipRatio = if (validWaistCm != null && validHipCm != null) {
            validWaistCm / validHipCm
        } else {
            null
        }
        val waistToHipBand = waistToHipRatio?.let { classifyWhr(sex, it) }

        val (bmrKcal, bmrMethod) = computeBmr(
            sex = sex,
            ageYears = ageYears,
            heightCm = validHeightCm,
            weightKg = validWeightKg,
            leanBodyMassKg = leanBodyMassKg,
        )

        val highMuscleMass = ffmiCategory in setOf(
            FfmiCategory.ATHLETIC,
            FfmiCategory.SUPERIOR,
        )
        val aboveAverageMuscle = ffmiCategory == FfmiCategory.ABOVE_AVERAGE ||
            (ffmi != null && (
                (sex == BiologicalSex.MALE && ffmi >= 20.0) ||
                    (sex == BiologicalSex.FEMALE && ffmi >= 15.5)
                ))
        val healthyAcceptableWithMuscle = bodyFatCategory == BodyFatCategory.ACCEPTABLE &&
            (
                highMuscleMass ||
                    (
                        aboveAverageMuscle &&
                            (
                                waistToHeightBand in setOf(RiskBand.LOW, RiskBand.HEALTHY) ||
                                    (sex == BiologicalSex.MALE && bodyFatPercent != null && bodyFatPercent < 21.0) ||
                                    (sex == BiologicalSex.FEMALE && bodyFatPercent != null && bodyFatPercent < 28.0)
                                )
                        )
                )
        val bmiLikelyOverestimatesFat = bmi != null &&
            bmi >= 25.0 &&
            (
                bodyFatCategory in setOf(
                    BodyFatCategory.ESSENTIAL,
                    BodyFatCategory.ATHLETIC,
                    BodyFatCategory.FITNESS,
                ) || healthyAcceptableWithMuscle
                )

        return BodyCompositionSummary(
            bodyFatPercent = bodyFatPercent,
            bodyFatMethod = bodyFatMethod,
            bodyFatCategory = bodyFatCategory,
            rfmPercent = rfmBf,
            leanBodyMassKg = leanBodyMassKg,
            fatMassKg = fatMassKg,
            ffmi = ffmi,
            normalizedFfmi = normalizedFfmi,
            ffmiCategory = ffmiCategory,
            waistToHeightRatio = waistToHeightRatio,
            waistToHeightBand = waistToHeightBand,
            waistToHipRatio = waistToHipRatio,
            waistToHipBand = waistToHipBand,
            bmrKcal = bmrKcal,
            bmrMethod = bmrMethod,
            bmi = bmi,
            bmiCategory = bmiCategory,
            bmiLikelyOverestimatesFat = bmiLikelyOverestimatesFat,
        )
    }

    private fun computeUsNavyBodyFat(
        sex: BiologicalSex,
        heightCm: Double?,
        waistCm: Double?,
        neckCm: Double?,
        hipCm: Double?,
    ): Double? {
        if (heightCm == null || heightCm !in 100.0..250.0) return null
        if (waistCm == null || waistCm !in 40.0..220.0) return null
        if (neckCm == null || neckCm !in 20.0..80.0) return null

        val density = when (sex) {
            BiologicalSex.MALE -> {
                val diff = waistCm - neckCm
                if (diff <= 5.0) return null
                1.0324 - 0.19077 * log10(diff) + 0.15456 * log10(heightCm)
            }
            BiologicalSex.FEMALE -> {
                if (hipCm == null || hipCm !in 50.0..220.0) return null
                val sum = waistCm + hipCm - neckCm
                if (sum <= 10.0) return null
                1.29579 - 0.35004 * log10(sum) + 0.22100 * log10(heightCm)
            }
            BiologicalSex.UNSPECIFIED -> return null
        }

        if (!density.isFinite() || density <= 0.0) return null
        val bf = 495.0 / density - 450.0
        return bf.takeIf { it.isFinite() && it in 2.0..70.0 }
    }

    private fun computeRfm(
        sex: BiologicalSex,
        heightCm: Double?,
        waistCm: Double?,
    ): Double? {
        if (heightCm == null || heightCm !in 100.0..250.0) return null
        if (waistCm == null || waistCm !in 40.0..220.0) return null

        val rfm = when (sex) {
            BiologicalSex.MALE -> 64.0 - 20.0 * (heightCm / waistCm)
            BiologicalSex.FEMALE -> 76.0 - 20.0 * (heightCm / waistCm)
            BiologicalSex.UNSPECIFIED -> return null
        }
        return rfm.takeIf { it.isFinite() && it in 2.0..70.0 }
    }

    private fun computeBmr(
        sex: BiologicalSex,
        ageYears: Int?,
        heightCm: Double?,
        weightKg: Double?,
        leanBodyMassKg: Double?,
    ): Pair<Int?, BmrMethod?> {
        if (leanBodyMassKg != null && leanBodyMassKg > 0.0) {
            val kcal = (370.0 + 21.6 * leanBodyMassKg).roundToInt()
            if (kcal > 0) return kcal to BmrMethod.KATCH_MCARDLE
        }
        if (weightKg != null && heightCm != null && ageYears != null && ageYears in 10..120) {
            val kcal = when (sex) {
                BiologicalSex.MALE -> (10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears + 5.0).roundToInt()
                BiologicalSex.FEMALE -> (10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears - 161.0).roundToInt()
                BiologicalSex.UNSPECIFIED -> return null to null
            }
            if (kcal > 0) return kcal to BmrMethod.MIFFLIN_ST_JEOR
        }
        return null to null
    }

    private fun classifyBmi(bmi: Double): BmiCategory = when {
        bmi < 18.5 -> BmiCategory.UNDERWEIGHT
        bmi < 25.0 -> BmiCategory.NORMAL
        bmi < 30.0 -> BmiCategory.OVERWEIGHT
        else -> BmiCategory.OBESE
    }

    private fun classifyBodyFat(sex: BiologicalSex, bf: Double): BodyFatCategory? = when (sex) {
        BiologicalSex.MALE -> when {
            bf < 6.0 -> BodyFatCategory.ESSENTIAL
            bf < 14.0 -> BodyFatCategory.ATHLETIC
            bf < 18.0 -> BodyFatCategory.FITNESS
            bf < 25.0 -> BodyFatCategory.ACCEPTABLE
            else -> BodyFatCategory.HIGH
        }
        BiologicalSex.FEMALE -> when {
            bf < 14.0 -> BodyFatCategory.ESSENTIAL
            bf < 21.0 -> BodyFatCategory.ATHLETIC
            bf < 25.0 -> BodyFatCategory.FITNESS
            bf < 32.0 -> BodyFatCategory.ACCEPTABLE
            else -> BodyFatCategory.HIGH
        }
        BiologicalSex.UNSPECIFIED -> null
    }

    private fun classifyFfmi(sex: BiologicalSex, normalizedFfmi: Double): FfmiCategory? = when (sex) {
        BiologicalSex.MALE -> when {
            normalizedFfmi < 18.0 -> FfmiCategory.BELOW_AVERAGE
            normalizedFfmi < 20.0 -> FfmiCategory.AVERAGE
            normalizedFfmi < 22.0 -> FfmiCategory.ABOVE_AVERAGE
            normalizedFfmi < 24.0 -> FfmiCategory.ATHLETIC
            else -> FfmiCategory.SUPERIOR
        }
        BiologicalSex.FEMALE -> when {
            normalizedFfmi < 14.0 -> FfmiCategory.BELOW_AVERAGE
            normalizedFfmi < 15.5 -> FfmiCategory.AVERAGE
            normalizedFfmi < 17.0 -> FfmiCategory.ABOVE_AVERAGE
            normalizedFfmi < 19.0 -> FfmiCategory.ATHLETIC
            else -> FfmiCategory.SUPERIOR
        }
        BiologicalSex.UNSPECIFIED -> null
    }

    private fun classifyWhtr(whtr: Double): RiskBand = when {
        whtr < 0.40 -> RiskBand.LOW
        whtr < 0.50 -> RiskBand.HEALTHY
        whtr < 0.60 -> RiskBand.MODERATE
        else -> RiskBand.HIGH
    }

    private fun classifyWhr(sex: BiologicalSex, whr: Double): RiskBand? = when (sex) {
        BiologicalSex.MALE -> when {
            whr < 0.90 -> RiskBand.HEALTHY
            whr < 1.00 -> RiskBand.MODERATE
            else -> RiskBand.HIGH
        }
        BiologicalSex.FEMALE -> when {
            whr < 0.80 -> RiskBand.HEALTHY
            whr < 0.85 -> RiskBand.MODERATE
            else -> RiskBand.HIGH
        }
        BiologicalSex.UNSPECIFIED -> null
    }
}
