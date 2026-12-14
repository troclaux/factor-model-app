package com.buddy.budget

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w393dp-h873dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun everySectionIsOneTapAway() {
        compose.onNodeWithText("Factors").performClick()
        compose.onNodeWithText("Calculate orders").assertIsDisplayed()

        compose.onNodeWithText("CAPM").performClick()
        compose.onNodeWithText("Market benchmark").assertIsDisplayed()
        compose.onNodeWithText("Analyze").assertIsDisplayed()

        compose.onNodeWithText("Portfolio").performClick()
        // With nothing typed yet, Overview offers the way to Holdings; so "Holdings" is a tab and a button.
        compose.onNodeWithText("Enter the shares you hold in Portfolio → Holdings, or import them.").assertIsDisplayed()
        compose.onAllNodesWithText("Holdings")[1].performClick()
        compose.onNodeWithText("Open Finance (Pluggy)").assertIsDisplayed()
        compose.onNodeWithText("My portfolio").assertIsDisplayed()
    }
}
