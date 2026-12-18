package com.redu.t30.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.redu.t30.R
import com.redu.t30.obd.LiveObd
import com.redu.t30.obd.LiveObdSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * M3 foreground service: keeps OBD polling alive with the screen off and
 * shows an ongoing notification with the live coolant temperature.
 * START_STICKY so the system restarts it if killed.
 */
class ObdService : Service() {

    private lateinit var notificationManager: NotificationManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat(buildNotification(LiveObd.state.value))
        LiveObd.start()
        // Mirror connection state + temperature into the notification.
        observeJob?.cancel()
        observeJob = scope.launch {
            LiveObd.state.collect { snap ->
                notificationManager.notify(NOTIF_ID, buildNotification(snap))
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        LiveObd.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "T30 Monitor",
            NotificationManager.IMPORTANCE_LOW,
        )
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(snap: LiveObdSource.Snapshot): Notification {
        val text = when (snap.state) {
            LiveObdSource.ConnState.CONNECTED ->
                snap.tempC?.let { "Coolant: $it °C" } ?: "Connected — waiting for data"
            LiveObdSource.ConnState.CONNECTING -> "Connecting to scanner…"
            LiveObdSource.ConnState.DISCONNECTED -> "Scanner unreachable — retrying"
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("T30 Monitor")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_t30)
            .setOngoing(true)
            .build()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // The specialUse type is enforced on API 34+; pass 0 on older ones.
            val type = if (Build.VERSION.SDK_INT >= 34) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            startForeground(NOTIF_ID, notification, type)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "t30_monitor"
        private const val NOTIF_ID = 1
    }
}