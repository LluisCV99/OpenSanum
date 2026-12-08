package org.opensanum.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.key
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import org.opensanum.app.feature.assistant.AssistantScreen
import org.opensanum.app.feature.documents.DocumentsScreen
import org.opensanum.app.feature.health.HealthScreen
import org.opensanum.app.feature.onboarding.OnboardingScreen
import org.opensanum.app.feature.settings.SettingsScreen
import org.opensanum.designsystem.components.OpenSanumBrandEmblem
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.ThemeMode

class MainActivity : ComponentActivity() {
    private val container: OpenSanumContainer
        get() = (application as OpenSanumApplication).container

    private var lockEnabled by mutableStateOf(false)
    private var unlocked by mutableStateOf(false)
    private var authenticating by mutableStateOf(false)
    private var authenticationFailed by mutableStateOf(false)
    private var authenticationSignal: CancellationSignal? = null
    private var pendingSharedUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        extractSharedUri(intent)?.let { pendingSharedUri = it }
        lockEnabled = container.preferences.biometricLockEnabled
        container.isAppLocked = lockEnabled && !unlocked
        applyScreenPrivacy(container.preferences.screenPrivacyEnabled)

        setContent {
            var uiLocale by remember { mutableStateOf(container.preferences.uiLocale) }
            var themeMode by remember { mutableStateOf(container.preferences.themeMode) }
            var onboardingDone by remember { mutableStateOf(container.preferences.onboardingCompleted) }
            var screenPrivacy by remember { mutableStateOf(container.preferences.screenPrivacyEnabled) }

            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }

            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                )
                onDispose {}
            }

            val localizedContext = remember(uiLocale) {
                createLocalizedContext(this, uiLocale)
            }

            LaunchedEffect(lockEnabled, unlocked) {
                if ((!lockEnabled || unlocked) &&
                    container.modelRepository.hasBundledModel() &&
                    !container.modelRepository.isInstalled()
                ) {
                    runCatching { container.modelRepository.installBundled() }
                }
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity,
            ) {
                OpenSanumTheme(themeMode = themeMode) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (lockEnabled && !unlocked) {
                            BiometricLockScreen(
                                authenticating = authenticating,
                                authenticationFailed = authenticationFailed,
                                onUnlockClick = {
                                    authenticate {
                                        unlocked = true
                                        container.isAppLocked = false
                                    }
                                },
                            )
                        } else if (!onboardingDone) {
                            OnboardingScreen(
                                container = container,
                                uiLocale = uiLocale,
                                themeMode = themeMode,
                                onLocaleChange = {
                                    uiLocale = it
                                    container.preferences.uiLocale = it
                                },
                                onThemeChange = {
                                    themeMode = it
                                    container.preferences.themeMode = it
                                },
                                onComplete = {
                                    container.preferences.onboardingCompleted = true
                                    onboardingDone = true
                                },
                            )
                        } else {
                            OpenSanumMainShell(
                                container = container,
                                uiLocale = uiLocale,
                                themeMode = themeMode,
                                lockEnabled = lockEnabled,
                                screenPrivacyEnabled = screenPrivacy,
                                pendingSharedUri = pendingSharedUri,
                                onConsumeSharedUri = { pendingSharedUri = null },
                                onLocaleChange = {
                                    uiLocale = it
                                    container.preferences.uiLocale = it
                                },
                                onThemeChange = {
                                    themeMode = it
                                    container.preferences.themeMode = it
                                },
                                onToggleBiometricLock = {
                                    authenticate {
                                        val next = !lockEnabled
                                        container.preferences.biometricLockEnabled = next
                                        unlocked = true
                                        lockEnabled = next
                                        container.isAppLocked = false
                                    }
                                },
                                onToggleScreenPrivacy = { enabled ->
                                    screenPrivacy = enabled
                                    container.preferences.screenPrivacyEnabled = enabled
                                    applyScreenPrivacy(enabled)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedUri(intent)?.let { pendingSharedUri = it }
    }

    @Suppress("DEPRECATION")
    private fun extractSharedUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_SEND) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }
    }

    override fun onStop() {
        authenticationSignal?.cancel()
        authenticationSignal = null
        authenticating = false
        authenticationFailed = false
        unlocked = false
        if (lockEnabled) {
            container.isAppLocked = true
            container.mcpEndpoint?.stop()
        }
        super.onStop()
    }

    private fun applyScreenPrivacy(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun authenticate(onSuccess: () -> Unit) {
        if (authenticating) return
        val signal = CancellationSignal()
        authenticationSignal = signal
        authenticating = true
        authenticationFailed = false
        try {
            BiometricPrompt.Builder(this)
                .setTitle(getString(R.string.biometric_lock))
                .setNegativeButton(getString(android.R.string.cancel), mainExecutor) { _, _ ->
                    signal.cancel()
                }
                .build()
                .authenticate(
                    signal,
                    mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (authenticationSignal !== signal) return
                            authenticationSignal = null
                            authenticating = false
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (authenticationSignal !== signal) return
                            authenticationSignal = null
                            authenticating = false
                            authenticationFailed = errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                                errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        }
                    },
                )
        } catch (_: RuntimeException) {
            authenticationSignal = null
            authenticating = false
            authenticationFailed = true
        }
    }

    private fun createLocalizedContext(base: Context, locale: AppLocale): Context {
        val tag = locale.tag ?: return base
        val targetLocale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(targetLocale)
        return base.createConfigurationContext(config)
    }
}

