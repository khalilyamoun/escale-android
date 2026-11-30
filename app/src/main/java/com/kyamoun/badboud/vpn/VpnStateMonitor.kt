package com.kyamoun.badboud.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.kyamoun.badboud.domain.UNKNOWN_VPN_HANDLE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NetworkState(
    val hasNetwork: Boolean = false,
    val internetValidated: Boolean = false,
    val vpnActive: Boolean = false,
    val vpnHandle: Long? = null,
    val vpnOwnerUid: Int? = null,
)

/** Track the default route and VPNs visible to this app, including split tunnels. */
class VpnStateMonitor(context: Context, scope: CoroutineScope, previousHandle: Long? = null) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val callbackLock = Any()
    private var sawDefaultCallback = false
    private var defaultNetwork = connectivity.activeNetwork
    private var defaultCaps = connectivity.getNetworkCapabilities(defaultNetwork)
    // A restored alarm can check its last observed split VPN before callback delivery begins.
    private val previousNetwork = if (Build.VERSION.SDK_INT >= 28 && previousHandle != null) {
        try { Network.fromNetworkHandle(previousHandle) } catch (_: IllegalArgumentException) { null }
    } else null
    @Volatile var awaitingLegacyVpn = Build.VERSION.SDK_INT < 28 && previousHandle != null
        private set
    private val vpnNetworks = mutableSetOf<Network>().apply {
        previousNetwork?.takeIf(::isVpn)?.let(::add)
    }
    private val mutable = MutableStateFlow(snapshot())
    val state: StateFlow<NetworkState> = mutable

    private val defaultCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = synchronized(callbackLock) {
            sawDefaultCallback = true
            defaultNetwork = network
            defaultCaps = capabilities
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) awaitingLegacyVpn = false
            mutable.value = snapshot()
        }

        override fun onLost(network: Network) = synchronized(callbackLock) {
            sawDefaultCallback = true
            if (network == defaultNetwork) {
                defaultNetwork = null
                defaultCaps = null
                mutable.value = snapshot()
            }
        }
    }

    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = synchronized(callbackLock) {
            vpnNetworks.add(network)
            awaitingLegacyVpn = false
            mutable.value = snapshot()
        }

        override fun onLost(network: Network) = synchronized(callbackLock) {
            vpnNetworks.remove(network)
            mutable.value = snapshot()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = synchronized(callbackLock) {
            mutable.value = snapshot()
        }
    }

    init {
        // Both callbacks run serially on ConnectivityManager's callback thread. The default
        // request implicitly excludes VPNs; removing the defaults also works on API 26–29.
        connectivity.registerDefaultNetworkCallback(defaultCallback)
        connectivity.registerNetworkCallback(vpnTransportRequest(), vpnCallback)
        // Catch a default route lost between the constructor snapshot and callback registration.
        synchronized(callbackLock) {
            if (!sawDefaultCallback) {
                defaultNetwork = connectivity.activeNetwork
                defaultCaps = connectivity.getNetworkCapabilities(defaultNetwork)
            }
            if (previousNetwork != null && !isVpn(previousNetwork)) vpnNetworks.remove(previousNetwork)
            mutable.value = snapshot()
        }
        scope.coroutineContext[Job]?.invokeOnCompletion {
            connectivity.unregisterNetworkCallback(defaultCallback)
            connectivity.unregisterNetworkCallback(vpnCallback)
        }
    }

    /** A system-filled PendingIntent may arrive before the process callback on a cold start. */
    fun observeAvailable(network: Network) = synchronized(callbackLock) {
        if (isVpn(network)) {
            vpnNetworks.add(network)
            awaitingLegacyVpn = false
            mutable.value = snapshot()
        }
    }

    /** A command may precede the first callback for an existing split VPN. Sample once at dispatch. */
    @Suppress("DEPRECATION")
    fun handleBeforeCommand(): Long? = synchronized(callbackLock) {
        mutable.value.vpnHandle ?: try {
            connectivity.allNetworks.firstOrNull(::isVpn)?.networkHandle
                ?: UNKNOWN_VPN_HANDLE.takeIf { awaitingLegacyVpn }
        } catch (_: SecurityException) {
            UNKNOWN_VPN_HANDLE
        }
    }

    private fun isVpn(network: Network) =
        connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

    /** Alarm delivery can beat the first callback, or follow a loss still queued on its thread. */
    @Suppress("DEPRECATION")
    fun currentVpnState(): NetworkState = synchronized(callbackLock) {
        val route = connectivity.activeNetwork
        val caps = connectivity.getNetworkCapabilities(route)
        val vpn = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) route
            else vpnNetworks.firstOrNull(::isVpn) ?: connectivity.allNetworks.firstOrNull(::isVpn)
        networkState(route, caps, vpn)
    }

    private fun snapshot(): NetworkState {
        val vpn = if (defaultCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
            defaultNetwork else vpnNetworks.firstOrNull()
        return networkState(defaultNetwork, defaultCaps, vpn)
    }

    private fun networkState(route: Network?, caps: NetworkCapabilities?, vpn: Network?): NetworkState {
        val owner = if (Build.VERSION.SDK_INT >= 30 && vpn != null) {
            connectivity.getNetworkCapabilities(vpn)?.ownerUid?.takeIf { it >= 0 }
        } else null
        return NetworkState(route != null || vpn != null,
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            vpnActive = vpn != null, vpnHandle = vpn?.networkHandle, vpnOwnerUid = owner)
    }
}

internal fun vpnTransportRequest(): NetworkRequest = NetworkRequest.Builder()
    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    .removeCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED)
    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
    .build()
