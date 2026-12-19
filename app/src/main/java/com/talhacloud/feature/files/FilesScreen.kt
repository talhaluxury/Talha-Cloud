package com.talhacloud.feature.files

import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.talhacloud.core.common.formatBytes
import com.talhacloud.core.designsystem.GlassCard
import com.talhacloud.core.designsystem.GradientIconBox
import com.talhacloud.core.designsystem.Spacing
import com.talhacloud.core.designsystem.StatusPill
import com.talhacloud.core.designsystem.TalhaShapes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.talhacloud.core.designsystem.BrandGradient
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.EmptyState
import com.talhacloud.core.designsystem.GlassBorder
import com.talhacloud.core.designsystem.PurpleLight
import com.talhacloud.core.designsystem.ScreenTitle
import com.talhacloud.core.designsystem.TextPrimary
import com.talhacloud.core.designsystem.TextSecondary

@Composable
fun FilesRoute(onOpenMyDrive: () -> Unit = {}, viewModel: FilesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    FilesScreen(state, viewModel::onQueryChanged, viewModel::onCategorySelected, onOpenMyDrive)
}

@Composable
internal fun FilesScreen(
    state: FilesUiState,
    onQueryChanged: (String) -> Unit,
    onCategorySelected: (FilesCategory) -> Unit,
    onOpenMyDrive: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).testTag("files_screen")) {
        ScreenTitle(stringResource(R.string.files_title))
        ConnectionStatus(state)
        Spacer(Modifier.height(Spacing.md))
        GlassCard(Modifier.fillMaxWidth().testTag("open_my_drive"), onClick = onOpenMyDrive) {
            Text(stringResource(R.string.md_open_card_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(stringResource(R.string.md_open_card_desc), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Spacer(Modifier.height(Spacing.md))
        SearchField(state.query, onQueryChanged)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilesCategory.entries.forEach { category ->
                CategoryTab(category, category == state.selectedCategory) { onCategorySelected(category) }
            }
        }
        Spacer(Modifier.height(16.dp))
        val visible = state.visibleFiles
        when {
            state.isLoading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Coral)
            }
            state.files.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.FolderOpen,
                    title = stringResource(R.string.files_empty_title),
                    description = stringResource(R.string.files_empty_desc),
                )
            }
            visible.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(icon = Icons.Rounded.Search, title = stringResource(R.string.files_no_matches))
            }
            else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                items(visible, key = { it.id }) { file -> FileRow(file) }
            }
        }
    }
}

@Composable
private fun ConnectionStatus(state: FilesUiState) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        StatusPill(
            stringResource(if (state.isDriveConnected) R.string.files_status_connected else R.string.files_status_not_connected),
            color = if (state.isDriveConnected) Color(0xFF3DDC84) else Coral,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                state.backupFolderName != null -> stringResource(R.string.drive_folder_ready, state.backupFolderName.ifBlank { stringResource(R.string.drive_folder_label) })
                state.isDriveConnected -> stringResource(R.string.drive_folder_missing)
                state.needsAuthorization -> stringResource(R.string.storage_unavailable_auth)
                else -> stringResource(R.string.drive_folder_not_connected)
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FileRow(file: CloudFileItem) {
    val categoryIcon = file.category.icon
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIconBox(categoryIcon, BrandGradient, size = 40.dp, iconSize = 22.dp, contentDescription = stringResource(R.string.cd_file_type))
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1)
                file.sizeBytes?.let { Text(formatBytes(it), style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChanged: (String) -> Unit) {
    val trailing: (@Composable () -> Unit)? = if (query.isNotEmpty()) {
        {
            IconButton(onClick = { onQueryChanged("") }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_search))
            }
        }
    } else {
        null
    }
    val glass = Color.White.copy(alpha = 0.07f)
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChanged,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.files_search_hint)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = trailing,
        singleLine = true,
        shape = TalhaShapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PurpleLight,
            unfocusedBorderColor = GlassBorder,
            focusedContainerColor = glass,
            unfocusedContainerColor = glass,
            cursorColor = Coral,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedPlaceholderColor = TextSecondary,
            unfocusedPlaceholderColor = TextSecondary,
            focusedLeadingIconColor = TextSecondary,
            unfocusedLeadingIconColor = TextSecondary,
            focusedTrailingIconColor = TextSecondary,
            unfocusedTrailingIconColor = TextSecondary,
        ),
    )
}

@Composable
private fun CategoryTab(category: FilesCategory, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val background = if (selected) Brush.linearGradient(BrandGradient) else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.08f)))
    val tint by animateColorAsState(if (selected) Color.White else TextSecondary, tween(180), label = "tabTint")
    Column(
        modifier = Modifier
            .size(width = 76.dp, height = 72.dp)
            .clip(shape)
            .background(background, shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(category.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(category.labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
