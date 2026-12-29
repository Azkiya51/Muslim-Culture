package lat.pam.muslimculture.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationFeaturesTest {
    private val alpha = NavigationFeatures()

    @Test fun alphaHasOnlyHomeAndSettings() {
        assertEquals(listOf(AppRoute.HOME, AppRoute.SETTINGS), alpha.tabs)
    }

    @Test fun disabledAndUnknownParentsDiscardRestoredChildren() {
        for (name in listOf("QIBLA", "CIRCLE", "STATISTICS", "CALENDAR", "WIDGET", "AUTH", "ALARM", "OLD")) {
            for (child in listOf(null, "AUTH", "ALARM")) {
                assertEquals(NavigationState(), alpha.resolve(name, child))
            }
        }
    }

    @Test fun overlaysCannotBypassTheTabPolicy() {
        for (route in AppRoute.entries) {
            assertEquals(NavigationState(), alpha.resolve("HOME", route.name))
        }
        for (child in listOf("CIRCLE", "STATISTICS", "QIBLA", "SETTINGS", "UNKNOWN")) {
            assertEquals(NavigationState(AppRoute.SETTINGS), alpha.resolve("SETTINGS", child))
        }
    }

    @Test fun settingsChildrenReturnToOneSettingsTabThenHome() {
        for (child in listOf(AppRoute.ALARM, AppRoute.AUTH)) {
            val state = alpha.resolve("SETTINGS", child.name)
            assertEquals(child, state.route)
            assertEquals(NavigationState(AppRoute.SETTINGS), state.back())
            assertEquals(NavigationState(), state.back().back())
        }
    }

    @Test fun flagsIndependentlyEnableTheirOwnDestinations() {
        for ((features, tab) in listOf(
            NavigationFeatures(qibla = true) to AppRoute.QIBLA,
            NavigationFeatures(circle = true) to AppRoute.CIRCLE,
            NavigationFeatures(statistics = true) to AppRoute.STATISTICS
        )) {
            assertEquals(listOf(AppRoute.HOME, tab, AppRoute.SETTINGS), features.tabs)
            assertEquals(tab, features.resolve(tab.name, "ALARM").route)
        }
        val circleAuth = NavigationFeatures(circle = true).resolve("CIRCLE", "AUTH")
        assertEquals(AppRoute.AUTH, circleAuth.route)
        assertEquals(AppRoute.CIRCLE, circleAuth.back().route)
    }
}
