package pe.gob.rsu.conductor.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Ahorro de batería. Con la restricción activa el teléfono puede detener el registro del recorrido cuando se apaga la pantalla
 * (en algunos fabricantes, como Xiaomi, lo hace muy pronto). La app lo detecta al abrirse y le ofrece al conductor desactivarlo.
 */
object BatteryOptimization {
    /** ¿El sistema restringe a la app en segundo plano? (true = el ahorro de batería está activo para ella). */
    fun isRestricted(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return !power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Se pregunta una sola vez por apertura de la app, y solo si todavía hay restricción. */
    fun shouldAsk(restricted: Boolean, alreadyAskedInThisSession: Boolean): Boolean = restricted && !alreadyAskedInThisSession

    /**
     * Abre el aviso del sistema «¿Permitir que la app funcione siempre en segundo plano?» para esta app. Si el teléfono no lo
     * ofrece, abre la lista de ahorro de batería y, en último caso, los ajustes de la app.
     */
    fun request(context: Context) {
        val attempts = listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
        )

        for (intent in attempts) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // Se prueba la siguiente opción.
            } catch (e: SecurityException) {
                // Idem: el fabricante no deja usar esta pantalla.
            }
        }
    }
}
