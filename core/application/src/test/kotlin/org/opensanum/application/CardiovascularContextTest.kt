package org.opensanum.application

import java.math.BigDecimal
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.application.health.HealthTelemetrySelector
import org.opensanum.application.retrieval.ContextAssembler
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.CardiovascularAnalyticsCalculator
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.UserHealthProfile
import org.opensanum.domain.health.VerificationStatus

class CardiovascularContextTest {

    @Test
    fun contextAssemblerIncludesCardiovascularAnalyticsBlock() {
        val profile = UserHealthProfile(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            weightKg = 76.0,
            waistCm = 80.0,
        )
        val dayMs = 86_400_000L
        val baseTs = 1_700_000_000_000L
        val observations = (0..14).flatMap { d ->
            listOf(
                HealthObservation(
                    id = ObservationId("rhr-$d"),
                    code = "resting_heart_rate",
                    label = "Resting Heart Rate",
                    rawValue = "54",
                    numericValue = BigDecimal("54"),
                    unit = "bpm",
                    source = "wearable:whoop",
                    verificationStatus = VerificationStatus.IMPORTED,
                    observedAt = baseTs + d * dayMs,
                ),
                HealthObservation(
                    id = ObservationId("hrv-$d"),
                    code = "hrv",
                    label = "HRV",
                    rawValue = "72",
                    numericValue = BigDecimal("72"),
                    unit = "ms",
                    source = "wearable:whoop",
                    verificationStatus = VerificationStatus.IMPORTED,
                    observedAt = baseTs + d * dayMs,
                ),
            )
        }
        val cardioSummary = CardiovascularAnalyticsCalculator.calculate(profile, observations)

        val assembled = ContextAssembler.assemble(
            targetLocale = AppLocale.CA,
            history = emptyList(),
            evidenceSpans = emptyList(),
            observations = emptyList(),
            medications = emptyList(),
            memoryItems = emptyList(),
            profile = profile,
            cardiovascularSummary = cardioSummary,
        )

        val sys = assembled.systemInstruction
        assertTrue(sys.contains("[CARDIOVASCULAR_ANALYTICS]"))
        assertTrue(sys.contains("Cardiometabolic score:"))
        assertTrue(sys.contains("VO2 max:"))
        assertTrue(sys.contains("Z2 aerobic"))
        assertTrue(sys.contains("HRV (7d):"))
    }

    @Test
    fun telemetrySelectorMatchesCardiovascularAndAcwrQueries() {
        val obs = listOf(
            HealthObservation(
                id = ObservationId("obs-vo2"),
                code = "vo2_max",
                label = "VO2 Max",
                rawValue = "48.2",
                numericValue = BigDecimal("48.2"),
                unit = "mL/kg/min",
                source = "wearable:openstrap",
                verificationStatus = VerificationStatus.IMPORTED,
                observedAt = 1_700_000_000_000L,
            ),
            HealthObservation(
                id = ObservationId("obs-strain"),
                code = "strain",
                label = "Day Strain",
                rawValue = "13.4",
                numericValue = BigDecimal("13.4"),
                unit = "",
                source = "wearable:whoop",
                verificationStatus = VerificationStatus.IMPORTED,
                observedAt = 1_700_000_000_000L,
            ),
        )

        val ca = HealthTelemetrySelector.selectForQuery(
            prompt = "Com estan el meu VO2 max i les zones Karvonen?",
            allObservations = obs,
        )
        assertTrue(ca.selectedObservations.any { it.code == "vo2_max" })

        val es = HealthTelemetrySelector.selectForQuery(
            prompt = "¿Cómo va mi carga de entrenamiento ACWR?",
            allObservations = obs,
        )
        assertTrue(es.selectedObservations.any { it.code == "strain" })
    }
}
