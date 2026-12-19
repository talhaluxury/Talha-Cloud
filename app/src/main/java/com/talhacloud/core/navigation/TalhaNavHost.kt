package com.talhacloud.core.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.compose.ui.unit.dp
import com.talhacloud.core.designsystem.Coral
import com.talhacloud.core.designsystem.NavBarSurface
import com.talhacloud.core.designsystem.TextSecondary
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.talhacloud.feature.backup.BackupHistoryRoute
import com.talhacloud.feature.backup.BackupProgressRoute
import com.talhacloud.feature.backup.BackupRoute
import com.talhacloud.feature.backup.FailedBackupsRoute
import com.talhacloud.feature.backup.FileSelectionRoute
import com.talhacloud.feature.dashboard.DashboardRoute
import com.talhacloud.feature.files.FilesRoute
import com.talhacloud.feature.mydrive.MyDriveRoute
import com.talhacloud.feature.settings.SettingsRoute

/** Switches tabs with proper back-stack handling: single top, state saved and restored. */
fun NavController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun TalhaNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.Home.route,
        modifier = modifier,
        enterTransition = { fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 28 } },
        exitTransition = { fadeOut(tween(140)) },
        popEnterTransition = { fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 28 } },
        popExitTransition = { fadeOut(tween(140)) },
    ) {
        composable(TopLevelDestination.Home.route) {
            DashboardRoute(
                onNavigateToBackup = { navController.navigateToTopLevel(TopLevelDestination.Backup) },
                onNavigateToFiles = { navController.navigateToTopLevel(TopLevelDestination.Files) },
                onNavigateToSettings = { navController.navigateToTopLevel(TopLevelDestination.Settings) },
            )
        }
        composable(TopLevelDestination.Backup.route) {
            BackupRoute(
                onOpenFiles = { navController.navigate(BackupRoutes.files(it.name)) },
                onOpenProgress = { navController.navigate(BackupRoutes.PROGRESS) },
                onOpenHistory = { navController.navigate(BackupRoutes.HISTORY) },
                onOpenFailed = { navController.navigate(BackupRoutes.FAILED) },
            )
        }
        composable(
            BackupRoutes.FILES_PATTERN,
            arguments = listOf(navArgument("category") { type = NavType.StringType }),
        ) { FileSelectionRoute(onBack = { navController.popBackStack() }) }
        composable(BackupRoutes.PROGRESS) { BackupProgressRoute(onBack = { navController.popBackStack() }) }
        composable(BackupRoutes.HISTORY) { BackupHistoryRoute(onBack = { navController.popBackStack() }) }
        composable(BackupRoutes.FAILED) { FailedBackupsRoute(onBack = { navController.popBackStack() }) }
        composable(TopLevelDestination.Files.route) { FilesRoute(onOpenMyDrive = { navController.navigate(MyDriveRoutes.ROOT) }) }
        composable(MyDriveRoutes.ROOT) { MyDriveRoute(onBack = { navController.popBackStack() }) }
        composable(TopLevelDestination.Settings.route) { SettingsRoute() }
    }
}

@Composable
fun TalhaBottomBar(
    currentDestination: NavDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(
        modifier = modifier.clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
        containerColor = NavBarSurface,
        contentColor = TextSecondary,
    ) {
        topLevelDestinations.forEach { destination ->
            val selected = currentDestination?.hierarchy?.any { it.route == destination.route || it.route?.startsWith(destination.route + "/") == true } == true
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(stringResource(destination.labelRes)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Coral,
                    selectedTextColor = Coral,
                    indicatorColor = Coral.copy(alpha = 0.16f),
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary,
                ),
                modifier = Modifier.testTag(destination.testTag),
            )
        }
    }
}
