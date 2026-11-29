package com.kyamoun.badboud

import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel

class LockSession : ViewModel() {
    var prompt: Purpose? = null
    var confirmingCredential = false
    var dismissing = false
    enum class Purpose { Unlock, Enable, Restore }

    override fun onCleared() {
        ProcessAuthentication.finish(this, cancelled = true)
    }
}

internal class LocalAuthenticator(
    private val activity: FragmentActivity,
    private val session: LockSession,
    private val onEnrolled: () -> Unit,
) {
    private var onVerified: (() -> Unit)? = null
    private val credential = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (session.confirmingCredential) finish(success = it.resultCode == Activity.RESULT_OK, cancelled = it.resultCode != Activity.RESULT_OK)
    }
    private val prompt: BiometricPrompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (!session.confirmingCredential) finish(success = true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (session.prompt == null || session.confirmingCredential) return
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_CANCELED || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                if (session.dismissing || cancelled) {
                    finish(cancelled = true)
                } else if (!deviceCredential()) {
                    val lockedOut = errorCode == BiometricPrompt.ERROR_LOCKOUT || errorCode == BiometricPrompt.ERROR_LOCKOUT_PERMANENT
                    finish(error = if (lockedOut) R.string.biometric_locked_out else R.string.local_auth_unavailable)
                }
            }

            override fun onAuthenticationFailed() {
                // A mismatched scan is nonterminal. Offer the device credential on a secured phone.
                if (session.prompt != null && !session.dismissing && !session.confirmingCredential) deviceCredential()
            }
        })

    private fun finish(success: Boolean = false, cancelled: Boolean = false, error: Int? = null) {
        val purpose = session.prompt ?: return
        val verified = onVerified
        // A backup belongs to the preview that requested it. Rotation can replace that preview.
        val retryRestore = success && !session.dismissing && purpose == LockSession.Purpose.Restore && verified == null
        val accepted = success && !session.dismissing && !retryRestore
        ProcessAuthentication.finish(session, accepted, cancelled || session.dismissing, error)
        session.prompt = null
        session.confirmingCredential = false
        session.dismissing = false
        onVerified = null
        if (accepted) when (purpose) {
            LockSession.Purpose.Enable -> onEnrolled()
            LockSession.Purpose.Restore -> verified?.invoke()
            LockSession.Purpose.Unlock -> Unit
        } else if (retryRestore) {
            Toast.makeText(activity, R.string.auth_retry_restore, Toast.LENGTH_SHORT).show()
        } else if (error != null && purpose != LockSession.Purpose.Unlock) {
            Toast.makeText(activity, error, Toast.LENGTH_SHORT).show()
        }
    }

    fun cancel() {
        if (session.prompt == null || session.dismissing) return
        session.dismissing = true
        prompt.cancelAuthentication()
    }

    private fun deviceCredential(): Boolean {
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        if (!keyguard.isDeviceSecure) return false
        return try {
            // Biometric 1.1's fallback also supports the API 26–29 system credential UI.
            @Suppress("DEPRECATION")
            val confirm = keyguard.createConfirmDeviceCredentialIntent(activity.getString(R.string.lock_prompt_title), null)
                ?: return false
            session.confirmingCredential = true
            prompt.cancelAuthentication()
            credential.launch(confirm)
            true
        } catch (_: RuntimeException) {
            session.confirmingCredential = false
            false
        }
    }

    fun authenticate(purpose: LockSession.Purpose, verified: (() -> Unit)? = null) {
        if (session.prompt != null || !ProcessAuthentication.begin(session, purpose)) return
        session.prompt = purpose
        onVerified = verified
        try {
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
            prompt.authenticate(builder.build())
        } catch (_: RuntimeException) {
            if (!deviceCredential()) finish(error = R.string.local_auth_unavailable)
        }
    }
}
