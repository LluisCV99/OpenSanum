package org.opensanum.app.infrastructure.health

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream
import org.opensanum.application.health.WearableImportBatch
import org.opensanum.application.health.WearableProfileHint
import org.opensanum.application.health.WearableVendor
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.VerificationStatus

internal data class MappedOpenStrapMetric(
    val code: String,
    val label: String,
    val value: Double,
    val unit: String,
    val isFallbackEnergy: Boolean = false,
)

internal object OpenStrapKeyMapper {

    fun mapMetricSeriesKey(key: String, rawValue: Double): MappedOpenStrapMetric? {
        if (!rawValue.isFinite()) return null
        return when (key.lowercase(Locale.US).trim()) {
            "rhr" -> if (rawValue in 30.0..130.0) {
                MappedOpenStrapMetric("resting_heart_rate", "Resting Heart Rate", rawValue, "bpm")
            } else {
                null
            }
            "rmssd" -> if (rawValue in 5.0..300.0) {
                MappedOpenStrapMetric("hrv", "HRV", rawValue, "ms")
            } else {
                null
            }
            "readiness" -> if (rawValue in 0.0..100.0) {
                MappedOpenStrapMetric("recovery", "Recovery", rawValue, "%")
            } else {
                null
            }
            "strain" -> if (rawValue in 0.0..25.0) {
                MappedOpenStrapMetric("strain", "Day Strain", rawValue, "")
            } else {
                null
            }
            "resp_rate" -> if (rawValue in 6.0..40.0) {
                MappedOpenStrapMetric("respiratory_rate", "Respiratory Rate", rawValue, "rpm")
            } else {
                null
            }
            "efficiency" -> {
                val pct = if (rawValue in 0.0..1.0) rawValue * 100.0 else rawValue
                if (pct in 0.0..100.0) {
                    MappedOpenStrapMetric("sleep_efficiency", "Sleep Efficiency", pct, "%")
                } else {
                    null
                }
            }
            "tst_min" -> {
                val hours = rawValue / 60.0
                if (hours in 0.2..24.0) {
                    MappedOpenStrapMetric("sleep", "Sleep", hours, "h")
                } else {
                    null
                }
            }
            "steps" -> if (rawValue in 1.0..150_000.0) {
                MappedOpenStrapMetric("steps", "Steps", rawValue, "steps")
            } else {
                null
            }
            "calories_total" -> if (rawValue in 100.0..15_000.0) {
                MappedOpenStrapMetric("energy_burned", "Energy Burned", rawValue, "kcal", isFallbackEnergy = false)
            } else {
                null
            }
            "calories" -> if (rawValue in 100.0..15_000.0) {
                MappedOpenStrapMetric("energy_burned", "Energy Burned", rawValue, "kcal", isFallbackEnergy = true)
            } else {
                null
            }
            "spo2" -> if (rawValue in 70.0..100.0) {
                MappedOpenStrapMetric("spo2", "SpO2", rawValue, "%")
            } else {
                null
            }
            "skin_temp" -> if (rawValue in 25.0..42.0) {
                MappedOpenStrapMetric("skin_temp", "Skin Temp", rawValue, "°C")
            } else {
                null
            }
            "vo2max", "vo2_max" -> if (rawValue in 15.0..95.0) {
                MappedOpenStrapMetric("vo2_max", "VO2 Max", rawValue, "mL/kg/min")
            } else {
                null
            }
            else -> null
        }
    }
}

internal object OpenStrapSqliteReader {
    private const val MAX_UNPACKED_DB_BYTES = 64L * 1024 * 1024
    private const val MAX_OBSERVATIONS = 2_000
    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    fun isSqliteOrGzipBackup(fileName: String, headerBytes: ByteArray): Boolean {
        val lower = fileName.lowercase(Locale.US)
        if (lower.endsWith(".db") ||
            lower.endsWith(".db.gz") ||
            lower.endsWith(".sqlite") ||
            lower.endsWith(".sqlite.gz")
        ) {
            return true
        }
        if (hasGzipMagic(headerBytes)) return true
        return hasSqliteMagic(headerBytes)
    }

