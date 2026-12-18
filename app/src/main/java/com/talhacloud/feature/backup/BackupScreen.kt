package com.talhacloud.feature.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import com.talhacloud.core.designsystem.PurpleLight
import com.talhacloud.core.designsystem.Spacing
import com.talhacloud.core.designsystem.StatusPill
import com.talhacloud.core.designsystem.TalhaShapes
import com.talhacloud.core.designsystem.appear
import com.talhacloud.domain.model.BackupMode
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.talhacloud.R
import com.talhacloud.core.common.formatTimestamp
import com.talhacloud.core.designsystem.BrandGradient
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.GlassCard
import com.talhacloud.core.designsystem.GlassSwitch
import com.talhacloud.core.designsystem.GradientButton
import com.talhacloud.core.designsystem.GradientIconBox
import com.talhacloud.core.designsystem.PurpleGlow
import com.talhacloud.core.designsystem.ScreenTitle
import com.talhacloud.core.designsystem.TextPrimary
import com.talhacloud.core.designsystem.TextSecondary
import com.talhacloud.core.designsystem.style

@Composable
fun BackupRoute(viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackupScreen(
        state = state,
        onCategoryToggled = viewModel::onCategoryToggled,
        onAutoBackupToggled = viewModel::onAutoBackupToggled,
        onStartBackup = viewModel::onStartBackupClicked,
        onMessageShown = viewModel::onMessageShown,
    )
}

@Composable
internal fun BackupScreen(
    state: BackupUiState,
    onCategoryToggled: (com.talhacloud.domain.model.BackupCategoryType, Boolean) -> Unit,
    onAutoBackupToggled: (Boolean) -> Unit,
    onStartBackup: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val engineMsg = stringResource(R.string.backup_engine_unavailable)
    val autoMsg = stringResource(R.string.backup_auto_saved)
    val failMsg = stringResource(R.string.save_failed)

    LaunchedEffect(state.message) {
        val text = when (state.message) {
            BackupMessage.ENGINE_UNAVAILABLE -> engineMsg
            BackupMessage.AUTO_BACKUP_SAVED -> autoMsg
            BackupMessage.SAVE_FAILED -> failMsg
            null -> null
        }
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            onMessageShown()
        }
    }

    Box(Modifier.fillMaxSize().testTag("backup_screen")) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { ScreenTitle(stringResource(R.string.backup_title)) }
            item { Box(Modifier.appear()) { BackupHero() } }
            when {
                state.isLoading -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Coral)
                    }
                }
                state.hasError -> item {
                    Text(stringResource(R.string.error_generic), color = MaterialTheme.colorScheme.error)
                }
                else -> {
                    item {
                        GlassCard(Modifier.fillMaxWidth().appear(60), contentPadding = PaddingValues(vertical = 4.dp)) {
                            state.categories.forEachIndexed { index, item ->
                                CategoryRow(item) { onCategoryToggled(item.type, it) }
                                if (index != state.categories.lastIndex) {
                                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Color.White.copy(alpha = 0.08f))
                                }
                            }
                        }
                    }
                    item { BackupModeCard(state.backupMode) }
                    item {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(
                                Modifier.fillMaxWidth().toggleable(
                                    value = state.autoBackupEnabled,
                                    role = Role.Switch,
                                    onValueChange = onAutoBackupToggled,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GradientIconBox(Icons.Rounded.Autorenew, listOf(PurpleGlow, Color(0xFFB04BDB)), size = 40.dp, iconSize = 22.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.backup_auto_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                    Text(stringResource(R.string.backup_auto_desc), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                GlassSwitch(checked = state.autoBackupEnabled, onCheckedChange = null)
                            }
                        }
                    }
                    item { BackupProgressCard(state.progress) }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            GradientButton(stringResource(R.string.start_backup), onStartBackup, icon = Icons.Rounded.CloudUpload)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.backup_engine_unavailable), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

@Composable
private fun BackupHero() {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(130.dp).drawBehind {
                drawCircle(Brush.radialGradient(listOf(PurpleGlow.copy(alpha = 0.55f), Color.Transparent)))
            },
            contentAlignment = Alignment.Center,
        ) {
            GradientIconBox(Icons.Rounded.CloudUpload, BrandGradient, size = 84.dp, iconSize = 44.dp)
        }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.backup_header), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        Text(
            stringResource(R.string.backup_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CategoryRow(item: BackupCategoryItem, onToggle: (Boolean) -> Unit) {
    val style = item.type.style()
    val status = if (item.lastBackupAt == null) {
        stringResource(R.string.backup_category_status_none)
    } else {
        stringResource(R.string.backup_category_status_last, formatTimestamp(item.lastBackupAt))
    }
    val contentAlpha by animateFloatAsState(if (item.enabled) 1f else 0.6f, tween(200), label = "categoryAlpha")
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = item.enabled, role = Role.Switch, onValueChange = onToggle)
            .graphicsLayer { alpha = contentAlpha }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIconBox(style.icon, style.gradient, size = 40.dp, iconSize = 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(style.title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(stringResource(style.description), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(status, style = MaterialTheme.typography.labelSmall, color = TextSecondary.copy(alpha = 0.8f))
        }
        GlassSwitch(checked = item.enabled, onCheckedChange = null)
    }
}

@Composable
private fun BackupModeCard(mode: BackupMode) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIconBox(Icons.Rounded.Tune, listOf(Color(0xFF4D9BFF), Color(0xFF2F5FE0)), size = 40.dp, iconSize = 22.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.backup_mode_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(
                    stringResource(if (mode == BackupMode.MANUAL) R.string.backup_mode_manual_desc else R.string.backup_mode_auto_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            StatusPill(stringResource(if (mode == BackupMode.MANUAL) R.string.mode_manual else R.string.mode_automatic), color = PurpleLight)
        }
    }
}

/** Prepared for the Part 4 engine: shows an empty determinate bar while idle. Never simulates progress. */
@Composable
private fun BackupProgressCard(progress: BackupProgressUi) {
    val fraction = (progress as? BackupProgressUi.Running)?.fraction ?: 0f
    val animated by animateFloatAsState(fraction, tween(400), label = "backupProgress")
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Text(stringResource(R.string.backup_progress_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(Spacing.sm))
        LinearProgressIndicator(
            progress = { animated },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(TalhaShapes.pill),
            color = Coral,
            trackColor = Color.White.copy(alpha = 0.1f),
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            if (progress is BackupProgressUi.Running) stringResource(R.string.backup_progress_running, (fraction * 100).toInt()) else stringResource(R.string.backup_progress_idle),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
    }
}
