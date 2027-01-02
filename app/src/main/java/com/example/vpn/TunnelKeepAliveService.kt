package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.RemoteViews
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
 * Foreground keep-alive service that keeps active VPN tunnels running in the background.
 * Strictly enforces:
 *  - Notification is shown ONLY when a VPN tunnel is CONNECTED.
 *  - If the app is closed while NOT connected, the service stops and closes all notifications.
 *  - Displays small shield+lightning status icon, full-color app large icon, brand color tint,
 *    connected location/speed/uptime, clickable card to reopen app, and Disconnect action with icon.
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
                if (!isAnyVpnConnected(applicationContext)) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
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
                    ?: lastLocationTitle.ifBlank { "VPN" }
                val speed = intent?.getStringExtra(EXTRA_SPEED_TEXT) ?: lastSpeedText
                val uptime = intent?.getStringExtra(EXTRA_UPTIME_TEXT) ?: lastUptimeText
                lastLocationTitle = loc
                lastSpeedText = speed
                lastUptimeText = uptime

                ensureChannel(this)
                val notification = buildNotification(this, loc, speed, uptime)

                // A startForegroundService() call must be promoted immediately, even if the
                // tunnel drops between the caller's connection check and this service callback.
                // Previously that race returned before startForeground(), which can crash the
                // process with ForegroundServiceDidNotStartInTimeException on Android 8+.
                runCatching {
                    val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                }.onFailure { error ->
                    Log.e("TunnelKeepAlive", "Unable to promote VPN keep-alive service", error)
                    runCatching { startForeground(NOTIFICATION_ID, notification) }
                        .onFailure { fallbackError ->
                            Log.e("TunnelKeepAlive", "Fallback foreground promotion failed", fallbackError)
                        }
                }

                // Now it is safe to stop if the tunnel disappeared during service startup.
                if (!isAnyVpnConnected(applicationContext)) {
                    cancelAllVpnNotifications(applicationContext)
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!isAnyVpnConnected(applicationContext)) {
            cancelAllVpnNotifications(applicationContext)
            stopForegroundAndSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (!isAnyVpnConnected(applicationContext)) {
            cancelAllVpnNotifications(applicationContext)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopForegroundAndSelf() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        cancelAllVpnNotifications(applicationContext)
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "rss_swifttunnel_active"
        const val NOTIFICATION_ID = 4201
        const val OPENVPN_LIB_NOTIFICATION_ID = 1
        const val ACTION_START = "com.riyaz.rssswifttunnel.ACTION_START_KEEPALIVE"
        const val ACTION_STOP = "com.riyaz.rssswifttunnel.ACTION_STOP_KEEPALIVE"
        const val ACTION_DISCONNECT = "com.riyaz.rssswifttunnel.ACTION_DISCONNECT_VPN"
        const val ACTION_UPDATE_STATS = "com.riyaz.rssswifttunnel.ACTION_UPDATE_STATS"

        const val EXTRA_PROFILE_NAME = "extra_profile_name"
        const val EXTRA_LOCATION_TITLE = "extra_location_title"
        const val EXTRA_SPEED_TEXT = "extra_speed_text"
        const val EXTRA_UPTIME_TEXT = "extra_uptime_text"

        private const val BRAND_NOTIFICATION_COLOR = 0xFF0077FF.toInt()

        @Volatile
        var lastLocationTitle: String = "Connected"
        @Volatile
        var lastSpeedText: String = "↓ 0.0 Mbps  ↑ 0.0 Mbps"
        @Volatile
        var lastUptimeText: String = "00:00"

        @Volatile
        private var cachedLargeIcon: Bitmap? = null

        fun isAnyVpnConnected(context: Context): Boolean {
            return runCatching {
                RealWireGuardManager.getInstance(context).isTunnelUp() ||
                    OpenVpnManager.getInstance(context).isTunnelUp()
            }.getOrDefault(false)
        }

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
                        description = "Displays live VPN connection status, location, and speed"
                        setShowBadge(false)
                        enableVibration(false)
                        setSound(null, null)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        private fun getLargeIconBitmap(context: Context): Bitmap? {
            cachedLargeIcon?.let { if (!it.isRecycled) return it }
            val raw = runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.swifttunnel_icon_white_1798808558445)
                    ?: BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher_round)
                    ?: BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
            }.getOrNull() ?: return null

            // Render crisp white circular badge around the shield+lightning icon so notification matches launcher icon
            val size = raw.width.coerceAtMost(raw.height).coerceIn(128, 256)
            val output = runCatching {
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val r = size / 2f
                canvas.drawARGB(0, 0, 0, 0)

                val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFDFFFE.toInt()
                    style = Paint.Style.FILL
                }
                canvas.drawCircle(r, r, r - 1f, circlePaint)

                // Clip icon inside circle with balanced margin
                val maskPath = android.graphics.Path().apply {
                    addCircle(r, r, r - 2f, android.graphics.Path.Direction.CW)
                }
                canvas.save()
                canvas.clipPath(maskPath)
                val inset = (size * 0.06f).toInt()
                val srcRect = Rect(0, 0, raw.width, raw.height)
                val dstRect = Rect(inset, inset, size - inset, size - inset)
                val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(raw, srcRect, dstRect, bmpPaint)
                canvas.restore()

                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x220077FF
                    style = Paint.Style.STROKE
                    strokeWidth = (size * 0.025f).coerceAtLeast(2f)
                }
                canvas.drawCircle(r, r, r - borderPaint.strokeWidth, borderPaint)
                bmp
            }.getOrNull() ?: raw
            cachedLargeIcon = output
            return output
        }

        fun buildOpenAppPendingIntent(context: Context): PendingIntent {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                100,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun buildDisconnectPendingIntent(context: Context): PendingIntent {
            val disconnectIntent = Intent(context, TunnelKeepAliveService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            return PendingIntent.getService(
                context,
                1,
                disconnectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun buildNotification(
            context: Context,
            locationTitle: String,
            speedText: String,
            uptimeText: String
        ): Notification {
            ensureChannel(context)

            val openPending = buildOpenAppPendingIntent(context)
            val disconnectPending = buildDisconnectPendingIntent(context)
            val appBitmap = getLargeIconBitmap(context)

            val title = if (locationTitle.contains("Connected", ignoreCase = true)) {
                locationTitle
            } else {
                "$locationTitle • Connected"
            }

            val body = if (uptimeText.isNotBlank() && speedText.isNotBlank()) {
                "$uptimeText • $speedText"
            } else {
                speedText.ifBlank { "Encrypted & Protected" }
            }

            val collapsedViews = RemoteViews(context.packageName, R.layout.notification_vpn_collapsed).apply {
                setTextViewText(R.id.notif_title, title)
                setTextViewText(R.id.notif_body, body)
                if (appBitmap != null) {
                    setImageViewBitmap(R.id.notif_color_icon, appBitmap)
                } else {
                    setImageViewResource(R.id.notif_color_icon, R.drawable.swifttunnel_icon_white_1798808558445)
                }
                setOnClickPendingIntent(R.id.notif_root, openPending)
                setOnClickPendingIntent(R.id.notif_content_area, openPending)
                setOnClickPendingIntent(R.id.notif_disconnect_btn, disconnectPending)
            }

            val expandedViews = RemoteViews(context.packageName, R.layout.notification_vpn_expanded).apply {
                setTextViewText(R.id.notif_title, title)
                setTextViewText(R.id.notif_body, body)
                if (appBitmap != null) {
                    setImageViewBitmap(R.id.notif_color_icon, appBitmap)
                } else {
                    setImageViewResource(R.id.notif_color_icon, R.drawable.swifttunnel_icon_white_1798808558445)
                }
                setOnClickPendingIntent(R.id.notif_root, openPending)
                setOnClickPendingIntent(R.id.notif_content_area, openPending)
                setOnClickPendingIntent(R.id.notif_disconnect_btn, disconnectPending)
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setColor(BRAND_NOTIFICATION_COLOR)
                .setContentTitle(title)
                .setContentText(body)
                .setSubText("SwiftTunnel")
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(collapsedViews)
                .setCustomBigContentView(expandedViews)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(false)
                .setShowWhen(false)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(openPending)
                .addAction(
                    R.drawable.ic_vpn_disconnect,
                    "Disconnect",
                    disconnectPending
                )

            if (appBitmap != null) {
                builder.setLargeIcon(appBitmap)
            }

            return builder.build()
        }

        fun start(context: Context, locationTitle: String, endpointOrSpeed: String) {
            if (!isAnyVpnConnected(context)) {
                cancelAllVpnNotifications(context)
                return
            }
            lastLocationTitle = locationTitle
            if (endpointOrSpeed.isNotBlank()) {
                lastSpeedText = endpointOrSpeed
            }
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
            if (!isAnyVpnConnected(context)) {
                stop(context)
                return
            }
            lastLocationTitle = locationTitle
            lastSpeedText = speedText
            lastUptimeText = uptimeText

            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, buildNotification(context, locationTitle, speedText, uptimeText))
        }

        fun cancelAllVpnNotifications(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIFICATION_ID)
            nm?.cancel(OPENVPN_LIB_NOTIFICATION_ID)
        }

        fun stop(context: Context) {
            val intent = Intent(context, TunnelKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            cancelAllVpnNotifications(context)
        }
    }
}
