package com.talhacloud.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.talhacloud.R
import com.talhacloud.core.common.formatBytes
import com.talhacloud.core.common.formatTimestamp
import com.talhacloud.core.designsystem.BrandGradient
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.GlassCard
import com.talhacloud.core.designsystem.GlassSwitch
import com.talhacloud.core.designsystem.GradientButton
import com.talhacloud.core.designsystem.GradientIconBox
import com.talhacloud.core.designsystem.PurpleGlow
import com.talhacloud.core.designsystem.PurpleLight
import com.talhacloud.core.designsystem.ScreenTitle
import com.talhacloud.core.designsystem.SecondaryButton
import com.talhacloud.core.designsystem.Spacing
import com.talhacloud.core.designsystem.StatusPill
import com.talhacloud.core.designsystem.TalhaShapes
import com.talhacloud.core.designsystem.TextPrimary
import com.talhacloud.core.designsystem.TextSecondary
import com.talhacloud.core.designsystem.appear
import com.talhacloud.core.designsystem.style
import com.talhacloud.domain.backup.BackupJobState
import com.talhacloud.domain.backup.BackupProgress
import com.talhacloud.domain.backup.CategoryOverview
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode

@Composable
fun BackupRoute(
    onOpenFiles: (BackupCategoryType) -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenFailed: () -> Unit = {},
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onPermissionResult()
    }
    LaunchedEffect(Unit) {
        viewModel.refreshAll()
        viewModel.effects.collect { effect ->
            when (effect) {
                is BackupEffect.RequestPermissions -> launcher.launch(effect.permissions.toTypedArray())
            }
        }
    }
    BackupScreen(
        state = state,
        onCategoryToggled = viewModel::onCategoryToggled,
        onAutoBackupToggled = viewModel::onAutoBackupToggled,
        onBackupAll = viewModel::onBackupAll,
        onBackupCategory = viewModel::onBackupCategory,
        onSelectFiles = onOpenFiles,
        onPause = viewModel::onPause,
        onResume = viewModel::onResume,
        onCancel = viewModel::onCancel,
        onOpenProgress = onOpenProgress,
        onOpenHistory = onOpenHistory,
        onOpenFailed = onOpenFailed,
        onMessageShown = viewModel::onMessageShown,
    )
}

