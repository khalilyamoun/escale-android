package com.kyamoun.badboud

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.kyamoun.badboud.domain.sharedLink
import com.kyamoun.badboud.ui.BadboudRoot
import com.kyamoun.badboud.ui.LockScreen
import com.kyamoun.badboud.ui.theme.BadboudTheme
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private lateinit var session: LockSession
    private lateinit var authenticator: LocalAuthenticator
    private var services by mutableStateOf<AppServices?>(null)
    private var deviceSecure by mutableStateOf(false)
    private var sharedUrl by mutableStateOf<String?>(null)
    private var openAutomation by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        session = ViewModelProvider(this)[LockSession::class.java]
        authenticator = LocalAuthenticator(this, session) { setLockEnabled(true) }
        consumeIntent(intent)
        lifecycleScope.launch {
            val ready = awaitAppServices()
            session.resume(ready.configStore.config.value.security)
            services = ready
            ready.configStore.config.collect {
                // Recents can capture an unlocked frame before onStop, even with a delayed lock.
                if (it.security.enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        setContent {
            val ready = services ?: return@setContent
            val config by ready.configStore.config.collectAsStateWithLifecycle()
            val screens = rememberSaveableStateHolder()
            BadboudTheme(config.appearance) {
                if (config.security.enabled && !session.authenticated) {
                    LockScreen { authenticator.authenticate(LockSession.Purpose.Unlock) }
                } else screens.SaveableStateProvider("dashboard") {
                    BadboudRoot(
                        services = ready, sharedUrl = sharedUrl, initialVpnScreen = openAutomation,
                        deviceSecure = deviceSecure,
                        onLockChange = { enabled ->
                            if (enabled) authenticator.authenticate(LockSession.Purpose.Enable) else setLockEnabled(false)
                        },
                        onShareConsumed = {
                            sharedUrl = null
                            intent.removeExtra(Intent.EXTRA_TEXT)
                            if (intent.action == Intent.ACTION_SEND) intent.action = Intent.ACTION_MAIN
                        },
                        onAutomationConsumed = {
                            openAutomation = false
                            intent.removeExtra("open_automation")
                            if (intent.action == QS_PREFERENCES) intent.action = Intent.ACTION_MAIN
                        },
                    )
                }
            }
        }
    }

    private fun setLockEnabled(enabled: Boolean) {
        val app = application as BadboudApp
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        app.scope.launch {
            try {
                app.services.await().configStore.update { it.copy(security = it.security.copy(enabled = enabled)) }
            } catch (_: java.io.IOException) {
                Toast.makeText(applicationContext, R.string.save_failed, Toast.LENGTH_SHORT).show()
            } catch (_: IllegalStateException) {
                Toast.makeText(applicationContext, R.string.save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onStart() {
        services?.let { session.resume(it.configStore.config.value.security) }
        super.onStart()
        (application as BadboudApp).setForeground(true)
    }

    override fun onResume() {
        super.onResume()
        deviceSecure = getSystemService(KeyguardManager::class.java).isDeviceSecure
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            session.backgroundAt = SystemClock.elapsedRealtime()
            val lock = services?.configStore?.config?.value?.security
            if (lock?.enabled == true && lock.afterMinutes == 0) session.authenticated = false
        }
        (application as BadboudApp).setForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        openAutomation = intent?.getBooleanExtra("open_automation", false) == true || intent?.action == QS_PREFERENCES
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
            sharedUrl = sharedLink(text)
        }
    }

    private companion object {
        const val QS_PREFERENCES = "android.service.quicksettings.action.QS_TILE_PREFERENCES"
    }
}
