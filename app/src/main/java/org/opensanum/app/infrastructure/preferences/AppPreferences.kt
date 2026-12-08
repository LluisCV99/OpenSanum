package org.opensanum.app.infrastructure.preferences

import android.content.Context
import org.opensanum.app.BuildConfig
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.AssistantLanguagePolicy
import org.opensanum.domain.common.ThemeMode
import org.opensanum.domain.inference.BackendPreference

internal class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("opensanum_prefs", Context.MODE_PRIVATE)
    private val accessPrefs = context.getSharedPreferences("access", Context.MODE_PRIVATE)

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean("onboarding_completed", false)
        set(value) = prefs.edit().putBoolean("onboarding_completed", value).apply()

    var uiLocale: AppLocale
        get() = AppLocale.fromTag(prefs.getString("ui_locale", null))
        set(value) = prefs.edit().putString("ui_locale", value.tag).apply()

    var assistantLanguagePolicy: AssistantLanguagePolicy
        get() {
            val mode = prefs.getString("assistant_lang_mode", "follow_ui")
            return when (mode) {
                "auto" -> AssistantLanguagePolicy.Auto
                "fixed" -> AssistantLanguagePolicy.Fixed(AppLocale.fromTag(prefs.getString("assistant_lang_tag", "en")))
                else -> AssistantLanguagePolicy.FollowUi
            }
        }
        set(value) {
            val editor = prefs.edit()
            when (value) {
                AssistantLanguagePolicy.Auto -> editor.putString("assistant_lang_mode", "auto")
                AssistantLanguagePolicy.FollowUi -> editor.putString("assistant_lang_mode", "follow_ui")
                is AssistantLanguagePolicy.Fixed -> editor.putString("assistant_lang_mode", "fixed")
                    .putString("assistant_lang_tag", value.locale.tag ?: "en")
            }
            editor.apply()
        }

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", "DARK")!!) }.getOrDefault(ThemeMode.DARK)
        set(value) = prefs.edit().putString("theme_mode", value.name).apply()

    var biometricLockEnabled: Boolean
        get() = accessPrefs.getBoolean("biometric_lock", false)
        set(value) = accessPrefs.edit().putBoolean("biometric_lock", value).apply()

    var screenPrivacyEnabled: Boolean
        get() = prefs.getBoolean("screen_privacy", !BuildConfig.DEBUG)
        set(value) = prefs.edit().putBoolean("screen_privacy", value).apply()

    var memoryOptIn: Boolean
        get() = prefs.getBoolean("memory_opt_in", true)
        set(value) = prefs.edit().putBoolean("memory_opt_in", value).apply()

    var backendPreference: BackendPreference
        get() = runCatching {
            BackendPreference.valueOf(prefs.getString("backend_pref", "AUTO_GPU_FALLBACK_CPU")!!)
        }.getOrDefault(BackendPreference.AUTO_GPU_FALLBACK_CPU)
        set(value) = prefs.edit().putString("backend_pref", value.name).apply()

    var preferFastAtlasMode: Boolean
        get() = prefs.getBoolean("prefer_fast_atlas", false)
        set(value) = prefs.edit().putBoolean("prefer_fast_atlas", value).apply()

    var anatomyQualityTier: String
        get() = prefs.getString("anatomy_quality_tier", "AUTO") ?: "AUTO"
        set(value) = prefs.edit().putString("anatomy_quality_tier", value).apply()

    var reducedMotionOverride: Boolean
        get() = prefs.getBoolean("reduced_motion_override", false)
        set(value) = prefs.edit().putBoolean("reduced_motion_override", value).apply()

    var wearableSyncTreeUri: String?
        get() = prefs.getString("wearable_sync_tree_uri", null)
        set(value) = prefs.edit().putString("wearable_sync_tree_uri", value).apply()

    var wearableSyncFolderLabel: String
        get() = prefs.getString("wearable_sync_folder_label", "") ?: ""
        set(value) = prefs.edit().putString("wearable_sync_folder_label", value).apply()

    var wearableSyncLastFingerprint: String
        get() = prefs.getString("wearable_sync_last_fingerprint", "") ?: ""
        set(value) = prefs.edit().putString("wearable_sync_last_fingerprint", value).apply()

    var wearableSyncLastSyncedAt: Long
        get() = prefs.getLong("wearable_sync_last_synced_at", 0L)
        set(value) = prefs.edit().putLong("wearable_sync_last_synced_at", value).apply()

    var healthConnectLastSyncedAt: Long
        get() = prefs.getLong("health_connect_last_synced_at", 0L)
        set(value) = prefs.edit().putLong("health_connect_last_synced_at", value).apply()
}
