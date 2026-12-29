package lat.pam.muslimculture.ui.navigation

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.espresso.Espresso.pressBack
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun alphaShowsOnlyHomeAndSettings() {
        compose.setContent { MuslimCultureApp() }
        compose.onNodeWithTag("route_HOME").assertExists()
        compose.onNodeWithTag("tab_HOME").assertIsSelected()
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        compose.onAllNodes(tab).assertCountEquals(2)
        for (route in listOf("QIBLA", "CIRCLE", "STATISTICS", "CALENDAR", "WIDGET")) {
            compose.onNodeWithTag("tab_$route").assertDoesNotExist()
            compose.onNodeWithTag("route_$route").assertDoesNotExist()
        }
        compose.onNodeWithTag("tab_SETTINGS").performClick().assertIsSelected()
        compose.onNodeWithTag("route_SETTINGS").assertExists()
        compose.onNodeWithTag("tab_HOME").performClick().assertIsSelected()
        compose.onNodeWithTag("route_HOME").assertExists()
    }

    @Test
    fun alarmReturnsToSettingsAndHome() {
        compose.setContent { MuslimCultureApp() }
        compose.onNodeWithContentDescription("Pengaturan").performClick()
        compose.onNodeWithTag("tab_SETTINGS").assertIsSelected().performClick()
        compose.onAllNodesWithTag("route_SETTINGS").assertCountEquals(1)
        compose.onNodeWithText("Pengaturan alarm").performScrollTo().performClick()
        compose.onNodeWithTag("route_ALARM").assertExists()
        compose.onNodeWithTag("tab_SETTINGS").assertDoesNotExist()
        compose.onNodeWithText("Kembali").performClick()
        compose.onNodeWithTag("tab_SETTINGS").assertIsSelected()
        pressBack()
        compose.onNodeWithTag("route_HOME").assertExists()
    }

    @Test
    fun cancelAuthenticationReturnsToSettings() {
        compose.setContent { MuslimCultureApp(onAuthenticate = { _, _, _, _ -> }) }
        compose.onNodeWithTag("tab_SETTINGS").performClick()
        compose.onNodeWithText("Akun / Masuk").performScrollTo().performClick()
        compose.onNodeWithTag("route_AUTH").assertExists()
        compose.onNodeWithText("Kembali ke aplikasi").performScrollTo().performClick()
        compose.onNodeWithTag("tab_SETTINGS").assertIsSelected()
    }

    @Test
    fun restoredAlarmKeepsSettingsAsParent() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MuslimCultureApp() }
        compose.onNodeWithTag("tab_SETTINGS").performClick()
        compose.onNodeWithText("Pengaturan alarm").performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("route_ALARM").assertExists()
        pressBack()
        compose.onNodeWithTag("tab_SETTINGS").assertIsSelected()
    }

    @Test
    fun restoredCircleAuthIsRejectedInAlpha() {
        val restoration = StateRestorationTester(compose)
        var features = NavigationFeatures(circle = true)
        restoration.setContent { MuslimCultureApp(features = features) }
        compose.onNodeWithTag("tab_CIRCLE").performScrollTo().performClick()
        compose.onNodeWithText("Masuk").performClick()
        compose.onNodeWithTag("route_AUTH").assertExists()
        compose.runOnIdle { features = NavigationFeatures() }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("tab_HOME").assertIsSelected()
        compose.onNodeWithTag("route_HOME").assertExists()
        compose.onNodeWithTag("route_AUTH").assertDoesNotExist()
        compose.onNodeWithTag("tab_CIRCLE").assertDoesNotExist()
    }

    @Test
    fun circleAuthReturnsToCircleWhenEnabled() {
        compose.setContent { MuslimCultureApp(features = NavigationFeatures(circle = true)) }
        compose.onNodeWithTag("tab_CIRCLE").performScrollTo().performClick()
        compose.onNodeWithText("Masuk").performClick()
        compose.onNodeWithTag("route_AUTH").assertExists()
        compose.onNodeWithText("Kembali").performClick()
        compose.onNodeWithTag("route_CIRCLE").assertExists()
    }
}
