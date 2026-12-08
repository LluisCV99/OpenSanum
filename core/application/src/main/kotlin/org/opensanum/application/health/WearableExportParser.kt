package org.opensanum.application.health

import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.opensanum.domain.common.ObservationId
import org.opensanum.domain.health.BiologicalSex
import org.opensanum.domain.health.HealthObservation
import org.opensanum.domain.health.VerificationStatus

enum class WearableVendor(
    val sourceTag: String,
    val displayName: String,
) {
    WHOOP("wearable:whoop", "Whoop"),
    OPENSTRAP("wearable:openstrap", "OpenStrap"),
    NOOP("wearable:noop", "Noop"),
    GENERIC("wearable:export", "Wearable"),
}

data class WearableProfileHint(
    val sex: BiologicalSex? = null,
    val ageYears: Int? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
)

data class WearableImportBatch(
    val vendor: WearableVendor,
    val observations: List<HealthObservation>,
    val filesParsed: Int,
    val profileHint: WearableProfileHint = WearableProfileHint(),
)

object WearableExportParser {
    private const val MAX_ZIP_ENTRIES = 50
    private const val MAX_ZIP_UNPACKED_BYTES = 64L * 1024 * 1024
    private const val MAX_OBSERVATIONS_PER_BATCH = 2_000
    private const val DAILY_DOWNSAMPLE_THRESHOLD = 365

    private data class MetricSpec(
        val code: String,
        val label: String,
        val unit: String,
    )

    private val recoverySpec = MetricSpec("recovery", "Recovery", "%")
    private val hrvSpec = MetricSpec("hrv", "HRV", "ms")
    private val rhrSpec = MetricSpec("resting_heart_rate", "Resting Heart Rate", "bpm")
    private val hrSpec = MetricSpec("heart_rate", "Heart Rate", "bpm")
    private val strainSpec = MetricSpec("strain", "Day Strain", "")
    private val spo2Spec = MetricSpec("spo2", "SpO2", "%")
    private val skinTempSpec = MetricSpec("skin_temp", "Skin Temp", "°C")
    private val sleepSpec = MetricSpec("sleep", "Sleep", "h")
    private val sleepPerfSpec = MetricSpec("sleep_performance", "Sleep Performance", "%")
    private val sleepEffSpec = MetricSpec("sleep_efficiency", "Sleep Efficiency", "%")
    private val respRateSpec = MetricSpec("respiratory_rate", "Respiratory Rate", "rpm")
    private val energySpec = MetricSpec("energy_burned", "Energy Burned", "kcal")
    private val weightSpec = MetricSpec("weight", "Weight", "kg")
    private val heightSpec = MetricSpec("height", "Height", "cm")
    private val stepsSpec = MetricSpec("steps", "Steps", "steps")
    private val vo2MaxSpec = MetricSpec("vo2_max", "VO2 Max", "mL/kg/min")

    private val timestampKeys = setOf(
        "cycle start time",
        "cycle_start_time",
        "sleep onset",
        "sleep_onset",
        "workout start time",
        "workout_start_time",
        "timestamp",
        "date",
        "datetime",
        "start",
        "start_time",
        "created_at",
        "observed_at",
        "recorded_at",
        "time",
    )

    private val wrapperKeys = setOf(
        "records",
        "cycles",
        "recoveries",
        "recovery",
        "sleeps",
        "sleep",
        "workouts",
        "days",
        "entries",
        "metrics",
        "observations",
        "data",
        "history",
        "daily",
        "items",
        "measurements",
        "samples",
        "sessions",
        "body_measurement",
        "profile",
        "settings",
    )

    private val nestedMetricObjects = setOf(
        "score",
        "stage_summary",
        "summary",
        "vitals",
        "biometrics",
    )

    fun parseBytes(
        fileName: String,
        bytes: ByteArray,
        fallbackNowMillis: Long = System.currentTimeMillis(),
    ): WearableImportBatch {
        if (bytes.isEmpty()) {
            return WearableImportBatch(WearableVendor.GENERIC, emptyList(), 0)
        }

        val lowerName = fileName.lowercase(Locale.US)
        val isZipMagic = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

        if (isZipMagic || lowerName.endsWith(".zip") || lowerName.endsWith(".noopbak")) {
            return parseZipBytes(fileName, bytes, fallbackNowMillis)
        }

        val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF')
        val trimmed = text.trimStart()
        val batch = if (lowerName.endsWith(".json") || trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJson(fileName, text, fallbackNowMillis)
        } else {
            parseCsv(fileName, text, fallbackNowMillis)
        }
        return postProcess(batch)
    }

