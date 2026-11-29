package com.kyamoun.badboud.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val CONTROL_TUNNELS = "com.wireguard.android.permission.CONTROL_TUNNELS"

suspend fun needsTunnelPermission(context: Context): Boolean = withContext(Dispatchers.IO) {
    val info = try {
        context.packageManager.getPermissionInfo(CONTROL_TUNNELS, 0)
    } catch (_: PackageManager.NameNotFoundException) {
        return@withContext false
    }
    val level = if (Build.VERSION.SDK_INT >= 28) info.protection else
        info.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE
    info.packageName == "com.wireguard.android" && level == PermissionInfo.PROTECTION_DANGEROUS &&
        context.checkSelfPermission(CONTROL_TUNNELS) != PackageManager.PERMISSION_GRANTED
}