    fun readFromBytes(
        context: Context,
        fileName: String,
        rawBytes: ByteArray,
    ): WearableImportBatch {
        if (rawBytes.isEmpty()) {
            return WearableImportBatch(WearableVendor.OPENSTRAP, emptyList(), 0)
        }

        val dbBytes = if (hasGzipMagic(rawBytes)) {
            runCatching { gunzipCapped(rawBytes) }.getOrNull()
                ?: return WearableImportBatch(WearableVendor.OPENSTRAP, emptyList(), 0)
        } else {
            rawBytes
        }

        if (!hasSqliteMagic(dbBytes)) {
            return WearableImportBatch(WearableVendor.OPENSTRAP, emptyList(), 0)
        }

        val tempFile = File.createTempFile("openstrap_sync_", ".db", context.cacheDir)
        return try {
            tempFile.writeBytes(dbBytes)
            readSqliteFile(tempFile)
        } catch (_: Throwable) {
            WearableImportBatch(WearableVendor.OPENSTRAP, emptyList(), 0)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun readSqliteFile(file: File): WearableImportBatch {
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        return db.use { database ->
            val tables = mutableSetOf<String>()
            database.rawQuery(
                "SELECT name FROM sqlite_master WHERE type IN ('table', 'view')",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    c.getString(0)?.let { tables += it.lowercase(Locale.US) }
                }
            }

            val observations = mutableListOf<HealthObservation>()
            var hintWeightKg: Double? = null
            var metricSeriesCount = 0

            // 1. Primary OpenStrap daily metrics: metric_series(date, key, value)
            if ("metric_series" in tables) {
                val energyPrimaryDates = mutableSetOf<String>()
                val energyFallbackRows = mutableListOf<Pair<String, MappedOpenStrapMetric>>()

                database.rawQuery(
                    "SELECT date, key, value FROM metric_series WHERE value IS NOT NULL",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val dateStr = c.getString(0) ?: continue
                        val key = c.getString(1) ?: continue
                        val rawVal = c.getDouble(2)
                        val mapped = OpenStrapKeyMapper.mapMetricSeriesKey(key, rawVal) ?: continue
                        val ts = parseDateNoonUtc(dateStr) ?: continue

                        if (mapped.code == "energy_burned") {
                            if (mapped.isFallbackEnergy) {
                                energyFallbackRows += dateStr to mapped
                            } else {
                                energyPrimaryDates += dateStr
                                observations += buildObservation(mapped.code, mapped.label, mapped.value, mapped.unit, dateStr, ts)
                                metricSeriesCount++
                            }
                        } else {
                            observations += buildObservation(mapped.code, mapped.label, mapped.value, mapped.unit, dateStr, ts)
                            metricSeriesCount++
                        }
                    }
                }
                for ((dateStr, mapped) in energyFallbackRows) {
                    if (dateStr !in energyPrimaryDates) {
                        val ts = parseDateNoonUtc(dateStr) ?: continue
                        observations += buildObservation(mapped.code, mapped.label, mapped.value, mapped.unit, dateStr, ts)
                        metricSeriesCount++
                    }
                }
            }

            // 2. Fallback: derived_day(date, rhr, rmssd, readiness) when metric_series is empty
            if (metricSeriesCount == 0 && "derived_day" in tables) {
                database.rawQuery(
                    "SELECT date, rhr, rmssd, readiness FROM derived_day",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val dateStr = c.getString(0) ?: continue
                        val ts = parseDateNoonUtc(dateStr) ?: continue
                        if (!c.isNull(1)) {
                            OpenStrapKeyMapper.mapMetricSeriesKey("rhr", c.getDouble(1))?.let {
                                observations += buildObservation(it.code, it.label, it.value, it.unit, dateStr, ts)
                            }
                        }
                        if (!c.isNull(2)) {
                            OpenStrapKeyMapper.mapMetricSeriesKey("rmssd", c.getDouble(2))?.let {
                                observations += buildObservation(it.code, it.label, it.value, it.unit, dateStr, ts)
                            }
                        }
                        if (!c.isNull(3)) {
                            OpenStrapKeyMapper.mapMetricSeriesKey("readiness", c.getDouble(3))?.let {
                                observations += buildObservation(it.code, it.label, it.value, it.unit, dateStr, ts)
                            }
                        }
                    }
                }
            }

            // 3. Running/workout VO2max estimates from sessions
            if ("sessions" in tables) {
                val cols = tableColumns(database, "sessions")
                if ("vo2max_estimate" in cols && "start_ts" in cols) {
                    database.rawQuery(
                        "SELECT start_ts, vo2max_estimate FROM sessions WHERE vo2max_estimate IS NOT NULL",
                        null,
                    ).use { c ->
                        while (c.moveToNext()) {
                            val rawTs = c.getLong(0)
                            val ts = normalizeEpochMillis(rawTs) ?: continue
                            val vo2 = c.getDouble(1)
                            if (vo2.isFinite() && vo2 in 15.0..95.0) {
                                observations += buildObservation(
                                    code = "vo2_max",
                                    label = "VO2 Max",
                                    value = vo2,
                                    unit = "mL/kg/min",
                                    dateKey = "session-$ts",
                                    observedAt = ts,
                                )
                            }
                        }
                    }
                }
            }

            // 4. Imported measurements (weight, body fat, external RHR/HRV/SpO2/VO2)
            if ("imported_measurement" in tables) {
                database.rawQuery(
                    "SELECT ts, kind, value, unit FROM imported_measurement WHERE value IS NOT NULL ORDER BY ts DESC",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val ts = normalizeEpochMillis(c.getLong(0)) ?: continue
                        val kind = c.getString(1)?.lowercase(Locale.US)?.trim() ?: continue
                        val valNum = c.getDouble(2)
                        if (!valNum.isFinite()) continue
                        val unit = c.getString(3).orEmpty()

                        val mapped = when {
                            kind in setOf("weight", "body_mass", "body_weight") && valNum in 15.0..350.0 -> {
                                if (hintWeightKg == null) hintWeightKg = valNum
                                MappedOpenStrapMetric("weight", "Weight", valNum, unit.ifBlank { "kg" })
                            }
                            kind in setOf("body_fat", "body_fat_percentage") && valNum in 2.0..70.0 ->
                                MappedOpenStrapMetric("body_fat", "Body Fat", valNum, unit.ifBlank { "%" })
                            kind in setOf("resting_heart_rate", "rhr") && valNum in 30.0..130.0 ->
                                MappedOpenStrapMetric("resting_heart_rate", "Resting Heart Rate", valNum, "bpm")
                            kind in setOf("hrv", "rmssd") && valNum in 5.0..300.0 ->
                                MappedOpenStrapMetric("hrv", "HRV", valNum, "ms")
                            kind in setOf("spo2", "blood_oxygen", "oxygen_saturation") && valNum in 70.0..100.0 ->
                                MappedOpenStrapMetric("spo2", "SpO2", valNum, "%")
                            kind in setOf("vo2_max", "vo2max") && valNum in 15.0..95.0 ->
                                MappedOpenStrapMetric("vo2_max", "VO2 Max", valNum, "mL/kg/min")
                            else -> null
                        } ?: continue

                        observations += buildObservation(
                            code = mapped.code,
                            label = mapped.label,
                            value = mapped.value,
                            unit = mapped.unit,
                            dateKey = "imp-$ts",
                            observedAt = ts,
                        )
                    }
                }
            }

