package com.kyamoun.badboud.domain

enum class AppStatus { Loading, Available, NotInstalled, WorkPaused }

fun DrawerApp.serviceDraft(id: String) = Service(
    id = id, name = label, kind = ServiceKind.App, appPackage = pin.packageName,
    appUserSerial = pin.profileSerial.takeIf { otherProfile },
)

data class AppInventory(
    val apps: List<DrawerApp> = emptyList(),
    val personalSerial: Long? = null,
    val pausedSerials: Set<Long> = emptySet(),
    val loaded: Boolean = false,
) {
    // Several launcher activities can belong to one package. Use the first in drawer order
    // everywhere a service's package/profile pair needs to resolve to a component.
    val serviceApps = apps.distinctBy { it.pin.packageName to it.pin.profileSerial }
    private val byProfileAndPackage = serviceApps.associateBy { it.pin.profileSerial to it.pin.packageName }

    fun appFor(service: Service): DrawerApp? {
        val serial = service.appUserSerial ?: personalSerial ?: return null
        val packageName = service.appPackage ?: return null
        return byProfileAndPackage[serial to packageName]
    }

    fun status(service: Service): AppStatus = when {
        !loaded -> AppStatus.Loading
        (service.appUserSerial ?: personalSerial)?.let(pausedSerials::contains) == true -> AppStatus.WorkPaused
        appFor(service) != null -> AppStatus.Available
        else -> AppStatus.NotInstalled
    }
}
