package com.kyamoun.escale

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.core.content.pm.ShortcutManagerCompat
import com.kyamoun.escale.domain.SharedDraft
import com.kyamoun.escale.domain.parseSharedText

private const val DRAFT_URL = "escale.share.url"
private const val DRAFT_TITLE = "escale.share.title"

internal fun Intent.serviceDraft(): SharedDraft {
    // Only the private host can receive a draft already bounded and parsed by our public entry.
    if (component?.className == WidgetDashboard::class.java.name) {
        getStringExtra(DRAFT_URL)?.let { return SharedDraft(it, getStringExtra(DRAFT_TITLE)) }
    }
    val body = getCharSequenceExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotEmpty() }
        ?: clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
    return parseSharedText(body, getCharSequenceExtra(Intent.EXTRA_SUBJECT), getCharSequenceExtra(Intent.EXTRA_TITLE))
}

/** Stable public launcher and share target. Only selected share fields and the ordinary settings action cross this boundary. */
class DashboardActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source = intent
        val fresh = savedInstanceState == null && source.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        val dashboard = Intent(this, WidgetDashboard::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (fresh && source.action == Intent.ACTION_SEND && source.type?.substringBefore(';')?.trim() == "text/plain") {
            dashboard.action = Intent.ACTION_SEND
            dashboard.type = "text/plain"
            val draft = source.serviceDraft()
            dashboard.putExtra(DRAFT_URL, draft.url)
            dashboard.putExtra(DRAFT_TITLE, draft.title)
            dashboard.putExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID,
                source.getStringExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID))
        } else {
            dashboard.action = Intent.ACTION_MAIN
            dashboard.putExtra("open_automation", source.getBooleanExtra("open_automation", false) ||
                source.action == "android.service.quicksettings.action.QS_TILE_PREFERENCES")
        }
        startActivity(dashboard)
        finish()
    }
}

/** Regular dashboard task, also the private target of existing widget pending intents. */
class WidgetDashboard : MainActivity()
