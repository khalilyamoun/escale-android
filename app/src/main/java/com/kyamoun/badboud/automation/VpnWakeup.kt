package com.kyamoun.badboud.automation

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import com.kyamoun.badboud.vpn.vpnTransportRequest

/** The system can wake idle-off when another app connects a VPN after our process exits. */
internal class VpnWakeup(private val context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var enabled: Boolean? = null

    fun setEnabled(wanted: Boolean) {
        if (wanted == enabled) return
        val intent = Intent(context, AutomationReceiver::class.java).setAction(ACTION_AVAILABLE)
        // ConnectivityManager fills EXTRA_NETWORK. Only the private explicit receiver is addressable.
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val flags = if (wanted) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        val pending = PendingIntent.getBroadcast(context, 0, intent, flags or mutable)
        if (wanted && pending != null) {
            connectivity.registerNetworkCallback(vpnTransportRequest(), pending)
        } else if (pending != null) {
            try {
                connectivity.unregisterNetworkCallback(pending)
            } catch (_: IllegalArgumentException) { /* The platform already removed the old registration. */ }
            pending.cancel()
        }
        enabled = wanted
    }

    companion object { const val ACTION_AVAILABLE = "com.kyamoun.badboud.VPN_AVAILABLE" }
}
