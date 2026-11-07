package pe.gob.rsu.conductor.ui.history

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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Place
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.gob.rsu.conductor.data.model.TourSummary
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.components.pullUp
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onOpenTour: (Long) -> Unit) {
    val vm = appViewModel { HistoryViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()

    PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            GradientHeader(Modifier.fillMaxWidth(), bottomRadius = 30.dp) {
                Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 64.dp)) {
                    T("Historial", 24, FontWeight.ExtraBold, Color.White, lineHeight = 30)
                    T("Recorridos que ya realizó", 13, FontWeight.SemiBold, Color.White.copy(alpha = 0.75f))
                }
            }
            Row(Modifier.fillMaxWidth().pullUp(46.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Kpi(s.summary.tours.toString(), "Recorridos", RsuColors.Brand, Modifier.weight(1f))
                Kpi(Fmt.hoursTotal(s.summary.seconds), "En ruta", RsuColors.Ink, Modifier.weight(1f))
                Kpi(Fmt.km(s.summary.distanceM).replace(",0 km", " km"), "Distancia", RsuColors.OkDark, Modifier.weight(1f))
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MonthChip(s.month, s.months, vm::selectMonth)
                    ZoneChip(s.zone, s.zones, vm::selectZone)
                }
                Spacer(Modifier.height(2.dp))
                when {
                    s.loading -> Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                    s.error != null -> EmptyState(Icons.Rounded.History, "No se pudo cargar el historial", s.error!!)
                    s.visible.isEmpty() -> EmptyState(Icons.Rounded.History, "Sin recorridos", "No hay recorridos finalizados en este periodo.")
                    else -> s.visible.forEach { HistoryCard(it, onClick = { onOpenTour(it.id) }) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun Kpi(value: String, label: String, color: Color, modifier: Modifier) {
    AppCard(modifier, radius = 18.dp) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            T(value, 20, FontWeight.ExtraBold, color, lineHeight = 24, maxLines = 1)
            T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
        }
    }
}

@Composable
private fun FilterChip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(RsuColors.Surface).border(1.dp, RsuColors.FieldLine, shape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = RsuColors.Brand700, modifier = Modifier.size(14.dp))
        T(text, 12, FontWeight.ExtraBold, RsuColors.Brand700, maxLines = 1)
        Icon(Icons.Rounded.KeyboardArrowDown, null, tint = RsuColors.Brand700, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun MonthChip(selected: java.time.YearMonth, months: List<java.time.YearMonth>, onSelect: (java.time.YearMonth) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(Fmt.monthYear(selected), Icons.Rounded.CalendarMonth) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = RsuColors.Surface) {
            months.forEach { m ->
                DropdownMenuItem(text = { T(Fmt.monthYear(m), 14, FontWeight.Bold) }, onClick = { open = false; onSelect(m) })
            }
        }
    }
}

@Composable
private fun ZoneChip(selected: String?, zones: List<String>, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected ?: "Todas las zonas", null) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = RsuColors.Surface) {
            DropdownMenuItem(text = { T("Todas las zonas", 14, FontWeight.Bold) }, onClick = { open = false; onSelect(null) })
            zones.forEach { z ->
                DropdownMenuItem(text = { T(z, 14, FontWeight.Bold) }, onClick = { open = false; onSelect(z) })
            }
        }
    }
}

@Composable
private fun HistoryCard(t: TourSummary, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth().clickable(onClick = onClick), radius = 20.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                T(Fmt.dateNumeric(t.localDate), 17, FontWeight.ExtraBold)
                T("${Fmt.time(t.startedAt)} – ${Fmt.time(t.finishedAt)}", 13, FontWeight.Bold, RsuColors.Muted)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Place, null, tint = RsuColors.Brand, modifier = Modifier.size(15.dp))
                        T(t.zone.name, 13, FontWeight.Bold, maxLines = 1)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocalShipping, null, tint = RsuColors.Brand, modifier = Modifier.size(15.dp))
                        T(t.vehicle.name, 13, FontWeight.Bold, maxLines = 1)
                    }
                }
                StatusChip("Completado", Tone.Ok, Icons.Rounded.Check)
            }
        }
    }
}
