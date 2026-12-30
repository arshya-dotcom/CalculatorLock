package com.calculator.guard

import android.content.Context
import android.content.Intent
import android.net.VpnService

object StorePackages {
    val ALL = listOf(
        "com.android.vending",
        "com.farsitel.bazaar",
        "ir.mservices.market"
    )
}

object StoreVpnManager {

    fun isPrepared(context: Context): Boolean = VpnService.prepare(context) == null

    fun prepareIntent(context: Context): Intent? = VpnService.prepare(context)

    fun start(context: Context): Boolean {
        if (!isPrepared(context)) return false
        return try {
            context.startService(Intent(context, StoreVpnService::class.java))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop(context: Context) {
        // An explicit stop intent is handled in onStartCommand, so the VPN is
        // torn down even if the system still has a start command queued.
        try {
            val stop = Intent(context, StoreVpnService::class.java)
                .setAction(StoreVpnService.ACTION_STOP)
            context.startService(stop)
        } catch (_: Exception) {
        }
        try {
            context.stopService(Intent(context, StoreVpnService::class.java))
        } catch (_: Exception) {
        }
    }

    fun syncWithLock(context: Context) {
        if (Prefs.isLocked(context)) {
            start(context)
        } else {
            stop(context)
        }
    }

    fun isBlockingActive(): Boolean = StoreVpnService.isActive
}