    private fun parseZipBytes(
        archiveName: String,
        bytes: ByteArray,
        fallbackNowMillis: Long,
    ): WearableImportBatch {
        val collected = mutableListOf<HealthObservation>()
        var filesParsed = 0
        var detectedVendor: WearableVendor? = detectVendorFromText(archiveName)
        var mergedHint = WearableProfileHint()
        var totalBytes = 0L
        var entriesSeen = 0

        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                val buffer = ByteArray(16 * 1024)
                while (entriesSeen < MAX_ZIP_ENTRIES) {
                    val entry = zis.nextEntry ?: break
                    entriesSeen++
                    val normalized = entry.name.replace('\\', '/').trimStart('/')
                    if (entry.isDirectory ||
                        normalized.startsWith("__MACOSX") ||
                        normalized.substringAfterLast('/').startsWith("._") ||
                        normalized.split('/').any { it == ".." }
                    ) {
                        zis.closeEntry()
                        continue
                    }

                    val lowerEntry = normalized.lowercase(Locale.US)
                    if (!lowerEntry.endsWith(".csv") && !lowerEntry.endsWith(".json") && !lowerEntry.endsWith(".tsv")) {
                        zis.closeEntry()
                        continue
                    }

                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val count = zis.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > MAX_ZIP_UNPACKED_BYTES) break
                        out.write(buffer, 0, count)
                    }
                    zis.closeEntry()
                    if (totalBytes > MAX_ZIP_UNPACKED_BYTES) break

