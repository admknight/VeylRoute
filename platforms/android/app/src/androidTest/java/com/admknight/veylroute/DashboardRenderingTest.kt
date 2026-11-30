package com.admknight.veylroute

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Render the real dashboard, without starting VPN or contacting the network. */
@OptIn(ExperimentalTestApi::class)
class DashboardRenderingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactDashboardNeverStacksConnectionAndDetails() {
        val phase = mutableStateOf(Phase.IDLE)
        val scale = mutableStateOf(1f)
        val dark = mutableStateOf(false)
        var actions = 0
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale.value)) {
                val scheme = veylColorScheme(if (dark.value) Appearance.DARK else Appearance.LIGHT, false)
                MaterialTheme(colorScheme = scheme, shapes = VeylShapes) {
                    Box(Modifier.fillMaxSize()) {
                        Surface(Modifier.width(320.dp), color = scheme.background, contentColor = scheme.onBackground) {
                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                HomeDashboard(SessionStatus(phase.value, "Test recovery status", 45), "Automatic", "System-wide", "Automatic",
                                    true, null, { actions++ }, { actions++ }, {}, {}, 640.dp)
                            }
                        }
                    }
                }
            }
        }
        for (fontScale in listOf(1f, 1.5f, 2f)) {
            for (night in listOf(false,true)) {
                for (state in Phase.entries) {
                    compose.runOnIdle { phase.value = state; scale.value = fontScale; dark.value = night }
                    compose.onNodeWithTag("home_power").performScrollTo()
                    compose.onNodeWithTag("home_power").assertIsDisplayed()
                    val connection = compose.onNodeWithTag("home_connection", useUnmergedTree = true).fetchSemanticsNode()
                    val details = compose.onNodeWithTag("home_details", useUnmergedTree = true).fetchSemanticsNode()
                    val bottom = connection.positionInRoot.y + connection.size.height
                    assertTrue("Connection overlaps details: $state / $fontScale / $night", bottom <= details.positionInRoot.y + 1f)
                    if (state != Phase.STOPPING) {
                        compose.onNodeWithTag("home_power").assertIsEnabled().performClick()
                    } else compose.onNodeWithTag("home_power").assertIsNotEnabled()
                    compose.onNodeWithTag("link_Privacy and diagnostics").performScrollTo().assertIsDisplayed()
                }
            }
        }
        compose.runOnIdle { assertEquals(30, actions) }
        compose.runOnIdle { phase.value = Phase.TEST_ROUTING; scale.value = 1f; dark.value = false }
        compose.onNodeWithTag("home_power").performScrollTo()
        saveScreenshot("dashboard-connected.png")
        compose.onNodeWithTag("link_Privacy and diagnostics").performScrollTo()
        saveScreenshot("dashboard-details.png")
    }

    private fun saveScreenshot(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val directory = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        java.io.File(directory,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
}
