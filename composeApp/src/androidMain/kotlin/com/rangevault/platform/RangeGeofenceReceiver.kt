package com.rangevault.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.GeofencingEvent

/**
 * Receives hardware-assisted Play Services geofence transitions (3-minute dwell arrival & departure)
 * even when RangeVault is closed.
 */
class RangeGeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val ids = event.triggeringGeofences?.map { it.requestId }.orEmpty()
        if (ids.isEmpty()) return

        val pendingResult = goAsync()
        try {
            RangeGeofenceManager.handleGeofenceTransition(
                context = context.applicationContext,
                transitionType = event.geofenceTransition,
                triggeringIds = ids,
                onComplete = { pendingResult.finish() }
            )
        } catch (_: Throwable) {
            pendingResult.finish()
        }
    }
}
