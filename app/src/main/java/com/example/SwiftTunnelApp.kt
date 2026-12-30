package com.example

import android.app.Application
import android.os.Build
import com.tim.openvpn.init.initializeOpenVpnLibrary

class SwiftTunnelApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize OpenVPN library across both main process and :openvpn process.
        // Guarded cleanly when running under Robolectric JVM unit tests.
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        if (!isRobolectric) {
            runCatching {
                initializeOpenVpnLibrary()
            }
        }
    }
}
