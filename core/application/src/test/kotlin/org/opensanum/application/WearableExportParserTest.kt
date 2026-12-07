package org.opensanum.application

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.application.health.HealthTelemetrySelector
import org.opensanum.application.health.WearableExportParser
import org.opensanum.application.health.WearableVendor
import org.opensanum.application.retrieval.ContextAssembler
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.BodyRegion
import org.opensanum.domain.health.BodySymptomEntry
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.UserHealthProfile
import org.opensanum.domain.health.VerificationStatus
import java.math.BigDecimal

class WearableExportParserTest {

    @Test
    fun parsesWhoopPhysiologicalCyclesCsv() {
        val csv = """
            Cycle start time,Cycle end time,Recovery score %,Resting heart rate (bpm),Heart rate variability (ms),Skin temp (celsius),Blood oxygen %,Day Strain,Sleep performance %,Asleep duration (min)
            2026-11-28 06:15:00,2026-11-29 06:00:00,82,51,68,36.4,97.5,13.4,91,450
            2026-11-29 06:30:00,2026-11-30 06:10:00,74,54,59,36.6,96.8,15.2,85,414
        """.trimIndent()

        val batch = WearableExportParser.parseBytes(
            fileName = "physiological_cycles.csv",
            bytes = csv.toByteArray(Charsets.UTF_8),
        )

        assertEquals(WearableVendor.WHOOP, batch.vendor)
        assertEquals(1, batch.filesParsed)
        val byCode = batch.observations.groupBy { it.code }
        assertEquals(2, byCode["recovery"]?.size)
        assertEquals("82", byCode["recovery"]?.last()?.rawValue)
        assertEquals("%", byCode["recovery"]?.first()?.unit)
        assertEquals("59", byCode["hrv"]?.first()?.rawValue)
        assertEquals("ms", byCode["hrv"]?.first()?.unit)
        assertEquals("7.5", byCode["sleep"]?.last()?.rawValue)
        assertEquals("h", byCode["sleep"]?.last()?.unit)
        assertEquals("wearable:whoop", batch.observations.first().source)
    }

