package com.kyamoun.badboud

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kyamoun.badboud.ui.BadboudRoot

class MainActivity : ComponentActivity() {
    private var sharedUrl by mutableStateOf<String?>(null)
    private var openAutomation by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)
        setContent {
            BadboudRoot(
                services = appServices,
                sharedUrl = sharedUrl,
                initialVpnScreen = openAutomation,
                onShareConsumed = {
                    sharedUrl = null
                    intent?.removeExtra(Intent.EXTRA_TEXT)
                    if (intent?.action == Intent.ACTION_SEND) intent?.action = Intent.ACTION_MAIN
                },
                onAutomationConsumed = {
                    openAutomation = false
                    intent?.removeExtra("open_automation")
                    if (intent?.action == "android.service.quicksettings.action.QS_TILE_PREFERENCES") {
                        intent?.action = Intent.ACTION_MAIN
                    }
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        openAutomation = intent?.getBooleanExtra("open_automation", false) == true ||
            intent?.action == "android.service.quicksettings.action.QS_TILE_PREFERENCES"
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            sharedUrl = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE).find(text)?.value
                ?.trimEnd('.', ',', ')', ']', '}')
        }
    }
}
