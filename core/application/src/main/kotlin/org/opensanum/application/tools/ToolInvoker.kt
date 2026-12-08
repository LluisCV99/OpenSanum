package org.opensanum.application.tools

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.opensanum.application.interoperability.AuthorizationService
import org.opensanum.application.retrieval.HybridRetriever
import org.opensanum.domain.anatomy.AnatomicalTaxonomy
import org.opensanum.domain.anatomy.AnatomyRepository
import org.opensanum.domain.anatomy.ClinicalEpisodeStatus
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.EpisodeRepository
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.Clock
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.ProposalId
import org.opensanum.domain.conversation.ToolTraceEntry
import org.opensanum.domain.documents.DocumentIndexPort
import org.opensanum.domain.documents.DocumentRepository
import org.opensanum.domain.health.HealthRepository
import org.opensanum.domain.health.PendingProposal
import org.opensanum.domain.health.ProposalKind
import org.opensanum.domain.health.ProposalStatus
import org.opensanum.domain.health.ProposalRepository
import org.opensanum.domain.interoperability.AccessScope
import org.opensanum.domain.interoperability.AuditOutcome
import org.opensanum.domain.interoperability.Principal

data class ToolDescriptor(
    val name: String,
    val description: String,
    val requiredScope: AccessScope,
    val inputSchema: JSONObject,
)

data class ToolExecutionResult(
    val ok: Boolean,
    val structuredJson: JSONObject,
    val trace: ToolTraceEntry,
    val errorCode: String? = null,
)

