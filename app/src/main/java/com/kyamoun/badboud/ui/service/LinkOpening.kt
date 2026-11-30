package com.kyamoun.badboud.ui.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import com.kyamoun.badboud.BadboudApp
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.domain.ServiceTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun resolveLink(context: Context, service: Service, target: ServiceTarget): Intent? {
    return when (target) {
        ServiceTarget.Default -> {
            val uri = service.url.toUri()
            (context.applicationContext as BadboudApp).serviceTabs.newSession(uri)?.let { session ->
                CustomTabsIntent.Builder(session).setShowTitle(true).build().intent.setData(uri)
            }
        }
        ServiceTarget.Browser -> withContext(Dispatchers.IO) {
            runCatching { browserIntent(context, service.url) }.getOrNull()
        }
        ServiceTarget.AndroidApp -> null
    }
}

internal fun openLink(context: Context, url: String, target: ServiceTarget, intent: Intent?): Boolean {
    if (intent != null && runCatching { context.startActivity(intent) }.isSuccess) return true
    if (target != ServiceTarget.Default) return false
    val uri = url.toUri()
    return runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri) }
        .recoverCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }.isSuccess
}

/** Resolve generic web handlers first, so a verified app link cannot capture an explicit browser action. */
private fun browserIntent(context: Context, url: String): Intent? {
    val probe = Intent(Intent.ACTION_VIEW, "https://browser.invalid/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val pm = context.packageManager
    val packages = pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
        .map { it.activityInfo.packageName }.distinct()
    val preferred = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    val view = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    if (preferred in packages) return view.setPackage(preferred)
    val choices = packages.map { Intent(view).setPackage(it) }
    val first = choices.firstOrNull() ?: return null
    if (choices.size == 1) return first
    return Intent.createChooser(first, null).putExtra(Intent.EXTRA_INITIAL_INTENTS, choices.drop(1).toTypedArray())
}
