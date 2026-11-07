package pe.gob.rsu.conductor.location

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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.MainActivity
import pe.gob.rsu.conductor.R
import pe.gob.rsu.conductor.RsuApp

/**
 * Servicio en primer plano que registra la ubicación del vehículo cada 5 segundos mientras dura el recorrido, aunque
 * la pantalla se apague o el conductor use otra aplicación.
 */
class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(intent.getStringExtra(EXTRA_TITLE) ?: "Recorrido en curso")
            ACTION_STOP -> {
                stopTracking()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun start(title: String) {
        if (job != null) return
        createChannel()
        val notification = buildNotification(title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val container = (application as RsuApp).container
        job = scope.launch {
            container.locationSource.updates(INTERVAL_MS).collect { point ->
                container.tracking.onPoint(point)
                if (container.tracking.shouldFlush()) container.tracking.flush()
            }
        }
    }

    private fun stopTracking() {
        job?.cancel()
        job = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Recorrido en curso", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Aviso mientras la app registra la ubicación del recorrido."
                },
            )
        }
    }

    private fun buildNotification(title: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_route)
            .setContentTitle("Recorrido en curso")
            .setContentText("$title · registrando ubicación cada 5 s")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val INTERVAL_MS = 5_000L
        private const val CHANNEL_ID = "recorrido"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "pe.gob.rsu.conductor.START_TRACKING"
        private const val ACTION_STOP = "pe.gob.rsu.conductor.STOP_TRACKING"
        private const val EXTRA_TITLE = "title"

        fun start(context: Context, title: String) {
            val intent = Intent(context, TrackingService::class.java).setAction(ACTION_START).putExtra(EXTRA_TITLE, title)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, TrackingService::class.java).setAction(ACTION_STOP))
        }
    }
}
