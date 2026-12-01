package pe.gob.rsu.conductor.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.data.repo.ApiException
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZonedDateTime

/**
 * Programa el recordatorio de sacar la basura con una alarma del sistema (sin permisos especiales: Android puede adelantarla o
 * retrasarla unos minutos). Se programa solo el PRÓXIMO recordatorio; al sonar se programa el siguiente. Los días de recolección salen de
 * lo que la app guardó la última vez que el vecino miró sus programaciones ([AlertState.upcoming]).
 */
object ReminderScheduler {
    private const val REQUEST = 7001
    private const val EXTRA_DATE = "date"
    private const val EXTRA_START = "start"
    private const val EXTRA_LEAD = "lead"

    /** Programa (o cancela, si no hay recordatorio activo) la próxima alarma. Devuelve cuándo sonará, o null. */
    fun schedule(context: Context, alerts: AlertPrefs, now: ZonedDateTime = ZonedDateTime.now(ReminderPlanner.ZONE)): ZonedDateTime? {
        val app = context.applicationContext
        val manager = app.getSystemService(AlarmManager::class.java)
        manager.cancel(pending(app, null))

        val state = alerts.state.value
        val next = ReminderPlanner.next(state.upcoming, state.reminder, now) ?: return null
        val (pickup, at) = next

        val intent = pending(app, Triple(pickup, state.reminder, at))
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), intent)
        return at
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        app.getSystemService(AlarmManager::class.java).cancel(pending(app, null))
    }

    /**
     * Pide al servidor los días de recolección de este mes y el siguiente, los guarda y programa el próximo recordatorio. Se llama al
     * abrir las programaciones y al cambiar la opción.
     */
    suspend fun refresh(container: AppContainer) {
        val today = LocalDate.now(ReminderPlanner.ZONE)
        val pickups = try {
            listOf(YearMonth.from(today), YearMonth.from(today).plusMonths(1)).flatMap { month ->
                container.citizens.programmings(month).filter { !it.isFinished && !it.localDate.isBefore(today) }.mapNotNull {
                    runCatching { UpcomingPickup(it.localDate, LocalTime.parse(it.schedule.start)) }.getOrNull()
                }
            }.distinct().sortedWith(compareBy({ it.date }, { it.start }))
        } catch (e: ApiException) {
            // Sin conexión se conserva lo que ya estaba guardado.
            null
        }

        if (pickups != null) container.alerts.setUpcoming(pickups)
        schedule(container.context, container.alerts)
    }

    private fun pending(context: Context, plan: Triple<UpcomingPickup, ReminderLead, ZonedDateTime>?): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
        plan?.let { (pickup, lead, _) ->
            intent.putExtra(EXTRA_DATE, pickup.date.toString()).putExtra(EXTRA_START, pickup.start.toString()).putExtra(EXTRA_LEAD, lead.key)
        }
        return PendingIntent.getBroadcast(context, REQUEST, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun messageFrom(intent: Intent): String? {
        val date = intent.getStringExtra(EXTRA_DATE) ?: return null
        val start = intent.getStringExtra(EXTRA_START) ?: return null
        val pickup = runCatching { UpcomingPickup(LocalDate.parse(date), LocalTime.parse(start)) }.getOrNull() ?: return null
        return ReminderPlanner.message(pickup, ReminderLead.of(intent.getStringExtra(EXTRA_LEAD))).ifBlank { null }
    }
}

/** Suena la alarma: muestra el recordatorio y deja programado el siguiente. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as RsuApp).container
        ReminderScheduler.messageFrom(intent)?.let {
            Notifier.post(context, Notifier.ID_REMINDER, Notifier.CH_REMINDER, "Saque la basura", it)
        }
        ReminderScheduler.schedule(context, container.alerts)
    }
}

/** Al reiniciar el teléfono se pierden las alarmas: se vuelve a programar el recordatorio. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderScheduler.schedule(context, (context.applicationContext as RsuApp).container.alerts)
        }
    }
}