    @Test
    fun parsesWhoopDeveloperApiJsonWithNestedScore() {
        val json = """
            {
              "records": [
                {
                  "created_at": "2026-12-01T07:00:00Z",
                  "score": {
                    "recovery_score": 88,
                    "resting_heart_rate": 49,
                    "hrv_rmssd_milli": 74.2,
                    "spo2_percentage": 98.1,
                    "skin_temp_celsius": 36.3
                  }
                },
                {
                  "start": "2026-12-01T23:00:00Z",
                  "score": {
                    "sleep_performance_percentage": 93,
                    "sleep_efficiency_percentage": 95,
                    "respiratory_rate": 14.6,
                    "stage_summary": {
                      "total_in_bed_time_milli": 28800000
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val batch = WearableExportParser.parseBytes(
            fileName = "whoop-api-export.json",
            bytes = json.toByteArray(Charsets.UTF_8),
        )

        assertEquals(WearableVendor.WHOOP, batch.vendor)
        val byCode = batch.observations.associateBy { it.code }
        assertEquals("88", byCode["recovery"]?.rawValue)
        assertEquals("74.2", byCode["hrv"]?.rawValue)
        assertEquals("8", byCode["sleep"]?.rawValue)
        assertEquals("14.6", byCode["respiratory_rate"]?.rawValue)
    }

    @Test
    fun parsesOpenStrapAndNoopJsonAndZipIdempotently() {
        val openstrapJson = """
            {
              "source": "OpenStrap Edge",
              "days": [
                {
                  "date": "2026-12-02",
                  "rmssd": 64.5,
                  "rhr": 52,
                  "recovery": 79,
                  "strain": 11.8,
                  "spo2": 97.2,
                  "skin_temp": 36.5,
                  "sleep_hours": 7.2
                }
              ],
              "settings": {
                "weight": 73.4
              }
            }
        """.trimIndent()

        val zipOut = ByteArrayOutputStream()
        ZipOutputStream(zipOut).use { zip ->
            zip.putNextEntry(ZipEntry("../evil.json"))
            zip.write("""{"recovery": 10}""".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("noop_export/daily.json"))
            zip.write(openstrapJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val fixedNow = 1_700_000_000_000L
        val batch1 = WearableExportParser.parseBytes("openstrap-backup.noopbak", zipOut.toByteArray(), fixedNow)
        val batch2 = WearableExportParser.parseBytes("openstrap-backup.noopbak", zipOut.toByteArray(), fixedNow + 5_000L)
        val batch3 = WearableExportParser.parseBytes("openstrap-backup.noopbak", zipOut.toByteArray(), fixedNow)

        assertEquals(WearableVendor.OPENSTRAP, batch1.vendor)
        assertEquals(1, batch1.filesParsed)
        assertTrue(batch1.observations.any { it.code == "hrv" && it.rawValue == "64.5" })
        assertTrue(batch1.observations.any { it.code == "weight" && it.rawValue == "73.4" })
        assertEquals(batch1.observations.map { it.id }, batch3.observations.map { it.id })
        assertEquals(
            batch1.observations.first { it.code == "hrv" }.id,
            batch2.observations.first { it.code == "hrv" }.id,
        )
    }

    @Test
    fun downsamplesHighFrequencyTelemetryToDailyAverage() {
        val sb = StringBuilder("timestamp,heart_rate\n")
        for (i in 0 until 420) {
            val sec = 1_700_000_000L + i
            val hr = if (i % 2 == 0) 60 else 80
            sb.append("$sec,$hr\n")
        }

        val batch = WearableExportParser.parseBytes(
            fileName = "hr_stream.csv",
            bytes = sb.toString().toByteArray(Charsets.UTF_8),
        )

        assertEquals(1, batch.observations.size)
        assertEquals("heart_rate", batch.observations.first().code)
        assertEquals("70", batch.observations.first().rawValue)
    }

    @Test
    fun extractsProfileHintFromWearableJsonAndIncludesInContextAssembler() {
        val whoopBodyJson = """
            {
              "user_id": 123,
              "height_meter": 1.78,
              "weight_kilogram": 74.5,
              "age": 31,
              "gender": "male"
            }
        """.trimIndent()

        val batch = WearableExportParser.parseBytes(
            fileName = "whoop_body_measurement.json",
            bytes = whoopBodyJson.toByteArray(Charsets.UTF_8),
        )

        assertEquals(BiologicalSex.MALE, batch.profileHint.sex)
        assertEquals(31, batch.profileHint.ageYears)
        assertEquals(178.0, batch.profileHint.heightCm ?: 0.0, 0.1)
        assertEquals(74.5, batch.profileHint.weightKg ?: 0.0, 0.1)

        val assembled = ContextAssembler.assemble(
            targetLocale = AppLocale.EN,
            history = emptyList(),
            evidenceSpans = emptyList(),
            observations = emptyList(),
            medications = emptyList(),
            memoryItems = emptyList(),
            profile = UserHealthProfile(
                sex = BiologicalSex.MALE,
                ageYears = 31,
                heightCm = 178.0,
                weightKg = 74.5,
                allergiesSummary = "Penicillin",
            ),
            bodySymptoms = listOf(
                BodySymptomEntry(
                    region = BodyRegion.LOWER_BACK,
                    severity = 6,
                    note = "Morning stiffness",
                    updatedAt = 1_000L,
                ),
            ),
        )

        assertTrue(assembled.systemInstruction.contains("[PATIENT_PROFILE]"))
        assertTrue(assembled.systemInstruction.contains("BMI: 23.5"))
        assertTrue(assembled.systemInstruction.contains("[ACTIVE_BODY_SYMPTOMS]"))
        assertTrue(assembled.systemInstruction.contains("LOWER_BACK (severity 6/10): Morning stiffness"))
    }

    @Test
    fun contextAssemblerIncludesLongitudinalStatsForMultiDayWearableObservations() {
        val dayMs = 86_400_000L
        val baseTs = 1_764_000_000_000L // fixed UTC epoch
        val multiDayHrv = listOf(
            0 to 60.0,
            1 to 70.0,
            2 to 65.0,
            12 to 50.0,
        ).mapIndexed { idx, (daysAgo, value) ->
            HealthObservation(
                id = ObservationId("hrv-$idx"),
                code = "hrv",
                label = "HRV",
                rawValue = value.toInt().toString(),
                numericValue = BigDecimal.valueOf(value),
                unit = "ms",
                referenceRange = "",
                source = "wearable:openstrap",
                verificationStatus = VerificationStatus.IMPORTED,
                evidenceId = null,
                observedAt = baseTs - daysAgo * dayMs,
            )
        }
        val singleSleep = HealthObservation(
            id = ObservationId("sleep-0"),
            code = "sleep",
            label = "Sleep",
            rawValue = "7.5",
            numericValue = BigDecimal.valueOf(7.5),
            unit = "h",
            referenceRange = "",
            source = "wearable:openstrap",
            verificationStatus = VerificationStatus.IMPORTED,
            evidenceId = null,
            observedAt = baseTs,
        )

        val assembled = ContextAssembler.assemble(
            targetLocale = AppLocale.EN,
            history = emptyList(),
            evidenceSpans = emptyList(),
            observations = multiDayHrv + singleSleep,
            medications = emptyList(),
            memoryItems = emptyList(),
        )

        val sys = assembled.systemInstruction
        assertTrue(sys.contains("[HEALTH_OBSERVATIONS]"))
        // HRV has 3 readings in 7d (60, 70, 65 -> avg 65) and 4 in 30d (avg 61.3)
        assertTrue(sys.contains("HRV: 60 ms (7d avg 65, 30d avg 61.3, min 50, max 70, n=4)"))
        assertTrue(sys.contains("wearable:openstrap"))
        // Single reading should not emit spurious stats
        assertTrue(sys.contains("- Sleep: 7.5 h ["))
        assertFalse(sys.contains("Sleep: 7.5 h ("))
        assertFalse(sys.contains("Recent readings:"))
    }

    @Test
    fun telemetrySelectorPullsZeroMetricsForUnrelatedShoulderPainQuery() {
        val sampleObs = sampleOpenStrapSuite()
        val result = HealthTelemetrySelector.selectForQuery(
            prompt = "Em fa mal l'espatlla dreta quan aixeco el braç, sóc una persona activa",
            allObservations = sampleObs,
        )

        assertTrue(result.selectedObservations.isEmpty())
        assertEquals("", result.summaryBlock)
        assertFalse(result.isBroadOverview)
        assertTrue(result.availableCatalog.contains("HRV"))
        assertTrue(result.availableCatalog.contains("Sleep"))
    }

    @Test
    fun telemetrySelectorPullsOnlySleepMetricsAndDailyPointsFor7dSleepQuery() {
        val sampleObs = sampleOpenStrapSuite()
        val result = HealthTelemetrySelector.selectForQuery(
            prompt = "Com he dormit aquesta última setmana?",
            allObservations = sampleObs,
        )

        assertEquals(7, result.windowDays)
        assertFalse(result.isBroadOverview)
        assertTrue(result.matchedMetricNames.contains("Sleep"))
        assertFalse(result.matchedMetricNames.contains("Weight"))
        assertFalse(result.matchedMetricNames.contains("Steps"))
        assertTrue(result.summaryBlock.contains("[RELEVANT_HEALTH_METRICS] (7d window)"))
        assertTrue(result.summaryBlock.contains("Recent daily points:"))
        assertTrue(result.summaryBlock.contains("7d avg"))
    }

    @Test
    fun telemetrySelectorPullsCardioMetricsAndSupportsFollowUp() {
        val sampleObs = sampleOpenStrapSuite()
        val cardio = HealthTelemetrySelector.selectForQuery(
            prompt = "Com està el meu HRV i pols?",
            allObservations = sampleObs,
        )
        assertTrue(cardio.matchedMetricNames.contains("HRV"))
        assertTrue(cardio.matchedMetricNames.contains("Resting Heart Rate"))
        assertFalse(cardio.matchedMetricNames.contains("Sleep"))

        val followUp = HealthTelemetrySelector.selectForQuery(
            prompt = "I aquesta última setmana?",
            allObservations = sampleObs,
            previousUserPrompt = "Com està el meu HRV?",
        )
        assertEquals(7, followUp.windowDays)
        assertTrue(followUp.matchedMetricNames.contains("HRV"))
        assertTrue(followUp.summaryBlock.contains("Recent daily points:"))
    }

    @Test
    fun telemetrySelectorHandlesBroadOpenStrapOverviewAndCustomLabMetric() {
        val sampleObs = sampleOpenStrapSuite()
        val broad = HealthTelemetrySelector.selectForQuery(
            prompt = "Analitza les meves dades de l'OpenStrap",
            allObservations = sampleObs,
        )
        assertTrue(broad.isBroadOverview)
        assertTrue(broad.matchedMetricNames.size <= 8)
        assertFalse(broad.summaryBlock.contains("Recent daily points:"))

        val glucose = HealthTelemetrySelector.selectForQuery(
            prompt = "Com tenia la glucosa?",
            allObservations = sampleObs,
        )
        assertEquals(listOf("Glucosa"), glucose.matchedMetricNames)
        assertFalse(glucose.summaryBlock.contains("HRV"))
    }

    @Test
    fun parsesCamelCaseOpenStrapEdgeJsonAndSpO2Vo2Max() {
        val camelJson = """
            {
              "source": "OpenStrap Edge",
              "profile": {
                "ageYears": 29
              },
              "records": [
                {
                  "startTime": "2026-12-06T07:00:00Z",
                  "restingHeartRate": 48,
                  "heartRate": 62,
                  "skinTemp": 36.2,
                  "sleepDuration": 450,
                  "sleepPerformance": 92,
                  "sleepEfficiency": 94,
                  "respiratoryRate": 14.2,
                  "SpO2": 98.0,
                  "VO2Max": 54.5,
                  "energyBurned": 2150,
                  "weightKg": 72.5,
                  "stepCount": 10420
                },
                {
                  "startTime": "2026-12-05T07:00:00Z",
                  "bloodOxygen": 98.4
                }
              ]
            }
        """.trimIndent()

        val batch = WearableExportParser.parseBytes(
            fileName = "openstrap_edge_camel.json",
            bytes = camelJson.toByteArray(Charsets.UTF_8),
        )

        assertEquals(WearableVendor.OPENSTRAP, batch.vendor)
        assertEquals(29, batch.profileHint.ageYears)
        assertEquals(72.5, batch.profileHint.weightKg ?: 0.0, 0.01)
        val byCode = batch.observations.associateBy { it.code }
        val spo2Values = batch.observations.filter { it.code == "spo2" }.map { it.rawValue }
        assertEquals("48", byCode["resting_heart_rate"]?.rawValue)
        assertEquals("62", byCode["heart_rate"]?.rawValue)
        assertEquals("36.2", byCode["skin_temp"]?.rawValue)
        assertEquals("7.5", byCode["sleep"]?.rawValue)
        assertEquals("92", byCode["sleep_performance"]?.rawValue)
        assertEquals("94", byCode["sleep_efficiency"]?.rawValue)
        assertEquals("14.2", byCode["respiratory_rate"]?.rawValue)
        assertEquals(listOf("98", "98.4"), spo2Values)
        assertEquals("54.5", byCode["vo2_max"]?.rawValue)
        assertEquals("2150", byCode["energy_burned"]?.rawValue)
        assertEquals("10420", byCode["steps"]?.rawValue)
    }

    private fun sampleOpenStrapSuite(): List<HealthObservation> {
        val dayMs = 86_400_000L
        val baseTs = 1_764_000_000_000L
        fun obs(id: String, code: String, label: String, value: Double, unit: String, daysAgo: Int) =
            HealthObservation(
                id = ObservationId("$id-$daysAgo"),
                code = code,
                label = label,
                rawValue = value.toString(),
                numericValue = BigDecimal.valueOf(value),
                unit = unit,
                referenceRange = "",
                source = "wearable:openstrap",
                verificationStatus = VerificationStatus.IMPORTED,
                evidenceId = null,
                observedAt = baseTs - daysAgo * dayMs,
            )

        return listOf(
            obs("hrv", "hrv", "HRV", 62.0, "ms", 0),
            obs("hrv", "hrv", "HRV", 68.0, "ms", 1),
            obs("hrv", "hrv", "HRV", 59.0, "ms", 2),
            obs("rhr", "resting_heart_rate", "Resting Heart Rate", 51.0, "bpm", 0),
            obs("rhr", "resting_heart_rate", "Resting Heart Rate", 53.0, "bpm", 1),
            obs("sleep", "sleep", "Sleep", 7.4, "h", 0),
            obs("sleep", "sleep", "Sleep", 6.8, "h", 1),
            obs("sleep", "sleep", "Sleep", 8.1, "h", 2),
            obs("rec", "recovery", "Recovery", 82.0, "%", 0),
            obs("weight", "weight", "Weight", 74.0, "kg", 0),
            obs("steps", "steps", "Steps", 9500.0, "steps", 0),
            obs("gluc", "glucosa", "Glucosa", 91.0, "mg/dL", 0),
        )
    }
}
