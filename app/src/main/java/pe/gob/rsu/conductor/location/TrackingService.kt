package pe.gob.rsu.conductor.location

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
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
        val source = container.locationSource
        job = scope.launch {
            // Cada pocos segundos revisa si la ubicación del teléfono sigue encendida, para avisarlo en pantalla.
            launch {
                while (isActive) {
                    container.tracking.setLocationEnabled(source.enabled())
                    delay(SETTINGS_CHECK_MS)
                }
            }

            // Si la fuente falla (por ejemplo, sin permiso) se avisa en pantalla y se reintenta más tarde.
            while (isActive) {
                source.updates(INTERVAL_MS)
                    .catch { e ->
                        Log.w(TAG, "No se pudo leer la ubicación: ${e.message}")
                        container.tracking.reportSourceFailure()
                    }
                    .collect { point ->
                        container.tracking.onPoint(point)
                        // Un lote, lo pendiente cada 10 s o, con el vehículo detenido, su «sigo aquí» cada 30 s.
                        container.tracking.sendDue()
                    }
                delay(RETRY_MS)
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
        private const val TAG = "RsuGps"
        private const val SETTINGS_CHECK_MS = 3_000L
        private const val RETRY_MS = 10_000L
        private const val CHANNEL_ID = "recorrido"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_START = "pe.gob.rsu.conductor.START_TRACKING"
        private const val ACTION_STOP = "pe.gob.rsu.conductor.STOP_TRACKING"
        private const val EXTRA_TITLE = "title"

        fun start(context: Context, title: String) {
            // Sin el permiso de ubicación Android no deja arrancar un servicio de ubicación en primer plano y cierra la app. Al retomar un
            // recorrido ya activo puede faltar (se lo quitaron o se reinstaló la app): no se arranca y la pantalla del recorrido avisa.
            if (!hasLocationPermission(context)) {
                (context.applicationContext as RsuApp).container.tracking.reportSourceFailure()
                return
            }
            val intent = Intent(context, TrackingService::class.java).setAction(ACTION_START).putExtra(EXTRA_TITLE, title)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, TrackingService::class.java).setAction(ACTION_STOP))
        }

        /** ¿La app puede leer la ubicación? Basta la aproximada o la precisa. */
        private fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}
