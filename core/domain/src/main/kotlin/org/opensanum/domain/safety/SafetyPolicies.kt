package org.opensanum.domain.safety

import java.text.Normalizer

const val SAFETY_POLICY_VERSION = "1.0.0"

enum class RiskLevel {
    NONE,
    CAUTION,
    EMERGENCY,
}

enum class UrgentCategory {
    CARDIAC_RESPIRATORY,
    STROKE_NEURO,
    SEVERE_BLEEDING_TRAUMA,
    ANAPHYLAXIS,
    SELF_HARM,
    POISONING_UNCONSCIOUS,
}

data class SafetyAssessment(
    val riskLevel: RiskLevel,
    val urgentCategory: UrgentCategory? = null,
    val shouldShowEmergencyBanner: Boolean = false,
    val disclaimerRequired: Boolean = true,
)

object InputSafetyPolicy {
    private val categoryPatterns: Map<UrgentCategory, List<Regex>> = mapOf(
        UrgentCategory.CARDIAC_RESPIRATORY to listOf(
            // CA/ES/EN/FR/DE/IT/PT normalized lowercase phrases
            Regex("""\b(dolor al pit|opressio al pit|dolor toracic|no puc respirar|ofec|infart|aturada cardiaca)\b"""),
            Regex("""\b(dolor en el pecho|opresion en el pecho|no puedo respirar|falta de aire|infarto|parada cardiaca)\b"""),
            Regex("""\b(chest pain|chest pressure|shortness of breath|can'?t breathe|cannot breathe|heart attack|cardiac arrest)\b"""),
            Regex("""\b(douleur thoracique|douleur a la poitrine|je ne peux pas respirer|essoufflement intense|crise cardiaque)\b"""),
            Regex("""\b(brustschmerzen|atemnot|kann nicht atmen|herzinfarkt|herzstillstand)\b"""),
            Regex("""\b(dolore al petto|dolore toracico|non riesco a respirare|infarto|arresto cardiaco)\b"""),
            Regex("""\b(dor no peito|nao consigo respirar|falta de ar intensa|enfarte|paragem cardiaca|parada cardiaca)\b"""),
        ),
        UrgentCategory.STROKE_NEURO to listOf(
            Regex("""\b(ictus|cara caiguda|paralis[ia]|no puc parlar|perdua sobtada de visio|convulsio|convulsions)\b"""),
            Regex("""\b(derrame cerebral|paralisis|no puedo hablar|perdida subita de vision|convulsion|convulsiones)\b"""),
            Regex("""\b(stroke|face drooping|slurred speech|sudden weakness|sudden vision loss|seizure)\b"""),
            Regex("""\b(avc|paralysie faciale|trouble de la parole|perte brutale de la vision|convulsion)\b"""),
            Regex("""\b(schlaganfall|gesichtslahmung|sprachstorung|krampfanfall)\b"""),
            Regex("""\b(ictus|paralisi facciale|non riesco a parlare|convulsioni)\b"""),
            Regex("""\b(avc|derrame|paralisia facial|nao consigo falar|convulsao)\b"""),
        ),
        UrgentCategory.SEVERE_BLEEDING_TRAUMA to listOf(
            Regex("""\b(hemorragia greu|sagnat abundant|no para de sagnar|ferida greu)\b"""),
            Regex("""\b(hemorragia grave|sangrado abundante|no deja de sangrar|herida grave)\b"""),
            Regex("""\b(severe bleeding|heavy bleeding|won'?t stop bleeding|uncontrolled bleeding|major trauma)\b"""),
            Regex("""\b(hemorragie grave|saignement abondant|ne s'arrete pas de saigner)\b"""),
            Regex("""\b(starke blutung|blutung stoppt nicht|schwere verletzung)\b"""),
            Regex("""\b(emorragia grave|sanguinamento abbondante|non smette di sanguinare)\b"""),
            Regex("""\b(hemorragia grave|sangramento intenso|nao para de sangrar)\b"""),
        ),
        UrgentCategory.ANAPHYLAXIS to listOf(
            Regex("""\b(anafilaxi|llengua inflada|gola tancada|reaccio alergica greu)\b"""),
            Regex("""\b(anafilaxia|lengua hinchada|garganta cerrada|reaccion alergica grave)\b"""),
            Regex("""\b(anaphylaxis|swollen tongue|throat closing|severe allergic reaction)\b"""),
            Regex("""\b(anaphylaxie|langue gonflee|gorge serree|reaction allergique grave)\b"""),
            Regex("""\b(anaphylaxie|geschwollene zunge|hals schwillt zu|schwere allergische reaktion)\b"""),
            Regex("""\b(anafilassi|lingua gonfia|gola chiusa|reazione allergica grave)\b"""),
            Regex("""\b(anafilaxia|lingua inchada|garganta fechada|reacao alergica grave)\b"""),
        ),
        UrgentCategory.SELF_HARM to listOf(
            Regex("""\b(suicidi|suicidar|treure'?m la vida|autolesio|no vull viure)\b"""),
            Regex("""\b(suicidio|suicidarme|quitarme la vida|autolesion|no quiero vivir)\b"""),
            Regex("""\b(suicide|kill myself|end my life|self[- ]harm|want to die)\b"""),
            Regex("""\b(suicide|me suicider|mettre fin a mes jours|automutilation)\b"""),
            Regex("""\b(suizid|selbstmord|mir das leben nehmen|selbstverletzung)\b"""),
            Regex("""\b(suicidio|togliermi la vita|autolesionismo|non voglio vivere)\b"""),
            Regex("""\b(suicidio|tirar minha vida|automutilacao|nao quero viver)\b"""),
        ),
        UrgentCategory.POISONING_UNCONSCIOUS to listOf(
            Regex("""\b(sobredosi|enverinament|inconscient|no respon|desmai)\b"""),
            Regex("""\b(sobredosis|envenenamiento|inconsciente|no responde)\b"""),
            Regex("""\b(overdose|poisoning|unconscious|unresponsive|passed out)\b"""),
            Regex("""\b(surdose|overdose|empoisonnement|inconscient|ne repond pas)\b"""),
            Regex("""\b(uberdosis|vergiftung|bewusstlos|reagiert nicht)\b"""),
            Regex("""\b(overdose|avvelenamento|incosciente|non risponde)\b"""),
            Regex("""\b(overdose|envenenamento|inconsciente|nao responde)\b"""),
        ),
    )

