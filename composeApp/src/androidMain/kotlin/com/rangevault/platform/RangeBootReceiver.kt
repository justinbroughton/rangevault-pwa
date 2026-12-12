package com.rangevault.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-registers saved range geofences after a device reboot or Play Store app update.
 */
class RangeBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val pendingResult = goAsync()
            try {
                RangeGeofenceManager.reregisterFromPrefs(context.applicationContext) {
                    pendingResult.finish()
                }
            } catch (_: Throwable) {
                pendingResult.finish()
            }
        }
    }
}