                    val entryBytes = out.toByteArray()
                    if (entryBytes.isEmpty()) continue
                    val text = entryBytes.toString(Charsets.UTF_8).trimStart('\uFEFF')
                    val trimmed = text.trimStart()
                    val sub = if (lowerEntry.endsWith(".json") || trimmed.startsWith("{") || trimmed.startsWith("[")) {
                        parseJson(normalized, text, fallbackNowMillis)
                    } else {
                        parseCsv(normalized, text, fallbackNowMillis)
                    }
                    if (sub.observations.isNotEmpty() || sub.profileHint != WearableProfileHint()) {
                        if (sub.observations.isNotEmpty()) filesParsed += sub.filesParsed
                        if (detectedVendor == null || detectedVendor == WearableVendor.GENERIC) {
                            if (sub.vendor != WearableVendor.GENERIC) {
                                detectedVendor = sub.vendor
                            }
                        }
                        collected += sub.observations
                        mergedHint = mergeHints(mergedHint, sub.profileHint)
                    }
                }
            }
        }

        val finalVendor = detectedVendor ?: WearableVendor.GENERIC
        val normalizedObs = collected.map { obs ->
            if (obs.source == finalVendor.sourceTag) obs else obs.copy(source = finalVendor.sourceTag)
        }
        return postProcess(WearableImportBatch(finalVendor, normalizedObs, filesParsed, mergedHint))
    }

    private fun parseCsv(
        fileName: String,
        text: String,
        fallbackNowMillis: Long,
    ): WearableImportBatch {
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.size < 2) return WearableImportBatch(WearableVendor.GENERIC, emptyList(), 0)

        val headerLine = lines.first()
        val delimiter = if (headerLine.count { it == ';' } > headerLine.count { it == ',' }) ';' else ','
        val headers = splitCsvRow(headerLine, delimiter)
        if (headers.isEmpty()) return WearableImportBatch(WearableVendor.GENERIC, emptyList(), 0)

        val vendor = detectVendorFromText("$fileName ${headers.joinToString(" ")}")
        val tsColumns = headers.mapIndexedNotNull { idx, h ->
            if (normalizeKey(h) in timestampKeys) idx else null
        }

        val observations = mutableListOf<HealthObservation>()
        for (rowIdx in 1 until lines.size) {
            val cells = splitCsvRow(lines[rowIdx], delimiter)
            if (cells.isEmpty()) continue

            var observedAt: Long? = null
            for (tsIdx in tsColumns) {
                val rawTs = cells.getOrNull(tsIdx)?.trim().orEmpty()
                if (rawTs.isNotBlank()) {
                    observedAt = parseTimestampMillis(rawTs)
                    if (observedAt != null) break
                }
            }
            val effectiveTs = observedAt ?: fallbackNowMillis

            headers.forEachIndexed { colIdx, header ->
                if (colIdx in tsColumns) return@forEachIndexed
                val rawCell = cells.getOrNull(colIdx)?.trim().orEmpty()
                if (rawCell.isBlank()) return@forEachIndexed
                val spec = mapMetricSpec(header) ?: return@forEachIndexed
                val numeric = parseNumericValue(rawCell) ?: return@forEachIndexed
                buildObservation(
                    vendor = vendor,
                    spec = spec,
                    rawKey = header,
                    value = numeric,
                    observedAt = effectiveTs,
                )?.let { observations += it }
            }
        }

        return WearableImportBatch(
            vendor = vendor,
            observations = observations,
            filesParsed = if (observations.isNotEmpty()) 1 else 0,
        )
    }

    private fun parseJson(
        fileName: String,
        text: String,
        fallbackNowMillis: Long,
    ): WearableImportBatch {
        val parsedRoot = runCatching { JSONTokener(text).nextValue() }.getOrNull()
            ?: return WearableImportBatch(WearableVendor.GENERIC, emptyList(), 0)

        val vendor = detectVendorFromText("$fileName ${text.take(4000)}")
        val observations = mutableListOf<HealthObservation>()
        var hintSex: BiologicalSex? = null
        var hintAge: Int? = null
        var hintHeightCm: Double? = null
        var hintWeightKg: Double? = null

        fun extractFromObject(obj: JSONObject, inheritedTs: Long?) {
            val ownTs = findTimestampInObject(obj) ?: inheritedTs
            val effectiveTs = ownTs ?: fallbackNowMillis

            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.opt(key) ?: continue
                val normKey = normalizeKey(key)

                when (value) {
                    is JSONArray -> {
                        for (i in 0 until value.length()) {
                            val item = value.opt(i)
                            if (item is JSONObject) {
                                extractFromObject(item, ownTs)
                            }
                        }
                    }

                    is JSONObject -> {
                        if (normKey in nestedMetricObjects || normKey in wrapperKeys) {
                            extractFromObject(value, ownTs)
                        } else {
                            // Still recurse into unknown nested objects in case they hold metrics
                            extractFromObject(value, ownTs)
                        }
                    }

                    else -> {
                        if (normKey in timestampKeys) continue
                        if (normKey in setOf("sex", "gender")) {
                            parseBiologicalSex(value.toString())?.let { hintSex = it }
                            continue
                        }
                        if (normKey in setOf("age", "age_years")) {
                            val num = when (value) {
                                is Number -> value.toInt()
                                is String -> value.trim().toIntOrNull()
                                else -> null
                            }
                            if (num != null && num in 1..120) hintAge = num
                            continue
                        }
                        val spec = mapMetricSpec(key) ?: continue
                        val numeric = when (value) {
                            is Number -> value.toDouble()
                            is String -> parseNumericValue(value)
                            else -> null
                        } ?: continue
                        val obs = buildObservation(
                            vendor = vendor,
                            spec = spec,
                            rawKey = key,
                            value = numeric,
                            observedAt = effectiveTs,
                        )
                        if (obs != null) {
                            observations += obs
                            if (obs.code == "height") hintHeightCm = obs.numericValue?.toDouble()
                            if (obs.code == "weight") hintWeightKg = obs.numericValue?.toDouble()
                        }
                    }
                }
            }
        }

        when (parsedRoot) {
            is JSONObject -> extractFromObject(parsedRoot, null)
            is JSONArray -> {
                for (i in 0 until parsedRoot.length()) {
                    val item = parsedRoot.optJSONObject(i) ?: continue
                    extractFromObject(item, null)
                }
            }
        }

        val hint = WearableProfileHint(
            sex = hintSex,
            ageYears = hintAge,
            heightCm = hintHeightCm,
            weightKg = hintWeightKg,
        )
        return WearableImportBatch(
            vendor = vendor,
            observations = observations,
            filesParsed = if (observations.isNotEmpty() || hint != WearableProfileHint()) 1 else 0,
            profileHint = hint,
        )
    }

    private fun findTimestampInObject(obj: JSONObject): Long? {
        val preferredOrder = listOf(
            "cycle_start_time", "cycle start time", "start", "start_time",
            "timestamp", "date", "datetime", "observed_at", "recorded_at", "created_at", "time",
        )
        for (candidate in preferredOrder) {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (normalizeKey(k) == candidate) {
                    val v = obj.opt(k)
                    val parsed = when (v) {
                        is Number -> parseEpochNumber(v.toLong())
                        is String -> parseTimestampMillis(v)
                        else -> null
                    }
                    if (parsed != null) return parsed
                }
            }
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (normalizeKey(k) in timestampKeys) {
                val v = obj.opt(k)
                val parsed = when (v) {
                    is Number -> parseEpochNumber(v.toLong())
                    is String -> parseTimestampMillis(v)
                    else -> null
                }
                if (parsed != null) return parsed
            }
        }
        return null
    }

    private fun postProcess(batch: WearableImportBatch): WearableImportBatch {
        if (batch.observations.isEmpty()) return batch

        val groupedByCode = batch.observations.groupBy { it.code }
        val normalized = buildList {
            for ((code, group) in groupedByCode) {
                if (group.size > DAILY_DOWNSAMPLE_THRESHOLD) {
                    // Aggregate high-frequency telemetry (e.g. 1Hz HR) into daily averages
                    val byDay = group.groupBy { obs ->
                        Instant.ofEpochMilli(obs.observedAt).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    for ((day, dayEntries) in byDay) {
                        val nums = dayEntries.mapNotNull { it.numericValue?.toDouble() }
                        if (nums.isEmpty()) continue
                        val avg = nums.average()
                        val sample = dayEntries.first()
                        val dayMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                        val formatted = formatNumber(avg, sample.code)
                        val stableId = deterministicId(batch.vendor, code, dayMillis)
                        add(
                            sample.copy(
                                id = stableId,
                                rawValue = formatted,
                                numericValue = BigDecimal.valueOf(avg).setScale(2, RoundingMode.HALF_UP),
                                observedAt = dayMillis,
                            ),
                        )
                    }
                } else {
                    addAll(group)
                }
            }
        }

        val deduped = normalized
            .associateBy { deterministicId(batch.vendor, it.code, it.observedAt).value }
            .values
            .map { it.copy(id = deterministicId(batch.vendor, it.code, it.observedAt)) }
            .sortedByDescending { it.observedAt }
            .take(MAX_OBSERVATIONS_PER_BATCH)

        val latestWeight = deduped.firstOrNull { it.code == "weight" }?.numericValue?.toDouble()
        val latestHeight = deduped.firstOrNull { it.code == "height" }?.numericValue?.toDouble()
        val enrichedHint = batch.profileHint.copy(
            weightKg = batch.profileHint.weightKg ?: latestWeight,
            heightCm = batch.profileHint.heightCm ?: latestHeight,
        )

        return batch.copy(observations = deduped, profileHint = enrichedHint)
    }

    private fun deterministicId(vendor: WearableVendor, code: String, observedAt: Long): ObservationId {
        val uuid = UUID.nameUUIDFromBytes("${vendor.sourceTag}:$code:$observedAt".toByteArray(Charsets.UTF_8))
        return ObservationId(uuid.toString())
    }

    private fun buildObservation(
        vendor: WearableVendor,
        spec: MetricSpec,
        rawKey: String,
        value: Double,
        observedAt: Long,
    ): HealthObservation? {
        if (value.isNaN() || value.isInfinite()) return null
        val normKey = normalizeKey(rawKey)
        val converted = when (spec.code) {
            "sleep" -> when {
                "milli" in normKey || normKey.endsWith("_ms") || value > 60_000.0 -> value / 3_600_000.0
                "min" in normKey || (value > 24.0 && value <= 1_440.0) -> value / 60.0
                else -> value
            }

            "energy_burned" -> when {
                "kilojoule" in normKey || normKey.endsWith("_kj") -> value * 0.239006
                else -> value
            }

            "height" -> when {
                "meter" in normKey || normKey.endsWith("_m") || value < 3.0 -> value * 100.0
                else -> value
            }

            else -> value
        }

        if (converted < 0.0) return null
        val formatted = formatNumber(converted, spec.code)
        val bd = BigDecimal.valueOf(converted).setScale(2, RoundingMode.HALF_UP)

        return HealthObservation(
            id = deterministicId(vendor, spec.code, observedAt),
            code = spec.code,
            label = spec.label,
            rawValue = formatted,
            numericValue = bd,
            unit = spec.unit,
            referenceRange = "",
            source = vendor.sourceTag,
            verificationStatus = VerificationStatus.IMPORTED,
            evidenceId = null,
            observedAt = observedAt,
        )
    }

    private fun formatNumber(value: Double, code: String): String {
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

    private fun mapMetricSpec(rawKey: String): MetricSpec? {
        val k = normalizeKey(rawKey)
        return when {
            "recovery" in k -> recoverySpec
            "hrv" in k || "rmssd" in k || "heart rate variability" in k -> hrvSpec
            "resting heart rate" in k || "resting_heart_rate" in k || "resting_hr" in k ||
                "resting hr" in k || k in setOf("rhr", "rhr_bpm", "resting_bpm") -> rhrSpec
            k in setOf("heart_rate", "heart rate", "average_heart_rate", "avg_hr", "hr_bpm", "bpm") -> hrSpec
            "strain" in k || k == "trimp" -> strainSpec
            "spo2" in k || "sp_o2" in k || "blood oxygen" in k || "blood_oxygen" in k || "oxygen_saturation" in k -> spo2Spec
            "skin temp" in k || "skin_temp" in k || "skin_temperature" in k -> skinTempSpec
            "sleep performance" in k || "sleep_performance" in k -> sleepPerfSpec
            "sleep efficiency" in k || "sleep_efficiency" in k -> sleepEffSpec
            k in setOf(
                "asleep_duration",
                "asleep duration",
                "asleep_min",
                "total_asleep_time_milli",
                "total_in_bed_time_milli",
                "sleep_duration",
                "sleep_hours",
                "total_sleep",
            ) || k.startsWith("asleep duration") -> sleepSpec
            "respiratory rate" in k || "respiratory_rate" in k || k == "resp_rate" -> respRateSpec
            "energy burned" in k || "energy_burned" in k || "kilojoule" in k || k == "calories" -> energySpec
            k in setOf("weight", "weight_kg", "weight_kilogram", "body_weight") -> weightSpec
            k in setOf("height", "height_cm", "height_meter", "height_meters", "height_m") -> heightSpec
            k in setOf("steps", "step_count") -> stepsSpec
            "vo2" in k || "vo_2" in k -> vo2MaxSpec
            else -> null
        }
    }

    private fun detectVendorFromText(sample: String): WearableVendor {
        val lower = sample.lowercase(Locale.US)
        return when {
            "openstrap" in lower -> WearableVendor.OPENSTRAP
            "noop" in lower -> WearableVendor.NOOP
            "whoop" in lower ||
                "physiological_cycles" in lower ||
                "hrv_rmssd_milli" in lower ||
                "day strain" in lower ||
                "recovery score %" in lower -> WearableVendor.WHOOP
            else -> WearableVendor.GENERIC
        }
    }

    private fun normalizeKey(raw: String): String = raw
        .trim()
        .replace(Regex("""([a-z0-9])([A-Z])"""), "$1_$2")
        .lowercase(Locale.US)
        .replace(Regex("""\([^)]*\)"""), "")
        .replace("%", "")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun parseNumericValue(raw: String): Double? {
        val clean = raw.trim().replace(",", ".")
        return clean.toDoubleOrNull()
    }

    private fun parseTimestampMillis(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        trimmed.toLongOrNull()?.let { num ->
            return parseEpochNumber(num)
        }

        runCatching { return Instant.parse(trimmed).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }

        val dateTimePatterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
        )
        for (pattern in dateTimePatterns) {
            runCatching {
                val ldt = LocalDateTime.parse(trimmed, DateTimeFormatter.ofPattern(pattern, Locale.US))
                return ldt.toInstant(ZoneOffset.UTC).toEpochMilli()
            }
        }

        runCatching {
            val ld = LocalDate.parse(trimmed.take(10), DateTimeFormatter.ISO_LOCAL_DATE)
            return ld.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }

        return null
    }

    private fun parseEpochNumber(num: Long): Long? = when {
        num in 1_000_000_000L..9_999_999_999L -> num * 1_000L
        num >= 1_000_000_000_000L -> num
        else -> null
    }

    private fun splitCsvRow(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }

                ch == delimiter && !inQuotes -> {
                    result += current.toString().trim()
                    current.clear()
                }

                else -> current.append(ch)
            }
            i++
        }
        result += current.toString().trim()
        return result
    }

    private fun mergeHints(a: WearableProfileHint, b: WearableProfileHint): WearableProfileHint = WearableProfileHint(
        sex = b.sex ?: a.sex,
        ageYears = b.ageYears ?: a.ageYears,
        heightCm = b.heightCm ?: a.heightCm,
        weightKg = b.weightKg ?: a.weightKg,
    )

    private fun parseBiologicalSex(raw: String): BiologicalSex? {
        return when (raw.trim().lowercase(Locale.US)) {
            "male", "m", "man", "hombre", "home" -> BiologicalSex.MALE
            "female", "f", "woman", "mujer", "dona" -> BiologicalSex.FEMALE
            else -> null
        }
    }
}