@Composable
internal fun BackupScreen(
    state: BackupUiState,
    onCategoryToggled: (BackupCategoryType, Boolean) -> Unit,
    onAutoBackupToggled: (Boolean) -> Unit,
    onBackupAll: () -> Unit,
    onBackupCategory: (BackupCategoryType) -> Unit,
    onSelectFiles: (BackupCategoryType) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFailed: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val texts = mapOf(
        BackupMessage.AUTO_BACKUP_SAVED to stringResource(R.string.backup_auto_saved),
        BackupMessage.SAVE_FAILED to stringResource(R.string.save_failed),
        BackupMessage.PERMISSION_DENIED to stringResource(R.string.msg_permission_denied),
        BackupMessage.CONTACTS_PERMISSION_DENIED to stringResource(R.string.msg_contacts_permission_denied),
        BackupMessage.NOT_CONNECTED to stringResource(R.string.msg_not_connected),
        BackupMessage.NO_INTERNET to stringResource(R.string.msg_no_internet),
        BackupMessage.WIFI_ONLY to stringResource(R.string.msg_wifi_only),
        BackupMessage.ALREADY_RUNNING to stringResource(R.string.msg_already_running),
        BackupMessage.NOTHING_SELECTED to stringResource(R.string.msg_nothing_selected),
        BackupMessage.STARTED to stringResource(R.string.msg_started),
    )
    LaunchedEffect(state.message) {
        val text = state.message?.let { texts[it] }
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
                    if (!state.driveConnected) item {
                        GlassCard(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.backup_drive_needed), style = MaterialTheme.typography.bodyMedium, color = Coral)
                        }
                    }
                    if (state.progress.state != BackupJobState.IDLE) item {
                        ProgressSummaryCard(state.progress, onPause, onResume, onCancel, onOpenProgress)
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!state.progress.isActive) {
                                GradientButton(stringResource(R.string.backup_all_enabled), onBackupAll, icon = Icons.Rounded.CloudUpload)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SecondaryButton(stringResource(R.string.backup_history_button), onOpenHistory, Modifier.weight(1f))
                                SecondaryButton(stringResource(R.string.backup_failed_button, state.failedCount), onOpenFailed, Modifier.weight(1f))
                            }
                        }
                    }
                    items(state.categories.size) { index ->
                        val item = state.categories[index]
                        val active = state.progress.isActive && state.progress.currentCategory == item.type
                        CategoryCard(
                            item = item,
                            active = active,
                            busy = state.progress.isActive,
                            onToggle = { onCategoryToggled(item.type, it) },
                            onSelect = { onSelectFiles(item.type) },
                            onBackup = { onBackupCategory(item.type) },
                        )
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
private fun CategoryCard(
    item: CategoryOverview,
    active: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onSelect: () -> Unit,
    onBackup: () -> Unit,
) {
    val style = item.type.style()
    val usesPicker = item.type == BackupCategoryType.DOCUMENTS || item.type == BackupCategoryType.DOWNLOADS ||
        item.type == BackupCategoryType.SELECTED_FOLDERS
    val (statusText, statusColor) = when {
        !item.enabled -> stringResource(R.string.status_disabled) to TextSecondary
        active -> stringResource(R.string.status_backing_up) to Coral
        item.failedCount > 0 -> stringResource(R.string.status_failed, item.failedCount) to MaterialTheme.colorScheme.error
        usesPicker && item.sourceCount == 0 -> stringResource(R.string.status_need_source) to PurpleLight
        item.fileCount == 0 -> stringResource(R.string.status_no_files) to TextSecondary
        item.pendingCount > 0 -> stringResource(R.string.status_waiting, item.pendingCount) to PurpleLight
        else -> stringResource(R.string.status_up_to_date) to Color(0xFF3DDC84)
    }
    val summary = if (item.type == BackupCategoryType.CONTACTS) {
        stringResource(R.string.category_contacts_summary, item.itemCount, formatBytes(item.totalBytes))
    } else {
        stringResource(R.string.category_files_summary, item.fileCount, formatBytes(item.totalBytes))
    }
    val last = item.lastBackupAt?.let { stringResource(R.string.backup_category_status_last, formatTimestamp(it)) }
        ?: stringResource(R.string.backup_category_status_none)
    val alpha by animateFloatAsState(if (item.enabled) 1f else 0.6f, tween(200), label = "categoryAlpha")

    GlassCard(Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha }, contentPadding = PaddingValues(16.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(value = item.enabled, role = Role.Switch, onValueChange = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GradientIconBox(style.icon, style.gradient, size = 40.dp, iconSize = 22.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(style.title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            GlassSwitch(checked = item.enabled, onCheckedChange = null)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(statusText, color = statusColor)
            Spacer(Modifier.width(8.dp))
            Text(last, style = MaterialTheme.typography.labelSmall, color = TextSecondary.copy(alpha = 0.8f))
        }
        if (item.enabled && !busy) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item.type != BackupCategoryType.CONTACTS) {
                    SecondaryButton(stringResource(R.string.backup_choose), onSelect, Modifier.weight(1f))
                }
                GradientButton(stringResource(R.string.backup_now), onBackup, Modifier.weight(1f))
            }
        }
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

/** Real numbers from the engine. Hidden when no backup has run. */
@Composable
private fun ProgressSummaryCard(
    progress: BackupProgress,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDetails: () -> Unit,
) {
    val animated by animateFloatAsState(progress.fraction, tween(300), label = "backupProgress")
    GlassCard(Modifier.fillMaxWidth().testTag("backup_progress_card"), onClick = onDetails) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(progress.state.text(), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.progress_percent, (progress.fraction * 100).toInt()), color = Coral, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(Spacing.sm))
        LinearProgressIndicator(
            progress = { animated },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(TalhaShapes.pill),
            color = Coral,
            trackColor = Color.White.copy(alpha = 0.1f),
        )
        Spacer(Modifier.height(Spacing.sm))
        progress.currentFileName?.let {
            Text(stringResource(R.string.progress_current_file, it), style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1)
        }
        Text(
            stringResource(R.string.progress_files, progress.processedFiles, progress.totalFiles),
            style = MaterialTheme.typography.bodySmall, color = TextSecondary,
        )
        progress.error?.let {
            if (!progress.isActive || progress.failedCount > 0) Text(it.text(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (progress.isActive) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (progress.state == BackupJobState.PAUSED) {
                    SecondaryButton(stringResource(R.string.action_resume), onResume, Modifier.weight(1f))
                } else {
                    SecondaryButton(stringResource(R.string.action_pause), onPause, Modifier.weight(1f))
                }
                SecondaryButton(stringResource(R.string.action_cancel), onCancel, Modifier.weight(1f))
            }
        }
    }
}
