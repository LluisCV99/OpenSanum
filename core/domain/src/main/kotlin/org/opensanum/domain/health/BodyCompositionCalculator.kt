package org.opensanum.domain.health

import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt

enum class BodyFatMethod {
    REFERENCE_SCAN,
    JACKSON_POLLOCK_7,
    JACKSON_POLLOCK_3,
    BIA_HEALTH_CONNECT,
    TAPE_CONSENSUS,
    US_NAVY,
    COVERT_BAILEY,
    YMCA,
    RFM,
}

data class BodyFatEstimate(
    val method: BodyFatMethod,
    val percent: Double,
    val sampleCount: Int? = null,
)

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
    val uncalibratedBodyFatPercent: Double? = null,
    val calibrationOffsetPercent: Double? = null,
    val calibrationSource: String? = null,
    val bodyFatEstimates: List<BodyFatEstimate> = emptyList(),
    val bodyFatRangeMin: Double? = null,
    val bodyFatRangeMax: Double? = null,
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
 * Pure-Kotlin anthropometric & multi-source body composition calculator.
 * Supports Jackson-Pollock 7-site and 3-site skinfold calipers (Siri equation),
 * 7-day rolling BIA average from Health Connect/wearables, U.S. Navy, Covert Bailey,
 * YMCA, RFM, Tape Consensus, personal reference scan calibration (DEXA/InBody),
 * FFMI, WHtR (NICE 2022), WHR (WHO), Katch-McArdle BMR, and Mifflin-St Jeor BMR.
 */
object BodyCompositionCalculator {

    private const val DAY_MILLIS = 86_400_000L

