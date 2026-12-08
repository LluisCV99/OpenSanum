package org.opensanum.application.health

import java.text.Normalizer
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.opensanum.domain.health.HealthObservation

data class TelemetrySelectionResult(
    val selectedObservations: List<HealthObservation>,
    val summaryBlock: String,
    val matchedMetricNames: List<String>,
    val availableCatalog: List<String>,
    val windowDays: Int?,
    val isBroadOverview: Boolean,
)

object HealthTelemetrySelector {

    private const val DAY_MILLIS = 86_400_000L

    private val sleepKeywords = setOf(
        "son", "dormir", "dormit", "dormido", "dorm", "slept", "sueno", "sleep",
        "insomni", "insomnia", "sommeil", "schlaf", "sonno", "descans", "descanso",
        "rest", "nit", "noche", "night", "fatiga", "cansat", "cansancio", "tired",
    )

    private val cardioKeywords = setOf(
        "hrv", "rmssd", "vfc", "cor", "corazon", "heart", "pulso", "pols", "pulsacions",
        "pulsaciones", "bpm", "rhr", "taquicardia", "bradicardia", "cardio", "coeur",
        "herz", "cuore", "vo2", "karvonen", "zones", "cardiovascular", "cardiometabolic",
    )

    private val recoveryKeywords = setOf(
        "recuperacio", "recuperacion", "recovery", "estres", "stress", "esforc", "esfuerzo",
        "strain", "entreno", "entrenament", "entrenamiento", "workout", "exercici",
        "ejercicio", "training", "trimp", "rendiment", "rendimiento", "acwr", "carrega",
        "carga", "load", "autonomic", "baseline", "anomalia", "anomaly",
    )

    private val oxygenTempKeywords = setOf(
        "spo2", "oxigen", "oxigeno", "oxygen", "saturacio", "saturacion", "respiracio",
        "respiracion", "respiratory", "febre", "fiebre", "fever", "temperatura", "temp",
    )

    private val bodyActivityKeywords = setOf(
        "pes", "peso", "weight", "imc", "bmi", "passes", "pasos", "steps", "calories",
        "calorias", "energia", "energy", "vo2", "alcada", "altura", "height", "dieta", "diet",
        "greix", "grasa", "fat", "cintura", "waist", "coll", "cuello", "neck", "maluc",
        "cadera", "hip", "muscul", "muscle", "ffmi", "bmr", "composicio", "composicion",
        "composition",
    )

    private val broadOverviewKeywords = setOf(
        "openstrap", "whoop", "noop", "wearable", "polsera", "pulsera", "rellotge",
        "reloj", "watch", "tendencia", "tendencias", "trend", "trends", "estadistiques",
        "estadisticas", "stats", "resum", "resumen", "summary", "metriques", "metricas",
        "metrics", "vitals", "constants", "constantes", "com estic", "como estoy", "how am i",
    )

    private val followUpMarkers = setOf(
        "setmana", "semana", "week", "mes", "month", "ahir", "ayer", "yesterday",
        "avui", "hoy", "today", "per que", "por que", "why", "detall", "detalle",
        "detail", "compar", "evoluc", "abans", "antes", "before", "ultim", "ultimo",
        "ultima", "last",
    )

    private data class MatchSpec(
        val codes: Set<String>,
        val customLabels: Set<String>,
        val isBroadOverview: Boolean,
    )

