package com.talhacloud.feature.settings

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.talhacloud.R
import com.talhacloud.core.designsystem.BackgroundMid
import com.talhacloud.core.designsystem.BrandGradient
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.GlassCard
import com.talhacloud.core.designsystem.GlassSwitch
import com.talhacloud.core.designsystem.GradientButton
import com.talhacloud.core.designsystem.GradientIconBox
import com.talhacloud.core.designsystem.PurpleGlow
import com.talhacloud.core.designsystem.PurpleLight
import com.talhacloud.core.designsystem.StatusPill
import com.talhacloud.core.designsystem.appear
import com.talhacloud.core.designsystem.ScreenTitle
import com.talhacloud.core.designsystem.TextPrimary
import com.talhacloud.core.designsystem.TextSecondary
import com.talhacloud.core.designsystem.SecondaryButton
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveFolder
import com.talhacloud.feature.drive.DriveConsentEffect
import com.talhacloud.feature.drive.DriveMessageEffect
import com.talhacloud.feature.drive.DriveUiState
import com.talhacloud.feature.drive.DriveViewModel
import com.talhacloud.feature.drive.driveErrorText

@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel = hiltViewModel(),
    driveViewModel: DriveViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val driveState by driveViewModel.uiState.collectAsStateWithLifecycle()
    DriveConsentEffect(driveViewModel)
    SettingsScreen(
        state = state,
        drive = driveState,
        onAutoBackupChanged = viewModel::onAutoBackupChanged,
        onWifiOnlyChanged = viewModel::onWifiOnlyChanged,
        onSaveFailedShown = viewModel::onSaveFailedShown,
        onConnect = driveViewModel::onConnectClicked,
        onRetry = driveViewModel::onRetryClicked,
        onDisconnect = driveViewModel::onDisconnectConfirmed,
        onDriveMessageShown = driveViewModel::onMessageShown,
    )
}

