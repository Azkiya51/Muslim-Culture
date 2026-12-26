package lat.pam.muslimculture.ui.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun tabsDisplayDistinctRoutes() {
        compose.setContent { MuslimCultureApp() }
        compose.onNodeWithTag("route_HOME").assertExists()
        for (route in listOf("QIBLA", "CIRCLE", "STATISTICS", "HOME")) {
            compose.onNodeWithTag("tab_" + route).performScrollTo().performClick()
            compose.onNodeWithTag("route_" + route).assertExists()
            compose.onNodeWithTag("tab_" + route).assertIsSelected()
        }
    }

    @Test
    fun alarmReturnsToSettingsAndHome() {
        compose.setContent { MuslimCultureApp() }
        compose.onNodeWithContentDescription("Pengaturan").performClick()
        compose.onNodeWithTag("route_SETTINGS").assertExists()
        compose.onNodeWithText("Pengaturan alarm").performClick()
        compose.onNodeWithTag("route_ALARM").assertExists()
        compose.onNodeWithText("Kembali").performClick()
        compose.onNodeWithTag("route_SETTINGS").assertExists()
        compose.onNodeWithText("Kembali").performClick()
        compose.onNodeWithTag("route_HOME").assertExists()
    }

    @Test
    fun circleAuthReturnsToCircle() {
        compose.setContent { MuslimCultureApp() }
        compose.onNodeWithTag("tab_CIRCLE").performScrollTo().performClick()
        compose.onNodeWithText("Masuk").performClick()
        compose.onNodeWithTag("route_AUTH").assertExists()
        compose.onNodeWithText("Kembali").performClick()
        compose.onNodeWithTag("route_CIRCLE").assertExists()
    }
}
