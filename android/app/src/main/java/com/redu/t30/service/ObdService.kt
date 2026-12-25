package com.redu.t30.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import com.redu.t30.R
import com.redu.t30.alert.AlertEngine
import com.redu.t30.alert.TtsSpeaker
import com.redu.t30.obd.LiveObd
import com.redu.t30.obd.LiveObdSource
import com.redu.t30.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * M3+M4 foreground service: keeps OBD polling alive with the screen off,
 * shows an ongoing notification with the live coolant temperature and runs
 * the two-tier voice alert engine (caution 105–115 °C every 2 min,
 * critical 115 °C+ every 15 s, temp always in the message).
 *
 * START_STICKY so the system restarts it if killed.
 */
class ObdService : Service() {

    private lateinit var notificationManager: NotificationManager
    private lateinit var settings: SettingsStore
    private lateinit var speaker: TtsSpeaker
    private lateinit var alertEngine: AlertEngine
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createChannel()
        settings = SettingsStore(this)
        speaker = TtsSpeaker(this, settings.load().alertStream)
        alertEngine = AlertEngine(speaker)
        // Scanner APs have no internet; bind OBD sockets to Wi-Fi so Android
        // can't silently route the connection over mobile data.
        WifiNetworkBinder.install(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat(buildNotification(LiveObd.state.value))
        LiveObd.setScannerHost(settings.load().scannerIp)
        LiveObd.start()
        if (intent?.action == ACTION_APPLY_SETTINGS) {
            // Settings changed (e.g. new scanner IP, thresholds or audio
            // stream): rebuild the voice stack and reconnect now.
            speaker.shutdown()
            speaker = TtsSpeaker(this, settings.load().alertStream)
            alertEngine = AlertEngine(speaker)
            LiveObd.restart()
        }
        // Mirror connection state + temperature into the notification and feed
        // the alert engine. StateFlow emits ~1/s (lastUpdateMs changes per
        // poll), which is plenty for the alert cadence checks.
        observeJob?.cancel()
        observeJob = scope.launch {
            LiveObd.state.collect { snap ->
                notificationManager.notify(NOTIF_ID, buildNotification(snap))
                val spoken = alertEngine.update(snap.tempC, settings.load(), System.currentTimeMillis())
                if (spoken != null) {
                    android.util.Log.i("T30Alert", "SPOKEN [${spoken.zone}] ${spoken.text}")
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        speaker.shutdown()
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
        // M4.3: a silent voice alert is usually a zeroed ALARM stream; surface
        // it in the always-visible notification instead of failing quietly.
        val audio = getSystemService(AudioManager::class.java)
        val warn = if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) " · ⚠ alarm vol 0" else ""
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("T30 Monitor")
            .setContentText(text + warn)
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
        const val ACTION_APPLY_SETTINGS = "com.redu.t30.APPLY_SETTINGS"
        private const val NOTIF_ID = 1
    }
}