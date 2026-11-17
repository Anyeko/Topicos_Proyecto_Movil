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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.Citizen
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import java.time.LocalDate
import java.time.YearMonth

data class CitizenProgramsState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val month: YearMonth = YearMonth.now(),
    val items: List<CitizenProgramming> = emptyList(),
    val error: String? = null,
) {
    /** Los meses que se pueden mirar: los dos últimos, el actual y los tres que vienen (la programación se arma por adelantado). */
    val months: List<YearMonth> get() = (-2..3).map { YearMonth.now().plusMonths(it.toLong()) }
}

class CitizenProgramsViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CitizenProgramsState())
    val state: StateFlow<CitizenProgramsState> = _state.asStateFlow()

    /** El vecino con la sesión abierta (su zona va en el título). */
    val citizen: StateFlow<Citizen?> = container.session.citizen.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        load(first = true)

        // Si el vecino cambia de zona (en el perfil), las programaciones que se ven dejan de ser las de la zona anterior: se vuelven a pedir.
        viewModelScope.launch {
            container.session.citizen.map { it?.zone?.id }.distinctUntilChanged().drop(1).collect { load(first = true) }
        }
    }

    fun refresh() = load(first = false)

    fun selectMonth(month: YearMonth) {
        _state.update { it.copy(month = month) }
        load(first = true)
    }

    private fun load(first: Boolean) {
        _state.update { it.copy(loading = first, refreshing = !first) }
        val month = _state.value.month
        viewModelScope.launch {
            try {
                val items = container.citizens.programmings(month)
                _state.update { it.copy(loading = false, refreshing = false, items = items, error = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, refreshing = false, items = if (first) emptyList() else it.items, error = if (first || it.items.isEmpty()) e.message else null) }
            }
        }
    }
}

/** Cómo se muestra el estado de una programación: «En curso» si el camión ya salió, o el estado que tiene. */
internal fun statusOf(p: CitizenProgramming): Pair<String, Tone> = when {
    p.liveTour != null -> "En curso" to Tone.Ok
    p.isFinished -> "Finalizado" to Tone.Gray
    p.isRescheduled -> "Reprogramado" to Tone.Warn
    else -> "Programado" to Tone.Brand
}

/** «Programaciones de mi zona»: cuándo pasa el camión por la zona del vecino (por turno, no por hora) y cómo va el de hoy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CitizenProgramsScreen(onOpen: (Long) -> Unit, onChangeZone: () -> Unit) {
    val vm = appViewModel { CitizenProgramsViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val citizen by vm.citizen.collectAsStateWithLifecycle()
    val zone = citizen?.zone

    PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            GradientHeader(Modifier.fillMaxWidth()) {
                Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp)) {
                    T("Programaciones de mi zona", 24, FontWeight.ExtraBold, Color.White, lineHeight = 30)
                    Row(
                        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onChangeZone).padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Place, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                        T(zone?.name ?: "Elija su zona", 14, FontWeight.SemiBold, Color.White.copy(alpha = 0.85f))
                        T("· Cambiar", 13, FontWeight.ExtraBold, Color.White)
                    }
                    Spacer(Modifier.height(12.dp))
                    MonthChip(s.month, s.months, vm::selectMonth)
                }
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.height(4.dp))
                when {
                    s.loading -> Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                    s.error != null -> EmptyState(Icons.Rounded.CalendarMonth, "No se pudieron cargar las programaciones", s.error!!)
                    s.items.isEmpty() -> EmptyState(Icons.Rounded.CalendarMonth, "Sin programaciones", "Su zona no tiene recorridos programados en ${Fmt.monthYear(s.month)}.")
                    else -> {
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            T("${s.items.size} ${if (s.items.size == 1) "día" else "días"} con recorrido", 12, FontWeight.Bold, RsuColors.Muted)
                            T("El turno es el horario en que puede pasar", 12, FontWeight.Medium, RsuColors.Soft)
                        }
                        s.items.forEach { ProgramCard(it, onClick = { onOpen(it.id) }) }
                    }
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

/** La insignia con el día («30 OCT 2026») que también usa el detalle. */
@Composable
internal fun DateBadge(date: LocalDate, modifier: Modifier = Modifier) {
    Column(
        modifier.size(width = 58.dp, height = 68.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(RsuColors.BrandDeep, RsuColors.Brand))),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        T(date.dayOfMonth.toString(), 25, FontWeight.ExtraBold, Color.White, lineHeight = 28)
        T(Fmt.monthShort(date), 11, FontWeight.ExtraBold, Color.White.copy(alpha = 0.9f), lineHeight = 13)
        T(date.year.toString(), 10, FontWeight.Bold, Color.White.copy(alpha = 0.8f), lineHeight = 12)
    }
}

@Composable
private fun ProgramCard(p: CitizenProgramming, onClick: () -> Unit) {
    val (label, tone) = statusOf(p)
    AppCard(Modifier.fillMaxWidth().clickable(onClick = onClick), radius = 20.dp) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            DateBadge(p.localDate)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // La fecha ocupa su línea completa: con el estado al lado («Reprogramado») se cortaba.
                T("${Fmt.weekday(p.localDate)}, ${Fmt.dateNumeric(p.localDate)}", 16, FontWeight.ExtraBold, maxLines = 1)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Rounded.Schedule, null, tint = RsuColors.Muted, modifier = Modifier.size(16.dp))
                        Column {
                            T("Turno: ${p.schedule.name}", 13, FontWeight.Bold, RsuColors.Text, lineHeight = 17)
                            T("(${Fmt.range(p.schedule.start, p.schedule.end)})", 12, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 15)
                        }
                    }
                    StatusChip(label, tone)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = RsuColors.Soft)
        }
    }
}
