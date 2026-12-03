package com.kyamoun.escale.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.PersistableBundle
import androidx.core.graphics.createBitmap
import java.util.Locale
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.kyamoun.escale.R
import com.kyamoun.escale.ServiceShortcutActivity
import com.kyamoun.escale.data.ConfigStore
import com.kyamoun.escale.domain.AppIcon
import com.kyamoun.escale.domain.AppStatus
import com.kyamoun.escale.domain.Config
import com.kyamoun.escale.domain.Service
import com.kyamoun.escale.domain.ServiceKind
import com.kyamoun.escale.domain.Setup
import com.kyamoun.escale.domain.WebUrl
import com.kyamoun.escale.data.FaviconCache
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a pinned service shortcut points at. Kept in the shortcut so renames and deletions can follow it. */
internal data class ServiceShortcutTarget(val setupId: String, val serviceId: String) {
    val id: String get() = PREFIX + setupId + "/" + serviceId

    /** Renames update the label; a removed service, or one without an app or web address, disables the shortcut. */
    fun serviceIn(config: Config): Service? =
        config.setups.find { it.id == setupId }?.services?.find { it.id == serviceId && it.canBeShortcut() }

    companion object {
        const val PREFIX = "service:"
        const val EXTRA_SETUP_ID = "escale.shortcut.setup"
        const val EXTRA_SERVICE_ID = "escale.shortcut.service"

        fun from(setupId: String?, serviceId: String?): ServiceShortcutTarget? =
            if (setupId.isNullOrBlank() || serviceId.isNullOrBlank()) null else ServiceShortcutTarget(setupId, serviceId)

        fun from(intent: Intent): ServiceShortcutTarget? =
            from(intent.getStringExtra(EXTRA_SETUP_ID), intent.getStringExtra(EXTRA_SERVICE_ID))
    }
}

/** An App service opens its app; a web service needs an address a browser can open. */
internal fun Service.canBeShortcut(): Boolean = when (kind) {
    ServiceKind.App -> true
    ServiceKind.Link -> WebUrl.isValid(url)
}

