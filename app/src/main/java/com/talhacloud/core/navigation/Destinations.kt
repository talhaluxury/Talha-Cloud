package com.talhacloud.core.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.talhacloud.R

/** The four bottom-navigation tabs. */
sealed class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val testTag: String,
) {
    data object Home : TopLevelDestination("home", R.string.nav_home, Icons.Rounded.Home, "nav_home")
    data object Backup : TopLevelDestination("backup", R.string.nav_backup, Icons.Rounded.CloudUpload, "nav_backup")
    data object Files : TopLevelDestination("files", R.string.nav_files, Icons.Rounded.Folder, "nav_files")
    data object Settings : TopLevelDestination("settings", R.string.nav_settings, Icons.Rounded.Settings, "nav_settings")
}

val topLevelDestinations: List<TopLevelDestination> = listOf(
    TopLevelDestination.Home,
    TopLevelDestination.Backup,
    TopLevelDestination.Files,
    TopLevelDestination.Settings,
)

/** Sub-screens of Backup. Their routes start with "backup/" so the Backup tab stays highlighted. */
object BackupRoutes {
    const val FILES_PATTERN = "backup/files/{category}"
    const val PROGRESS = "backup/progress"
    const val HISTORY = "backup/history"
    const val FAILED = "backup/failed"
    fun files(category: String) = "backup/files/$category"
}

/** My Google Drive. Starts with "files/" so the Files tab stays highlighted. */
object MyDriveRoutes {
    const val ROOT = "files/mydrive"
}