    fun calculate(
        profile: UserHealthProfile,
        observations: List<HealthObservation> = emptyList(),
        nowMillis: Long? = null,
    ): BodyCompositionSummary {
        val sex = profile.sex
        val heightCm = profile.heightCm?.takeIf { it.isFinite() }
        val weightKg = profile.weightKg?.takeIf { it.isFinite() }
        val waistCm = profile.waistCm?.takeIf { it.isFinite() }
        val neckCm = profile.neckCm?.takeIf { it.isFinite() }
        val hipCm = profile.hipCm?.takeIf { it.isFinite() }
        val wristCm = profile.wristCm?.takeIf { it.isFinite() }
        val forearmCm = profile.forearmCm?.takeIf { it.isFinite() }
        val ageYears = profile.ageYears

        val bmi = profile.bmi?.takeIf { it.isFinite() }
        val bmiCategory = bmi?.let(::classifyBmi)

        val jp7Bf = computeJacksonPollock7(profile)
        val jp3Bf = computeJacksonPollock3(profile)
        val biaAvg = computeBiaAverage(observations, nowMillis)
        val navyBf = computeUsNavyBodyFat(sex, heightCm, waistCm, neckCm, hipCm)
        val covertBaileyBf = computeCovertBailey(sex, ageYears, waistCm, hipCm, forearmCm, wristCm)
        val ymcaBf = computeYmca(sex, weightKg, waistCm)
        val rfmBf = computeRfm(sex, heightCm, waistCm)

        val tapeParts = listOfNotNull(navyBf, covertBaileyBf, ymcaBf)
        val tapeConsensusBf = if (tapeParts.size >= 2) {
            tapeParts.average().takeIf { it.isFinite() && it in 2.0..70.0 }
        } else {
            null
        }
        val refScanBf = profile.referenceBodyFatPercent?.takeIf { it.isFinite() && it in 2.0..70.0 }

        val allEstimates = buildList {
            jp7Bf?.let { add(BodyFatEstimate(BodyFatMethod.JACKSON_POLLOCK_7, it)) }
            jp3Bf?.let { add(BodyFatEstimate(BodyFatMethod.JACKSON_POLLOCK_3, it)) }
            biaAvg?.let { (pct, count) -> add(BodyFatEstimate(BodyFatMethod.BIA_HEALTH_CONNECT, pct, sampleCount = count)) }
            tapeConsensusBf?.let { add(BodyFatEstimate(BodyFatMethod.TAPE_CONSENSUS, it)) }
            navyBf?.let { add(BodyFatEstimate(BodyFatMethod.US_NAVY, it)) }
            covertBaileyBf?.let { add(BodyFatEstimate(BodyFatMethod.COVERT_BAILEY, it)) }
            ymcaBf?.let { add(BodyFatEstimate(BodyFatMethod.YMCA, it)) }
            rfmBf?.let { add(BodyFatEstimate(BodyFatMethod.RFM, it)) }
            refScanBf?.let { add(BodyFatEstimate(BodyFatMethod.REFERENCE_SCAN, it)) }
        }

        val autoSelected: BodyFatEstimate? = when {
            jp7Bf != null -> BodyFatEstimate(BodyFatMethod.JACKSON_POLLOCK_7, jp7Bf)
            jp3Bf != null -> BodyFatEstimate(BodyFatMethod.JACKSON_POLLOCK_3, jp3Bf)
            biaAvg != null -> BodyFatEstimate(BodyFatMethod.BIA_HEALTH_CONNECT, biaAvg.first, sampleCount = biaAvg.second)
            tapeConsensusBf != null && covertBaileyBf != null -> BodyFatEstimate(BodyFatMethod.TAPE_CONSENSUS, tapeConsensusBf)
            navyBf != null -> BodyFatEstimate(BodyFatMethod.US_NAVY, navyBf)
            ymcaBf != null -> BodyFatEstimate(BodyFatMethod.YMCA, ymcaBf)
            rfmBf != null -> BodyFatEstimate(BodyFatMethod.RFM, rfmBf)
            refScanBf != null -> BodyFatEstimate(BodyFatMethod.REFERENCE_SCAN, refScanBf)
            else -> null
        }

        val preferredMethod = mapPreferenceToMethod(profile.preferredBodyFatMethod)
        val selectedEstimate = if (preferredMethod != null) {
            allEstimates.firstOrNull { it.method == preferredMethod } ?: autoSelected
        } else {
            autoSelected
        }

        val rawSelectedBf = selectedEstimate?.percent
        val bodyFatMethod = selectedEstimate?.method

        val baselineEst = profile.referenceBaselineEstimatePercent?.takeIf { it.isFinite() && it in 2.0..70.0 }
        val canCalibrate = rawSelectedBf != null &&
            bodyFatMethod != null &&
            bodyFatMethod != BodyFatMethod.REFERENCE_SCAN &&
            refScanBf != null &&
            baselineEst != null

        val calibrationOffsetPercent: Double?
        val calibrationSource: String?
        val bodyFatPercent: Double?
        if (canCalibrate) {
            val offset = (refScanBf!! - baselineEst!!).coerceIn(-10.0, 10.0)
            calibrationOffsetPercent = offset
            calibrationSource = profile.referenceBodyFatSource.trim().ifBlank { "Reference" }
            bodyFatPercent = (rawSelectedBf!! + offset).coerceIn(2.0, 70.0)
        } else {
            calibrationOffsetPercent = null
            calibrationSource = null
            bodyFatPercent = rawSelectedBf
        }

        val individualPercents = allEstimates
            .filter { it.method != BodyFatMethod.TAPE_CONSENSUS }
            .map { est ->
                if (calibrationOffsetPercent != null && est.method != BodyFatMethod.REFERENCE_SCAN) {
                    (est.percent + calibrationOffsetPercent).coerceIn(2.0, 70.0)
                } else {
                    est.percent
                }
            }
        val bodyFatRangeMin = if (individualPercents.size >= 2) individualPercents.minOrNull() else null
        val bodyFatRangeMax = if (individualPercents.size >= 2) individualPercents.maxOrNull() else null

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
            uncalibratedBodyFatPercent = rawSelectedBf,
            calibrationOffsetPercent = calibrationOffsetPercent,
            calibrationSource = calibrationSource,
            bodyFatEstimates = allEstimates,
            bodyFatRangeMin = bodyFatRangeMin,
            bodyFatRangeMax = bodyFatRangeMax,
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

    private fun mapPreferenceToMethod(pref: BodyFatMethodPreference): BodyFatMethod? = when (pref) {
        BodyFatMethodPreference.AUTO -> null
        BodyFatMethodPreference.JACKSON_POLLOCK_7 -> BodyFatMethod.JACKSON_POLLOCK_7
        BodyFatMethodPreference.JACKSON_POLLOCK_3 -> BodyFatMethod.JACKSON_POLLOCK_3
        BodyFatMethodPreference.BIA_HEALTH_CONNECT -> BodyFatMethod.BIA_HEALTH_CONNECT
        BodyFatMethodPreference.TAPE_CONSENSUS -> BodyFatMethod.TAPE_CONSENSUS
        BodyFatMethodPreference.US_NAVY -> BodyFatMethod.US_NAVY
        BodyFatMethodPreference.COVERT_BAILEY -> BodyFatMethod.COVERT_BAILEY
        BodyFatMethodPreference.YMCA -> BodyFatMethod.YMCA
        BodyFatMethodPreference.RFM -> BodyFatMethod.RFM
        BodyFatMethodPreference.REFERENCE_SCAN -> BodyFatMethod.REFERENCE_SCAN
    }

    private fun computeJacksonPollock7(profile: UserHealthProfile): Double? {
        val age = profile.ageYears?.takeIf { it in 15..100 } ?: return null
        val sex = profile.sex
        if (sex == BiologicalSex.UNSPECIFIED) return null
        val sites = listOf(
            profile.skinfoldChestMm,
            profile.skinfoldMidaxillaryMm,
            profile.skinfoldTricepsMm,
            profile.skinfoldSubscapularMm,
            profile.skinfoldAbdomenMm,
            profile.skinfoldSuprailiacMm,
            profile.skinfoldThighMm,
        ).map { v -> v?.takeIf { it.isFinite() && it in 2.0..100.0 } ?: return null }
        val sum = sites.sum()
        val density = when (sex) {
            BiologicalSex.MALE -> 1.112 - 0.00043499 * sum + 0.00000055 * sum * sum - 0.00028826 * age
            BiologicalSex.FEMALE -> 1.097 - 0.00046971 * sum + 0.00000056 * sum * sum - 0.00012828 * age
            BiologicalSex.UNSPECIFIED -> return null
        }
        if (!density.isFinite() || density <= 0.0) return null
        val bf = 495.0 / density - 450.0
        return bf.takeIf { it.isFinite() && it in 2.0..70.0 }
    }

    private fun computeJacksonPollock3(profile: UserHealthProfile): Double? {
        val age = profile.ageYears?.takeIf { it in 15..100 } ?: return null
        val sex = profile.sex
        val density = when (sex) {
            BiologicalSex.MALE -> {
                val chest = profile.skinfoldChestMm?.takeIf { it.isFinite() && it in 2.0..100.0 } ?: return null
                val abdomen = profile.skinfoldAbdomenMm?.takeIf { it.isFinite() && it in 2.0..100.0 } ?: return null
                val thigh = profile.skinfoldThighMm?.takeIf { it.isFinite() && it in 2.0..100.0 } ?: return null
                val s = chest + abdomen + thigh
                1.10938 - 0.0008267 * s + 0.0000016 * s * s - 0.0002574 * age
            }
            BiologicalSex.FEMALE -> {
                val triceps = profile.skinfoldTricepsMm?.takeIf { it.isFinite() && it in 2.0..100.0 } ?: return null
                val suprailiac = profile.skinfoldSuprailiacMm?.takeIf { it.isFinite() && it in 2.0..100.0 } ?: return null
                val thigh = profile.skinfoldThighMm?.takeIf { it.isFinite() && it in 2.0..100.0 } ?: return null
                val s = triceps + suprailiac + thigh
                1.0994921 - 0.0009929 * s + 0.0000023 * s * s - 0.0001392 * age
            }
            BiologicalSex.UNSPECIFIED -> return null
        }
        if (!density.isFinite() || density <= 0.0) return null
        val bf = 495.0 / density - 450.0
        return bf.takeIf { it.isFinite() && it in 2.0..70.0 }
    }

    private fun computeBiaAverage(
        observations: List<HealthObservation>,
        nowMillis: Long?,
    ): Pair<Double, Int>? {
        if (observations.isEmpty()) return null
        val matching = observations.mapNotNull { obs ->
            val src = obs.source.lowercase(Locale.US)
            val isBiaSource = src.startsWith("health-connect:") || src.startsWith("wearable:")
            if (!isBiaSource) return@mapNotNull null
            val lowerLabel = obs.label.lowercase(Locale.US)
            val isBodyFat = obs.code.equals("body_fat", ignoreCase = true) ||
                "body fat" in lowerLabel ||
                "greix corporal" in lowerLabel ||
                "grasa corporal" in lowerLabel
            if (!isBodyFat) return@mapNotNull null
            val pct = obs.numericValue?.toDouble()?.takeIf { it.isFinite() && it in 2.0..70.0 }
                ?: return@mapNotNull null
            obs.observedAt to pct
        }
        if (matching.isEmpty()) return null
        val latest = matching.maxOf { it.first }
        if (nowMillis != null && latest < nowMillis - 60L * DAY_MILLIS) return null
        val windowStart = latest - 7L * DAY_MILLIS
        val windowValues = matching.filter { it.first >= windowStart }.map { it.second }
        if (windowValues.isEmpty()) return null
        val avg = windowValues.average().takeIf { it.isFinite() && it in 2.0..70.0 } ?: return null
        return avg to windowValues.size
    }

    private fun computeCovertBailey(
        sex: BiologicalSex,
        ageYears: Int?,
        waistCm: Double?,
        hipCm: Double?,
        forearmCm: Double?,
        wristCm: Double?,
    ): Double? {
        if (sex != BiologicalSex.MALE) return null
        val age = ageYears?.takeIf { it in 15..100 } ?: return null
        val waist = waistCm?.takeIf { it in 40.0..220.0 } ?: return null
        val hip = hipCm?.takeIf { it in 50.0..220.0 } ?: return null
        val forearm = forearmCm?.takeIf { it in 15.0..55.0 } ?: return null
        val wrist = wristCm?.takeIf { it in 10.0..30.0 } ?: return null
        val waistIn = waist / 2.54
        val hipIn = hip / 2.54
        val forearmIn = forearm / 2.54
        val wristIn = wrist / 2.54
        val bf = if (age <= 30) {
            waistIn + 0.5 * hipIn - 3.0 * forearmIn - wristIn
        } else {
            waistIn + 0.5 * hipIn - 2.7 * forearmIn - wristIn
        }
        return bf.takeIf { it.isFinite() && it in 2.0..70.0 }
    }

    private fun computeYmca(
        sex: BiologicalSex,
        weightKg: Double?,
        waistCm: Double?,
    ): Double? {
        if (sex == BiologicalSex.UNSPECIFIED) return null
        val weight = weightKg?.takeIf { it in 30.0..300.0 } ?: return null
        val waist = waistCm?.takeIf { it in 40.0..220.0 } ?: return null
        val weightLb = weight * 2.20462262
        val waistIn = waist / 2.54
        val bf = when (sex) {
            BiologicalSex.MALE -> ((4.15 * waistIn - 0.082 * weightLb - 98.42) / weightLb) * 100.0
            BiologicalSex.FEMALE -> ((4.15 * waistIn - 0.082 * weightLb - 76.76) / weightLb) * 100.0
            BiologicalSex.UNSPECIFIED -> return null
        }
        return bf.takeIf { it.isFinite() && it in 2.0..70.0 }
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
