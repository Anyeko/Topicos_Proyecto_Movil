package pe.gob.rsu.conductor.ui.tour

import pe.gob.rsu.conductor.location.GpsStatus
import pe.gob.rsu.conductor.location.TrackSnapshot
import pe.gob.rsu.conductor.util.Fmt

/**
 * Lo que la pantalla del recorrido dice sobre el GPS.
 *
 * @property text   el estado, en una línea (coordenadas cuando todo va bien).
 * @property short  el estado en pocas palabras, para la barra minimizada.
 * @property problem true si algo impide registrar la ruta (la pantalla lo pinta en ámbar).
 * @property hint   qué hacer, cuando hay algo que decir.
 */
data class GpsLabel(val text: String, val short: String, val problem: Boolean, val hint: String? = null)

/** Cuánto sin lecturas hace falta para decir que se perdió la señal (el GPS entrega una cada 5 s). */
const val GPS_LOST_AFTER_MS = 30_000L

/** Cuánto buscando sin encontrar nada hace falta para aconsejar al conductor. */
const val GPS_SEARCH_HINT_AFTER_MS = 20_000L

/** Decide el texto del GPS a partir de lo que se sabe: lecturas recibidas, su precisión, si el teléfono tiene la ubicación apagada. */
fun gpsLabel(t: TrackSnapshot, nowMillis: Long, preciseGranted: Boolean = true): GpsLabel {
    val fix = t.fix
    return when {
        // En pausa no se registra la ruta: no hay nada que decir del GPS salvo eso.
        t.paused -> GpsLabel(
            "En pausa", "En pausa", false,
            "No se registra la ruta mientras el recorrido está en pausa. Reanúdelo al volver a la marcha.",
        )
        t.gps == GpsStatus.OFF -> GpsLabel(
            "GPS apagado", "GPS apagado", true,
            "La ubicación del teléfono está apagada. Actívela para que se registre el recorrido.",
        )
        t.gps == GpsStatus.ERROR -> GpsLabel(
            "Sin acceso al GPS", "Sin acceso al GPS", true,
            "La app no puede leer la ubicación. Revise que tenga el permiso de ubicación en los ajustes del teléfono.",
        )
        fix == null -> GpsLabel(
            "Buscando GPS…", "Buscando GPS…", false,
            if (nowMillis - t.beganAtMillis > GPS_SEARCH_HINT_AFTER_MS) {
                "Si sigue sin encontrarlo, salga a un lugar abierto y revise que la ubicación esté activada."
            } else {
                null
            },
        )
        nowMillis - t.fixReceivedAtMillis > GPS_LOST_AFTER_MS -> {
            val seconds = (nowMillis - t.fixReceivedAtMillis) / 1000
            val ago = if (seconds < 90) "$seconds s" else "${seconds / 60} min"
            GpsLabel("Sin señal hace $ago", "Sin señal", true, "Se perdió la señal del GPS. El registro continuará solo cuando vuelva.")
        }
        t.gps == GpsStatus.WEAK -> GpsLabel(
            "Señal débil (±${fix.accuracy?.toInt() ?: 0} m)", "Señal débil", true,
            if (preciseGranted) {
                "La precisión es baja: salga a un lugar abierto. Mientras tanto no se guardan puntos de la ruta."
            } else {
                "La app solo tiene la ubicación aproximada. Active «Ubicación precisa» en los permisos de la app."
            },
        )
        else -> GpsLabel(Fmt.coords(fix.latitude, fix.longitude), "GPS activo", false)
    }
}
