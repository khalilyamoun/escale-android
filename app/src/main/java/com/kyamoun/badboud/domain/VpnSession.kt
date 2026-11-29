package com.kyamoun.badboud.domain

/** Preferences that affect launching services do not identify a VPN session. */
fun VpnConfig.sameTunnelAs(other: VpnConfig): Boolean =
    provider == other.provider && when (provider) {
        VpnProviderId.WireGuard -> tunnelName?.trim() == other.tunnelName?.trim()
        VpnProviderId.OpenVpnAndroid -> tunnelName == other.tunnelName
        VpnProviderId.Other -> customPackage == other.customPackage
        else -> true
    }

internal const val UNKNOWN_VPN_HANDLE = -1L

/** With a pre-existing VPN, a replacement network alone cannot establish its provider. */
internal fun newCommandConnection(
    initialHandle: Long?, currentHandle: Long?, ownerMatches: Boolean?, withinDirectWait: Boolean,
): Boolean = currentHandle != null && initialHandle != UNKNOWN_VPN_HANDLE &&
    currentHandle != initialHandle && (ownerMatches == true ||
        (initialHandle == null && ownerMatches == null && withinDirectWait))
