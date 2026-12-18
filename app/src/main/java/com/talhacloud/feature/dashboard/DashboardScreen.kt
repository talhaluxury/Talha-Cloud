package com.talhacloud.feature.dashboard

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.talhacloud.R
import com.talhacloud.core.common.formatBytes
import com.talhacloud.core.common.formatTimestamp
import com.talhacloud.core.designsystem.BrandGradient
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.EmptyState
import com.talhacloud.core.designsystem.GlassCard
import com.talhacloud.core.designsystem.GradientButton
import com.talhacloud.core.designsystem.GradientIconBox
import com.talhacloud.core.designsystem.Spacing
import com.talhacloud.core.designsystem.StatusPill
import com.talhacloud.core.designsystem.StorageRing
import com.talhacloud.core.designsystem.appear
import com.talhacloud.core.designsystem.TalhaShapes
import com.talhacloud.core.designsystem.TextPrimary
import com.talhacloud.core.designsystem.TextSecondary
import com.talhacloud.core.designsystem.style
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveStorageState
import com.talhacloud.feature.drive.DriveConsentEffect
import com.talhacloud.feature.drive.DriveMessageEffect
import com.talhacloud.feature.drive.DriveUiState
import com.talhacloud.feature.drive.DriveViewModel

@Composable
fun DashboardRoute(
    onNavigateToBackup: () -> Unit,
    onNavigateToFiles: () -> Unit,
    onNavigateToSettings: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
    driveViewModel: DriveViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val driveState by driveViewModel.uiState.collectAsStateWithLifecycle()
    DriveConsentEffect(driveViewModel)
    DashboardScreen(
        state = state,
        drive = driveState,
        onNavigateToBackup = onNavigateToBackup,
        onNavigateToFiles = onNavigateToFiles,
        onNavigateToSettings = onNavigateToSettings,
        onConnect = driveViewModel::onConnectClicked,
        onMessageShown = driveViewModel::onMessageShown,
    )
}

@Composable
internal fun DashboardScreen(
    state: DashboardUiState,
    drive: DriveUiState,
    onNavigateToBackup: () -> Unit,
    onNavigateToFiles: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onConnect: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    DriveMessageEffect(drive, snackbarHostState, onMessageShown)

    Box(Modifier.fillMaxSize().testTag("home_screen")) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item { HomeHeader(onNavigateToSettings) }
            item { Box(Modifier.appear()) { Greeting() } }
            item { Box(Modifier.appear(60)) { StorageCard(drive, onConnect) } }
            item { Box(Modifier.appear(120)) { BackupStatusCard(drive, state.lastBackupAt, onNavigateToBackup) } }
            item { Box(Modifier.appear(180)) { QuickAccess(onNavigateToFiles, onNavigateToBackup) } }
            item { Box(Modifier.appear(240)) { RecentActivityCard(state) } }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

@Composable
private fun HomeHeader(onSettingsClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GradientIconBox(Icons.Rounded.CloudUpload, BrandGradient, contentDescription = stringResource(R.string.cd_logo))
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            color = Coral,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onSettingsClick,
            modifier = Modifier.background(Color.White.copy(alpha = 0.08f), CircleShape),
        ) {
            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.cd_open_settings), tint = TextPrimary)
        }
    }
}