class ToolInvoker(
    private val authorizationService: AuthorizationService,
    private val documentRepository: DocumentRepository,
    private val documentIndex: DocumentIndexPort,
    private val hybridRetriever: HybridRetriever,
    private val healthRepository: HealthRepository,
    private val proposalRepository: ProposalRepository,
    private val clock: Clock,
    private val anatomyRepository: AnatomyRepository? = null,
    private val episodeRepository: EpisodeRepository? = null,
    private val taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
) {
    val descriptors: List<ToolDescriptor> = listOf(
        ToolDescriptor(
            name = "search_documents",
            description = "Search indexed personal health documents using hybrid lexical and semantic retrieval.",
            requiredScope = AccessScope.DOCUMENTS_SEARCH,
            inputSchema = schema(
                props = mapOf(
                    "query" to prop("string", "Search terms"),
                    "limit" to prop("integer", "Max results (1..10)"),
                ),
                required = listOf("query"),
            ),
        ),
        ToolDescriptor(
            name = "read_document_page",
            description = "Read extracted OCR text from a specific page of an authorized document.",
            requiredScope = AccessScope.DOCUMENTS_READ,
            inputSchema = schema(
                props = mapOf(
                    "documentId" to prop("string", "Document UUID"),
                    "page" to prop("integer", "0-based page number"),
                ),
                required = listOf("documentId", "page"),
            ),
        ),
        ToolDescriptor(
            name = "get_health_observations",
            description = "Read recorded health observations with original value, unit, reference range, and source.",
            requiredScope = AccessScope.HEALTH_READ,
            inputSchema = schema(
                props = mapOf(
                    "label" to prop("string", "Optional metric label filter"),
                    "limit" to prop("integer", "Max items (1..50)"),
                ),
            ),
        ),
        ToolDescriptor(
            name = "get_observation_history",
            description = "Read chronological history for a specific health observation label.",
            requiredScope = AccessScope.LABS_READ,
            inputSchema = schema(
                props = mapOf(
                    "label" to prop("string", "Observation label"),
                    "limit" to prop("integer", "Max items (1..50)"),
                ),
                required = listOf("label"),
            ),
        ),
        ToolDescriptor(
            name = "get_medication_records",
            description = "Read recorded medication entries and confirmation status.",
            requiredScope = AccessScope.MEDICATIONS_READ,
            inputSchema = schema(
                props = mapOf(
                    "limit" to prop("integer", "Max items (1..50)"),
                ),
            ),
        ),
        ToolDescriptor(
            name = "convert_units",
            description = "Deterministically convert compatible clinical/health units (kg/lb, cm/in, C/F, glucose mg/dL and mmol/L).",
            requiredScope = AccessScope.LABS_READ,
            inputSchema = schema(
                props = mapOf(
                    "value" to prop("number", "Numeric value"),
                    "fromUnit" to prop("string", "Source unit"),
                    "toUnit" to prop("string", "Target unit"),
                ),
                required = listOf("value", "fromUnit", "toUnit"),
            ),
        ),
        ToolDescriptor(
            name = "calculate_statistics",
            description = "Compute deterministic count, min, max, mean, median, and latest delta for a numeric observation series.",
            requiredScope = AccessScope.LABS_READ,
            inputSchema = schema(
                props = mapOf(
                    "label" to prop("string", "Observation label"),
                ),
                required = listOf("label"),
            ),
        ),
        ToolDescriptor(
            name = "create_visit_questions_draft",
            description = "Create a structured list of informational questions to prepare for a medical visit.",
            requiredScope = AccessScope.HEALTH_READ,
            inputSchema = schema(
                props = mapOf(
                    "topic" to prop("string", "Visit topic"),
                ),
                required = listOf("topic"),
            ),
        ),
        ToolDescriptor(
            name = "propose_health_record",
            description = "Create a pending health observation proposal requiring explicit local user confirmation before saving.",
            requiredScope = AccessScope.HEALTH_PROPOSE,
            inputSchema = schema(
                props = mapOf(
                    "label" to prop("string", "Observation name"),
                    "value" to prop("string", "Observed value"),
                    "unit" to prop("string", "Unit"),
                    "referenceRange" to prop("string", "Reference range"),
                ),
                required = listOf("label", "value"),
            ),
        ),
        ToolDescriptor(
            name = "propose_medication",
            description = "Create a pending medication proposal requiring explicit local user confirmation before saving.",
            requiredScope = AccessScope.HEALTH_PROPOSE,
            inputSchema = schema(
                props = mapOf(
                    "name" to prop("string", "Medication name"),
                    "dosage" to prop("string", "Dosage"),
                    "schedule" to prop("string", "Schedule"),
                ),
                required = listOf("name"),
            ),
        ),
        ToolDescriptor(
            name = "propose_memory_fact",
            description = "Create a pending personal health memory note (e.g., allergy, condition) requiring user confirmation.",
            requiredScope = AccessScope.HEALTH_PROPOSE,
            inputSchema = schema(
                props = mapOf(
                    "category" to prop("string", "Category such as allergy, condition, context"),
                    "content" to prop("string", "Fact content"),
                ),
                required = listOf("category", "content"),
            ),
        ),
        ToolDescriptor(
            name = "get_anatomical_history",
            description = "Read medical documents and clinical episodes associated with an anatomical region and optional laterality.",
            requiredScope = AccessScope.DOCUMENTS_SEARCH,
            inputSchema = schema(
                props = mapOf(
                    "regionId" to prop("string", "Canonical anatomical node ID (e.g., shoulder, knee, liver, thorax)"),
                    "laterality" to prop("string", "Optional laterality: RIGHT, LEFT, BILATERAL, NOT_APPLICABLE"),
                    "limit" to prop("integer", "Max items (1..30)"),
                ),
                required = listOf("regionId"),
            ),
        ),
        ToolDescriptor(
            name = "list_clinical_episodes",
            description = "List recorded clinical episodes or pathologies, optionally filtered by status or anatomical region.",
            requiredScope = AccessScope.HEALTH_READ,
            inputSchema = schema(
                props = mapOf(
                    "status" to prop("string", "Optional status: ACTIVE, MONITORING, RESOLVED, ARCHIVED"),
                    "regionId" to prop("string", "Optional anatomical node ID"),
                ),
            ),
        ),
        ToolDescriptor(
            name = "propose_document_classification",
            description = "Create a pending anatomical classification proposal for a document requiring user confirmation.",
            requiredScope = AccessScope.HEALTH_PROPOSE,
            inputSchema = schema(
                props = mapOf(
                    "documentId" to prop("string", "Document UUID"),
                    "regionId" to prop("string", "Canonical anatomical node ID"),
                    "laterality" to prop("string", "RIGHT, LEFT, BILATERAL, or NOT_APPLICABLE"),
                    "documentType" to prop("string", "ClinicalDocumentType (e.g., ULTRASOUND, XRAY, MRI)"),
                    "clinicalTitle" to prop("string", "Descriptive clinical title"),
                ),
                required = listOf("documentId", "regionId"),
            ),
        ),
        ToolDescriptor(
            name = "get_body_composition_history",
            description = "Read chronological body composition snapshots (weight, waist, neck, hip, wrist, forearm, body fat %, lean mass, FFMI) and start-to-latest progress deltas.",
            requiredScope = AccessScope.HEALTH_READ,
            inputSchema = schema(
                props = mapOf(
                    "limit" to prop("integer", "Max snapshots (1..60)"),
                ),
            ),
        ),
        ToolDescriptor(
            name = "propose_profile_update",
            description = "Propose updating one or more fields in the user's health profile or body measurements (weightKg, heightCm, waistCm, neckCm, hipCm, wristCm, forearmCm, skinfolds, referenceBodyFatPercent, ageYears, sex, bloodType, etc.) requiring explicit local user confirmation before saving.",
            requiredScope = AccessScope.HEALTH_PROPOSE,
            inputSchema = schema(
                props = mapOf(
                    "sex" to prop("string", "MALE or FEMALE"),
                    "ageYears" to prop("integer", "Age in years"),
                    "heightCm" to prop("number", "Height in cm"),
                    "weightKg" to prop("number", "Weight in kg"),
                    "waistCm" to prop("number", "Waist circumference in cm"),
                    "neckCm" to prop("number", "Neck circumference in cm"),
                    "hipCm" to prop("number", "Hip circumference in cm"),
                    "wristCm" to prop("number", "Wrist circumference in cm"),
                    "forearmCm" to prop("number", "Forearm circumference in cm"),
                    "skinfoldChestMm" to prop("number", "Chest skinfold in mm"),
                    "skinfoldAbdomenMm" to prop("number", "Abdomen skinfold in mm"),
                    "skinfoldThighMm" to prop("number", "Thigh skinfold in mm"),
                    "skinfoldTricepsMm" to prop("number", "Triceps skinfold in mm"),
                    "skinfoldSuprailiacMm" to prop("number", "Suprailiac skinfold in mm"),
                    "skinfoldMidaxillaryMm" to prop("number", "Midaxillary skinfold in mm"),
                    "skinfoldSubscapularMm" to prop("number", "Subscapular skinfold in mm"),
                    "referenceBodyFatPercent" to prop("number", "Reference scan body fat % (DEXA/InBody/BodPod)"),
                    "referenceBodyFatSource" to prop("string", "Reference scan source (e.g., DEXA, InBody, BodPod)"),
                    "bloodType" to prop("string", "Blood type"),
                    "allergiesSummary" to prop("string", "Allergies summary"),
                    "conditionsSummary" to prop("string", "Conditions summary"),
                    "surgeriesHistory" to prop("string", "Surgeries or procedures history"),
                    "familyHistory" to prop("string", "Family history"),
                ),
            ),
        ),
    )

    suspend fun invoke(
        principal: Principal,
        toolName: String,
        arguments: JSONObject,
    ): ToolExecutionResult {
        val started = clock.nowMillis()
        val descriptor = descriptors.firstOrNull { it.name == toolName }
            ?: return fail(toolName, started, "UNKNOWN_TOOL", "Unknown tool")

        // Validate unexpected fields (strict schema)
        val allowedProps = descriptor.inputSchema.getJSONObject("properties").keys().asSequence().toSet()
        for (key in arguments.keys()) {
            if (key !in allowedProps) {
                return fail(toolName, started, "INVALID_ARGUMENTS", "Unexpected parameter: $key")
            }
        }
        val reqArr = descriptor.inputSchema.optJSONArray("required")
        if (reqArr != null) {
            for (i in 0 until reqArr.length()) {
                val reqKey = reqArr.getString(i)
                if (!arguments.has(reqKey) || arguments.isNull(reqKey)) {
                    return fail(toolName, started, "INVALID_ARGUMENTS", "Missing required parameter: $reqKey")
                }
            }
        }

        if (!authorizationService.authorize(principal, descriptor.requiredScope, "tool:$toolName")) {
            return fail(toolName, started, "UNAUTHORIZED", "Access denied or scope missing")
        }

        return try {
            val resultJson = when (toolName) {
                "search_documents" -> execSearchDocuments(arguments)
                "read_document_page" -> execReadDocumentPage(arguments)
                "get_health_observations" -> execGetObservations(arguments)
                "get_observation_history" -> execGetObservationHistory(arguments)
                "get_medication_records" -> execGetMedications(arguments)
                "convert_units" -> execConvertUnits(arguments)
                "calculate_statistics" -> execCalculateStatistics(arguments)
                "create_visit_questions_draft" -> execVisitQuestions(arguments)
                "propose_health_record" -> execProposeHealthRecord(principal, arguments)
                "propose_medication" -> execProposeMedication(principal, arguments)
                "propose_memory_fact" -> execProposeMemoryFact(principal, arguments)
                "get_anatomical_history" -> execGetAnatomicalHistory(arguments)
                "list_clinical_episodes" -> execListClinicalEpisodes(arguments)
                "propose_document_classification" -> execProposeDocumentClassification(principal, arguments)
                "get_body_composition_history" -> execGetBodyCompositionHistory(arguments)
                "propose_profile_update" -> execProposeProfileUpdate(principal, arguments)
                else -> throw IllegalArgumentException("Unsupported tool")
            }
            val elapsed = (clock.nowMillis() - started).coerceAtLeast(0)
            ToolExecutionResult(
                ok = true,
                structuredJson = resultJson,
                trace = ToolTraceEntry(
                    toolName = toolName,
                    summary = "ok",
                    durationMs = elapsed,
                    succeeded = true,
                ),
            )
        } catch (e: IllegalArgumentException) {
            authorizationService.recordOutcome(
                principal,
                descriptor.requiredScope,
                "tool:$toolName",
                AuditOutcome.ERROR,
            )
            fail(toolName, started, "INVALID_ARGUMENTS", e.message ?: "Invalid arguments")
        }
    }

    private suspend fun execSearchDocuments(args: JSONObject): JSONObject {
        val query = args.getString("query").trim().take(160)
        require(query.isNotBlank()) { "query must not be blank" }
        val limit = args.optInt("limit", 5).coerceIn(1, 10)
        val spans = hybridRetriever.retrieve(query, maxSpans = limit)
        val arr = JSONArray()
        for (span in spans) {
            arr.put(
                JSONObject()
                    .put("evidenceId", span.id)
                    .put("documentId", span.documentId.value)
                    .put("documentName", span.documentName)
                    .put("page", span.pageNumber + 1)
                    .put("excerpt", span.excerpt.take(300)),
            )
        }
        return JSONObject().put("matches", arr).put("count", arr.length())
    }

    private suspend fun execReadDocumentPage(args: JSONObject): JSONObject {
        val docIdStr = args.getString("documentId").trim()
        val pageIndex = args.getInt("page")
        require(pageIndex >= 0) { "page must be >= 0" }
        val doc = documentRepository.getDocument(DocumentId(docIdStr))
            ?: throw IllegalArgumentException("Document not found")
        val pages = documentIndex.getPages(doc.id)
        val page = pages.firstOrNull { it.pageNumber == pageIndex }
            ?: throw IllegalArgumentException("Page not indexed")
        return JSONObject()
            .put("documentId", doc.id.value)
            .put("documentName", doc.displayName)
            .put("page", page.pageNumber + 1)
            .put("text", page.extractedText.take(4000))
    }

    private suspend fun execGetObservations(args: JSONObject): JSONObject {
        val label = args.optString("label", "").trim().ifBlank { null }
        val limit = args.optInt("limit", 20).coerceIn(1, 50)
        val list = healthRepository.listObservations(labelFilter = label).take(limit)
        return JSONObject().put("observations", observationsToJson(list))
    }

    private suspend fun execGetObservationHistory(args: JSONObject): JSONObject {
        val label = args.getString("label").trim()
        require(label.isNotBlank()) { "label must not be blank" }
        val limit = args.optInt("limit", 30).coerceIn(1, 50)
        val list = healthRepository.listObservations(labelFilter = label).take(limit)
        return JSONObject().put("label", label).put("observations", observationsToJson(list))
    }

    private suspend fun execGetMedications(args: JSONObject): JSONObject {
        val limit = args.optInt("limit", 25).coerceIn(1, 50)
        val meds = healthRepository.listMedications().take(limit)
        val arr = JSONArray()
        for (m in meds) {
            arr.put(
                JSONObject()
                    .put("id", m.id.value)
                    .put("name", m.name)
                    .put("dosage", m.dosage)
                    .put("schedule", m.schedule)
                    .put("status", m.status.name)
                    .put("userConfirmed", m.userConfirmed),
            )
        }
        return JSONObject().put("medications", arr)
    }

    private fun execConvertUnits(args: JSONObject): JSONObject {
        val value = BigDecimal(args.get("value").toString())
        val from = args.getString("fromUnit").trim().lowercase()
        val to = args.getString("toUnit").trim().lowercase()
        val mc = MathContext(8, RoundingMode.HALF_UP)

        val converted: BigDecimal = when {
            from == to -> value
            from == "kg" && to == "lb" -> value.multiply(BigDecimal("2.20462262"), mc)
            from == "lb" && to == "kg" -> value.divide(BigDecimal("2.20462262"), mc)
            from == "cm" && to == "in" -> value.divide(BigDecimal("2.54"), mc)
            from == "in" && to == "cm" -> value.multiply(BigDecimal("2.54"), mc)
            from == "c" && to == "f" -> value.multiply(BigDecimal("1.8"), mc).add(BigDecimal("32"), mc)
            from == "f" && to == "c" -> value.subtract(BigDecimal("32"), mc).divide(BigDecimal("1.8"), mc)
            from == "mg/dl" && to == "mmol/l" -> value.divide(BigDecimal("18.0182"), mc) // glucose
            from == "mmol/l" && to == "mg/dl" -> value.multiply(BigDecimal("18.0182"), mc) // glucose
            else -> throw IllegalArgumentException("Incompatible or unsupported unit conversion: $from -> $to")
        }
        return JSONObject()
            .put("inputValue", value.stripTrailingZeros().toPlainString())
            .put("fromUnit", from)
            .put("convertedValue", converted.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString())
            .put("toUnit", to)
    }

    private suspend fun execCalculateStatistics(args: JSONObject): JSONObject {
        val label = args.getString("label").trim()
        require(label.isNotBlank()) { "label must not be blank" }
        val series = healthRepository.listObservations(labelFilter = label)
            .mapNotNull { obs -> obs.numericValue?.let { obs to it } }
            .sortedBy { it.first.observedAt }
        if (series.isEmpty()) {
            return JSONObject().put("label", label).put("count", 0)
        }
        val values = series.map { it.second }.sorted()
        val sum = values.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
        val count = values.size
        val mean = sum.divide(BigDecimal(count), 4, RoundingMode.HALF_UP)
        val median = if (count % 2 == 1) {
            values[count / 2]
        } else {
            values[count / 2 - 1].add(values[count / 2]).divide(BigDecimal("2"), 4, RoundingMode.HALF_UP)
        }
        val latestDelta = if (series.size >= 2) {
            series.last().second.subtract(series[series.size - 2].second)
        } else {
            null
        }
        return JSONObject()
            .put("label", label)
            .put("unit", series.last().first.unit)
            .put("count", count)
            .put("min", values.first().stripTrailingZeros().toPlainString())
            .put("max", values.last().stripTrailingZeros().toPlainString())
            .put("mean", mean.stripTrailingZeros().toPlainString())
            .put("median", median.stripTrailingZeros().toPlainString())
            .apply {
                if (latestDelta != null) {
                    put("latestDelta", latestDelta.stripTrailingZeros().toPlainString())
                }
            }
    }

    private suspend fun execVisitQuestions(args: JSONObject): JSONObject {
        val topic = args.getString("topic").trim().take(120)
        require(topic.isNotBlank()) { "topic must not be blank" }
        val recentObs = healthRepository.listObservations().take(5)
        val activeMeds = healthRepository.listMedications().take(5)
        val questions = JSONArray()
            .put("What is the clinical context for '$topic' given my recent measurements?")
            .put("Are there follow-up checks or reference ranges I should monitor?")
            .put("Which warning signs would require prompt medical attention?")
        if (activeMeds.isNotEmpty()) {
            questions.put("Could any of my recorded medications (${activeMeds.joinToString { it.name }}) interact with this?")
        }
        return JSONObject()
            .put("topic", topic)
            .put("referencedObservationCount", recentObs.size)
            .put("questions", questions)
    }

    private suspend fun execProposeHealthRecord(principal: Principal, args: JSONObject): JSONObject {
        val label = args.getString("label").trim().take(120)
        val value = args.getString("value").trim().take(240)
        val unit = args.optString("unit", "").trim().take(32)
        val range = args.optString("referenceRange", "").trim().take(64)
        require(label.isNotBlank() && value.isNotBlank()) { "label and value must not be blank" }

        val now = clock.nowMillis()
        val payload = JSONObject()
            .put("label", label)
            .put("value", value)
            .put("unit", unit)
            .put("referenceRange", range)
            .toString()
        val hash = sha256Hex(payload)
        val proposal = PendingProposal(
            id = ProposalId.random(),
            principalLabel = when (principal) {
                Principal.LocalUser -> "local_user"
                Principal.LocalModel -> "local_model"
                is Principal.ExternalMcpClient -> "mcp:${principal.label.take(32)}"
            },
            kind = ProposalKind.HEALTH_OBSERVATION,
            title = label,
            summary = if (unit.isNotBlank()) "$value $unit" else value,
            payloadJson = payload,
            payloadHash = hash,
            createdAt = now,
            expiresAt = now + 30 * 60 * 1000L,
            status = ProposalStatus.PENDING,
        )
        proposalRepository.createProposal(proposal)
        return JSONObject()
            .put("proposalId", proposal.id.value)
            .put("status", ProposalStatus.PENDING.name)
            .put("requiresLocalConfirmation", true)
    }

    private suspend fun execProposeMedication(principal: Principal, args: JSONObject): JSONObject {
        val name = args.getString("name").trim().take(120)
        val dosage = args.optString("dosage", "").trim().take(120)
        val schedule = args.optString("schedule", "").trim().take(120)
        require(name.isNotBlank()) { "name must not be blank" }

        val now = clock.nowMillis()
        val payload = JSONObject()
            .put("name", name)
            .put("dosage", dosage)
            .put("schedule", schedule)
            .toString()
        val proposal = PendingProposal(
            id = ProposalId.random(),
            principalLabel = principalLabel(principal),
            kind = ProposalKind.MEDICATION,
            title = name,
            summary = listOf(dosage, schedule).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { name },
            payloadJson = payload,
            payloadHash = sha256Hex(payload),
            createdAt = now,
            expiresAt = now + 24 * 60 * 60 * 1000L,
            status = ProposalStatus.PENDING,
        )
        proposalRepository.createProposal(proposal)
        return JSONObject()
            .put("proposalId", proposal.id.value)
            .put("status", ProposalStatus.PENDING.name)
            .put("requiresLocalConfirmation", true)
    }

    private suspend fun execGetBodyCompositionHistory(args: JSONObject): JSONObject {
        val limit = args.optInt("limit", 30).coerceIn(1, 60)
        val snapshots = healthRepository.listBodyCompositionHistory(limit)
        val arr = JSONArray()
        for (s in snapshots) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("recordedAt", s.recordedAt)
                    .put("weightKg", s.weightKg)
                    .put("waistCm", s.waistCm)
                    .put("neckCm", s.neckCm)
                    .put("hipCm", s.hipCm)
                    .put("wristCm", s.wristCm)
                    .put("forearmCm", s.forearmCm)
                    .put("bodyFatPercent", s.bodyFatPercent)
                    .put("bodyFatMethod", s.bodyFatMethod)
                    .put("leanBodyMassKg", s.leanBodyMassKg)
                    .put("fatMassKg", s.fatMassKg)
                    .put("ffmi", s.ffmi)
                    .put("source", s.source),
            )
        }
        val deltas = JSONObject()
        if (snapshots.size >= 2) {
            val latest = snapshots.first()
            val earliest = snapshots.last()
            if (latest.weightKg != null && earliest.weightKg != null) {
                deltas.put("weightKgDelta", ((latest.weightKg!! - earliest.weightKg!!) * 10.0).toLong() / 10.0)
            }
            if (latest.waistCm != null && earliest.waistCm != null) {
                deltas.put("waistCmDelta", ((latest.waistCm!! - earliest.waistCm!!) * 10.0).toLong() / 10.0)
            }
            if (latest.bodyFatPercent != null && earliest.bodyFatPercent != null) {
                deltas.put("bodyFatPercentDelta", ((latest.bodyFatPercent!! - earliest.bodyFatPercent!!) * 10.0).toLong() / 10.0)
            }
            if (latest.leanBodyMassKg != null && earliest.leanBodyMassKg != null) {
                deltas.put("leanBodyMassKgDelta", ((latest.leanBodyMassKg!! - earliest.leanBodyMassKg!!) * 10.0).toLong() / 10.0)
            }
        }
        return JSONObject()
            .put("count", snapshots.size)
            .put("snapshots", arr)
            .put("deltas", deltas)
    }

    private suspend fun execProposeProfileUpdate(principal: Principal, args: JSONObject): JSONObject {
        val current = healthRepository.getHealthProfile()
        val payload = JSONObject()
        val changesArr = JSONArray()
        val summaryParts = mutableListOf<String>()

        fun recordChange(key: String, label: String, before: String, after: String, unit: String) {
            changesArr.put(
                JSONObject()
                    .put("field", key)
                    .put("label", label)
                    .put("before", before)
                    .put("after", after)
                    .put("unit", unit),
            )
            val suffix = if (unit.isNotBlank()) " $unit" else ""
            summaryParts += "$label: $after$suffix"
        }

        fun optNum(key: String, label: String, unit: String, currentVal: Double?, range: ClosedFloatingPointRange<Double>) {
            if (!args.has(key) || args.isNull(key)) return
            val v = args.optDouble(key, Double.NaN)
            require(v.isFinite() && v in range) { "$key out of range" }
            payload.put(key, v)
            val before = currentVal?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
            val after = String.format(Locale.US, "%.1f", v)
            recordChange(key, label, before, after, unit)
        }

        if (args.has("sex") && !args.isNull("sex")) {
            val rawSex = args.getString("sex").trim().uppercase(Locale.US)
            val parsedSex = runCatching { org.opensanum.domain.health.BiologicalSex.valueOf(rawSex) }.getOrNull()
                ?: throw IllegalArgumentException("Invalid sex")
            payload.put("sex", parsedSex.name)
            recordChange("sex", "Sex", current.sex.name, parsedSex.name, "")
        }
        if (args.has("ageYears") && !args.isNull("ageYears")) {
            val age = args.getInt("ageYears")
            require(age in 1..120) { "ageYears out of range" }
            payload.put("ageYears", age)
            recordChange("ageYears", "Age", current.ageYears?.toString() ?: "—", age.toString(), "yr")
        }
        optNum("heightCm", "Height", "cm", current.heightCm, 40.0..260.0)
        optNum("weightKg", "Weight", "kg", current.weightKg, 10.0..400.0)
        optNum("waistCm", "Waist", "cm", current.waistCm, 40.0..220.0)
        optNum("neckCm", "Neck", "cm", current.neckCm, 20.0..80.0)
        optNum("hipCm", "Hip", "cm", current.hipCm, 50.0..220.0)
        optNum("wristCm", "Wrist", "cm", current.wristCm, 10.0..30.0)
        optNum("forearmCm", "Forearm", "cm", current.forearmCm, 15.0..55.0)
        optNum("skinfoldChestMm", "Chest skinfold", "mm", current.skinfoldChestMm, 2.0..100.0)
        optNum("skinfoldAbdomenMm", "Abdomen skinfold", "mm", current.skinfoldAbdomenMm, 2.0..100.0)
        optNum("skinfoldThighMm", "Thigh skinfold", "mm", current.skinfoldThighMm, 2.0..100.0)
        optNum("skinfoldTricepsMm", "Triceps skinfold", "mm", current.skinfoldTricepsMm, 2.0..100.0)
        optNum("skinfoldSuprailiacMm", "Suprailiac skinfold", "mm", current.skinfoldSuprailiacMm, 2.0..100.0)
        optNum("skinfoldMidaxillaryMm", "Midaxillary skinfold", "mm", current.skinfoldMidaxillaryMm, 2.0..100.0)
        optNum("skinfoldSubscapularMm", "Subscapular skinfold", "mm", current.skinfoldSubscapularMm, 2.0..100.0)
        optNum("referenceBodyFatPercent", "Reference body fat", "%", current.referenceBodyFatPercent, 2.0..70.0)

        if (args.has("referenceBodyFatSource") && !args.isNull("referenceBodyFatSource")) {
            val src = args.getString("referenceBodyFatSource").trim().take(32)
            if (src.isNotBlank()) {
                payload.put("referenceBodyFatSource", src)
                recordChange("referenceBodyFatSource", "Reference source", current.referenceBodyFatSource.ifBlank { "—" }, src, "")
            }
        }
        fun optStr(key: String, label: String, currentStr: String, maxLen: Int) {
            if (!args.has(key) || args.isNull(key)) return
            val s = args.getString(key).trim().take(maxLen)
            payload.put(key, s)
            recordChange(key, label, currentStr.ifBlank { "—" }, s.ifBlank { "—" }, "")
        }
        optStr("bloodType", "Blood type", current.bloodType, 16)
        optStr("allergiesSummary", "Allergies", current.allergiesSummary, 400)
        optStr("conditionsSummary", "Conditions", current.conditionsSummary, 400)
        optStr("surgeriesHistory", "Surgeries", current.surgeriesHistory, 400)
        optStr("familyHistory", "Family history", current.familyHistory, 400)

        require(changesArr.length() > 0) { "At least one profile field is required" }
        payload.put("changes", changesArr)

        val now = clock.nowMillis()
        val payloadStr = payload.toString()
        val proposal = PendingProposal(
            id = ProposalId.random(),
            principalLabel = principalLabel(principal),
            kind = ProposalKind.PROFILE_UPDATE,
            title = summaryParts.take(2).joinToString(" · "),
            summary = summaryParts.joinToString(", "),
            payloadJson = payloadStr,
            payloadHash = sha256Hex(payloadStr),
            createdAt = now,
            expiresAt = now + 24 * 60 * 60 * 1000L,
            status = ProposalStatus.PENDING,
        )
        proposalRepository.createProposal(proposal)
        return JSONObject()
            .put("proposalId", proposal.id.value)
            .put("status", ProposalStatus.PENDING.name)
            .put("requiresLocalConfirmation", true)
    }

    private suspend fun execProposeMemoryFact(principal: Principal, args: JSONObject): JSONObject {
        val category = args.getString("category").trim().take(48).ifBlank { "context" }
        val content = args.getString("content").trim().take(300)
        require(content.isNotBlank()) { "content must not be blank" }

        val now = clock.nowMillis()
        val payload = JSONObject()
            .put("category", category)
            .put("content", content)
            .toString()
        val proposal = PendingProposal(
            id = ProposalId.random(),
            principalLabel = principalLabel(principal),
            kind = ProposalKind.MEMORY_FACT,
            title = category,
            summary = content,
            payloadJson = payload,
            payloadHash = sha256Hex(payload),
            createdAt = now,
            expiresAt = now + 24 * 60 * 60 * 1000L,
            status = ProposalStatus.PENDING,
        )
        proposalRepository.createProposal(proposal)
        return JSONObject()
            .put("proposalId", proposal.id.value)
            .put("status", ProposalStatus.PENDING.name)
            .put("requiresLocalConfirmation", true)
    }

    private suspend fun execGetAnatomicalHistory(args: JSONObject): JSONObject {
        val rawRegion = args.getString("regionId").trim().lowercase()
        val nodeId = AnatomicalNodeId(rawRegion)
        require(taxonomy.contains(nodeId)) { "Unknown anatomical region: $rawRegion" }
        val lat = args.optString("laterality", "").trim().uppercase().ifBlank { null }
            ?.let { runCatching { Laterality.valueOf(it) }.getOrNull() }
        val limit = args.optInt("limit", 15).coerceIn(1, 30)

        val anatomyRepo = anatomyRepository
        val epRepo = episodeRepository
        if (anatomyRepo == null) {
            return JSONObject().put("regionId", nodeId.value).put("documents", JSONArray()).put("episodes", JSONArray())
        }

        val targetNodes = taxonomy.descendantsOf(nodeId, includeSelf = true)
        val links = anatomyRepo.listAnatomyLinks().filter { link ->
            link.nodeId in targetNodes && (lat == null || lat == Laterality.NOT_APPLICABLE || link.laterality == lat || link.laterality == Laterality.BILATERAL || link.laterality == Laterality.NOT_APPLICABLE)
        }
        val docsById = documentRepository.listDocuments().associateBy { it.id }
        val matchedDocs = links.mapNotNull { docsById[it.documentId] }
            .distinctBy { it.id }
            .sortedByDescending { it.effectiveDateMillis }
            .take(limit)

        val docsArr = JSONArray()
        for (doc in matchedDocs) {
            docsArr.put(
                JSONObject()
                    .put("id", doc.id.value)
                    .put("title", doc.effectiveTitle)
                    .put("documentType", doc.documentType.name)
                    .put("studyDateMillis", doc.effectiveDateMillis)
                    .put("classificationStatus", doc.classificationStatus.name)
                    .put("aiSummary", doc.aiSummary ?: ""),
            )
        }

        val episodesArr = JSONArray()
        if (epRepo != null) {
            val eps = epRepo.listEpisodes(includeArchived = false).filter { ep ->
                ep.primaryNodeId in targetNodes && (lat == null || lat == Laterality.NOT_APPLICABLE || ep.laterality == lat || ep.laterality == Laterality.BILATERAL || ep.laterality == Laterality.NOT_APPLICABLE)
            }
            for (ep in eps.take(limit)) {
                episodesArr.put(
                    JSONObject()
                        .put("id", ep.id.value)
                        .put("title", ep.title)
                        .put("pathologyLabel", ep.pathologyLabel)
                        .put("conditionKind", ep.conditionKind.name)
                        .put("status", ep.status.name)
                        .put("laterality", ep.laterality.name),
                )
            }
        }
        return JSONObject()
            .put("regionId", nodeId.value)
            .put("documents", docsArr)
            .put("episodes", episodesArr)
    }

    private suspend fun execListClinicalEpisodes(args: JSONObject): JSONObject {
        val epRepo = episodeRepository ?: return JSONObject().put("episodes", JSONArray())
        val statusFilter = args.optString("status", "").trim().uppercase().ifBlank { null }
            ?.let { runCatching { ClinicalEpisodeStatus.valueOf(it) }.getOrNull() }
        val regionFilter = args.optString("regionId", "").trim().lowercase().ifBlank { null }
            ?.let { AnatomicalNodeId(it) }
        val targetNodes = regionFilter?.let {
            require(taxonomy.contains(it)) { "Unknown anatomical region: ${it.value}" }
            taxonomy.descendantsOf(it, includeSelf = true)
        }

        val list = epRepo.listEpisodes(includeArchived = statusFilter == ClinicalEpisodeStatus.ARCHIVED)
            .filter { ep ->
                (statusFilter == null || ep.status == statusFilter) &&
                    (targetNodes == null || ep.primaryNodeId in targetNodes)
            }
        val arr = JSONArray()
        for (ep in list.take(30)) {
            arr.put(
                JSONObject()
                    .put("id", ep.id.value)
                    .put("title", ep.title)
                    .put("pathologyLabel", ep.pathologyLabel)
                    .put("conditionKind", ep.conditionKind.name)
                    .put("severity", ep.severity.name)
                    .put("status", ep.status.name)
                    .put("primaryNodeId", ep.primaryNodeId.value)
                    .put("laterality", ep.laterality.name)
                    .put("onsetDateMillis", ep.onsetDateMillis)
                    .put("resolvedDateMillis", ep.resolvedDateMillis),
            )
        }
        return JSONObject().put("episodes", arr)
    }

    private suspend fun execProposeDocumentClassification(principal: Principal, args: JSONObject): JSONObject {
        val docIdRaw = args.getString("documentId").trim()
        val regionRaw = args.getString("regionId").trim().lowercase()
        val nodeId = AnatomicalNodeId(regionRaw)
        require(taxonomy.contains(nodeId)) { "Unknown anatomical region: $regionRaw" }
        val doc = documentRepository.getDocument(DocumentId(docIdRaw))
            ?: throw IllegalArgumentException("Unknown document: $docIdRaw")

        val rawLat = args.optString("laterality", "NOT_APPLICABLE").trim().uppercase()
        val parsedLat = runCatching { Laterality.valueOf(rawLat) }.getOrDefault(Laterality.NOT_APPLICABLE)
        val normLat = taxonomy.normalizeLaterality(nodeId, parsedLat)
        val docTypeRaw = args.optString("documentType", doc.documentType.name).trim().uppercase()
        val docType = runCatching { org.opensanum.domain.anatomy.ClinicalDocumentType.valueOf(docTypeRaw) }
            .getOrDefault(doc.documentType)
        val title = args.optString("clinicalTitle", doc.clinicalTitle ?: doc.displayName).trim().take(160)

        val now = clock.nowMillis()
        val linksArr = JSONArray().put(
            JSONObject()
                .put("nodeId", nodeId.value)
                .put("laterality", normLat.name)
                .put("lateralityAmbiguous", false)
                .put("confidence", 0.95),
        )
        val payload = JSONObject()
            .put("documentId", doc.id.value)
            .put("clinicalTitle", title)
            .put("documentType", docType.name)
            .put("ambiguousLaterality", false)
            .put("anatomicalLinks", linksArr)
            .toString()

        val proposal = PendingProposal(
            id = ProposalId.random(),
            principalLabel = principalLabel(principal),
            kind = ProposalKind.DOCUMENT_CLASSIFICATION,
            title = title,
            summary = "${nodeId.value} (${normLat.name})",
            payloadJson = payload,
            payloadHash = sha256Hex(payload),
            createdAt = now,
            expiresAt = now + 7L * 24 * 60 * 60 * 1000L,
            status = ProposalStatus.PENDING,
        )
        proposalRepository.createProposal(proposal)
        return JSONObject()
            .put("proposalId", proposal.id.value)
            .put("status", proposal.status.name)
            .put("regionId", nodeId.value)
            .put("laterality", normLat.name)
    }

    private fun principalLabel(principal: Principal): String = when (principal) {
        Principal.LocalUser -> "local_user"
        Principal.LocalModel -> "local_model"
        is Principal.ExternalMcpClient -> "mcp:${principal.label.take(32)}"
    }

    private fun observationsToJson(list: List<org.opensanum.domain.health.HealthObservation>): JSONArray {
        val arr = JSONArray()
        for (obs in list) {
            arr.put(
                JSONObject()
                    .put("id", obs.id.value)
                    .put("label", obs.label)
                    .put("value", obs.rawValue)
                    .put("unit", obs.unit)
                    .put("referenceRange", obs.referenceRange)
                    .put("source", obs.source)
                    .put("verification", obs.verificationStatus.name)
                    .put("observedAt", obs.observedAt),
            )
        }
        return arr
    }

    private fun fail(toolName: String, started: Long, code: String, message: String): ToolExecutionResult {
        val elapsed = (clock.nowMillis() - started).coerceAtLeast(0)
        return ToolExecutionResult(
            ok = false,
            structuredJson = JSONObject().put("errorCode", code).put("message", message),
            trace = ToolTraceEntry(toolName = toolName, summary = code, durationMs = elapsed, succeeded = false),
            errorCode = code,
        )
    }

    private fun sha256Hex(input: String): String = MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun prop(type: String, description: String): JSONObject =
        JSONObject().put("type", type).put("description", description)

    private fun schema(props: Map<String, JSONObject>, required: List<String> = emptyList()): JSONObject {
        val propsJson = JSONObject()
        for ((k, v) in props) propsJson.put(k, v)
        return JSONObject()
            .put("type", "object")
            .put("properties", propsJson)
            .put("additionalProperties", false)
            .apply {
                if (required.isNotEmpty()) put("required", JSONArray(required))
            }
    }
}
