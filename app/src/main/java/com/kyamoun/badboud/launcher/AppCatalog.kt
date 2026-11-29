package com.kyamoun.badboud.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.domain.DrawerApp
import com.kyamoun.badboud.domain.PinnedApp
import com.kyamoun.badboud.domain.searchApps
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

    val apps: StateFlow<List<DrawerApp>> = changes.conflate().map {
        val currentRevision = generation.incrementAndGet()
        val next = mutableMapOf<String, LauncherActivityInfo>()
        val rows = mutableListOf<DrawerApp>()
        val profiles = runCatching { launcher.profiles }.getOrDefault(emptyList())
        for (profile in profiles) {
            if (profile != Process.myUserHandle()) {
                val available = runCatching { !users.isQuietModeEnabled(profile) && users.isUserUnlocked(profile) }
                // On devices that restrict this cross-user query, let LauncherApps enforce access.
                if (available.getOrDefault(true) == false) continue
            }
            val serial = runCatching { users.getSerialNumberForUser(profile) }.getOrDefault(-1L)
            if (serial < 0) continue
            // Quiet, removed and private profiles can stop being accessible between callbacks.
            val listed = runCatching { launcher.getActivityList(null, profile) }.getOrDefault(emptyList())
            for (info in listed) {
                val component = info.componentName
                val pin = PinnedApp(component.packageName, component.className, serial)
                if (pin.id in next) continue
                val label = runCatching { info.label.toString() }.getOrDefault(component.packageName)
                rows += DrawerApp(pin, label, profile != Process.myUserHandle(), currentRevision)
                next[pin.id] = info
            }
        }
        activities = next
        icons.evictAll()
        searchApps(rows, "")
    }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

    suspend fun icon(app: DrawerApp, density: Int, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${app.id}:${app.iconRevision}:$density:$sizePx"
        icons.get(key)?.let { return@withContext it }
        val info = activities[app.id] ?: return@withContext null
        val bitmap = runCatching {
            info.getBadgedIcon(density).toBitmap(sizePx.coerceIn(1, 256), sizePx.coerceIn(1, 256))
        }.getOrNull()
        if (bitmap != null) icons.put(key, bitmap)
        bitmap
    }

    suspend fun details(app: DrawerApp): InstalledAppDetails? = withContext(Dispatchers.IO) {
        val info = activities[app.id] ?: return@withContext null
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
        val info = activities[app.id] ?: return false
        return runCatching { action(info.componentName, info.user) }.isSuccess
    }
}

fun openDrawerApp(services: AppServices, app: DrawerApp): Boolean =
    services.launcherApps.open(app).also { opened -> if (opened) services.recordAppOpen(app.id) }