@Composable
private fun BiometricLockScreen(
    authenticating: Boolean,
    authenticationFailed: Boolean,
    onUnlockClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OpenSanumBrandEmblem(size = 64.dp, showGlow = true)
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.lock_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onUnlockClick,
                enabled = !authenticating,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.unlock), style = MaterialTheme.typography.labelLarge)
            }
            if (authenticationFailed) {
                StatusPill(
                    text = stringResource(R.string.biometric_error),
                    icon = Icons.Rounded.ErrorOutline,
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun OpenSanumMainShell(
    container: OpenSanumContainer,
    uiLocale: AppLocale,
    themeMode: ThemeMode,
    lockEnabled: Boolean,
    screenPrivacyEnabled: Boolean,
    pendingSharedUri: Uri?,
    onConsumeSharedUri: () -> Unit,
    onLocaleChange: (AppLocale) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onToggleBiometricLock: () -> Unit,
    onToggleScreenPrivacy: (Boolean) -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var visitedTabs by remember { mutableStateOf(setOf(0)) }
    var dataRevision by remember { mutableIntStateOf(0) }
    var activeConversationIdStr by rememberSaveable { mutableStateOf<String?>(null) }
    var viewerRequest by remember { mutableStateOf<Pair<DocumentId, Int>?>(null) }
    var atlasFocusRequest by remember { mutableStateOf<Pair<AnatomicalNodeId, Laterality>?>(null) }
    var assistantDraft by remember { mutableStateOf("") }

    LaunchedEffect(selectedTab) {
        if (selectedTab !in visitedTabs) {
            visitedTabs = visitedTabs + selectedTab
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            delay(1_500L)
            var imported = 0
            val folderRes = runCatching { container.wearableDataImporter.syncLinkedFolder(force = false) }.getOrNull()
            if (folderRes != null && folderRes.importedCount > 0) imported += folderRes.importedCount
            runCatching {
                if (container.healthConnectImporter.available()) {
                    imported += container.healthConnectImporter.syncAllGranted(force = false)
                }
            }
            if (imported > 0) {
                withContext(Dispatchers.Main) { dataRevision++ }
            }
        }
    }

    LaunchedEffect(pendingSharedUri) {
        val shared = pendingSharedUri ?: return@LaunchedEffect
        runCatching { container.wearableDataImporter.importUris(listOf(shared)) }
        onConsumeSharedUri()
        dataRevision++
        selectedTab = 2
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            OpenSanumBottomBar(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            visitedTabs.forEach { tab ->
                key(tab) {
                    val active = selectedTab == tab
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layout { measurable, constraints ->
                                if (active) {
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, placeable.height) {
                                        placeable.place(0, 0)
                                    }
                                } else {
                                    layout(0, 0) {}
                                }
                            },
                    ) {
                        when (tab) {
                            0 -> AssistantScreen(
                                container = container,
                                activeConversationId = activeConversationIdStr?.let { ConversationId(it) },
                                onSelectConversation = { activeConversationIdStr = it?.value },
                                onOpenDocumentPage = { docId, page ->
                                    viewerRequest = docId to page
                                    selectedTab = 1
                                },
                                onOpenModelSettings = { selectedTab = 3 },
                                initialDraft = assistantDraft,
                                onDataChanged = { dataRevision++ },
                            )

                            1 -> DocumentsScreen(
                                container = container,
                                initialViewerRequest = viewerRequest,
                                onClearViewerRequest = { viewerRequest = null },
                                onAskAboutDocument = { prompt ->
                                    assistantDraft = prompt
                                    selectedTab = 0
                                },
                                initialFocusRegion = atlasFocusRequest,
                                onClearFocusRegion = { atlasFocusRequest = null },
                                isActive = active,
                            )

                            2 -> HealthScreen(
                                container = container,
                                dataRevision = dataRevision,
                                onOpenRegionInAtlas = { nodeId, lat ->
                                    atlasFocusRequest = nodeId to lat
                                    selectedTab = 1
                                },
                                onAskAssistant = { prompt ->
                                    assistantDraft = prompt
                                    selectedTab = 0
                                },
                            )

                            else -> SettingsScreen(
                                container = container,
                                uiLocale = uiLocale,
                                themeMode = themeMode,
                                lockEnabled = lockEnabled,
                                screenPrivacyEnabled = screenPrivacyEnabled,
                                onLocaleChange = onLocaleChange,
                                onThemeChange = onThemeChange,
                                onToggleBiometricLock = onToggleBiometricLock,
                                onToggleScreenPrivacy = onToggleScreenPrivacy,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class NavDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

@Composable
private fun OpenSanumBottomBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val items = remember {
        listOf(
            NavDestination(R.string.nav_assistant, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
            NavDestination(R.string.nav_documents, Icons.Rounded.Folder, Icons.Outlined.Folder),
            NavDestination(R.string.nav_health, Icons.Rounded.Favorite, Icons.Outlined.FavoriteBorder),
            NavDestination(R.string.nav_settings, Icons.Rounded.Tune, Icons.Outlined.Tune),
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = OpenSanumTheme.colors.subtleBorder,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(62.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { idx, dest ->
                    val selected = idx == selectedTab
                    val fgColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(160),
                        label = "nav_fg_$idx",
                    )
                    val indicatorScale by animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
                        label = "nav_ind_$idx",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.06f else 1f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
                        label = "nav_icon_$idx",
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(62.dp)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                            ) {
                                if (idx != selectedTab) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTab(idx)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .height(2.5.dp)
                                .graphicsLayer(scaleX = indicatorScale, alpha = indicatorScale)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Spacer(Modifier.height(5.dp))
                        Icon(
                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                            contentDescription = stringResource(dest.labelRes),
                            tint = fgColor,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer(scaleX = iconScale, scaleY = iconScale),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = stringResource(dest.labelRes),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
