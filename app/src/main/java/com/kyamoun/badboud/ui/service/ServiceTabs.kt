package com.kyamoun.badboud.ui.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A single application binding serves tabs from both dashboard tasks. Callbacks are on the main thread. */
internal class ServiceTabs(
    private val context: Context,
    private val onTab: (Long, Boolean) -> Unit,
    private val onDisconnected: () -> Unit,
) {
    private var enabled = false
    private var binding: Binding? = null
    private var lastId = 0L

    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) release()
    }

    fun release() { binding?.close() }

    suspend fun newSession(uri: Uri): CustomTabsSession? {
        if (!enabled) return null
        val pkg = withContext(Dispatchers.IO) {
            runCatching {
                // A session pins its browser package. Preserve a native app link or a system chooser.
                val handler = context.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, uri),
                    PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName ?: return@runCatching null
                val service = Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION).setPackage(handler)
                context.packageManager.resolveService(service, 0)?.serviceInfo?.packageName
            }.getOrNull()
        } ?: return null
        if (!enabled) return null
        val bound = binding?.takeIf { it.pkg == pkg } ?: bind(pkg) ?: return null
        // A slow or non-responsive browser still opens through the ordinary Custom Tab intent.
        val client = try {
            withTimeoutOrNull(1_000) { bound.ready.await() }
        } finally {
            if (!bound.ready.isCompleted) bound.close()
        }
        if (client == null || binding !== bound) return null
        val id = ++lastId
        val callback = object : CustomTabsCallback() {
            override fun onNavigationEvent(navigationEvent: Int, extras: Bundle?) {
                if (binding !== bound) return
                when (navigationEvent) {
                    TAB_SHOWN -> onTab(id, true)
                    TAB_HIDDEN -> onTab(id, false)
                }
            }
        }
        return runCatching { client.newSession(callback) }.getOrNull()
    }

    private fun bind(pkg: String): Binding? {
        binding?.close()
        val next = Binding(pkg)
        binding = next
        if (runCatching { CustomTabsClient.bindCustomTabsService(context, pkg, next) }.getOrDefault(false)) return next
        next.close()
        return null
    }

    private inner class Binding(val pkg: String) : CustomTabsServiceConnection() {
        val ready = CompletableDeferred<CustomTabsClient?>()

        override fun onCustomTabsServiceConnected(name: ComponentName, client: CustomTabsClient) {
            ready.complete(client)
        }

        override fun onServiceDisconnected(name: ComponentName) = close()
        override fun onBindingDied(name: ComponentName) = close()
        override fun onNullBinding(name: ComponentName) = close()

        fun close() {
            if (binding !== this) return
            binding = null
            ready.complete(null)
            runCatching { context.unbindService(this) }
            onDisconnected()
        }
    }
}
