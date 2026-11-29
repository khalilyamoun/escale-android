package com.kyamoun.badboud.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.kyamoun.badboud.domain.LinkNetwork
import com.kyamoun.badboud.domain.LinkRoute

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
