package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight foreground keep-alive service with stopWithTask="false" that keeps the
 * process and active WireGuard GoBackend tunnel alive when the user closes or swipes
 * the app away from Recents. Stops only on explicit user disconnect.
 */
class TunnelKeepAliveService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_DISCONNECT -> {
                serviceScope.launch {
                    RealWireGuardManager.getInstance(applicationContext).disconnect()
                    stopForegroundAndSelf()
                }
                return START_NOT_STICKY
            }
            else -> {
                val profileName = intent?.getStringExtra(EXTRA_PROFILE_NAME)
                    ?: RealWireGuardManager.getInstance(applicationContext).activeSession.value.profileName
                    .ifBlank { "WireGuard Tunnel" }
                val endpoint = intent?.getStringExtra(EXTRA_ENDPOINT)
                    ?: RealWireGuardManager.getInstance(applicationContext).activeSession.value.endpoint

                ensureChannel()
                val notification = buildNotification(profileName, endpoint)
                runCatching {
                    val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                }.onFailure {
                    runCatching { startForeground(NOTIFICATION_ID, notification) }
                }
                return START_STICKY
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Explicitly do NOT disconnect or stop when user swipes the app away from Recents.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopForegroundAndSelf() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "RSS SwiftTunnel Protection",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps your WireGuard VPN tunnel active in the background"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(profileName: String, endpoint: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, TunnelKeepAliveService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = if (endpoint.isNotBlank()) {
            "Protected via $profileName ($endpoint)"
        } else {
            "Protected via $profileName • Running in background"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("RSS SwiftTunnel Connected")
            .setContentText(bodyText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Disconnect",
                disconnectPending
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "rss_swifttunnel_active"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.riyaz.rssswifttunnel.ACTION_START_KEEPALIVE"
        const val ACTION_STOP = "com.riyaz.rssswifttunnel.ACTION_STOP_KEEPALIVE"
        const val ACTION_DISCONNECT = "com.riyaz.rssswifttunnel.ACTION_DISCONNECT_VPN"
        const val EXTRA_PROFILE_NAME = "extra_profile_name"
        const val EXTRA_ENDPOINT = "extra_endpoint"

        fun start(context: Context, profileName: String, endpoint: String) {
            val intent = Intent(context, TunnelKeepAliveService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROFILE_NAME, profileName)
                putExtra(EXTRA_ENDPOINT, endpoint)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TunnelKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }
    }
}
