package com.kyamoun.escale.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.kyamoun.escale.domain.LinkNetwork
import com.kyamoun.escale.domain.LinkRoute

/** Android has confirmed internet access on the active network, so no captive portal answers for it. */
fun currentNetworkValidated(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    return manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
}

/** Route visible to this UID. A split tunnel's policy for an individual remote IP is private. */
fun currentRoute(context: Context): LinkRoute {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val caps = manager.getNetworkCapabilities(manager.activeNetwork)
    return LinkRoute(caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true, when {
        caps == null -> LinkNetwork.None
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> LinkNetwork.Wifi
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> LinkNetwork.Cellular
        else -> LinkNetwork.Other
    })
}
