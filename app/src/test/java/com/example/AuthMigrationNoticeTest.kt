package com.example

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.GuardianAITheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthMigrationNoticeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun migrationNoticeRequiresOnlineSignIn() {
        composeRule.setContent {
            GuardianAITheme {
                AuthScreen(
                    language = "en",
                    isBusy = false,
                    bannerMessage = null,
                    onLanguageChange = {},
                    onClearBanner = {},
                    onLogin = { _, _ -> },
                    onRegister = { _, _, _, _, _ -> },
                    onOfflineWorkspace = {},
                    migrationReloginRequired = true,
                )
            }
        }
        composeRule.onNodeWithTag("auth_migration_notice").assertIsDisplayed()
        composeRule.onNodeWithText("Database migrated").assertIsDisplayed()
        composeRule.onAllNodesWithTag("offline_workspace_button").assertCountEquals(0)
        composeRule.onNodeWithTag("auth_mode_register").assertIsDisplayed()
    }
}
