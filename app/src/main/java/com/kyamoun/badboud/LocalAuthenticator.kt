package com.kyamoun.badboud

import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import com.kyamoun.badboud.domain.AppLock
import com.kyamoun.badboud.domain.requiresUnlock

/** All app windows share the unlock decision. A prompt and its result belong to just one host. */
internal object ProcessAuthentication {
    var authenticated by mutableStateOf(false)
        private set
    private var started = 0
    private var backgroundAt: Long? = null

    fun onStart(lock: AppLock?) {
        started++
        if (lock != null) loaded(lock)
    }

    fun loaded(lock: AppLock) {
        if (started == 0) return
        if (requiresUnlock(lock, authenticated, backgroundAt, SystemClock.elapsedRealtime())) authenticated = false
        backgroundAt = null
    }

    fun onStop(lock: AppLock?, changingConfigurations: Boolean) {
        started--
        if (started == 0 && !changingConfigurations) {
            backgroundAt = SystemClock.elapsedRealtime()
            if (lock?.enabled == true && lock.afterMinutes == 0) authenticated = false
        }
    }

    fun verified() {
        authenticated = true
        if (started > 0) backgroundAt = null
    }
}

class LockSession : ViewModel() {
    var prompt: Purpose? = null
    var confirmingCredential = false
    enum class Purpose { Unlock, Enable, Restore }
}

internal class LocalAuthenticator(
    private val activity: FragmentActivity,
    private val session: LockSession,
    private val onEnrolled: () -> Unit,
) {
    private var onVerified: (() -> Unit)? = null
    private val credential = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (session.confirmingCredential) {
            session.confirmingCredential = false
            if (it.resultCode == Activity.RESULT_OK) success() else reset()
        }
    }
    private val prompt: BiometricPrompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (!session.confirmingCredential) success()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (session.prompt == null || session.confirmingCredential) return
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED || errorCode == BiometricPrompt.ERROR_CANCELED
                if (!cancelled && deviceCredential()) return
                reset()
                if (!cancelled) Toast.makeText(activity, errString, Toast.LENGTH_SHORT).show()
            }

            override fun onAuthenticationFailed() {
                // A rejected biometric can be followed immediately by a PIN, password or pattern.
                if (session.prompt != null && !session.confirmingCredential) deviceCredential()
            }
        })

    private fun success() {
        val purpose = session.prompt ?: return
        val verified = onVerified
        reset()
        ProcessAuthentication.verified()
        when (purpose) {
            LockSession.Purpose.Enable -> onEnrolled()
            LockSession.Purpose.Restore -> verified?.invoke()
            LockSession.Purpose.Unlock -> Unit
        }
    }

    private fun reset() {
        session.prompt = null
        session.confirmingCredential = false
        onVerified = null
    }

    fun cancel() {
        reset()
        prompt.cancelAuthentication()
    }

    private fun deviceCredential(): Boolean {
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        // This system-owned credential activity also works if the biometric hardware is locked out.
        @Suppress("DEPRECATION")
        val confirm = keyguard.createConfirmDeviceCredentialIntent(activity.getString(R.string.lock_prompt_title), null)
            ?: return false
        session.confirmingCredential = true
        return try {
            prompt.cancelAuthentication()
            credential.launch(confirm)
            true
        } catch (_: RuntimeException) {
            session.confirmingCredential = false
            false
        }
    }

    fun authenticate(purpose: LockSession.Purpose, verified: (() -> Unit)? = null) {
        if (session.prompt != null) return
        val builder = BiometricPrompt.PromptInfo.Builder().setTitle(
            activity.getString(if (purpose == LockSession.Purpose.Enable) R.string.enable_lock_title else R.string.lock_prompt_title)
        )
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        } else {
            // Non-crypto 1.1.0 prompts default to BIOMETRIC_WEAK; its legacy flag adds the credential.
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        session.prompt = purpose
        onVerified = verified
        try {
            prompt.authenticate(builder.build())
        } catch (_: RuntimeException) {
            if (!deviceCredential()) {
                reset()
                Toast.makeText(activity, R.string.local_auth_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
