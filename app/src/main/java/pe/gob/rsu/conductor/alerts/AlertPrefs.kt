package pe.gob.rsu.conductor.alerts

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Lo que el vecino configuró en su teléfono. La casa exacta se queda aquí: al servidor solo se le envía una ubicación aproximada
 * ([Proximity.roundHome]) cuando activa el aviso «se acerca el camión», que vive en el servidor.
 */
data class AlertState(
    /** Dónde vive (latitud, longitud), tomado de su ubicación una vez; null si todavía no lo marcó. */
    val home: Pair<Double, Double>? = null,
    val reminder: ReminderLead = ReminderLead.OFF,
    /** Los próximos días de recolección de su zona (para programar el recordatorio sin consultar al servidor). */
    val upcoming: List<UpcomingPickup> = emptyList(),
)

/** Guarda [AlertState] en el teléfono (SharedPreferences) y lo expone como flujo para la pantalla y el servicio. */
class AlertPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AlertState> = _state.asStateFlow()

    private fun read(): AlertState {
        val lat = prefs.getString(HOME_LAT, null)?.toDoubleOrNull()
        val lng = prefs.getString(HOME_LNG, null)?.toDoubleOrNull()
        return AlertState(
            home = if (lat != null && lng != null) lat to lng else null,
            reminder = ReminderLead.of(prefs.getString(REMINDER, null)),
            upcoming = prefs.getString(UPCOMING, "").orEmpty().split(';').mapNotNull { if (it.isBlank()) null else UpcomingPickup.decode(it) },
        )
    }

    fun setHome(lat: Double, lng: Double) {
        prefs.edit().putString(HOME_LAT, lat.toString()).putString(HOME_LNG, lng.toString()).apply()
        _state.update { it.copy(home = lat to lng) }
    }

    fun setReminder(lead: ReminderLead) {
        prefs.edit().putString(REMINDER, lead.key).apply()
        _state.update { it.copy(reminder = lead) }
    }

    fun setUpcoming(pickups: List<UpcomingPickup>) {
        prefs.edit().putString(UPCOMING, pickups.joinToString(";") { it.encode() }).apply()
        _state.update { it.copy(upcoming = pickups) }
    }

    /** Borra todo (al cerrar sesión: lo del vecino anterior no debe quedar para el siguiente). */
    fun clear() {
        prefs.edit().clear().apply()
        _state.value = AlertState()
    }

    private companion object {
        const val FILE = "rsu_alerts"
        const val HOME_LAT = "home_lat"
        const val HOME_LNG = "home_lng"
        const val REMINDER = "reminder"
        const val UPCOMING = "upcoming"
    }
}