@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    drive: DriveUiState,
    onAutoBackupChanged: (Boolean) -> Unit,
    onWifiOnlyChanged: (Boolean) -> Unit,
    onSaveFailedShown: () -> Unit,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onDisconnect: () -> Unit,
    onDriveMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val saveFailedText = stringResource(R.string.save_failed)
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showDisconnect by rememberSaveable { mutableStateOf(false) }
    DriveMessageEffect(drive, snackbarHostState, onDriveMessageShown)

    LaunchedEffect(state.saveFailed) {
        if (state.saveFailed) {
            snackbarHostState.showSnackbar(saveFailedText)
            onSaveFailedShown()
        }
    }

    Box(Modifier.fillMaxSize().testTag("settings_screen")) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { ScreenTitle(stringResource(R.string.settings_title)) }
            when {
                state.isLoading -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Coral) }
                }
                state.hasError -> item { Text(stringResource(R.string.error_generic), color = MaterialTheme.colorScheme.error) }
                else -> {
                    item { SectionLabel(stringResource(R.string.section_account)) }
                    item {
                        GlassCard(Modifier.fillMaxWidth().appear()) {
                            DriveAccountCard(
                                drive = drive,
                                onConnect = onConnect,
                                onRetry = onRetry,
                                onDisconnectClick = { showDisconnect = true },
                            )
                        }
                    }

                    item { SectionLabel(stringResource(R.string.section_backup)) }
                    item {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                            SettingsRow(
                                icon = Icons.Rounded.Autorenew,
                                colors = listOf(PurpleGlow, Color(0xFFB04BDB)),
                                title = stringResource(R.string.settings_auto_backup),
                                subtitle = stringResource(R.string.settings_auto_backup_desc),
                                modifier = Modifier.toggleable(state.autoBackupEnabled, role = Role.Switch, onValueChange = onAutoBackupChanged),
                                trailing = { GlassSwitch(state.autoBackupEnabled, null) },
                            )
                            RowDivider()
                            SettingsRow(
                                icon = Icons.Rounded.Tune,
                                colors = listOf(Color(0xFF4D9BFF), Color(0xFF2F5FE0)),
                                title = stringResource(R.string.settings_backup_mode),
                                subtitle = stringResource(if (state.backupMode == BackupMode.MANUAL) R.string.mode_manual else R.string.mode_automatic),
                            )
                            RowDivider()
                            SettingsRow(
                                icon = Icons.Rounded.Wifi,
                                colors = listOf(Color(0xFF8B5CF6), Color(0xFF5B3FD9)),
                                title = stringResource(R.string.settings_wifi_only),
                                subtitle = stringResource(R.string.settings_wifi_only_desc),
                                modifier = Modifier.toggleable(state.wifiOnly, role = Role.Switch, onValueChange = onWifiOnlyChanged),
                                trailing = { GlassSwitch(state.wifiOnly, null) },
                            )
                        }
                    }

                    item { SectionLabel(stringResource(R.string.section_security)) }
                    item {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                            SettingsRow(
                                icon = Icons.Rounded.Shield,
                                colors = BrandGradient,
                                title = stringResource(R.string.settings_encryption),
                                trailing = { StatusPill(stringResource(R.string.coming_soon), color = PurpleLight) },
                            )
                            RowDivider()
                            SettingsRow(
                                icon = Icons.Rounded.Key,
                                colors = listOf(Color(0xFF8B5CF6), Color(0xFF5B3FD9)),
                                title = stringResource(R.string.settings_recovery_key),
                                trailing = { StatusPill(stringResource(R.string.coming_soon), color = PurpleLight) },
                            )
                        }
                    }

                    item { SectionLabel(stringResource(R.string.section_app)) }
                    item {
                        GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                            SettingsRow(
                                icon = Icons.Rounded.DarkMode,
                                colors = listOf(PurpleGlow, Color(0xFF3B2A99)),
                                title = stringResource(R.string.settings_dark_theme),
                                subtitle = stringResource(R.string.settings_dark_theme_desc),
                                trailing = { GlassSwitch(checked = true, onCheckedChange = null, enabled = false) },
                            )
                            RowDivider()
                            SettingsRow(
                                icon = Icons.Rounded.Info,
                                colors = BrandGradient,
                                title = stringResource(R.string.settings_app_version),
                                trailing = { Text("v${state.appVersion}", color = TextSecondary, style = MaterialTheme.typography.bodyMedium) },
                            )
                            RowDivider()
                            SettingsRow(
                                icon = Icons.Rounded.Info,
                                colors = listOf(Color(0xFF4D9BFF), Color(0xFF2F5FE0)),
                                title = stringResource(R.string.settings_about),
                                modifier = Modifier.clickable(role = Role.Button) { showAbout = true },
                                trailing = { DimChevron() },
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    if (showDisconnect) {
        AlertDialog(
            onDismissRequest = { showDisconnect = false },
            containerColor = BackgroundMid,
            title = { Text(stringResource(R.string.drive_disconnect_title), color = TextPrimary) },
            text = { Text(stringResource(R.string.drive_disconnect_body), color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showDisconnect = false
                    onDisconnect()
                }) { Text(stringResource(R.string.drive_disconnect_confirm), color = Coral) }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnect = false }) { Text(stringResource(R.string.cancel), color = TextSecondary) }
            },
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            containerColor = BackgroundMid,
            title = { Text(stringResource(R.string.settings_about), color = TextPrimary) },
            text = { Text(stringResource(R.string.about_body), color = TextSecondary) },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text(stringResource(R.string.close), color = Coral) } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp),
    )
}

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Color.White.copy(alpha = 0.08f))
}

@Composable
private fun DimChevron() {
    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextSecondary.copy(alpha = 0.5f))
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    colors: List<Color>,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIconBox(icon, colors, size = 40.dp, iconSize = 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        if (trailing != null) trailing()
    }
}

