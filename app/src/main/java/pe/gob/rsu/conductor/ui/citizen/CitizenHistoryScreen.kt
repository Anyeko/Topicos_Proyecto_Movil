package pe.gob.rsu.conductor.ui.citizen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.CitizenTourSummary
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.RatingBadge
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import java.time.YearMonth

data class CitizenHistoryState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val month: YearMonth = YearMonth.now(),
    val items: List<CitizenTourSummary> = emptyList(),
    val error: String? = null,
) {
    /** Los seis últimos meses. */
    val months: List<YearMonth> get() = (0..5).map { YearMonth.now().minusMonths(it.toLong()) }
}

class CitizenHistoryViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CitizenHistoryState())
    val state: StateFlow<CitizenHistoryState> = _state.asStateFlow()

    init {
        load(first = true)

        // Al cambiar de zona el historial pasa a ser el de la zona nueva.
        viewModelScope.launch {
            container.session.citizen.map { it?.zone?.id }.distinctUntilChanged().drop(1).collect { load(first = true) }
        }
    }

    fun refresh() = load(first = false)

    /** Al volver de calificar: se actualiza el promedio sin mostrar el indicador. */
    fun reload() = load(first = false, silent = true)

    fun selectMonth(month: YearMonth) {
        _state.update { it.copy(month = month) }
        load(first = true)
    }

    private fun load(first: Boolean, silent: Boolean = false) {
        _state.update { it.copy(loading = first, refreshing = !first && !silent) }
        val month = _state.value.month
        viewModelScope.launch {
            try {
                val items = container.citizens.tours(month)
                _state.update { it.copy(loading = false, refreshing = false, items = items, error = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, refreshing = false, items = if (first) emptyList() else it.items, error = if (first || it.items.isEmpty()) e.message else null) }
            }
        }
    }
}

/** «Historial de recorridos»: los que ya terminaron en la zona del vecino, con cómo los calificaron los vecinos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CitizenHistoryScreen(onOpen: (Long) -> Unit) {
    val vm = appViewModel { CitizenHistoryViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()

    // Al volver (por ejemplo, después de calificar) el promedio de cada recorrido se actualiza.
    LifecycleResumeEffect(Unit) {
        vm.reload()
        onPauseOrDispose { }
    }

    PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            GradientHeader(Modifier.fillMaxWidth()) {
                Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp)) {
                    T("Historial de recorridos", 24, FontWeight.ExtraBold, Color.White, lineHeight = 30)
                    T("Por dónde pasó el camión en su zona", 13, FontWeight.SemiBold, Color.White.copy(alpha = 0.75f))
                    Spacer(Modifier.height(12.dp))
                    MonthChip(s.month, s.months, vm::selectMonth)
                }
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.height(4.dp))
                when {
                    s.loading -> Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                    s.error != null -> EmptyState(Icons.Rounded.History, "No se pudo cargar el historial", s.error!!)
                    s.items.isEmpty() -> EmptyState(Icons.Rounded.History, "Sin recorridos", "No hay recorridos finalizados en su zona en ${Fmt.monthYear(s.month)}.")
                    else -> s.items.forEach { HistoryCard(it, onClick = { onOpen(it.id) }) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MonthChip(selected: YearMonth, months: List<YearMonth>, onSelect: (YearMonth) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        val shape = RoundedCornerShape(50)
        Row(
            Modifier.clip(shape).background(Color.White.copy(alpha = 0.16f)).border(1.dp, Color.White.copy(alpha = 0.4f), shape)
                .clickable { open = true }.padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = Color.White, modifier = Modifier.size(18.dp))
            T(Fmt.monthYear(selected), 15, FontWeight.ExtraBold, Color.White)
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = RsuColors.Surface) {
            months.forEach { m ->
                DropdownMenuItem(text = { T(Fmt.monthYear(m), 14, FontWeight.Bold) }, onClick = { open = false; onSelect(m) })
            }
        }
    }
}

@Composable
private fun HistoryCard(t: CitizenTourSummary, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().clickable(onClick = onClick), radius = 20.dp) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CalendarMonth, null, tint = RsuColors.Brand, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    T(Fmt.dateNumeric(t.localDate), 17, FontWeight.ExtraBold)
                    StatusChip("Finalizado", Tone.Ok, Icons.Rounded.Check)
                }
                T("Zona: ${t.zone.name}", 13, FontWeight.SemiBold, RsuColors.Text, maxLines = 1)
                T("Turno: ${t.schedule.name}", 13, FontWeight.SemiBold, RsuColors.Text, maxLines = 1)
                RatingBadge(t.rating.average, t.rating.count)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = RsuColors.Soft)
        }
    }
}
