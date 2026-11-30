package com.kyamoun.escale.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.kyamoun.escale.DashboardActivity
import com.kyamoun.escale.R
import com.kyamoun.escale.data.ConfigStore
import com.kyamoun.escale.domain.AppIcon
import com.kyamoun.escale.domain.recentShareSetups
import com.kyamoun.escale.domain.shareShortcutOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private const val PREFIX = "add-service:"
private const val CATEGORY = "com.kyamoun.escale.ADD_SERVICE"

internal fun sharedSetupId(intent: Intent): String? {
    val shortcut = intent.getStringExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID) ?: return null
    return shortcut.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf { it.isNotBlank() }
}

/** The system delivers its shortcut ID alongside the sender's original ACTION_SEND extras. */
internal class ShareShortcuts(private val context: Context, private val scope: CoroutineScope) {
    private val foreground = MutableStateFlow(0)
    private val preferences = context.getSharedPreferences("share_shortcuts", Context.MODE_PRIVATE)

    fun observe(store: ConfigStore, activeIcon: StateFlow<AppIcon?>) {
        if (Build.VERSION.SDK_INT < 29) return
        scope.launch(Dispatchers.IO) {
            val directory = combine(store.config, store.recoveryRequired) { config, recovering ->
                if (recovering) null else config.activeSetupId to config.setups.map { it.id to it.name }
            }.distinctUntilChanged()
            combine(directory, activeIcon, foreground) { value, icon, _ -> value to icon }.collect { (value, icon) ->
                if (value != null && icon != null) {
                    try {
                        publish(value.first, value.second, icon.component(context))
                    } catch (failure: RuntimeException) {
                        Log.w("Escale", "Could not update sharing shortcuts", failure)
                    }
                }
            }
        }
    }

    // Android resets background shortcut throttling on foreground entry.
    fun onForeground() { foreground.update { it + 1 } }

    fun reportUsed(setupId: String) {
        if (Build.VERSION.SDK_INT >= 29) scope.launch(Dispatchers.IO) {
            try {
                ShortcutManagerCompat.reportShortcutUsed(context, PREFIX + setupId)
            } catch (failure: RuntimeException) {
                Log.w("Escale", "Could not report sharing shortcut use", failure)
            }
        }
    }

    private fun publish(active: String, setups: List<Pair<String, String>>, owner: ComponentName) {
        val names = setups.toMap()
        val ids = names.keys.toList()
        val previous = try {
            Json.decodeFromString<List<String>>(preferences.getString("visits", null) ?: "[]")
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
        val recent = recentShareSetups(active, ids, previous)
        if (recent != previous) preferences.edit().putString("visits", Json.encodeToString(recent)).apply()

        val flags = ShortcutManagerCompat.FLAG_MATCH_MANIFEST or ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or
            ShortcutManagerCompat.FLAG_MATCH_PINNED or ShortcutManagerCompat.FLAG_MATCH_CACHED
        val existing = ShortcutManagerCompat.getShortcuts(context, flags).distinctBy { it.id }
        val otherSlots = existing.count { !it.id.startsWith(PREFIX) && it.activity == owner &&
            (it.isDynamic || it.isDeclaredInManifest) }
        val capacity = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context) - otherSlots
        val targets = shareShortcutOrder(ids, recent, capacity)
        val own = existing.filter { it.id.startsWith(PREFIX) }
        val retired = own.filter { (it.isDynamic || it.isCached) && it.id.removePrefix(PREFIX) !in targets }
        if (retired.isNotEmpty()) ShortcutManagerCompat.removeLongLivedShortcuts(context, retired.map { it.id })
        val deleted = own.filter { it.isPinned && it.isEnabled && it.id.removePrefix(PREFIX) !in names }
        if (deleted.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(context, deleted.map { it.id }, null)
        val restored = own.filter { it.isPinned && !it.isEnabled && it.id.removePrefix(PREFIX) in names }
        if (restored.isNotEmpty()) ShortcutManagerCompat.enableShortcuts(context, restored)

        val desired = targets.mapIndexed { rank, setupId ->
            shortcut(setupId, names.getValue(setupId), rank, owner)
        }
        if (desired.any { target -> own.none { it.isDynamic && it.isEnabled && it.activity == owner && it.id == target.id &&
                it.shortLabel.toString() == target.shortLabel.toString() && it.rank == target.rank } }) {
            ShortcutManagerCompat.addDynamicShortcuts(context, desired)
        }
        val renamedPins = own.filter { it.isPinned }.mapNotNull { pin ->
            val id = pin.id.removePrefix(PREFIX)
            val name = names[id] ?: return@mapNotNull null
            if (id in targets || (pin.activity == owner &&
                    pin.shortLabel.toString() == context.getString(R.string.share_add_to_setup, name))) {
                null
            } else {
                shortcut(id, name, pin.rank, owner)
            }
        }
        if (renamedPins.isNotEmpty()) ShortcutManagerCompat.updateShortcuts(context, renamedPins)
    }

    private fun shortcut(setupId: String, name: String, rank: Int, owner: ComponentName): ShortcutInfoCompat {
        val shortcutId = PREFIX + setupId
        // Android requires a MAIN/LAUNCHER owner. The actual intent and XML share target stay stable.
        val launch = Intent(context, DashboardActivity::class.java).setAction(Intent.ACTION_SEND)
            .setType("text/plain").putExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID, shortcutId)
        return ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(context.getString(R.string.share_add_to_setup, name))
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(launch).setActivity(owner).setCategories(setOf(CATEGORY))
            .setRank(rank).setLongLived(true).build()
    }
}
