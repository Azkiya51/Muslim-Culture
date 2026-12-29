package lat.pam.muslimculture.ui.navigation

/** The default configuration is Alpha. These flags control navigation only. */
data class NavigationFeatures(
    val qibla: Boolean = false,
    val circle: Boolean = false,
    val statistics: Boolean = false
) {
    internal val tabs = buildList {
        add(AppRoute.HOME)
        if (qibla) add(AppRoute.QIBLA)
        if (circle) add(AppRoute.CIRCLE)
        if (statistics) add(AppRoute.STATISTICS)
        add(AppRoute.SETTINGS)
    }

    // Validate both the parent and its child before rendering restored state.
    internal fun resolve(tabName: String, childName: String?): NavigationState {
        val tab = tabs.firstOrNull { it.name == tabName } ?: return NavigationState()
        val child = when (tab) {
            AppRoute.SETTINGS -> when (childName) {
                AppRoute.ALARM.name -> AppRoute.ALARM
                AppRoute.AUTH.name -> AppRoute.AUTH
                else -> null
            }
            AppRoute.CIRCLE -> AppRoute.AUTH.takeIf { it.name == childName }
            else -> null
        }
        return NavigationState(tab, child)
    }
}

internal data class NavigationState(
    val tab: AppRoute = AppRoute.HOME,
    val child: AppRoute? = null
) {
    val route: AppRoute get() = child ?: tab

    fun back(): NavigationState = if (child != null) NavigationState(tab) else NavigationState()
}
