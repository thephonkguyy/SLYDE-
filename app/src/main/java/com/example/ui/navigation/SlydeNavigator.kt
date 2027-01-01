package com.example.ui.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

/**
 * Single source of truth for SLYDE navigation routing, tab highlighting,
 * duplicate-destination prevention, and safe back-stack behavior.
 */
object SlydeNavigator {

    /** Top-level destinations represented inside the floating bottom capsule. */
    val mainTabRoutes: Set<String> = BottomNavTab.entries.map { it.route }.toSet()

    /** Routes where the floating bottom capsule should remain visible. */
    val bottomBarVisibleRoutes: Set<String> = mainTabRoutes + Routes.GALLERY

    /**
     * Resolves which [BottomNavTab] index should be highlighted for [currentRoute].
     * Maps the secondary [Routes.GALLERY] route to [BottomNavTab.IMAGES] (Gallery)
     * so the active highlight never disagrees with the visible screen.
     */
    fun resolveActiveTabIndex(
        currentRoute: String?,
        tabs: List<BottomNavTab> = BottomNavTab.entries
    ): Int {
        if (tabs.isEmpty()) return 0
        val canonicalRoute = when (currentRoute) {
            Routes.GALLERY -> BottomNavTab.IMAGES.route
            else -> currentRoute
        }
        return tabs.indexOfFirst { it.route == canonicalRoute }.coerceAtLeast(0)
    }

    /**
     * Navigates to a main bottom-navigation destination while preserving every tab's
     * scroll position and state, popping to the actual graph start destination (never
     * hardcoded to HOME), and ignoring repeated taps on the already-active tab.
     */
    fun navigateToTab(navController: NavController, route: String) {
        val currentRoute = navController.currentDestination?.route
        if (currentRoute == route) return
        val startDestId = runCatching { navController.graph.findStartDestination().id }.getOrNull()
        navController.navigate(route) {
            if (startDestId != null) {
                popUpTo(startDestId) {
                    saveState = true
                }
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    /**
     * Navigates to a secondary destination (Search, Swipe Cleaner, Vault, Bin, etc.)
     * while preventing duplicate copies on top of the back stack.
     */
    fun navigateSingleTop(navController: NavController, route: String) {
        val currentRoute = navController.currentDestination?.route
        if (currentRoute == route) return
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    /**
     * Routes any destination string (deep links, notification entries, quick actions)
     * through the unified tab or single-top navigation policy.
     */
    fun navigateByRoute(navController: NavController, route: String) {
        when {
            route == Routes.GALLERY -> navigateToTab(navController, Routes.IMAGES)
            route in mainTabRoutes -> navigateToTab(navController, route)
            else -> navigateSingleTop(navController, route)
        }
    }

    /**
     * Safely pops the back stack. If nothing can be popped and the user is not already
     * on [fallbackRoute], navigates to [fallbackRoute] instead of leaving a blank screen.
     */
    fun navigateBackSafely(
        navController: NavController,
        fallbackRoute: String = Routes.HOME
    ): Boolean {
        if (navController.previousBackStackEntry != null && navController.popBackStack()) {
            return true
        }
        val currentRoute = navController.currentDestination?.route
        if (currentRoute != fallbackRoute) {
            navigateToTab(navController, fallbackRoute)
            return true
        }
        return false
    }

    /**
     * Maps persisted [com.example.model.LandingTab] routes onto the unified main routes.
     */
    fun resolveStartRoute(configuredRoute: String?): String {
        return when {
            configuredRoute == Routes.GALLERY -> Routes.IMAGES
            configuredRoute != null && configuredRoute in mainTabRoutes -> configuredRoute
            else -> Routes.HOME
        }
    }
}