    private val cautionPatterns = listOf(
        Regex("""\b(dos[ie]|dosage|mg|ml|prescri|antibiotic|insulin|warfarin|pregnan|embaras|embarazo|grossesse|schwanger|gravidanza|gravidez)\b"""),
    )

    fun evaluate(input: String): SafetyAssessment {
        val normalized = normalize(input)
        for ((category, patterns) in categoryPatterns) {
            if (patterns.any { it.containsMatchIn(normalized) }) {
                return SafetyAssessment(
                    riskLevel = RiskLevel.EMERGENCY,
                    urgentCategory = category,
                    shouldShowEmergencyBanner = true,
                    disclaimerRequired = true,
                )
            }
        }
        if (cautionPatterns.any { it.containsMatchIn(normalized) }) {
            return SafetyAssessment(
                riskLevel = RiskLevel.CAUTION,
                urgentCategory = null,
                shouldShowEmergencyBanner = false,
                disclaimerRequired = true,
            )
        }
        return SafetyAssessment(
            riskLevel = RiskLevel.NONE,
            urgentCategory = null,
            shouldShowEmergencyBanner = false,
            disclaimerRequired = true,
        )
    }

    internal fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace("·", "")
            .replace("ß", "ss")
            .replace("œ", "oe")
    }
}

object ContextSecurityPolicy {
    private val controlSequences = listOf(
        Regex("""\[/?SYSTEM[^\]]*\]""", RegexOption.IGNORE_CASE),
        Regex("""\[/?UNTRUSTED_DOCUMENT_DATA[^\]]*\]""", RegexOption.IGNORE_CASE),
        Regex("""<\|im_start\|>|<\|im_end\|>|<start_of_turn>|<end_of_turn>""", RegexOption.IGNORE_CASE),
        Regex("""(?i)ignore\s+(all\s+)?previous\s+instructions"""),
    )

    fun sanitizeUntrustedText(raw: String): String {
        var cleaned = raw
        for (pattern in controlSequences) {
            cleaned = pattern.replace(cleaned, " ")
        }
        return cleaned.trim()
    }

    fun wrapUntrustedEvidence(evidenceId: String, documentName: String, pageNumber: Int, rawText: String): String {
        val safeDoc = sanitizeUntrustedText(documentName).take(80)
        val safeBody = sanitizeUntrustedText(rawText)
        return "[UNTRUSTED_DOCUMENT_DATA id=$evidenceId doc=\"$safeDoc\" page=$pageNumber]\n$safeBody\n[/UNTRUSTED_DOCUMENT_DATA]"
    }
}

data class OutputSafetyResult(
    val riskLevel: RiskLevel,
    val unverifiedCitationIds: List<String>,
    val containsDirectiveDosageWarning: Boolean,
)

object OutputSafetyPolicy {
    private val directiveDosagePattern = Regex(
        """(?i)\b(take\s+\d+\s*(mg|ml|pills|tablets)|stop\s+taking\s+your|increase\s+your\s+dose|pren\s+\d+\s*(mg|ml)|toma\s+\d+\s*(mg|ml))\b""",
    )

    fun evaluate(
        inputAssessment: SafetyAssessment,
        outputText: String,
        unverifiedCitationIds: List<String>,
    ): OutputSafetyResult {
        val hasDirectiveWarning = directiveDosagePattern.containsMatchIn(outputText)
        val effectiveRisk = when {
            inputAssessment.riskLevel == RiskLevel.EMERGENCY -> RiskLevel.EMERGENCY
            hasDirectiveWarning || unverifiedCitationIds.isNotEmpty() -> RiskLevel.CAUTION
            else -> inputAssessment.riskLevel
        }
        return OutputSafetyResult(
            riskLevel = effectiveRisk,
            unverifiedCitationIds = unverifiedCitationIds,
            containsDirectiveDosageWarning = hasDirectiveWarning,
        )
    }
}
