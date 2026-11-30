package com.admknight.veylroute

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class ScreenNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun allRoutesOpenAndReturnToOrigin() {
        val start = compose.onAllNodesWithText("Get started")
        if (start.fetchSemanticsNodes().isNotEmpty()) start[0].performClick()
        compose.onNodeWithTag("home_power").assertIsDisplayed()
        fun tab(name: String) = compose.onNodeWithTag("nav_$name").performClick()
        fun link(name: String) = compose.onNodeWithTag("link_$name").performScrollTo().performClick()
        fun back() = compose.onNodeWithTag("page_back").assertIsDisplayed().performClick()
        tab("HOME")
        link("Privacy and diagnostics")
        compose.onNodeWithText("Local health").assertExists()
        back()
        compose.onNodeWithTag("home_power").assertExists()
        tab("LOCATIONS")
        compose.onNodeWithText("Search countries or codes").assertExists()
        tab("PRIVACY")
        link("App routing")
        compose.onNodeWithText("Routing mode").assertExists()
        back()
        link("DNS & website rules")
        compose.onNodeWithText("DNS policy").assertExists()
        back()
        tab("SETTINGS")
        link("Appearance")
        compose.onNodeWithText("Theme").assertExists()
        back()
        link("Connection methods")
        compose.onNodeWithText("Private bridge lines").assertExists()
        back()
        link("Connection profiles")
        compose.onNodeWithText("New profile name").assertExists()
        back()
        link("Diagnostics")
        compose.onNodeWithText("Local health").assertExists()
        back()
        link("Updates")
        compose.onNodeWithText("Installed components").assertExists()
        back()
        link("Setup guide")
        compose.onNodeWithText("1 · Connect").assertExists()
        back()
        link("About")
        compose.onNodeWithText("Adam Knight (@admknight)").assertExists()
        back()
        tab("HOME")
        compose.onNodeWithTag("home_power").assertIsDisplayed()
    }
}