    fun selectForQuery(
        prompt: String,
        allObservations: List<HealthObservation>,
        previousUserPrompt: String = "",
    ): TelemetrySelectionResult {
        if (allObservations.isEmpty()) {
            return TelemetrySelectionResult(
                selectedObservations = emptyList(),
                summaryBlock = "",
                matchedMetricNames = emptyList(),
                availableCatalog = emptyList(),
                windowDays = null,
                isBroadOverview = false,
            )
        }

        val catalog = allObservations
            .map { it.label }
            .distinctBy { it.lowercase(Locale.US) }
            .take(12)

        val normPrompt = normalizeText(prompt)
        var match = matchPrompt(normPrompt, catalog)

        if (match.codes.isEmpty() && match.customLabels.isEmpty() && !match.isBroadOverview) {
            if (previousUserPrompt.isNotBlank() && prompt.length <= 90 && hasAnyKeyword(normPrompt, followUpMarkers)) {
                match = matchPrompt(normalizeText(previousUserPrompt), catalog)
            }
        }

        if (match.codes.isEmpty() && match.customLabels.isEmpty() && !match.isBroadOverview) {
            return TelemetrySelectionResult(
                selectedObservations = emptyList(),
                summaryBlock = "",
                matchedMetricNames = emptyList(),
                availableCatalog = catalog,
                windowDays = null,
                isBroadOverview = false,
            )
        }

        val windowDays = detectWindowDays(normPrompt)

        val groupedAll = allObservations
            .groupBy { it.label.lowercase(Locale.US) }
            .values
            .map { group -> group.sortedByDescending { it.observedAt } }
            .sortedByDescending { it.first().observedAt }

        val targetGroups = if (match.isBroadOverview && match.codes.isEmpty() && match.customLabels.isEmpty()) {
            groupedAll.take(8)
        } else {
            val selected = groupedAll.filter { group ->
                val sample = group.first()
                val codeLower = sample.code.lowercase(Locale.US)
                val labelNorm = normalizeText(sample.label)
                codeLower in match.codes || labelNorm in match.customLabels
            }
            val limit = if (match.isBroadOverview) 8 else 6
            selected.take(limit)
        }

        if (targetGroups.isEmpty()) {
            return TelemetrySelectionResult(
                selectedObservations = emptyList(),
                summaryBlock = "",
                matchedMetricNames = emptyList(),
                availableCatalog = catalog,
                windowDays = windowDays,
                isBroadOverview = match.isBroadOverview,
            )
        }

        val sb = StringBuilder()
        val windowTag = windowDays?.let { " (${it}d window)" } ?: ""
        sb.appendLine("[RELEVANT_HEALTH_METRICS]$windowTag")

        val selectedObs = mutableListOf<HealthObservation>()
        val matchedNames = mutableListOf<String>()

        for (group in targetGroups) {
            val latest = group.first()
            matchedNames += latest.label
            selectedObs += group

            val unitPart = if (latest.unit.isNotBlank()) " ${latest.unit}" else ""
            val rangePart = if (latest.referenceRange.isNotBlank()) " (ref: ${latest.referenceRange})" else ""
            val latestDate = formatDate(latest.observedAt)

            val numericPairs = group.mapNotNull { obs ->
                obs.numericValue?.toDouble()?.let { obs.observedAt to it }
            }
            val statsPart = if (numericPairs.size >= 2) {
                val latestTs = numericPairs.first().first
                val window7d = numericPairs.filter { it.first >= latestTs - 7L * DAY_MILLIS }.map { it.second }
                val window30d = numericPairs.filter { it.first >= latestTs - 30L * DAY_MILLIS }.map { it.second }
                val scopedVals = if (windowDays != null) {
                    val scoped = numericPairs.filter { it.first >= latestTs - windowDays.toLong() * DAY_MILLIS }.map { it.second }
                    if (scoped.size >= 2) scoped else numericPairs.map { it.second }
                } else {
                    numericPairs.map { it.second }
                }
                val minVal = scopedVals.min()
                val maxVal = scopedVals.max()

                val statParts = buildList {
                    if (window7d.size >= 2) add("7d avg ${formatCompact(window7d.average())}")
                    if (window30d.size >= 2 && (windowDays == null || windowDays >= 30)) {
                        add("30d avg ${formatCompact(window30d.average())}")
                    }
                    if (window7d.size < 2 && (window30d.size < 2 || (windowDays != null && windowDays < 30))) {
                        add("avg ${formatCompact(scopedVals.average())}")
                    }
                    add("min ${formatCompact(minVal)}")
                    add("max ${formatCompact(maxVal)}")
                    add("n=${numericPairs.size}")
                }
                " (${statParts.joinToString(", ")})"
            } else {
                ""
            }

            sb.appendLine("- ${latest.label}: ${latest.rawValue}$unitPart$rangePart$statsPart [$latestDate, ${latest.source}]")
        }

        if ((windowDays == 3 || windowDays == 7) && !match.isBroadOverview) {
            val dailyLimit = if (windowDays == 3) 6 else 5
            val latestOverallTs = targetGroups.maxOf { it.first().observedAt }
            val cutoff = latestOverallTs - windowDays.toLong() * DAY_MILLIS
            val dailyPoints = targetGroups
                .flatMap { it }
                .filter { it.observedAt >= cutoff }
                .sortedByDescending { it.observedAt }
                .take(dailyLimit)
            if (dailyPoints.size >= 2) {
                sb.appendLine("Recent daily points:")
                dailyPoints.forEach { obs ->
                    val unitPart = if (obs.unit.isNotBlank()) " ${obs.unit}" else ""
                    sb.appendLine("- ${formatDate(obs.observedAt)} · ${obs.label}: ${obs.rawValue}$unitPart")
                }
            }
        }

        return TelemetrySelectionResult(
            selectedObservations = selectedObs,
            summaryBlock = sb.toString().trim(),
            matchedMetricNames = matchedNames,
            availableCatalog = catalog,
            windowDays = windowDays,
            isBroadOverview = match.isBroadOverview,
        )
    }

