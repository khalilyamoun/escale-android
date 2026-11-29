package com.kyamoun.badboud.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** The user chooses the number and confirms the call in the system phone UI. */
internal fun openPhone(context: Context, emergency: Boolean): Boolean {
    if (emergency) {
        val request = Intent("com.android.phone.EmergencyDialer.DIAL")
        val activity = context.packageManager.queryIntentActivities(request, PackageManager.MATCH_SYSTEM_ONLY)
            .firstOrNull { it.activityInfo.exported }?.activityInfo
        if (activity != null && runCatching {
                context.startActivity(request.setClassName(activity.packageName, activity.name))
            }.isSuccess) return true
    }
    return runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:"))) }.isSuccess
}
