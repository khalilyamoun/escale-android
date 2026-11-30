package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.FormDialog
import com.kyamoun.badboud.ui.theme.TextAction

@Composable
fun probeErrorText(error: ProbeError?): String = stringResource(when(error) {
    ProbeError.Dns -> R.string.q_dns
    ProbeError.Refused -> R.string.q_refused
    ProbeError.Tls -> R.string.q_tls
    ProbeError.CertificateUntrusted -> R.string.q_certificate_untrusted
    ProbeError.CertificateChanged -> R.string.q_certificate_changed
    ProbeError.CertificateValidity -> R.string.q_certificate_dates
    ProbeError.HostnameMismatch -> R.string.q_certificate_hostname
    ProbeError.Timeout -> R.string.q_timeout
    ProbeError.Route -> R.string.q_route_error
    ProbeError.Io, null -> R.string.q_io
})

@Composable
fun ProbeCertificateControl(service: Service, last: Probe?, onChange: (ProbeCertificate?) -> Unit) {
    val pin = service.probeCertificate
    val candidate = last?.certificateCandidate?.takeIf { it.matches(service.url) }
    val error = last?.error
    var pendingOrigin by rememberSaveable(service.id,service.url) { mutableStateOf<String?>(null) }
    var pendingHash by rememberSaveable(service.id,service.url) { mutableStateOf<String?>(null) }
    val canTrust = candidate != null && candidate != pin &&
        (error == null || error == ProbeError.CertificateUntrusted || error == ProbeError.CertificateChanged) &&
        (pin == null || candidate.origin == pin.origin)
    if (canTrust) {
        TextAction(onClick = {
            pendingOrigin = candidate.origin
            pendingHash = candidate.sha256
        }) { Text(stringResource(if (pin == null) R.string.q_trust_leaf else R.string.q_replace_leaf)) }
    }
    if (pin != null) TextAction(onClick = { onChange(null) }) {
        Text(stringResource(R.string.q_forget_leaf), color = MaterialTheme.colorScheme.error)
    }
    val origin = pendingOrigin ?: return
    val hash = pendingHash ?: return
    val offered = ProbeCertificate(origin,hash,probeOrigin(service.url) ?: return)
    fun close() { pendingHash = null; pendingOrigin = null }
    FormDialog(onDismissRequest = ::close,
        title = { Text(stringResource(R.string.q_trust_leaf_question)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SelectionContainer {
                Text(origin, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
            }
            if (pin != null) {
                Fingerprint(stringResource(R.string.q_previous_fingerprint), pin.sha256)
            }
            Fingerprint(stringResource(R.string.q_new_fingerprint), hash)
            Text(stringResource(R.string.q_pin_scope),style = MaterialTheme.typography.bodyMedium)
        } }, confirmButton = {
            TextAction(enabled = offered == candidate && canTrust, onClick = { close(); onChange(offered) }) {
                Text(stringResource(R.string.q_trust_leaf))
            }
        }, dismissButton = { TextAction(onClick = ::close) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun Fingerprint(label: String, hash: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer {
            Text(hash.chunked(2).joinToString(":"), style = MaterialTheme.typography.bodySmall.copy(
                textDirection = TextDirection.Ltr))
        }
    }
}
