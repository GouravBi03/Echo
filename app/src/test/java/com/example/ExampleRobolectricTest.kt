package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `app name matches Echo`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Echo", appName)
  }

  @Test
  fun `start screen enters gameplay and emits sonar ping`() {
    composeTestRule.onNodeWithTag("start_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("ping_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("virtual_joystick").assertIsDisplayed()
    composeTestRule.onNodeWithTag("pause_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("resume_button").assertIsDisplayed()
  }
}
