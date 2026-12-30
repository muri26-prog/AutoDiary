package com.muri.carlog.obd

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
import com.muri.carlog.MainActivity
import com.muri.carlog.core.tr

/**
 * Keeps the app alive while an OBD adapter is connected, also when the app is in the background,
 * with an ongoing notification that has a "Prekini" (disconnect) button. The connection itself
 * lives in ObdController; this service only holds the app in the foreground and ends the connection
 * when the owner taps "Prekini" or swipes the app away.
 */
class ObdConnectionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            onDisconnect?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }
        val text = intent?.getStringExtra(EXTRA_TEXT).orEmpty()
        val vehicleId = intent?.getStringExtra(EXTRA_VEHICLE).orEmpty()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        val started = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(text, vehicleId), type) }
        if (started.isFailure) stopSelf()
        // Not restarted by the system: a new connection needs the app anyway.
        return START_NOT_STICKY
    }

    /** The app was swiped away from the recent apps: that closes the connection too. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        onDisconnect?.invoke()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun notification(text: String, vehicleId: String): android.app.Notification {
        createChannel(this)
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OBD_VEHICLE, vehicleId)
        val openPending = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = Intent(this, ObdConnectionService::class.java).setAction(ACTION_DISCONNECT)
        val stopPending = PendingIntent.getService(this, 2, stop, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(tr("Povezava OBD je aktivna"))
            .setContentText(text)
            .setContentIntent(openPending)
            .addAction(0, tr("Prekini"), stopPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL = "obd-connection"
        private const val NOTIFICATION_ID = 4711
        private const val ACTION_DISCONNECT = "com.muri.carlog.OBD_DISCONNECT"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_VEHICLE = "vehicle"

        /** Extra of the tap on the notification: the vehicle whose OBD screen to open. */
        const val EXTRA_OBD_VEHICLE = "obdVehicleId"

        /** Set by ObdController: ends the connection (on the main thread, where the service calls it). */
        var onDisconnect: (() -> Unit)? = null

        /** Starts the service or updates its notification text. */
        fun start(context: Context, text: String, vehicleId: String) {
            val intent = Intent(context, ObdConnectionService::class.java).putExtra(EXTRA_TEXT, text).putExtra(EXTRA_VEHICLE, vehicleId)
            // Android refuses a foreground service started from the background; the connection then just has no notification.
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ObdConnectionService::class.java)) }
        }

        private fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val channel = NotificationChannel(CHANNEL, tr("Povezava OBD"), NotificationManager.IMPORTANCE_LOW)
                channel.description = tr("Obvestilo, dokler je vmesnik OBD povezan")
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            }
        }
    }
}
