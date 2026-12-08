package org.opensanum.application

import java.math.BigDecimal
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.application.health.HealthTelemetrySelector
import org.opensanum.application.retrieval.ContextAssembler
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.BodyCompositionCalculator
import org.opensanum.domain.health.BodyCompositionSnapshot
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.UserHealthProfile
import org.opensanum.domain.health.VerificationStatus

class BodyCompositionContextTest {

    @Test
    fun contextAssemblerIncludesBodyCompositionAndMuscularBmiCallout() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 28,
            heightCm = 180.0,
            weightKg = 90.0,
            waistCm = 80.0,
            neckCm = 41.0,
        )

        val assembled = ContextAssembler.assemble(
            targetLocale = AppLocale.CA,
            history = emptyList(),
            evidenceSpans = emptyList(),
            observations = emptyList(),
            medications = emptyList(),
            memoryItems = emptyList(),
            profile = profile,
        )

        val sys = assembled.systemInstruction
        assertTrue(sys.contains("Waist: 80.0 cm"))
        assertTrue(sys.contains("Neck: 41.0 cm"))
        assertTrue(sys.contains("Body fat:"))
        assertTrue(sys.contains("Lean body mass:"))
        assertTrue(sys.contains("FFMI:"))
        assertTrue(sys.contains("Waist-to-height ratio:"))
        assertTrue(sys.contains("BMR:"))
        assertTrue(sys.contains("muscle mass"))
    }

    @Test
    fun telemetrySelectorMatchesBodyCompositionQueriesAcrossLanguages() {
        val obs = listOf(
            HealthObservation(
                id = ObservationId("obs-bf-1"),
                code = "body_fat",
                label = "Body Fat",
                rawValue = "14.2",
                numericValue = BigDecimal("14.2"),
                unit = "%",
                source = "manual",
                verificationStatus = VerificationStatus.CONFIRMED,
                observedAt = 1_700_000_000_000L,
            ),
            HealthObservation(
                id = ObservationId("obs-waist-1"),
                code = "waist",
                label = "Waist",
                rawValue = "82.0",
                numericValue = BigDecimal("82.0"),
                unit = "cm",
                source = "manual",
                verificationStatus = VerificationStatus.CONFIRMED,
                observedAt = 1_700_000_000_000L,
            ),
        )

        val ca = HealthTelemetrySelector.selectForQuery(
            prompt = "Com evoluciona el meu greix corporal i cintura?",
            allObservations = obs,
        )
        assertTrue(ca.selectedObservations.any { it.code == "body_fat" })
        assertTrue(ca.selectedObservations.any { it.code == "waist" })

        val es = HealthTelemetrySelector.selectForQuery(
            prompt = "¿Cuál es mi porcentaje de grasa corporal?",
            allObservations = obs,
        )
        assertTrue(es.selectedObservations.any { it.code == "body_fat" })

        val en = HealthTelemetrySelector.selectForQuery(
            prompt = "How is my body fat and waist trend?",
            allObservations = obs,
        )
        assertTrue(en.selectedObservations.any { it.code == "body_fat" })
    }

    @Test
    fun contextAssemblerIncludesCalibratedSkinfoldBodyComposition() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 84.0,
            waistCm = 86.0,
            neckCm = 40.0,
            skinfoldChestMm = 11.0,
            skinfoldAbdomenMm = 19.0,
            skinfoldThighMm = 14.0,
            referenceBodyFatPercent = 14.5,
            referenceBodyFatSource = "DEXA",
            referenceBaselineEstimatePercent = 16.0,
        )
        val summary = BodyCompositionCalculator.calculate(profile)
        val assembled = ContextAssembler.assemble(
            targetLocale = AppLocale.EN,
            history = emptyList(),
            evidenceSpans = emptyList(),
            observations = emptyList(),
            medications = emptyList(),
            memoryItems = emptyList(),
            profile = profile,
            bodyCompositionSummary = summary,
        )
        val sys = assembled.systemInstruction
        assertTrue(sys.contains("Jackson-Pollock 3-site"))
        assertTrue(sys.contains("calibrated via DEXA -1.5%"))
    }

    @Test
    fun contextAssemblerIncludesBodyCompositionHistoryAndProgressDeltas() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 82.0,
            waistCm = 84.0,
            neckCm = 40.0,
        )
        val history = listOf(
            BodyCompositionSnapshot(
                id = "snap-2",
                recordedAt = 1_760_000_000_000L,
                weightKg = 82.0,
                waistCm = 84.0,
                bodyFatPercent = 15.2,
                leanBodyMassKg = 69.5,
            ),
            BodyCompositionSnapshot(
                id = "snap-1",
                recordedAt = 1_750_000_000_000L,
                weightKg = 85.0,
                waistCm = 88.0,
                bodyFatPercent = 18.0,
                leanBodyMassKg = 69.7,
            ),
        )
        val assembled = ContextAssembler.assemble(
            targetLocale = AppLocale.EN,
            history = emptyList(),
            evidenceSpans = emptyList(),
            observations = emptyList(),
            medications = emptyList(),
            memoryItems = emptyList(),
            profile = profile,
            bodyCompositionHistory = history,
        )
        val sys = assembled.systemInstruction
        assertTrue(sys.contains("[BODY_COMPOSITION_HISTORY]"))
        assertTrue(sys.contains("Overall progress"))
        assertTrue(sys.contains("weight -3.0 kg"))
        assertTrue(sys.contains("body fat -2.8%"))
        assertTrue(sys.contains("propose_profile_update"))
    }
}