@Composable
private fun Greeting() {
    Column {
        Text(
            text = buildAnnotatedString {
                append(stringResource(R.string.home_greeting_prefix))
                withStyle(SpanStyle(color = Coral)) { append(stringResource(R.string.home_greeting_brand)) }
            },
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.home_welcome), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

@Composable
private fun StorageCard(drive: DriveUiState, onConnect: () -> Unit) {
    val ringDescription = stringResource(R.string.cd_storage_ring)
    val connection = drive.connection
    val storage = drive.storage
    val quota = (storage as? DriveStorageState.Available)?.quota
    val info = quota?.totalBytes?.let { StorageInfo(quota.usedBytes, it) }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(250.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Ring progress is 0 unless real Drive quota data with a known total exists.
                StorageRing(progress = info?.fraction ?: 0f, modifier = Modifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(150.dp)) {
                    Icon(Icons.Rounded.Cloud, contentDescription = ringDescription, tint = TextPrimary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(6.dp))
                    when {
                        connection is DriveConnectionState.Connecting || storage is DriveStorageState.Loading ->
                            CenterText(stringResource(R.string.drive_connecting), null)
                        info != null -> {
                            Text("${info.percent}%", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                            Text(
                                stringResource(R.string.storage_percent_used, info.percent),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        quota != null -> CenterText(stringResource(R.string.storage_unlimited), stringResource(R.string.storage_unlimited_note))
                        connection is DriveConnectionState.NotConnected ->
                            CenterText(stringResource(R.string.storage_not_connected), stringResource(R.string.storage_connect_hint))
                        storage is DriveStorageState.Unavailable && storage.reason == null ->
                            CenterText(stringResource(R.string.storage_unavailable_title), stringResource(R.string.storage_unavailable_reason))
                        connection is DriveConnectionState.NeedsAuthorization ->
                            CenterText(stringResource(R.string.drive_status_needs_auth), stringResource(R.string.storage_unavailable_auth))
                        else -> CenterText(stringResource(R.string.storage_unavailable_title), null)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = Spacing.sm), horizontalArrangement = Arrangement.SpaceEvenly) {
                StorageStat(stringResource(R.string.storage_used), quota?.let { formatBytes(it.usedBytes) })
                StorageStat(stringResource(R.string.storage_total), quota?.availableBytes?.let { formatBytes(it) })
                StorageStat(
                    stringResource(R.string.storage_capacity),
                    quota?.let { q -> q.totalBytes?.let { formatBytes(it) } ?: stringResource(R.string.storage_unlimited) },
                )
            }
            when (connection) {
                DriveConnectionState.NotConnected ->
                    GradientButton(stringResource(R.string.connect_google_drive), onConnect, icon = Icons.Rounded.CloudUpload)
                is DriveConnectionState.NeedsAuthorization ->
                    GradientButton(stringResource(R.string.drive_reauthorize), onConnect, icon = Icons.Rounded.CloudUpload)
                else -> Unit
            }
        }
    }
}

@Composable
private fun CenterText(title: String, hint: String?) {
    Text(title, style = MaterialTheme.typography.titleLarge, color = TextPrimary, textAlign = TextAlign.Center)
    if (hint != null) {
        Text(hint, style = MaterialTheme.typography.bodySmall, color = TextSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StorageStat(label: String, value: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Text(value ?: stringResource(R.string.storage_placeholder), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
    }
}

@Composable
private fun BackupStatusCard(drive: DriveUiState, lastBackupAt: Long?, onBackup: () -> Unit) {
    val connection = drive.connection
    val connected = connection is DriveConnectionState.Connected
    GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.backup_status_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.drive_status_title), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            StatusPill(
                stringResource(
                    when (connection) {
                        is DriveConnectionState.Connected -> R.string.drive_status_connected
                        DriveConnectionState.Connecting -> R.string.drive_connecting
                        is DriveConnectionState.NeedsAuthorization -> R.string.drive_status_needs_auth
                        is DriveConnectionState.Unverified -> R.string.drive_status_unverified
                        DriveConnectionState.NotConnected -> R.string.status_not_connected
                    },
                ),
                color = if (connected) Color(0xFF3DDC84) else Coral,
            )
        }
        if (connection is DriveConnectionState.Connected) {
            Spacer(Modifier.height(8.dp))
            StatusLine(stringResource(R.string.google_account), connection.account.email ?: stringResource(R.string.drive_account_unavailable))
        }
        Spacer(Modifier.height(8.dp))
        StatusLine(
            stringResource(R.string.last_backup_label),
            if (lastBackupAt == null) stringResource(R.string.no_backup_yet) else formatTimestamp(lastBackupAt),
        )
        Spacer(Modifier.height(14.dp))
        GradientButton(stringResource(R.string.open_backup), onBackup, icon = Icons.Rounded.CloudUpload)
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun QuickAccess(onNavigateToFiles: () -> Unit, onNavigateToBackup: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.quick_access), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        BackupCategoryType.entries.chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowItems.forEach { type ->
                    val style = type.style()
                    val onClick = if (type == BackupCategoryType.SELECTED_FOLDERS) onNavigateToBackup else onNavigateToFiles
                    GlassCard(
                        modifier = Modifier.weight(1f).height(104.dp),
                        onClick = onClick,
                        shape = TalhaShapes.medium,
                        contentPadding = PaddingValues(8.dp),
                    ) {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            GradientIconBox(style.icon, style.gradient, size = 40.dp, iconSize = 22.dp)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(style.title),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentActivityCard(state: DashboardUiState) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.History, contentDescription = null, tint = Coral)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.recent_activity), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        }
        Spacer(Modifier.height(8.dp))
        when {
            state.isLoading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Coral, modifier = Modifier.size(28.dp))
            }
            state.hasError -> Text(stringResource(R.string.error_generic), color = MaterialTheme.colorScheme.error)
            state.recentActivity.isEmpty() -> EmptyState(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.recent_activity_empty),
            )
            else -> state.recentActivity.forEach { item ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(item.title, color = TextPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(formatTimestamp(item.timestamp), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
