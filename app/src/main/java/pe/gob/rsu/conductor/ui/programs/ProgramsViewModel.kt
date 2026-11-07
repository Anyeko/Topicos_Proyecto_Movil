package pe.gob.rsu.conductor.ui.programs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.repo.ApiException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

enum class ProgramFilter(val label: String) { All("Todas"), Week("Esta semana"), Month("Este mes") }

/** Programaciones de una misma semana. */
data class WeekGroup(val title: String, val items: List<Programming>)

data class ProgramsState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val items: List<Programming> = emptyList(),
    val filter: ProgramFilter = ProgramFilter.All,
    val error: String? = null,
    val selected: Programming? = null,
) {
    val monthCount: Int
        get() = items.count { YearMonth.from(it.localDate) == YearMonth.now() }

    val groups: List<WeekGroup>
        get() {
            val today = LocalDate.now()
            val currentWeek = today.with(DayOfWeek.MONDAY)
            val visible = items.filter {
                when (filter) {
                    ProgramFilter.All -> true
                    ProgramFilter.Week -> it.localDate.with(DayOfWeek.MONDAY) == currentWeek
                    ProgramFilter.Month -> YearMonth.from(it.localDate) == YearMonth.from(today)
                }
            }.sortedBy { it.localDate }
            return visible.groupBy { it.localDate.with(DayOfWeek.MONDAY) }.map { (start, list) ->
                val weeks = ChronoUnit.WEEKS.between(currentWeek, start)
                val title = when (weeks) {
                    0L -> "ESTA SEMANA"
                    1L -> "PRÓXIMA SEMANA"
                    else -> "SEMANA DEL " + pe.gob.rsu.conductor.util.Fmt.weekRange(start).uppercase()
                }
                WeekGroup(title, list)
            }
        }
}

class ProgramsViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(ProgramsState())
    val state: StateFlow<ProgramsState> = _state.asStateFlow()

    init {
        load(first = true)
    }

    fun refresh() = load(first = false)

    private fun load(first: Boolean) {
        _state.update { it.copy(loading = first && it.items.isEmpty(), refreshing = !first) }
        viewModelScope.launch {
            try {
                val items = container.repository.upcoming()
                _state.update { it.copy(loading = false, refreshing = false, items = items, error = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, refreshing = false, error = if (it.items.isEmpty()) e.message else null) }
            }
        }
    }

    fun setFilter(filter: ProgramFilter) = _state.update { it.copy(filter = filter) }
    fun select(programming: Programming?) = _state.update { it.copy(selected = programming) }
}
