package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read app strings from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("RSS SwiftTunnel", context.getString(R.string.app_name))
        assertEquals("RSS SwiftTunnel", context.getString(R.string.app_name_full))
    }

    @Test
    fun `launch and navigate all screens including RSS Kit without crashing`() {
        composeRule.onNodeWithTag("connect_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_item_servers").performClick()
        composeRule.onNodeWithTag("server_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_item_speedtest").performClick()
        composeRule.onNodeWithTag("start_speed_test_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nav_item_settings").performClick()
        composeRule.onNodeWithTag("appearance_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("palette_swatch_EMERALD").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("protocol_selector_card"))
        composeRule.onNodeWithTag("protocol_selector_card").assertIsDisplayed()
    }
}
