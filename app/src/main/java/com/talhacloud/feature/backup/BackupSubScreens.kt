package com.talhacloud.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.talhacloud.R
import com.talhacloud.core.common.formatBytes
import com.talhacloud.core.common.formatTimestamp
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.GlassCard
import com.talhacloud.core.designsystem.GradientButton
import com.talhacloud.core.designsystem.PurpleLight
import com.talhacloud.core.designsystem.ScreenTitle
import com.talhacloud.core.designsystem.SecondaryButton
import com.talhacloud.core.designsystem.StatusPill
import com.talhacloud.core.designsystem.TalhaShapes
import com.talhacloud.core.designsystem.TextPrimary
import com.talhacloud.core.designsystem.TextSecondary
import com.talhacloud.core.designsystem.style
import com.talhacloud.domain.backup.BackupJobState
import com.talhacloud.domain.backup.BackupProgress
import com.talhacloud.domain.backup.FileBackupStatus
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.model.BackupCategoryType

@Composable
private fun SubHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = TextPrimary)
        }
        ScreenTitle(title)
    }
}

private val subPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp)

// ---- File selection ---------------------------------------------------------------------------

@Composable
fun FileSelectionRoute(onBack: () -> Unit, viewModel: FileSelectionViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val category = state.category
    val pickFiles = rememberLauncherForActivityResult(
        remember(category) { PersistentOpenMultipleDocuments(if (category == BackupCategoryType.DOWNLOADS) downloadsInitialUri() else null) },
    ) { uris -> if (uris.isNotEmpty()) viewModel.onSourcesPicked(uris.map { it.toString() }, false) }
    val pickFolder = rememberLauncherForActivityResult(PersistentOpenDocumentTree()) { uri ->
        if (uri != null) viewModel.onSourcesPicked(listOf(uri.toString()), true)
    }
    LaunchedEffect(Unit) { viewModel.onShown() }

    val snackbar = remember { SnackbarHostState() }
    val started = stringResource(R.string.msg_started)
    val running = stringResource(R.string.msg_already_running)
    val offline = stringResource(R.string.msg_no_internet)
    val wifi = stringResource(R.string.msg_wifi_only)
    val notConnected = stringResource(R.string.msg_not_connected)
    val nothing = stringResource(R.string.msg_nothing_selected)
    val sourceFailed = stringResource(R.string.msg_source_failed)
    LaunchedEffect(state.message, state.sourceFailed) {
        val text = when {
            state.sourceFailed -> sourceFailed
            state.message == BackupMessage.STARTED -> started
            state.message == BackupMessage.ALREADY_RUNNING -> running
            state.message == BackupMessage.NO_INTERNET -> offline
            state.message == BackupMessage.WIFI_ONLY -> wifi
            state.message == BackupMessage.NOT_CONNECTED -> notConnected
            state.message == BackupMessage.NOTHING_SELECTED -> nothing
            else -> null
        }
        if (text != null) {
            snackbar.showSnackbar(text)
            viewModel.onMessageShown()
        }
    }

    Box(Modifier.fillMaxSize().testTag("file_selection_screen")) {
        LazyColumn(contentPadding = subPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SubHeader(stringResource(state.category.style().title), onBack) }
            item {
                Text(
                    stringResource(R.string.files_selected_summary, state.selectedCount, state.files.size),
                    style = MaterialTheme.typography.bodyMedium, color = TextSecondary,
                )
            }
            if (state.usesPicker) {
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.files_sources_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        state.sources.forEach { source ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(source.displayName, color = TextSecondary, modifier = Modifier.weight(1f), maxLines = 1)
                                Text(
                                    stringResource(R.string.files_remove_source), color = Coral,
                                    modifier = Modifier.clickable { viewModel.onRemoveSource(source.id) }.padding(8.dp),
                                )
                            }
                        }
                        if (state.category == BackupCategoryType.DOWNLOADS) {
                            Text(stringResource(R.string.files_downloads_hint), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (state.category != BackupCategoryType.SELECTED_FOLDERS) {
                                SecondaryButton(stringResource(R.string.files_add_files), { pickFiles.launch(arrayOf("*/*")) }, Modifier.weight(1f))
                            }
                            SecondaryButton(stringResource(R.string.files_add_folder), { pickFolder.launch(null) }, Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton(stringResource(R.string.files_select_all), { viewModel.onSelectAll(true) }, Modifier.weight(1f))
                    SecondaryButton(stringResource(R.string.files_select_none), { viewModel.onSelectAll(false) }, Modifier.weight(1f))
                }
            }
            if (state.files.isEmpty()) {
                item { Text(stringResource(R.string.files_none_found), color = TextSecondary, style = MaterialTheme.typography.bodyMedium) }
            }
            items(state.files, key = { it.id }) { file -> FileRow(file) { viewModel.onFileToggled(file) } }
            item { GradientButton(stringResource(R.string.files_backup_selected), viewModel::onBackup) }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

@Composable
private fun FileRow(file: TrackedFile, onToggle: () -> Unit) {
    val status = when {
        file.status == FileBackupStatus.FAILED -> stringResource(R.string.file_status_failed) to MaterialTheme.colorScheme.error
        file.status == FileBackupStatus.SKIPPED_DUPLICATE && file.isUpToDate -> stringResource(R.string.file_status_duplicate) to PurpleLight
        file.isUpToDate -> stringResource(R.string.file_status_backed_up) to Color(0xFF3DDC84)
        else -> stringResource(R.string.file_status_waiting) to TextSecondary
    }
    Row(
        Modifier.fillMaxWidth().clip(TalhaShapes.medium).clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = !file.excluded, onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = Coral, uncheckedColor = TextSecondary),
        )
        Column(Modifier.weight(1f)) {
            Text(file.name, color = TextPrimary, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
            Text(formatBytes(file.size), color = TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
        StatusPill(status.first, color = status.second)
    }
}

// ---- Progress ---------------------------------------------------------------------------------

@Composable
fun BackupProgressRoute(onBack: () -> Unit, viewModel: BackupProgressViewModel = hiltViewModel()) {
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().testTag("backup_progress_screen")) {
        LazyColumn(contentPadding = subPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SubHeader(stringResource(R.string.progress_screen_title), onBack) }
            item { ProgressDetails(progress, viewModel::onPause, viewModel::onResume, viewModel::onCancel, viewModel::onRetryFailed) }
        }
    }
}

@Composable
private fun ProgressDetails(
    p: BackupProgress, onPause: () -> Unit, onResume: () -> Unit, onCancel: () -> Unit, onRetry: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(p.state.text(), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        p.phase?.let { Text(it.text(), color = TextSecondary, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.progress_percent, (p.fraction * 100).toInt()), style = MaterialTheme.typography.headlineMedium, color = Coral)
        LinearProgressIndicator(
            progress = { p.fraction },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(TalhaShapes.pill),
            color = Coral, trackColor = Color.White.copy(alpha = 0.1f),
        )
        Spacer(Modifier.height(10.dp))
        val lines = buildList {
            p.currentCategory?.let { add(stringResource(R.string.progress_current_category, stringResource(it.style().title))) }
            p.currentFileName?.let { add(stringResource(R.string.progress_current_file, it)) }
            add(stringResource(R.string.progress_files, p.processedFiles, p.totalFiles))
            add(stringResource(R.string.progress_bytes, formatBytes(p.doneBytes), formatBytes(p.totalBytes)))
            add(stringResource(R.string.progress_uploaded, p.uploadedCount))
            add(stringResource(R.string.progress_skipped, p.skippedCount))
            add(stringResource(R.string.progress_failed, p.failedCount))
            add(stringResource(R.string.progress_remaining, p.remainingFiles))
        }
        lines.forEach { Text(it, color = TextSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) }
        p.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (p.isActive) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (p.state == BackupJobState.PAUSED) SecondaryButton(stringResource(R.string.action_resume), onResume, Modifier.weight(1f))
            else SecondaryButton(stringResource(R.string.action_pause), onPause, Modifier.weight(1f))
            SecondaryButton(stringResource(R.string.action_cancel), onCancel, Modifier.weight(1f))
        }
    } else if (p.failedCount > 0) {
        GradientButton(stringResource(R.string.action_retry_failed), onRetry)
    }
}

// ---- History ----------------------------------------------------------------------------------

@Composable
fun BackupHistoryRoute(onBack: () -> Unit, viewModel: BackupHistoryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().testTag("backup_history_screen")) {
        LazyColumn(contentPadding = subPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SubHeader(stringResource(R.string.history_title), onBack) }
            if (state.jobs.isEmpty() && state.entries.isEmpty()) {
                item { Text(stringResource(R.string.history_empty), color = TextSecondary) }
            }
            if (state.jobs.isNotEmpty()) item { Text(stringResource(R.string.history_jobs_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary) }
            items(state.jobs, key = { "job" + it.id }) { job ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(formatTimestamp(job.startedAt), color = TextPrimary, style = MaterialTheme.typography.titleSmall)
                    Text(job.state, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                    Text(
                        stringResource(R.string.history_job_summary, job.uploadedCount, job.skippedCount, job.failedCount),
                        color = TextSecondary, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (state.entries.isNotEmpty()) item { Text(stringResource(R.string.history_activity_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary) }
            items(state.entries, key = { "entry" + it.id }) { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.fileName, color = TextPrimary, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                        Text(formatTimestamp(e.timestamp), color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.width(8.dp))
                    StatusPill(e.status.lowercase().replace('_', ' '), color = if (e.status == "FAILED") MaterialTheme.colorScheme.error else PurpleLight)
                }
            }
        }
    }
}

// ---- Failed -----------------------------------------------------------------------------------

@Composable
fun FailedBackupsRoute(onBack: () -> Unit, viewModel: FailedBackupsViewModel = hiltViewModel()) {
    val files by viewModel.files.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().testTag("failed_backups_screen")) {
        LazyColumn(contentPadding = subPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SubHeader(stringResource(R.string.failed_title), onBack) }
            if (files.isEmpty()) item { Text(stringResource(R.string.failed_empty), color = TextSecondary) }
            else if (!progress.isActive) item { GradientButton(stringResource(R.string.action_retry_failed), viewModel::onRetryAll) }
            items(files, key = { it.id }) { file ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(file.name, color = TextPrimary, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                    Text(storedErrorText(file.errorMessage), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