            // 5. Lab results
            if ("lab_result" in tables) {
                database.rawQuery(
                    "SELECT taken_on, marker, value, unit FROM lab_result WHERE value IS NOT NULL",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val takenOn = c.getString(0) ?: continue
                        val marker = c.getString(1)?.trim()?.takeIf { it.isNotBlank() } ?: continue
                        val valNum = c.getDouble(2)
                        if (!valNum.isFinite()) continue
                        val unit = c.getString(3).orEmpty().trim()
                        val ts = parseDateNoonUtc(takenOn) ?: continue
                        val code = marker.lowercase(Locale.US).replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
                        observations += buildObservation(
                            code = code.ifBlank { "lab" },
                            label = marker,
                            value = valNum,
                            unit = unit,
                            dateKey = "lab-$takenOn",
                            observedAt = ts,
                        )
                    }
                }
            }

            val deduped = observations
                .sortedByDescending { it.observedAt }
                .distinctBy { it.id.value }
                .take(MAX_OBSERVATIONS)

            WearableImportBatch(
                vendor = WearableVendor.OPENSTRAP,
                observations = deduped,
                filesParsed = if (deduped.isNotEmpty() || hintWeightKg != null) 1 else 0,
                profileHint = WearableProfileHint(weightKg = hintWeightKg),
            )
        }
    }

    private fun buildObservation(
        code: String,
        label: String,
        value: Double,
        unit: String,
        dateKey: String,
        observedAt: Long,
    ): HealthObservation {
        val stableId = UUID.nameUUIDFromBytes(
            "wearable:openstrap:$code:$dateKey".toByteArray(Charsets.UTF_8),
        )
        val formatted = formatValue(value, code)
        val bd = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
        return HealthObservation(
            id = ObservationId(stableId.toString()),
            code = code,
            label = label,
            rawValue = formatted,
            numericValue = bd,
            unit = unit,
            referenceRange = "",
            source = WearableVendor.OPENSTRAP.sourceTag,
            verificationStatus = VerificationStatus.IMPORTED,
            evidenceId = null,
            observedAt = observedAt,
        )
    }

    private fun formatValue(value: Double, code: String): String {
        return when (code) {
            "steps", "recovery", "resting_heart_rate", "heart_rate", "energy_burned" ->
                Math.round(value).toString()
            else -> {
                val rounded = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP)
                if (rounded.stripTrailingZeros().scale() <= 0) {
                    rounded.toBigInteger().toString()
                } else {
                    rounded.toPlainString()
                }
            }
        }
    }

    private fun tableColumns(db: SQLiteDatabase, table: String): Set<String> {
        val cols = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val idx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (idx >= 0) cols += c.getString(idx).lowercase(Locale.US)
            }
        }
        return cols
    }

    private fun parseDateNoonUtc(raw: String): Long? = runCatching {
        LocalDate.parse(raw.trim().take(10))
            .atTime(12, 0)
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()
    }.getOrNull()

    private fun normalizeEpochMillis(raw: Long): Long? = when {
        raw in 1_000_000_000L..9_999_999_999L -> raw * 1_000L
        raw >= 1_000_000_000_000L -> raw
        else -> null
    }

    private fun hasGzipMagic(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()

    private fun hasSqliteMagic(bytes: ByteArray): Boolean {
        if (bytes.size < SQLITE_MAGIC.size) return false
        for (i in SQLITE_MAGIC.indices) {
            if (bytes[i] != SQLITE_MAGIC[i]) return false
        }
        return true
    }

    private fun gunzipCapped(compressed: ByteArray): ByteArray {
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gis ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = gis.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_UNPACKED_DB_BYTES) error("Decompressed backup exceeds 64 MB limit")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }
}
