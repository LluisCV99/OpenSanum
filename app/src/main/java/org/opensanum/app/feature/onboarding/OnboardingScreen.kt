package org.opensanum.app.feature.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.designsystem.components.OpenSanumBrandEmblem
import org.opensanum.designsystem.components.OpenSanumChoiceChip
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.OpenSanumSectionEyebrow
import org.opensanum.designsystem.components.SettingsToggleRow
import org.opensanum.designsystem.components.StatusPill
import org.opensanum.designsystem.theme.EditorialSerif
import org.opensanum.designsystem.theme.ObsidianColors
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.common.AppLocale
import org.opensanum.domain.common.ThemeMode
import org.opensanum.domain.inference.ModelInstallState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingScreen(
    container: OpenSanumContainer,
    uiLocale: AppLocale,
    themeMode: ThemeMode,
    onLocaleChange: (AppLocale) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onComplete: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    var memoryOptIn by remember { mutableStateOf(container.preferences.memoryOptIn) }
    val installState by container.modelRepository.installState.collectAsState()
    val hasBundled = remember { container.modelRepository.hasBundledModel() }
    val diagnostics = remember(installState) {
        container.diagnostics.snapshot(container.inferenceEngine.state.value, container.modelRepository.isInstalled())
    }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { runCatching { container.modelRepository.installFromUri(uri) } }
        }
    }

    val stepProgress by animateFloatAsState(
        targetValue = (step + 1) / 4f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
        label = "onboarding_progress",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        // Editorial top bar + continuous hairline progress
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = EditorialSerif),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${step + 1}/4",
                    style = MaterialTheme.typography.labelSmall.mono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onComplete) { Text(stringResource(R.string.skip)) }
            }
        }

        Spacer(Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(stepProgress)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }

        Spacer(Modifier.height(20.dp))

        // Scrollable animated step body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    if (targetState > initialState) {
                        (slideInHorizontally { it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally { -it / 4 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally { -it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally { it / 4 } + fadeOut(tween(180)))
                    }
                },
                label = "onboarding_step",
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    when (currentStep) {
                        0 -> {
                            OpenSanumBrandEmblem(size = 44.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.onboarding_welcome_title),
                                    style = MaterialTheme.typography.displaySmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = stringResource(R.string.onboarding_welcome_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OpenSanumSectionEyebrow(text = stringResource(R.string.language_setting))
                                OpenSanumGroupedCard {
                                    FlowRow(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        AppLocale.entries.forEach { loc ->
                                            OpenSanumChoiceChip(
                                                label = nativeLocaleLabel(loc),
                                                selected = uiLocale == loc,
                                                onClick = { onLocaleChange(loc) },
                                            )
                                        }
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OpenSanumSectionEyebrow(text = stringResource(R.string.theme_setting))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    ThemeSwatchOption(
                                        mode = ThemeMode.DARK,
                                        label = stringResource(R.string.theme_dark),
                                        selected = themeMode == ThemeMode.DARK,
                                        onClick = { onThemeChange(ThemeMode.DARK) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    ThemeSwatchOption(
                                        mode = ThemeMode.LIGHT,
                                        label = stringResource(R.string.theme_light),
                                        selected = themeMode == ThemeMode.LIGHT,
                                        onClick = { onThemeChange(ThemeMode.LIGHT) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    ThemeSwatchOption(
                                        mode = ThemeMode.SYSTEM,
                                        label = stringResource(R.string.theme_system),
                                        selected = themeMode == ThemeMode.SYSTEM,
                                        onClick = { onThemeChange(ThemeMode.SYSTEM) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        1 -> {
                            StepEditorialHeader(
                                icon = Icons.Rounded.HealthAndSafety,
                                title = stringResource(R.string.onboarding_safety_title),
                            )
                            OpenSanumGroupedCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 10.dp, top = 16.dp, bottom = 16.dp)
                                            .width(3.dp)
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.tertiary),
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.onboarding_safety_body),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        StatusPill(
                                            text = stringResource(R.string.safety_disclaimer_short),
                                            icon = Icons.Rounded.HealthAndSafety,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                        )
                                    }
                                }
                            }
                        }

                        2 -> {
                            StepEditorialHeader(
                                icon = Icons.Rounded.VerifiedUser,
                                title = stringResource(R.string.onboarding_consent_title),
                            )
                            OpenSanumGroupedCard {
                                SettingsToggleRow(
                                    icon = Icons.Rounded.Psychology,
                                    iconTint = MaterialTheme.colorScheme.primary,
                                    title = stringResource(R.string.memory_title),
                                    subtitle = stringResource(R.string.memory_subtitle),
                                    checked = memoryOptIn,
                                    onCheckedChange = {
                                        memoryOptIn = it
                                        container.preferences.memoryOptIn = it
                                    },
                                )
                                OpenSanumHairlineDivider(insetStart = 16.dp)
                                Text(
                                    text = stringResource(R.string.onboarding_mcp_off_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }

                        else -> {
                            StepEditorialHeader(
                                icon = Icons.Rounded.Memory,
                                title = stringResource(R.string.onboarding_model_title),
                            )
                            OpenSanumGroupedCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.device_ram_info, diagnostics.totalRamMb),
                                        style = MaterialTheme.typography.titleMedium.mono(),
                                    )
                                    when (val st = installState) {
                                        ModelInstallState.Installed -> StatusPill(
                                            text = stringResource(R.string.model_ready),
                                            icon = Icons.Rounded.CheckCircle,
                                            tint = OpenSanumTheme.colors.success,
                                        )

                                        is ModelInstallState.Installing -> {
                                            val pct = if (st.totalBytes > 0) (st.bytesCopied.toFloat() / st.totalBytes) else 0f
                                            LinearProgressIndicator(
                                                progress = { pct },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(CircleShape),
                                            )
                                            Text(
                                                text = stringResource(R.string.model_installing_pct, (pct * 100).toInt()),
                                                style = MaterialTheme.typography.labelMedium.mono(),
                                            )
                                        }

                                        ModelInstallState.Verifying -> {
                                            LinearProgressIndicator(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(CircleShape),
                                            )
                                            Text(stringResource(R.string.model_verifying))
                                        }

                                        is ModelInstallState.Failed -> Text(
                                            text = stringResource(R.string.model_error),
                                            color = MaterialTheme.colorScheme.error,
                                        )

                                        ModelInstallState.Absent -> Text(
                                            text = stringResource(R.string.model_absent),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    if (installState !is ModelInstallState.Installed &&
                                        installState !is ModelInstallState.Installing &&
                                        installState !is ModelInstallState.Verifying
                                    ) {
                                        if (hasBundled) {
                                            Button(
                                                onClick = { scope.launch { runCatching { container.modelRepository.installBundled() } } },
                                                shape = CircleShape,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(stringResource(R.string.install_bundled_model))
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { modelPicker.launch(arrayOf("*/*")) },
                                            shape = CircleShape,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(stringResource(R.string.import_model))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Pinned bottom navigation bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step > 0) {
                OutlinedButton(
                    onClick = { step-- },
                    shape = CircleShape,
                    border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(stringResource(R.string.back))
                }
            } else {
                Spacer(Modifier)
            }
            if (step < 3) {
                Button(
                    onClick = { step++ },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
                ) {
                    Text(stringResource(R.string.next))
                }
            } else {
                Button(
                    onClick = onComplete,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                ) {
                    Text(stringResource(R.string.finish))
                }
            }
        }
    }
}

@Composable
private fun StepEditorialHeader(
    icon: ImageVector,
    title: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun ThemeSwatchOption(
    mode: ThemeMode,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 0.75.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else OpenSanumTheme.colors.subtleBorder,
        ),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Miniature UI preview thumbnail
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                when (mode) {
                    ThemeMode.DARK -> MiniThemePreview(
                        bg = ObsidianColors.BackgroundDark,
                        card = ObsidianColors.SurfaceDark,
                        accent = ObsidianColors.AccentMint,
                        ink = ObsidianColors.ForegroundDark,
                    )
                    ThemeMode.LIGHT -> MiniThemePreview(
                        bg = ObsidianColors.BackgroundLight,
                        card = ObsidianColors.SurfaceLight,
                        accent = ObsidianColors.PrimaryLight,
                        ink = ObsidianColors.ForegroundLight,
                    )
                    ThemeMode.SYSTEM -> Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            MiniThemePreview(
                                bg = ObsidianColors.BackgroundDark,
                                card = ObsidianColors.SurfaceDark,
                                accent = ObsidianColors.AccentMint,
                                ink = ObsidianColors.ForegroundDark,
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            MiniThemePreview(
                                bg = ObsidianColors.BackgroundLight,
                                card = ObsidianColors.SurfaceLight,
                                accent = ObsidianColors.PrimaryLight,
                                ink = ObsidianColors.ForegroundLight,
                            )
                        }
                    }
                }
            }

            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MiniThemePreview(
    bg: Color,
    card: Color,
    accent: Color,
    ink: Color,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(4.dp)
                .clip(CircleShape)
                .background(ink.copy(alpha = 0.75f)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(5.dp))
                .background(card)
                .padding(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
        }
    }
}

private fun nativeLocaleLabel(locale: AppLocale): String = when (locale) {
    AppLocale.SYSTEM -> "Auto"
    AppLocale.CA -> "Català"
    AppLocale.ES -> "Español"
    AppLocale.EN -> "English"
    AppLocale.FR -> "Français"
    AppLocale.DE -> "Deutsch"
    AppLocale.IT -> "Italiano"
    AppLocale.PT -> "Português"
}