/** Home screen shortcuts that open a service through Escale, so the VPN is on before the app starts. */
internal class ServiceShortcuts(private val context: Context, private val scope: CoroutineScope,
                                private val catalog: AppCatalog, private val favicons: FaviconCache) {
    fun supported(): Boolean = runCatching { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }.getOrDefault(false)

    /** Shows Android's own Add to home screen prompt. False when the launcher refuses or the app is gone. */
    suspend fun request(setup: Setup, service: Service, owner: ComponentName): Boolean {
        if (!service.canBeShortcut() || !supported()) return false
        val shortcut = build(ServiceShortcutTarget(setup.id, service.id), service, owner) ?: return false
        return withContext(Dispatchers.Main) {
            runCatching { ShortcutManagerCompat.requestPinShortcut(context, shortcut, null) }.getOrDefault(false)
        }
    }

    fun reportUsed(target: ServiceShortcutTarget) {
        scope.launch(Dispatchers.IO) { runCatching { ShortcutManagerCompat.reportShortcutUsed(context, target.id) } }
    }

    /** Follows renames and deletions, and moves pins to the launcher icon the user picked. */
    fun observe(store: ConfigStore, activeIcon: StateFlow<AppIcon?>) {
        scope.launch(Dispatchers.IO) {
            val services = combine(store.config, store.recoveryRequired) { config, recovering ->
                if (recovering) null else config.setups.flatMap { setup ->
                    setup.services.filter { it.canBeShortcut() }.map { "${setup.id}/${it.id}" to it }
                }.toMap() to config
            }.distinctUntilChanged { old, new -> old?.first == new?.first }
            combine(services, activeIcon) { value, icon -> value to icon }.collect { (value, icon) ->
                if (value != null && icon != null) {
                    try {
                        sync(value.second, icon.component(context))
                    } catch (failure: RuntimeException) {
                        Log.w("Escale", "Could not update service shortcuts", failure)
                    }
                }
            }
        }
    }

    private suspend fun sync(config: Config, owner: ComponentName) {
        val pins = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            .filter { it.id.startsWith(ServiceShortcutTarget.PREFIX) }
        if (pins.isEmpty()) return
        val removed = mutableListOf<String>()
        val restored = mutableListOf<ShortcutInfoCompat>()
        val changed = mutableListOf<ShortcutInfoCompat>()
        for (pin in pins) {
            val extras = pin.extras
            val target = ServiceShortcutTarget.from(extras?.getString(ServiceShortcutTarget.EXTRA_SETUP_ID),
                extras?.getString(ServiceShortcutTarget.EXTRA_SERVICE_ID))
            val service = target?.serviceIn(config)
            if (target == null || service == null) {
                if (pin.isEnabled) removed += pin.id
                continue
            }
            if (!pin.isEnabled) restored += pin
            if (pin.shortLabel.toString() != service.name || pin.activity != owner) build(target, service, owner)?.let { changed += it }
        }
        if (removed.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(context, removed,
            context.getString(R.string.shortcut_removed))
        if (restored.isNotEmpty()) ShortcutManagerCompat.enableShortcuts(context, restored)
        if (changed.isNotEmpty()) ShortcutManagerCompat.updateShortcuts(context, changed)
    }

    private suspend fun build(target: ServiceShortcutTarget, service: Service, owner: ComponentName): ShortcutInfoCompat? {
        val icon = when (service.kind) {
            ServiceKind.App -> {
                val (status, app) = catalog.resolveService(service)
                if (status != AppStatus.Available || app == null) return null
                catalog.shortcutIcon(app) ?: return null
            }
            ServiceKind.Link -> IconCompat.createWithAdaptiveBitmap(serviceTile(service, favicons.cached(service),
                (108 * context.resources.displayMetrics.density).toInt().coerceIn(108, 432), round = false))
        }
        val extras = PersistableBundle().apply {
            putString(ServiceShortcutTarget.EXTRA_SETUP_ID, target.setupId)
            putString(ServiceShortcutTarget.EXTRA_SERVICE_ID, target.serviceId)
        }
        // The launcher starts a shortcut with Escale's identity, so the target activity stays private.
        val intent = Intent(context, ServiceShortcutActivity::class.java).setAction(ServiceShortcutActivity.ACTION)
            .putExtra(ServiceShortcutTarget.EXTRA_SETUP_ID, target.setupId)
            .putExtra(ServiceShortcutTarget.EXTRA_SERVICE_ID, target.serviceId)
        return ShortcutInfoCompat.Builder(context, target.id)
            .setShortLabel(service.name).setLongLabel(service.name)
            .setIcon(icon).setIntent(intent).setActivity(owner).setExtras(extras)
            .build()
    }
}

/**
 * A web service's icon, the way Chrome draws a site without its own: the favicon centred on white, or the
 * name's first letter on grey. Full bleed for an adaptive shortcut icon; [round] clips a circle for the
 * starting screen.
 */
internal fun serviceTile(service: Service, favicon: Bitmap?, size: Int, round: Boolean): Bitmap {
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.color = if (favicon != null) Color.WHITE else 0xFF5F6368.toInt()
    if (round) canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint) else canvas.drawColor(paint.color)
    // The adaptive safe zone is the middle 66 of 108; the starting screen's circle is the whole tile.
    val inner = size * (if (round) 0.56f else 0.42f)
    val start = (size - inner) / 2f
    if (favicon != null) {
        canvas.drawBitmap(favicon, null, RectF(start, start, start + inner, start + inner), paint)
    } else {
        val name = service.name.trim()
        val initial = if (name.isEmpty()) "?" else name.substring(0, name.offsetByCodePoints(0, 1)).uppercase(Locale.ROOT)
        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = inner * 0.8f
        val bounds = Rect().also { paint.getTextBounds(initial, 0, initial.length, it) }
        canvas.drawText(initial, size / 2f, size / 2f - bounds.exactCenterY(), paint)
    }
    return bitmap
}
