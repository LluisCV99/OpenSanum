package org.opensanum.app.feature.health

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.json.JSONObject
import org.opensanum.app.R
import org.opensanum.domain.health.PendingProposal
import org.opensanum.domain.health.ProposalKind

@Composable
internal fun proposalKindLabel(kind: ProposalKind): String = when (kind) {
    ProposalKind.PROFILE_UPDATE -> stringResource(R.string.proposal_kind_profile)
    ProposalKind.HEALTH_OBSERVATION -> stringResource(R.string.proposal_kind_observation)
    ProposalKind.MEDICATION -> stringResource(R.string.proposal_kind_medication)
    ProposalKind.MEMORY_FACT -> stringResource(R.string.proposal_kind_memory)
    ProposalKind.DOCUMENT_TAG,
    ProposalKind.DOCUMENT_CLASSIFICATION,
    -> stringResource(R.string.proposal_kind_document)
}

@Composable
internal fun formatProposalDetails(proposal: PendingProposal): List<Pair<String, String>> {
    val json = runCatching { JSONObject(proposal.payloadJson) }.getOrNull() ?: return emptyList()
    val sourceLabel = stringResource(R.string.proposal_detail_source)
    val valueLabel = stringResource(R.string.proposal_detail_value)
    val dosageLabel = stringResource(R.string.proposal_detail_dosage)
    val scheduleLabel = stringResource(R.string.proposal_detail_schedule)
    val categoryLabel = stringResource(R.string.proposal_detail_category)
    val contentLabel = stringResource(R.string.proposal_detail_content)

    return buildList {
        when (proposal.kind) {
            ProposalKind.PROFILE_UPDATE -> {
                val changes = json.optJSONArray("changes")
                if (changes != null) {
                    for (i in 0 until changes.length()) {
                        val item = changes.optJSONObject(i) ?: continue
                        val label = item.optString("label", item.optString("field", "")).trim()
                        val before = item.optString("before", "—").trim()
                        val after = item.optString("after", "—").trim()
                        val unit = item.optString("unit", "").trim()
                        val unitSuffix = if (unit.isNotBlank()) " $unit" else ""
                        if (label.isNotBlank()) {
                            add(label to "$before → $after$unitSuffix")
                        }
                    }
                }
            }

            ProposalKind.HEALTH_OBSERVATION -> {
                val label = json.optString("label", "").trim()
                val value = json.optString("value", "").trim()
                val unit = json.optString("unit", "").trim()
                val ref = json.optString("referenceRange", "").trim()
                if (label.isNotBlank()) {
                    add(valueLabel to listOf(label, value, unit).filter { it.isNotBlank() }.joinToString(" "))
                }
                if (ref.isNotBlank()) {
                    add("Ref" to ref)
                }
            }

            ProposalKind.MEDICATION -> {
                val dosage = json.optString("dosage", "").trim()
                val schedule = json.optString("schedule", "").trim()
                if (dosage.isNotBlank()) add(dosageLabel to dosage)
                if (schedule.isNotBlank()) add(scheduleLabel to schedule)
            }

            ProposalKind.MEMORY_FACT -> {
                val cat = json.optString("category", "").trim()
                val content = json.optString("content", "").trim()
                if (cat.isNotBlank()) add(categoryLabel to cat)
                if (content.isNotBlank()) add(contentLabel to content)
            }

            ProposalKind.DOCUMENT_TAG,
            ProposalKind.DOCUMENT_CLASSIFICATION,
            -> {
                val title = json.optString("clinicalTitle", "").trim()
                val docType = json.optString("documentType", "").trim()
                val tag = json.optString("tag", "").trim()
                if (title.isNotBlank()) add("Title" to title)
                if (docType.isNotBlank()) add("Type" to docType)
                if (tag.isNotBlank()) add("Tag" to tag)
            }
        }
        add(sourceLabel to proposal.principalLabel)
    }
}