@Composable
private fun DriveAccountCard(
    drive: DriveUiState,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onDisconnectClick: () -> Unit,
) {
    val connection = drive.connection
    val account = when (connection) {
        is DriveConnectionState.Connected -> connection.account
        is DriveConnectionState.NeedsAuthorization -> connection.account
        is DriveConnectionState.Unverified -> connection.account
        else -> null
    }
    val folder: DriveFolder? = when (connection) {
        is DriveConnectionState.Connected -> connection.folder
        is DriveConnectionState.NeedsAuthorization -> connection.folder
        is DriveConnectionState.Unverified -> connection.folder
        else -> null
    }
    val statusText = stringResource(
        when (connection) {
            is DriveConnectionState.Connected -> R.string.drive_status_connected
            DriveConnectionState.Connecting -> R.string.drive_connecting
            is DriveConnectionState.NeedsAuthorization -> R.string.drive_status_needs_auth
            is DriveConnectionState.Unverified -> R.string.drive_status_unverified
            DriveConnectionState.NotConnected -> R.string.status_not_connected
        },
    )
    val subtitle = when (connection) {
        DriveConnectionState.NotConnected, DriveConnectionState.Connecting -> statusText
        else -> account?.email ?: stringResource(R.string.drive_account_unavailable)
    }

    SettingsRow(
        icon = Icons.Rounded.AccountCircle,
        colors = BrandGradient,
        title = stringResource(R.string.google_account),
        subtitle = subtitle,
        trailing = {
            StatusPill(
                statusText,
                color = if (connection is DriveConnectionState.Connected) Color(0xFF3DDC84) else Coral,
            )
        },
    )
    if (connection is DriveConnectionState.Unverified) {
        Text(
            driveErrorText(connection.error),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    SettingsRow(
        icon = Icons.Rounded.Folder,
        colors = listOf(PurpleGlow, Color(0xFFB04BDB)),
        title = stringResource(R.string.drive_folder_label),
        subtitle = when {
            folder != null && connection is DriveConnectionState.Connected ->
                stringResource(R.string.drive_folder_ready, folder.name.ifBlank { stringResource(R.string.drive_folder_label) })
            connection is DriveConnectionState.Connected -> stringResource(R.string.drive_folder_missing)
            folder != null -> stringResource(R.string.drive_folder_ready, folder.name.ifBlank { stringResource(R.string.drive_folder_label) })
            else -> stringResource(R.string.drive_folder_not_connected)
        },
    )
    Spacer(Modifier.height(12.dp))

    if (drive.isBusy || connection is DriveConnectionState.Connecting) {
        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Coral)
        }
        return
    }
    when (connection) {
        DriveConnectionState.NotConnected -> {
            Text(
                stringResource(R.string.drive_settings_hint_connect),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            GradientButton(stringResource(R.string.connect_google_drive), onConnect, icon = Icons.Rounded.CloudUpload)
        }
        is DriveConnectionState.NeedsAuthorization -> {
            GradientButton(stringResource(R.string.drive_reauthorize), onConnect, icon = Icons.Rounded.CloudUpload)
            Spacer(Modifier.height(8.dp))
            SecondaryButton(stringResource(R.string.drive_disconnect), onDisconnectClick)
        }
        is DriveConnectionState.Unverified -> {
            GradientButton(stringResource(R.string.drive_retry), onRetry)
            Spacer(Modifier.height(8.dp))
            SecondaryButton(stringResource(R.string.drive_disconnect), onDisconnectClick)
        }
        is DriveConnectionState.Connected -> {
            if (connection.folder == null) {
                GradientButton(stringResource(R.string.drive_retry), onRetry)
                Spacer(Modifier.height(8.dp))
            }
            SecondaryButton(stringResource(R.string.drive_disconnect), onDisconnectClick)
            Text(
                stringResource(R.string.drive_disconnect_body),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        DriveConnectionState.Connecting -> Unit
    }
}
