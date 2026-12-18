package com.talhacloud.app

import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.talhacloud.core.designsystem.TalhaBackground
import com.talhacloud.core.designsystem.TalhaCloudTheme
import com.talhacloud.core.navigation.TalhaBottomBar
import com.talhacloud.core.navigation.TalhaNavHost
import com.talhacloud.core.navigation.navigateToTopLevel

/** Root composable: theme, gradient background, bottom navigation and the nav graph. */
@Composable
fun TalhaCloudApp() {
    TalhaCloudTheme {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        TalhaBackground {
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    TalhaBottomBar(
                        currentDestination = backStackEntry?.destination,
                        onSelect = navController::navigateToTopLevel,
                    )
                },
            ) { padding ->
                TalhaNavHost(navController = navController, modifier = Modifier.padding(padding))
            }
        }
    }
}
