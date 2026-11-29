package com.kyamoun.badboud.domain

import java.util.Locale
import kotlinx.serialization.Serializable

/** Profile serials remain stable if Android recycles a deleted profile's user ID. */
@Serializable
data class PinnedApp(val packageName: String, val className: String, val profileSerial: Long) {
    val id: String get() = "$profileSerial:$packageName/$className"
}

@Serializable
data class LauncherOptions(
    val hideStatusBar: Boolean = false,
    val immersive: Boolean = false,
    val showWallpaper: Boolean = false,
)

data class DrawerApp(
    val pin: PinnedApp,
    val label: String,
    val otherProfile: Boolean = false,
    val iconRevision: Long = 0,
) {
    val id: String get() = pin.id
}

/** Lower scores are better. Ties preserve the same alphabetical order as the unfiltered drawer. */
fun searchApps(apps: List<DrawerApp>, query: String): List<DrawerApp> {
    val term = query.trim().lowercase(Locale.ROOT)
    val matches = apps.mapNotNull { app ->
        val label = app.label.lowercase(Locale.ROOT)
        val score = when {
            term.isEmpty() || label == term -> 0
            label.startsWith(term) -> 1
            label.split(' ', '-', '.').any { it.startsWith(term) } -> 2
            term in label -> 3
            app.pin.packageName.contains(term, ignoreCase = true) -> 4
            else -> return@mapNotNull null
        }
        score to app
    }
    return matches.sortedWith(compareBy<Pair<Int, DrawerApp>> { it.first }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.second.label }
        .thenBy { it.second.otherProfile }.thenBy { it.second.id }).map { it.second }
}

enum class LauncherNavigation { ResetHome, CloseDrawer, StayHome, DefaultBack }

fun launcherNavigation(homeIntent: Boolean, homeHost: Boolean, drawerOpen: Boolean): LauncherNavigation = when {
    homeIntent && homeHost -> LauncherNavigation.ResetHome
    drawerOpen -> LauncherNavigation.CloseDrawer
    homeHost -> LauncherNavigation.StayHome
    else -> LauncherNavigation.DefaultBack
}
