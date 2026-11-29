package com.kyamoun.badboud

import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import com.kyamoun.badboud.domain.AppLock
import com.kyamoun.badboud.domain.requiresUnlock

// Retained through rotation and the legacy system credential activity, never saved to disk.
class LockSession : ViewModel() {
    var authenticated by mutableStateOf(false)
    var backgroundAt: Long? = null
    var prompt: Purpose? = null
    enum class Purpose { Unlock, Enable }

    fun resume(lock: AppLock) {
        if (requiresUnlock(lock, authenticated, backgroundAt, SystemClock.elapsedRealtime())) {
            authenticated = false
        }
        backgroundAt = null
    }
}

internal class LocalAuthenticator(
    private val activity: FragmentActivity,
    private val session: LockSession,
    onEnrolled: () -> Unit,
) {
    private val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val purpose = session.prompt ?: return
                session.prompt = null
                if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    session.backgroundAt = null
                }
                session.authenticated = true
                if (purpose == LockSession.Purpose.Enable) onEnrolled()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                session.prompt = null
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_CANCELED) {
                    Toast.makeText(activity, errString, Toast.LENGTH_SHORT).show()
                }
            }
        })

    fun authenticate(purpose: LockSession.Purpose) {
        if (session.prompt != null) return
        val builder = BiometricPrompt.PromptInfo.Builder().setTitle(
            activity.getString(if (purpose == LockSession.Purpose.Enable) R.string.enable_lock_title else R.string.lock_prompt_title)
        )
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        } else {
            // 1.1.0 defaults to BIOMETRIC_WEAK for non-crypto prompts. An explicit
            // authenticator mask would override the legacy credential fallback.
            @Suppress("DEPRECATION")
            builder.setDeviceCredentialAllowed(true)
        }
        session.prompt = purpose
        prompt.authenticate(builder.build())
    }
}
