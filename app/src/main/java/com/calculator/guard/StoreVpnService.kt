package com.calculator.guard

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.IOException

class StoreVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Prefs.isLocked(this)) {
            stopBlocking()
            stopSelf()
            return START_NOT_STICKY
        }
        if (startBlocking()) {
            return START_STICKY
        }
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        stopBlocking()
        stopSelf()
    }

    override fun onDestroy() {
        stopBlocking()
        super.onDestroy()
    }

    private fun startBlocking(): Boolean {
        if (tun != null) return true

        val builder = Builder()
            .setSession(getString(R.string.vpn_session_name))
            .addAddress("10.111.0.2", 32)
            .addRoute("0.0.0.0", 0)
            .setMtu(1500)

        var added = 0
        for (pkg in StorePackages.ALL) {
            try {
                builder.addAllowedApplication(pkg)
                added++
            } catch (_: Exception) {
                // Not installed on this device.
            }
        }
        if (added == 0) return false

        val fd = try {
            builder.establish()
        } catch (_: Exception) {
            null
        } ?: return false

        tun = fd
        isActive = true
        worker = Thread {
            val input = FileInputStream(fd.fileDescriptor)
            val buffer = ByteArray(32767)
            try {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    // Drop every packet: store apps get no network response.
                }
            } catch (_: IOException) {
            } finally {
                try {
                    input.close()
                } catch (_: IOException) {
                }
            }
        }.apply { start() }
        return true
    }

    private fun stopBlocking() {
        isActive = false
        val fd = tun
        tun = null
        val thread = worker
        worker = null
        try {
            fd?.close()
        } catch (_: IOException) {
        }
        thread?.interrupt()
        try {
            thread?.join(500)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    companion object {
        const val ACTION_STOP = "com.calculator.guard.action.STOP_VPN"

        @Volatile
        var isActive: Boolean = false
            private set
    }
}