    private fun matchPrompt(normPrompt: String, catalog: List<String>): MatchSpec {
        val codes = linkedSetOf<String>()
        val customLabels = linkedSetOf<String>()

        if (hasAnyKeyword(normPrompt, sleepKeywords)) {
            codes += listOf("sleep", "sleep_performance", "sleep_efficiency", "recovery", "respiratory_rate")
        }
        if (hasAnyKeyword(normPrompt, cardioKeywords)) {
            codes += listOf("hrv", "resting_heart_rate", "heart_rate", "vo2_max")
        }
        if (hasAnyKeyword(normPrompt, recoveryKeywords)) {
            codes += listOf("recovery", "hrv", "strain", "resting_heart_rate", "energy_burned")
        }
        if (hasAnyKeyword(normPrompt, oxygenTempKeywords)) {
            codes += listOf("spo2", "respiratory_rate", "skin_temp")
        }
        if (hasAnyKeyword(normPrompt, bodyActivityKeywords)) {
            codes += listOf("weight", "height", "steps", "energy_burned", "vo2_max", "waist", "neck", "hip", "body_fat", "body fat")
        }

        val isBroad = hasAnyKeyword(normPrompt, broadOverviewKeywords)

        for (label in catalog) {
            val normLabel = normalizeText(label)
            if (normLabel.length >= 3 && hasKeyword(normPrompt, normLabel)) {
                customLabels += normLabel
                continue
            }
            val words = normLabel.split(' ').filter { it.length >= 4 }
            if (words.any { hasKeyword(normPrompt, it) }) {
                customLabels += normLabel
            }
        }

        return MatchSpec(codes = codes, customLabels = customLabels, isBroadOverview = isBroad)
    }

    private fun detectWindowDays(normPrompt: String): Int? {
        return when {
            hasAnyKeyword(normPrompt, setOf("avui", "hoy", "today", "ahir", "ayer", "yesterday", "anit", "anoche")) -> 3
            hasAnyKeyword(normPrompt, setOf("setmana", "semana", "week", "7 dies", "7 dias", "7 days", "ultims dies", "ultimos dias")) -> 7
            hasAnyKeyword(normPrompt, setOf("mes", "month", "30 dies", "30 dias", "30 days")) -> 30
            hasAnyKeyword(normPrompt, setOf("90", "trimestre", "any", "ano", "year", "historic", "history", "evolucio", "evolucion")) -> null
            else -> 30
        }
    }

    private fun hasAnyKeyword(normPrompt: String, keywords: Set<String>): Boolean =
        keywords.any { hasKeyword(normPrompt, it) }

    private fun hasKeyword(normPrompt: String, keyword: String): Boolean {
        val escaped = Regex.escape(keyword)
        return Regex("""(?<![a-z0-9])$escaped(?![a-z0-9])""").containsMatchIn(normPrompt)
    }

    private fun normalizeText(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(Locale.US), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{Mn}+"""), "")
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun formatDate(epochMillis: Long): String =
        DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneOffset.UTC))

    private fun formatCompact(value: Double): String {
        val formatted = String.format(Locale.US, "%.1f", value)
        return if (formatted.endsWith(".0")) formatted.dropLast(2) else formatted
    }
}
