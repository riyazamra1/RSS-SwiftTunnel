package com.example

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.vpn.OpenVpnManager
import com.example.vpn.TunnelKeepAliveService
import com.tim.basevpn.vpn.api.VpnLogger
import com.tim.basevpn.vpn.api.VpnNotificationFactory
import com.tim.basevpn.vpn.api.VpnNotificationManager
import com.tim.basevpn.vpn.api.VpnNotificationState
import com.tim.basevpn.vpn.api.VpnStopCommand
import com.tim.openvpn.init.initializeOpenVpnLibrary

class SwiftTunnelApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        if (!isRobolectric) {
            runCatching {
                initializeOpenVpnLibrary(
                    {},
                    SwiftVpnLogger,
                    SwiftOpenVpnNotificationFactory(),
                    null
                )
            }
        }
    }
}

private object SwiftVpnLogger : VpnLogger {
    private fun captureIfError(message: String) {
        val lower = message.lowercase()
        if (
            lower.contains("parse error") ||
            lower.contains("auth_failed") ||
            lower.contains("connect() error") ||
            lower.contains("event(error)") ||
            lower.contains("tls_error") ||
            (lower.contains("cipher") && lower.contains("error")) ||
            (lower.contains("tun_builder") && lower.contains("failed"))
        ) {
            OpenVpnManager.lastEngineError = message.take(140)
        }
    }

    override fun log(level: VpnLogger.Level, tag: String, message: String, error: Throwable?) {
        captureIfError(message)
        val fullTag = if (tag.isNotBlank()) "SwiftOpenVPN/$tag" else "SwiftOpenVPN"
        when (level) {
            VpnLogger.Level.VERBOSE -> Log.v(fullTag, message, error)
            VpnLogger.Level.DEBUG -> Log.d(fullTag, message, error)
            VpnLogger.Level.INFO -> Log.i(fullTag, message, error)
            VpnLogger.Level.WARNING -> Log.w(fullTag, message, error)
            VpnLogger.Level.ERROR -> Log.e(fullTag, message, error)
        }
    }
}

/**
 * Replaces the OpenVPN library's default notification ("VPN Service Running" with missing icon)
 * with SwiftTunnel's branded notification that shows crisp icons, opens the app on tap, provides
 * a Disconnect button, and removes itself immediately when not connected.
 */
private class SwiftOpenVpnNotificationFactory : VpnNotificationFactory {
    override fun create(service: Service, stopCommand: VpnStopCommand): VpnNotificationManager {
        return object : VpnNotificationManager {
            private val nm = service.getSystemService(NotificationManager::class.java)
            private val notifId = TunnelKeepAliveService.OPENVPN_LIB_NOTIFICATION_ID

            private fun buildSilentPlaceholder(): Notification {
                TunnelKeepAliveService.ensureChannel(service)
                return NotificationCompat.Builder(service, TunnelKeepAliveService.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_vpn_notification)
                    .setContentTitle("SwiftTunnel")
                    .setContentText("Establishing tunnel...")
                    .setOngoing(false)
                    .setSilent(true)
                    .setShowWhen(false)
                    .setPriority(NotificationCompat.PRIORITY_MIN)
                    .setContentIntent(TunnelKeepAliveService.buildOpenAppPendingIntent(service))
                    .build()
            }

            private fun promote(notification: Notification) {
                runCatching {
                    val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(service, notifId, notification, fgsType)
                }.onFailure {
                    runCatching { service.startForeground(notifId, notification) }
                }
            }

            override fun startNotification() {
                // Android requires startForeground within 5s of startForegroundService for OpenVPNService.
                // Use a minimal silent foreground state until CONNECTED, then upgrade to full connected card.
                promote(buildSilentPlaceholder())
            }

            override fun updateNotification(notification: Notification) {
                // Keep only connected state visible; suppress raw library state spam.
                val session = OpenVpnManager.getInstance(service).session.value
                if (session.isUp) {
                    val connected = TunnelKeepAliveService.buildNotification(
                        context = service,
                        locationTitle = session.countryName.ifBlank { "VPN" },
                        speedText = TunnelKeepAliveService.lastSpeedText,
                        uptimeText = TunnelKeepAliveService.lastUptimeText
                    )
                    nm?.notify(notifId, connected)
                }
            }

            override fun updateNotificationForState(state: VpnNotificationState) {
                when (state) {
                    VpnNotificationState.CONNECTED -> {
                        val session = OpenVpnManager.getInstance(service).session.value
                        val connected = TunnelKeepAliveService.buildNotification(
                            context = service,
                            locationTitle = session.countryName.ifBlank { TunnelKeepAliveService.lastLocationTitle },
                            speedText = TunnelKeepAliveService.lastSpeedText,
                            uptimeText = TunnelKeepAliveService.lastUptimeText
                        )
                        promote(connected)
                    }
                    VpnNotificationState.IDLE,
                    VpnNotificationState.DISCONNECTING -> {
                        stopNotification()
                    }
                    VpnNotificationState.CONNECTING -> {
                        // Do not leave a persistent connecting notification once connection finishes or fails
                        promote(buildSilentPlaceholder())
                    }
                }
            }

            override fun stopNotification() {
                runCatching { ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE) }
                nm?.cancel(notifId)
            }
        }
    }
}
