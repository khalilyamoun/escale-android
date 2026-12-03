package com.kyamoun.escale.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.domain.AppInventory
import com.kyamoun.escale.domain.AppStatus
import com.kyamoun.escale.domain.DrawerApp
import com.kyamoun.escale.domain.PinnedApp
import com.kyamoun.escale.domain.Service
import com.kyamoun.escale.domain.searchApps
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class InstalledAppDetails(val version: String?, val installed: Long?, val updated: Long?, val apkBytes: Long?)

class AppCatalog(private val context: Context, scope: CoroutineScope) {
    private val launcher = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val generation = AtomicLong()
    private val icons = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    @Volatile private var activities = emptyMap<String, LauncherActivityInfo>()

    private val changes = callbackFlow<Unit> {
        fun refresh() { trySend(Unit) }
        val packages = object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
            override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh()
            override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
            override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) = refresh()
            override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) = refresh()
        }
        val profiles = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            if (Build.VERSION.SDK_INT >= 31) {
                addAction(Intent.ACTION_PROFILE_ACCESSIBLE)
                addAction(Intent.ACTION_PROFILE_INACCESSIBLE)
            }
            if (Build.VERSION.SDK_INT >= 35) {
                addAction(Intent.ACTION_PROFILE_ADDED)
                addAction(Intent.ACTION_PROFILE_REMOVED)
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            }
        }
        // The callbacks are delivered on the main looper; package queries and icon decoding run on IO.
        val registered = runCatching {
            launcher.registerCallback(packages, android.os.Handler(android.os.Looper.getMainLooper()))
        }.isSuccess
        val receiverRegistered = runCatching {
            ContextCompat.registerReceiver(context, profiles, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        refresh()
        awaitClose {
            if (registered) launcher.unregisterCallback(packages)
            if (receiverRegistered) context.unregisterReceiver(profiles)
        }
    }

    val inventory: StateFlow<AppInventory> = changes.conflate().map {
        val currentRevision = generation.incrementAndGet()
        val next = mutableMapOf<String, LauncherActivityInfo>()
        val rows = mutableListOf<DrawerApp>()
        val profiles = runCatching { launcher.profiles }.getOrDefault(emptyList())
        val paused = mutableSetOf<Long>()
        val userProfiles = runCatching { users.userProfiles }.getOrDefault(emptyList())
        for (profile in (profiles + userProfiles).distinct()) {
            val serial = serialFor(profile) ?: continue
            if (isPaused(profile)) {
                paused += serial
                continue
            }
            if (profile !in profiles) continue
            if (profile != Process.myUserHandle() && !runCatching { users.isUserUnlocked(profile) }.getOrDefault(true)) continue
            for (info in launcherEntries(null, profile)) {
                val app = drawerApp(info, serial, currentRevision)
                if (next.put(app.id, info) == null) rows += app
            }
        }
        activities = next
        icons.evictAll()
        AppInventory(searchApps(rows, ""), serialFor(Process.myUserHandle()), paused, loaded = true)
    }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), AppInventory())

    val apps: StateFlow<List<DrawerApp>> = inventory.map { it.apps }
        .stateIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), emptyList())

    private fun serialFor(user: UserHandle): Long? =
        runCatching { users.getSerialNumberForUser(user) }.getOrNull()?.takeIf { it >= 0L }

    private fun profileFor(serial: Long?): UserHandle? = if (serial == null) Process.myUserHandle()
        else runCatching { users.getUserForSerialNumber(serial) }.getOrNull()

    private fun isPaused(user: UserHandle) = user != Process.myUserHandle() &&
        runCatching { users.isQuietModeEnabled(user) }.getOrDefault(false)

    private fun launcherEntries(packageName: String?, profile: UserHandle): List<LauncherActivityInfo> =
        runCatching { launcher.getActivityList(packageName, profile) }.getOrDefault(emptyList()).filter {
            // Android 10+ can synthesize this Settings shortcut for apps with no launcher activity.
            it.componentName.className != "android.app.AppDetailsActivity" && it.applicationInfo.enabled
        }

    private fun drawerApp(info: LauncherActivityInfo, serial: Long, revision: Long): DrawerApp {
        val component = info.componentName
        val pin = PinnedApp(component.packageName, component.className, serial)
        val label = runCatching { info.label.toString() }.getOrDefault(component.packageName)
        return DrawerApp(pin, label, info.user != Process.myUserHandle(), revision)
    }

    /** Check again at selection/launch time, even if an inventory refresh hasn't arrived yet. */
    suspend fun resolveService(service: Service): Pair<AppStatus, DrawerApp?> = withContext(Dispatchers.IO) {
        val packageName = service.appPackage ?: return@withContext AppStatus.NotInstalled to null
        val profile = profileFor(service.appUserSerial) ?: return@withContext AppStatus.NotInstalled to null
        if (isPaused(profile)) return@withContext AppStatus.WorkPaused to null
        val serial = serialFor(profile) ?: return@withContext AppStatus.NotInstalled to null
        val rows = launcherEntries(packageName, profile).map { drawerApp(it, serial, generation.get()) }
        val app = searchApps(rows, "").firstOrNull()
        if (app == null) AppStatus.NotInstalled to null else AppStatus.Available to app
    }

    suspend fun icon(app: DrawerApp, density: Int, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${app.id}:${app.iconRevision}:$density:$sizePx"
        icons.get(key)?.let { return@withContext it }
        val info = entryFor(app) ?: return@withContext null
        val bitmap = runCatching {
            info.getBadgedIcon(density).toBitmap(sizePx.coerceIn(1, 256), sizePx.coerceIn(1, 256))
        }.getOrNull()
        if (bitmap != null) icons.put(key, bitmap)
        bitmap
    }

    /**
     * The app's own icon for a pinned shortcut. An adaptive icon goes in full bleed, so the launcher
     * masks it to the same shape as the app's real icon.
     */
    suspend fun shortcutIcon(app: DrawerApp): IconCompat? = withContext(Dispatchers.IO) {
        val info = entryFor(app) ?: return@withContext null
        val metrics = context.resources.displayMetrics
        runCatching {
            val icon = if (app.otherProfile) null else info.getIcon(metrics.densityDpi)
            if (icon is AdaptiveIconDrawable) {
                val size = (108 * metrics.density).roundToInt().coerceIn(108, 432)
                val bitmap = createBitmap(size, size)
                val canvas = Canvas(bitmap)
                listOfNotNull(icon.background, icon.foreground).forEach { layer ->
                    layer.setBounds(0, 0, size, size)
                    layer.draw(canvas)
                }
                IconCompat.createWithAdaptiveBitmap(bitmap)
            } else {
                // A work app keeps its profile badge, as it does in the launcher.
                val size = (48 * metrics.density).roundToInt().coerceIn(48, 192)
                IconCompat.createWithBitmap(info.getBadgedIcon(metrics.densityDpi).toBitmap(size, size))
            }
        }.getOrNull()
    }

    /** A cold start (a home screen shortcut) can ask before the inventory has loaded. */
    private fun entryFor(app: DrawerApp): LauncherActivityInfo? = activities[app.id] ?: profileFor(app.pin.profileSerial)
        ?.let { profile -> launcherEntries(app.pin.packageName, profile).find { it.componentName.className == app.pin.className } }

    suspend fun details(app: DrawerApp): InstalledAppDetails? = withContext(Dispatchers.IO) {
        val info = entryFor(app) ?: return@withContext null
        val pm = context.packageManager
        val application = runCatching { info.applicationInfo }.getOrNull() ?: return@withContext null
        // PackageManager is scoped to the calling user. Use the accessible APK for another profile's version.
        val local = if (info.user==Process.myUserHandle())
            runCatching { pm.getPackageInfo(app.pin.packageName,0) }.getOrNull() else null
        val version = local?.versionName ?: runCatching { pm.getPackageArchiveInfo(application.sourceDir,0)?.versionName }.getOrNull()
        val files = (listOfNotNull(application.sourceDir)+application.splitSourceDirs.orEmpty()).distinct().map { java.io.File(it) }
        val bytes = runCatching { files.takeIf { it.isNotEmpty() && it.all { file -> file.isFile && file.canRead() } }
            ?.sumOf { it.length() } }.getOrNull()
        InstalledAppDetails(version,runCatching { info.firstInstallTime }.getOrNull()?.takeIf { it>0 },
            local?.lastUpdateTime?.takeIf { it>0 },bytes)
    }

    fun clearIcons() = icons.evictAll()

    fun requestUnpause(service: Service): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        val profile = profileFor(service.appUserSerial) ?: return false
        if (!isPaused(profile)) return false
        // A false return can mean Android is presenting the credential challenge.
        return runCatching { users.requestQuietModeEnabled(false, profile) }.isSuccess
    }

    fun install(context: Context, service: Service): Boolean {
        val packageName = service.appPackage ?: return false
        val profile = profileFor(service.appUserSerial)
        if (profile != null && isPaused(profile)) return false
        if (profile != null && profile != Process.myUserHandle() && Build.VERSION.SDK_INT >= 35) {
            val market = runCatching { launcher.getAppMarketActivityIntent(packageName, profile) }.getOrNull()
            if (market != null && runCatching { context.startIntentSender(market, null, 0, 0, 0) }.isSuccess) return true
        }
        val encoded = Uri.encode(packageName)
        return listOf("market://details?id=$encoded", "https://play.google.com/store/apps/details?id=$encoded").any { url ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isSuccess
        }
    }

    fun open(app: DrawerApp): Boolean = withEntry(app) { component, user ->
        launcher.startMainActivity(component, user, null, null)
    }

    fun appInfo(app: DrawerApp): Boolean = withEntry(app) { component, user ->
        launcher.startAppDetailsActivity(component, user, null, null)
    }

    fun uninstall(context: Context, app: DrawerApp): Boolean = withEntry(app) { component, user ->
        context.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", component.packageName, null))
            .putExtra(Intent.EXTRA_USER, user).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private inline fun withEntry(app: DrawerApp, action: (ComponentName, UserHandle) -> Unit): Boolean {
        val user = profileFor(app.pin.profileSerial) ?: return false
        return runCatching { action(ComponentName(app.pin.packageName, app.pin.className), user) }.isSuccess
    }
}

fun openDrawerApp(services: AppServices, app: DrawerApp): Boolean =
    services.launcherApps.open(app).also { opened -> if (opened) services.recordAppOpen(app.id) }
