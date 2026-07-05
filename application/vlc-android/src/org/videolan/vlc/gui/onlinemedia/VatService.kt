package org.videolan.vlc.gui.onlinemedia

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import cn.piczx.cppcon.VatBridge

/**
 * Service that runs the VAT native backend server.
 * The server runs on port 6688 and serves media content.
 */
class VatService : Service() {

    companion object {
        private const val TAG = "VatService"
    }

    private var serverThread: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (serverThread?.isAlive == true) {
            Log.d(TAG, "Server already running")
            return START_STICKY
        }

        val serial = getDeviceSerial()
        Log.d(TAG, "Starting VAT server with serial: $serial")

        serverThread = Thread {
            try {
                VatBridge.startVatCPP(serial)
            } catch (e: Exception) {
                Log.e(TAG, "VAT server error", e)
            }
        }.apply {
            name = "VatServerThread"
            start()
        }

        return START_STICKY
    }

    private fun getDeviceSerial(): String {
        return try {
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get device serial", e)
            "unknown"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serverThread?.interrupt()
        Log.d(TAG, "VAT service destroyed")
    }
}
