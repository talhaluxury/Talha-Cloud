package com.talhacloud

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun bottomBar_opensEveryScreen() {
        rule.onNodeWithTag("home_screen").assertIsDisplayed()
        rule.onNodeWithTag("nav_backup").performClick()
        rule.onNodeWithTag("backup_screen").assertIsDisplayed()
        rule.onNodeWithTag("nav_files").performClick()
        rule.onNodeWithTag("files_screen").assertIsDisplayed()
        rule.onNodeWithTag("nav_settings").performClick()
        rule.onNodeWithTag("settings_screen").assertIsDisplayed()
        rule.onNodeWithTag("nav_home").performClick()
        rule.onNodeWithTag("home_screen").assertIsDisplayed()
    }
}
