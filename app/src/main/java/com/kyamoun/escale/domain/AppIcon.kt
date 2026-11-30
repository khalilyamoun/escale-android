package com.kyamoun.escale.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AppIcon(val alias: String) {
    @SerialName("doorway") Doorway("LauncherDoorway"),
    @SerialName("mooring") Mooring("LauncherMooring"),
    @SerialName("waypoint") Waypoint("LauncherWaypoint"),
    @SerialName("landing") Landing("LauncherLanding"),
    @SerialName("pixel") Pixel("LauncherPixel");

    /** Enable the destination first so older Android versions always have a launchable entry. */
    fun changesFrom(enabled: Set<AppIcon>): List<Pair<AppIcon, Boolean>> = buildList {
        if (this@AppIcon !in enabled) add(this@AppIcon to true)
        enabled.filter { it != this@AppIcon }.forEach { add(it to false) }
    }
}

/** The restore preview must explicitly opt in to replacing this device's launcher icon. */
internal fun Config.forRestore(current: Config, useBackupIcon: Boolean): Config =
    if (useBackupIcon) this else copy(appearance = appearance.copy(appIcon = current.appearance.appIcon))
