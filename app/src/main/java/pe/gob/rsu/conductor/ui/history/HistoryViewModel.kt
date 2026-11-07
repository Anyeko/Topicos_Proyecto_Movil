package pe.gob.rsu.conductor.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.HistorySummary
import pe.gob.rsu.conductor.data.model.TourDetail
import pe.gob.rsu.conductor.data.model.TourSummary
import pe.gob.rsu.conductor.data.repo.ApiException
import java.time.YearMonth

data class HistoryState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val month: YearMonth = YearMonth.now(),
    val items: List<TourSummary> = emptyList(),
    val summary: HistorySummary = HistorySummary(),
    val zone: String? = null,
    val error: String? = null,
) {
    val zones: List<String> get() = items.map { it.zone.name }.distinct().sorted()
    val visible: List<TourSummary> get() = if (zone == null) items else items.filter { it.zone.name == zone }
    val months: List<YearMonth> get() = (0..5).map { YearMonth.now().minusMonths(it.toLong()) }
}

class HistoryViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(HistoryState())
    val state: StateFlow<HistoryState> = _state.asStateFlow()

    init {
        load(first = true)
    }

    fun refresh() = load(first = false)

    fun selectMonth(month: YearMonth) {
        _state.update { it.copy(month = month, zone = null) }
        load(first = true)
    }

    fun selectZone(zone: String?) = _state.update { it.copy(zone = zone) }

    private fun load(first: Boolean) {
        _state.update { it.copy(loading = first, refreshing = !first) }
        val month = _state.value.month
        viewModelScope.launch {
            try {
                val response = container.repository.history(month)
                _state.update { it.copy(loading = false, refreshing = false, items = response.data, summary = response.summary, error = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, refreshing = false, items = emptyList(), error = e.message) }
            }
        }
    }
}

data class TourDetailState(
    val loading: Boolean = true,
    val detail: TourDetail? = null,
    val error: String? = null,
)

class TourDetailViewModel(private val container: AppContainer, private val tourId: Long) : ViewModel() {
    private val _state = MutableStateFlow(TourDetailState())
    val state: StateFlow<TourDetailState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                _state.update { it.copy(loading = false, detail = container.repository.tourDetail(tourId)) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }
}
