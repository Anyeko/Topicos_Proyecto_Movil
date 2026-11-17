package pe.gob.rsu.conductor.ui.follow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.FollowPoint
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.util.FollowMerge
import java.time.LocalTime

/** Quién sigue el recorrido: el ciudadano (el de su zona, y lo califica) o el ayudante (el de su cuadrilla, solo mira). */
enum class FollowKind { CITIZEN, STAFF }

data class FollowState(
    val loading: Boolean = true,
    /** Lo último que dijo el sistema del recorrido (sin los puntos: esos van sumados en [points]). */
    val tour: TourFollow? = null,
    val points: List<FollowPoint> = emptyList(),
    /** No se pudo consultar la última vez: se sigue mostrando lo que ya había y se reintenta. */
    val offline: Boolean = false,
    val error: String? = null,
    /** Cuándo llegó [tour] (para seguir contando el reloj entre una consulta y la siguiente). */
    val fetchedAtMillis: Long = 0,
    val updatedAt: LocalTime? = null,
)

/**
 * Sigue un recorrido en vivo o ya terminado. Cada consulta pide solo los puntos que faltan (`after` = el último que se tiene) y los suma
 * a los anteriores; la pantalla repite la consulta cada 5 segundos mientras el recorrido siga en curso. Es la última posición que
 * guardó la app del conductor, no una ubicación en tiempo real.
 */
class FollowViewModel(private val container: AppContainer, private val tourId: Long, private val kind: FollowKind) : ViewModel() {
    private val _state = MutableStateFlow(FollowState())
    val state: StateFlow<FollowState> = _state.asStateFlow()

    private var busy = false

    private suspend fun fetch(after: Long): TourFollow = when (kind) {
        FollowKind.CITIZEN -> container.citizens.follow(tourId, after)
        FollowKind.STAFF -> container.repository.track(tourId, after)
    }

    /** Consulta lo nuevo del recorrido. Si todavía hay una consulta en marcha no hace nada. */
    fun refresh() {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                var points = _state.value.points
                var response = fetch(FollowMerge.lastId(points))
                points = FollowMerge.merge(points, response.points)

                // Si la respuesta no alcanzó a traer todos los puntos, se piden enseguida los que faltan (con un tope por si algo falla).
                var guard = 0
                while (response.hasMore && guard++ < MAX_EXTRA_REQUESTS) {
                    response = fetch(FollowMerge.lastId(points))
                    points = FollowMerge.merge(points, response.points)
                }

                _state.update {
                    it.copy(
                        loading = false, tour = response.copy(points = emptyList()), points = points, offline = false, error = null,
                        fetchedAtMillis = System.currentTimeMillis(), updatedAt = LocalTime.now(),
                    )
                }
            } catch (e: ApiException) {
                // Sin conexión no se pierde lo que ya se veía: solo si nunca se pudo cargar se muestra el error.
                _state.update { it.copy(loading = false, offline = true, error = if (it.tour == null) e.message else null) }
            } finally {
                busy = false
            }
        }
    }

    private companion object {
        const val MAX_EXTRA_REQUESTS = 10
    }
}
