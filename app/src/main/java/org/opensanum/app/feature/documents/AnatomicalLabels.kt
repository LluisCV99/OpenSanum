package org.opensanum.app.feature.documents

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import org.opensanum.app.R
import org.opensanum.domain.anatomy.AnatomicalVisualTone
import org.opensanum.domain.anatomy.ClinicalConditionKind
import org.opensanum.domain.anatomy.ClinicalDocumentType
import org.opensanum.domain.anatomy.ClinicalEpisodeStatus
import org.opensanum.domain.anatomy.Laterality

@StringRes
internal fun anatomyLabelRes(labelKey: String): Int = when (labelKey) {
    "anatomy_head_neck" -> R.string.anatomy_head_neck
    "anatomy_brain" -> R.string.anatomy_brain
    "anatomy_eyes" -> R.string.anatomy_eyes
    "anatomy_ears" -> R.string.anatomy_ears
    "anatomy_oral_dental" -> R.string.anatomy_oral_dental
    "anatomy_thyroid" -> R.string.anatomy_thyroid
    "anatomy_cervical_spine" -> R.string.anatomy_cervical_spine
    "anatomy_upper_limb" -> R.string.anatomy_upper_limb
    "anatomy_shoulder" -> R.string.anatomy_shoulder
    "anatomy_upper_arm" -> R.string.anatomy_upper_arm
    "anatomy_elbow" -> R.string.anatomy_elbow
    "anatomy_forearm_wrist_hand" -> R.string.anatomy_forearm_wrist_hand
    "anatomy_thorax" -> R.string.anatomy_thorax
    "anatomy_chest_wall" -> R.string.anatomy_chest_wall
    "anatomy_breast" -> R.string.anatomy_breast
    "anatomy_thoracic_spine" -> R.string.anatomy_thoracic_spine
    "anatomy_heart" -> R.string.anatomy_heart
    "anatomy_lungs" -> R.string.anatomy_lungs
    "anatomy_abdomen" -> R.string.anatomy_abdomen
    "anatomy_abdominal_wall" -> R.string.anatomy_abdominal_wall
    "anatomy_lumbar_spine" -> R.string.anatomy_lumbar_spine
    "anatomy_digestive_system" -> R.string.anatomy_digestive_system
    "anatomy_liver" -> R.string.anatomy_liver
    "anatomy_gallbladder" -> R.string.anatomy_gallbladder
    "anatomy_stomach" -> R.string.anatomy_stomach
    "anatomy_pancreas" -> R.string.anatomy_pancreas
    "anatomy_intestines" -> R.string.anatomy_intestines
    "anatomy_urinary_system" -> R.string.anatomy_urinary_system
    "anatomy_kidney" -> R.string.anatomy_kidney
    "anatomy_bladder" -> R.string.anatomy_bladder
    "anatomy_pelvis" -> R.string.anatomy_pelvis
    "anatomy_hip" -> R.string.anatomy_hip
    "anatomy_pelvic_organs" -> R.string.anatomy_pelvic_organs
    "anatomy_sacrum" -> R.string.anatomy_sacrum
    "anatomy_lower_limb" -> R.string.anatomy_lower_limb
    "anatomy_thigh" -> R.string.anatomy_thigh
    "anatomy_knee" -> R.string.anatomy_knee
    "anatomy_lower_leg_ankle_foot" -> R.string.anatomy_lower_leg_ankle_foot
    "anatomy_systemic" -> R.string.anatomy_systemic
    "anatomy_blood_general" -> R.string.anatomy_blood_general
    else -> R.string.anatomy_systemic
}

@StringRes
internal fun lateralityLabelRes(laterality: Laterality): Int = when (laterality) {
    Laterality.RIGHT -> R.string.laterality_right
    Laterality.LEFT -> R.string.laterality_left
    Laterality.BILATERAL -> R.string.laterality_bilateral
    Laterality.NOT_APPLICABLE -> R.string.laterality_na
}

