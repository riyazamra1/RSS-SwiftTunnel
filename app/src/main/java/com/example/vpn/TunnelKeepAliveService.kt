package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight foreground keep-alive service with stopWithTask="false" that keeps the
 * process and active VPN tunnels alive when the user closes or swipes the app away from Recents.
 *
 * Displays:
 *  - App icon in status bar and large icon on the card
 *  - Current connected country with flag or Auto Nearest Edge
 *  - Real-time download/upload speed and connected time
 *  - Tap opens MainActivity
 *  - Disconnect action button to stop both WireGuard and OpenVPN tunnels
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
                    runCatching { RealWireGuardManager.getInstance(applicationContext).disconnect() }
                    runCatching { OpenVpnManager.getInstance(applicationContext).disconnect() }
                    stopForegroundAndSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_UPDATE_STATS -> {
                val loc = intent.getStringExtra(EXTRA_LOCATION_TITLE) ?: lastLocationTitle
                val speed = intent.getStringExtra(EXTRA_SPEED_TEXT) ?: lastSpeedText
                val uptime = intent.getStringExtra(EXTRA_UPTIME_TEXT) ?: lastUptimeText
                lastLocationTitle = loc
                lastSpeedText = speed
                lastUptimeText = uptime

                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(NOTIFICATION_ID, buildNotification(this, loc, speed, uptime))
                return START_STICKY
            }
            else -> {
                val loc = intent?.getStringExtra(EXTRA_LOCATION_TITLE)
                    ?: intent?.getStringExtra(EXTRA_PROFILE_NAME)
                    ?: lastLocationTitle.ifBlank { "SwiftTunnel Active" }
                val speed = intent?.getStringExtra(EXTRA_SPEED_TEXT) ?: lastSpeedText
                val uptime = intent?.getStringExtra(EXTRA_UPTIME_TEXT) ?: lastUptimeText
                lastLocationTitle = loc
                lastSpeedText = speed
                lastUptimeText = uptime

                ensureChannel(this)
                val notification = buildNotification(this, loc, speed, uptime)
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
        // Explicitly keep VPN active when swiped from Recents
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

    companion object {
        const val CHANNEL_ID = "rss_swifttunnel_active"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.riyaz.rssswifttunnel.ACTION_START_KEEPALIVE"
        const val ACTION_STOP = "com.riyaz.rssswifttunnel.ACTION_STOP_KEEPALIVE"
        const val ACTION_DISCONNECT = "com.riyaz.rssswifttunnel.ACTION_DISCONNECT_VPN"
        const val ACTION_UPDATE_STATS = "com.riyaz.rssswifttunnel.ACTION_UPDATE_STATS"

        const val EXTRA_PROFILE_NAME = "extra_profile_name"
        const val EXTRA_LOCATION_TITLE = "extra_location_title"
        const val EXTRA_SPEED_TEXT = "extra_speed_text"
        const val EXTRA_UPTIME_TEXT = "extra_uptime_text"

        @Volatile
        var lastLocationTitle: String = "Connected"
        @Volatile
        var lastSpeedText: String = "↓ 0.0 Mbps  ↑ 0.0 Mbps"
        @Volatile
        var lastUptimeText: String = "00:00"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val existing = nm.getNotificationChannel(CHANNEL_ID)
                if (existing == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "SwiftTunnel VPN Status",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Displays live VPN tunnel status, connected country, and speed"
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun buildNotification(
            context: Context,
            locationTitle: String,
            speedText: String,
            uptimeText: String
        ): Notification {
            ensureChannel(context)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val disconnectIntent = Intent(context, TunnelKeepAliveService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            val disconnectPending = PendingIntent.getService(
                context,
                1,
                disconnectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val appBitmap = runCatching {
                BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
            }.getOrNull()

            val title = if (locationTitle.endsWith("Connected", ignoreCase = true)) {
                locationTitle
            } else {
                "$locationTitle • Connected"
            }

            val body = if (uptimeText.isNotBlank() && speedText.isNotBlank()) {
                "$uptimeText • $speedText"
            } else {
                speedText.ifBlank { "Encrypted & Protected" }
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setSubText("SwiftTunnel")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(openPending)
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Disconnect",
                    disconnectPending
                )

            if (appBitmap != null) {
                builder.setLargeIcon(appBitmap)
            }

            return builder.build()
        }

        fun start(context: Context, locationTitle: String, endpointOrSpeed: String) {
            lastLocationTitle = locationTitle
            val intent = Intent(context, TunnelKeepAliveService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LOCATION_TITLE, locationTitle)
                putExtra(EXTRA_PROFILE_NAME, locationTitle)
                putExtra(EXTRA_SPEED_TEXT, endpointOrSpeed)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun updateNotification(
            context: Context,
            locationTitle: String,
            speedText: String,
            uptimeText: String
        ) {
            lastLocationTitle = locationTitle
            lastSpeedText = speedText
            lastUptimeText = uptimeText

            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, buildNotification(context, locationTitle, speedText, uptimeText))
        }

        fun stop(context: Context) {
            val intent = Intent(context, TunnelKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIFICATION_ID)
        }
    }
}
