package com.kyamoun.badboud.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

data class NetworkState(
    val hasNetwork: Boolean = false,
    val internetValidated: Boolean = false,
    val vpnActive: Boolean = false,
)

/** Watch all VPN transports as well as the default network, including split tunnels. */
class VpnStateMonitor(context: Context, @Suppress("UNUSED_PARAMETER") scope: CoroutineScope) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val mutable = MutableStateFlow(readState())
    val state: StateFlow<NetworkState> = mutable
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
    }
    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
    }

    init {
        connectivity.registerDefaultNetworkCallback(callback)
        connectivity.registerNetworkCallback(
            NetworkRequest.Builder().clearCapabilities()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN).build(), vpnCallback,
        )
        refresh()
    }

    fun refresh() { mutable.value = readState() }

    private fun readState(): NetworkState {
        val active = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val networks = connectivity.allNetworks.mapNotNull(connectivity::getNetworkCapabilities)
        return NetworkState(
            hasNetwork = active != null || networks.any {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            },
            internetValidated = active?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            vpnActive = networks.any { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) },
        )
    }

    suspend fun awaitVpn(on: Boolean, timeoutMs: Long = 10_000): Boolean {
        refresh()
        return withTimeoutOrNull(timeoutMs) { state.first { it.vpnActive == on }; true } ?: false
    }
}