@StringRes
internal fun docTypeLabelRes(type: ClinicalDocumentType): Int = when (type) {
    ClinicalDocumentType.ULTRASOUND -> R.string.doc_type_ultrasound
    ClinicalDocumentType.XRAY -> R.string.doc_type_xray
    ClinicalDocumentType.MRI -> R.string.doc_type_mri
    ClinicalDocumentType.CT_SCAN -> R.string.doc_type_ct
    ClinicalDocumentType.LAB_REPORT -> R.string.doc_type_lab
    ClinicalDocumentType.MEDICAL_REPORT -> R.string.doc_type_medical_report
    ClinicalDocumentType.SPECIALIST_REPORT -> R.string.doc_type_specialist
    ClinicalDocumentType.DISCHARGE_SUMMARY -> R.string.doc_type_discharge
    ClinicalDocumentType.PRESCRIPTION -> R.string.doc_type_prescription
    ClinicalDocumentType.PATHOLOGY -> R.string.doc_type_pathology
    ClinicalDocumentType.VACCINATION -> R.string.doc_type_vaccination
    ClinicalDocumentType.CLINICAL_PHOTO -> R.string.doc_type_photo
    ClinicalDocumentType.OTHER -> R.string.doc_type_other
}

internal fun docTypeShortCode(type: ClinicalDocumentType): String = when (type) {
    ClinicalDocumentType.ULTRASOUND -> "ECO"
    ClinicalDocumentType.XRAY -> "RX"
    ClinicalDocumentType.MRI -> "RM"
    ClinicalDocumentType.CT_SCAN -> "TC"
    ClinicalDocumentType.LAB_REPORT -> "LAB"
    ClinicalDocumentType.MEDICAL_REPORT -> "INF"
    ClinicalDocumentType.SPECIALIST_REPORT -> "ESP"
    ClinicalDocumentType.DISCHARGE_SUMMARY -> "ALT"
    ClinicalDocumentType.PRESCRIPTION -> "RXM"
    ClinicalDocumentType.PATHOLOGY -> "PAT"
    ClinicalDocumentType.VACCINATION -> "VAC"
    ClinicalDocumentType.CLINICAL_PHOTO -> "IMG"
    ClinicalDocumentType.OTHER -> "DOC"
}

@StringRes
internal fun conditionKindLabelRes(kind: ClinicalConditionKind): Int = when (kind) {
    ClinicalConditionKind.INJURY -> R.string.condition_injury
    ClinicalConditionKind.DISEASE -> R.string.condition_disease
    ClinicalConditionKind.DISCOMFORT -> R.string.condition_discomfort
    ClinicalConditionKind.PREVENTIVE_CHECKUP -> R.string.condition_checkup
}

@StringRes
internal fun episodeStatusLabelRes(status: ClinicalEpisodeStatus): Int = when (status) {
    ClinicalEpisodeStatus.ACTIVE -> R.string.episode_status_active
    ClinicalEpisodeStatus.MONITORING -> R.string.episode_status_monitoring
    ClinicalEpisodeStatus.RESOLVED, ClinicalEpisodeStatus.ARCHIVED -> R.string.episode_status_resolved
}

internal fun visualToneColor(tone: AnatomicalVisualTone, isDark: Boolean): Color = when (tone) {
    AnatomicalVisualTone.ACTIVE_INJURY_SEVERE -> Color(0xFFDC4545)
    AnatomicalVisualTone.ACTIVE_DISEASE -> Color(0xFFD9784C)
    AnatomicalVisualTone.ACTIVE_DISCOMFORT -> Color(0xFFE3B53D)
    AnatomicalVisualTone.DOCUMENTED_HEALTHY -> if (isDark) Color(0xFF68C7B0) else Color(0xFF0F5C4E)
    AnatomicalVisualTone.NEUTRAL -> if (isDark) Color(0xFF8D9491) else Color(0xFF5E6663)
}
