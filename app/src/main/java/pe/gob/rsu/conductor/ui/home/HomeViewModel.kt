package pe.gob.rsu.conductor.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.ActiveTour
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.util.Fmt
import java.time.LocalTime

data class HomeState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val driver: Driver? = null,
    val today: Programming? = null,
    val upcoming: List<Programming> = emptyList(),
    val error: String? = null,
    val offline: Boolean = false,
    val updatedAt: LocalTime? = null,
    /** Comprobando la asistencia justo antes de iniciar. */
    val checking: Boolean = false,
    val showValidate: Boolean = false,
    val starting: Boolean = false,
)

sealed interface HomeEvent {
    data class Message(val text: String) : HomeEvent

    /** El recorrido empezó: hay que arrancar el servicio de ubicación y abrir la pantalla del recorrido. */
    data class TourStarted(val zone: String) : HomeEvent
}

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private var autoResumed = false
    private var busy = false

    init {
        load(silent = false)
    }

    /** Pull to refresh y el botón «Actualizado». */
    fun refresh() = load(silent = true, showSpinner = true)

    /** Al volver a la pantalla: actualiza sin mostrar el indicador. */
    fun reload() {
        if (!busy) load(silent = true)
    }

    private fun load(silent: Boolean, showSpinner: Boolean = false) {
        busy = true
        if (!silent) _state.update { it.copy(loading = true) }
        if (showSpinner) _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            try {
                val driver = container.session.driver.first()
                val today = container.repository.today()
                val upcoming = runCatching { container.repository.upcoming() }.getOrDefault(_state.value.upcoming)
                _state.update {
                    it.copy(
                        loading = false, refreshing = false, driver = driver, today = today, upcoming = upcoming,
                        error = null, offline = false, updatedAt = LocalTime.now(),
                    )
                }
                resumeIfNeeded(today)
            } catch (e: ApiException) {
                _state.update {
                    it.copy(loading = false, refreshing = false, offline = true, error = if (it.today == null) e.message else null)
                }
                if (showSpinner) message(e.message ?: "No se pudo actualizar.")
            } finally {
                busy = false
            }
        }
    }

    /** Si la app se cerró en medio de un recorrido, se retoma sola al abrirla. */
    private suspend fun resumeIfNeeded(today: Programming?) {
        val tour = today?.activeTour ?: return
        if (autoResumed) return
        autoResumed = true
        if (!container.tracking.state.value.active) {
            container.tracking.begin(tour.id, today.id, today.zone.name, Fmt.millis(tour.startedAt), today.zone.outline)
        }
        _events.emit(HomeEvent.TourStarted(today.zone.name))
    }

    /** Botón «Volver al recorrido». */
    fun resumeTour() {
        val today = _state.value.today ?: return
        val tour = today.activeTour ?: return
        if (!container.tracking.state.value.active) {
            container.tracking.begin(tour.id, today.id, today.zone.name, Fmt.millis(tour.startedAt), today.zone.outline)
        }
        _events.tryEmit(HomeEvent.TourStarted(today.zone.name))
    }

    /** «Iniciar recorrido»: vuelve a consultar la asistencia y, si todos están presentes, pide la confirmación. */
    fun requestStart() {
        if (_state.value.checking || _state.value.starting) return
        _state.update { it.copy(checking = true) }
        viewModelScope.launch {
            try {
                val today = container.repository.today()
                _state.update { it.copy(today = today, checking = false, updatedAt = LocalTime.now(), offline = false) }
                when {
                    today == null -> message("No tiene una programación para hoy.")
                    today.canStart -> _state.update { it.copy(showValidate = true) }
                    else -> message(today.blockedReason ?: "Todavía no puede iniciar el recorrido.")
                }
            } catch (e: ApiException) {
                _state.update { it.copy(checking = false) }
                message(e.message ?: "No se pudo comprobar la asistencia.")
            }
        }
    }

    fun dismissValidate() = _state.update { it.copy(showValidate = false) }

    fun locationDenied() {
        _state.update { it.copy(showValidate = false) }
        message("Para registrar el recorrido la app necesita el permiso de ubicación.")
    }

    /** «Aceptar» en el diálogo de asistencia: inicia el recorrido en el sistema y empieza a registrar la ubicación. */
    fun confirmStart() {
        val today = _state.value.today ?: return
        _state.update { it.copy(starting = true, showValidate = false) }
        viewModelScope.launch {
            try {
                val tour = container.repository.startTour(today.id)
                val startedAt = Fmt.millis(tour.startedAt)
                container.session.saveActiveTour(ActiveTour(tour.id, today.id, startedAt, today.zone.name))
                container.tracking.begin(tour.id, today.id, today.zone.name, startedAt, today.zone.outline)
                _state.update { it.copy(starting = false) }
                _events.emit(HomeEvent.TourStarted(today.zone.name))
            } catch (e: ApiException) {
                _state.update { it.copy(starting = false) }
                message(e.message ?: "No se pudo iniciar el recorrido.")
            }
        }
    }

    private fun message(text: String) {
        _events.tryEmit(HomeEvent.Message(text))
    }
}
