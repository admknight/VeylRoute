package com.admknight.veylroute

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ScreenNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun allRoutesOpenAndReturnToOrigin() {
        // First launch shows three onboarding screens; walk through all of them.
        if (compose.onAllNodesWithTag("onboarding").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Private by default").assertIsDisplayed()
            compose.onNodeWithText("Next").performClick()
            compose.onNodeWithText("What Tor can\u2019t do").assertIsDisplayed()
            compose.onNodeWithText("Next").performClick()
            compose.onNodeWithText("Open Android VPN settings").assertExists()
            compose.onNodeWithText("Get started").performClick()
        }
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
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("exit_world_map").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("exit_world_map").performScrollTo().assertIsDisplayed().performTouchInput {
            // Continental US at lon -100 / lat 40, in the initial world viewport.
            click(Offset(width*80f/360f,height*50f/180f))
        }
        compose.onNodeWithTag("map_country").assertTextContains("(US)",substring=true)
        compose.onNodeWithTag("map_selection").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("map_selection").assertTextContains("Remove",substring=true)
        compose.onNodeWithTag("exit_world_map").performScrollTo().assertIsDisplayed()
        val bitmap=compose.onRoot().captureToImage().asAndroidBitmap()
        val directory=InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        java.io.File(directory,"locations-map.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        compose.onNodeWithTag("map_selection").performScrollTo().performClick()
        compose.onNodeWithTag("map_selection").assertTextContains("Select",substring=true)
        tab("PRIVACY")
        link("App routing")
        compose.onNodeWithText("Search installed apps").assertExists()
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
