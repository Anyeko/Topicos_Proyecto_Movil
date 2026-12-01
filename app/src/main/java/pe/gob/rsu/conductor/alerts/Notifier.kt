package pe.gob.rsu.conductor.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import pe.gob.rsu.conductor.MainActivity
import pe.gob.rsu.conductor.R

/** Las notificaciones del vecino: «el camión se acerca» y los avisos de la zona (llegan por Firebase) y el recordatorio de sacar la basura (local). */
object Notifier {
    const val CH_NEAR = "aviso_camion"
    const val CH_ZONE = "avisos_zona"
    const val CH_REMINDER = "recordatorio_basura"

    const val ID_NEAR = 2001
    const val ID_REMINDER = 2002
    const val ID_TOUR_STARTED = 2004
    const val ID_TOUR_FINISHED = 2005
    const val ID_SCHEDULE = 2006

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        fun create(id: String, name: String, importance: Int, description: String) {
            if (manager.getNotificationChannel(id) == null) {
                manager.createNotificationChannel(NotificationChannel(id, name, importance).apply { this.description = description })
            }
        }
        create(CH_NEAR, "Camión cerca", NotificationManager.IMPORTANCE_HIGH, "Avisa cuando el camión de su zona se acerca a su casa.")
        create(CH_ZONE, "Avisos de su zona", NotificationManager.IMPORTANCE_DEFAULT, "Avisa cuando el camión sale, cuando termina el recorrido y cuando cambia el horario de su zona.")
        create(CH_REMINDER, "Recordatorio de basura", NotificationManager.IMPORTANCE_DEFAULT, "Recuerda sacar la basura antes de que pase el camión.")
    }

    /** Desde Android 13 las notificaciones necesitan un permiso que la persona concede. */
    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Publica una notificación (si la persona no dio el permiso, no hace nada). */
    fun post(context: Context, id: Int, channel: String, title: String, text: String) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_route)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .setPriority(if (channel == CH_NEAR) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }
}
