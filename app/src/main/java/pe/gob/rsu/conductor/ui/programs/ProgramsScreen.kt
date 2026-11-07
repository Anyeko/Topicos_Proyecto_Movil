package pe.gob.rsu.conductor.ui.programs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.Avatar
import pe.gob.rsu.conductor.ui.components.crewColor
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.InfoTile
import pe.gob.rsu.conductor.ui.components.SectionLabel
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgramsScreen(onGoToday: () -> Unit) {
    val vm = appViewModel { ProgramsViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        GradientHeader(Modifier.fillMaxWidth()) {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 16.dp)) {
                T("Mis programaciones", 24, FontWeight.ExtraBold, Color.White, lineHeight = 30)
                T("Su hoja de ruta · ${s.monthCount} ${if (s.monthCount == 1) "recorrido" else "recorridos"} este mes", 13, FontWeight.SemiBold, Color.White.copy(alpha = 0.75f))
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.14f)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ProgramFilter.entries.forEach { f ->
                        val on = f == s.filter
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) RsuColors.Surface else Color.Transparent)
                                .clickable { vm.setFilter(f) }.padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            T(f.label, 12, FontWeight.ExtraBold, if (on) RsuColors.Brand700 else Color.White.copy(alpha = 0.88f))
                        }
                    }
                }
            }
        }

        PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(14.dp))
                when {
                    s.loading -> Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                    s.error != null -> EmptyState(Icons.Rounded.CalendarMonth, "No se pudieron cargar las programaciones", s.error!!)
                    s.groups.isEmpty() -> EmptyState(Icons.Rounded.CalendarMonth, "Sin programaciones", "No tiene recorridos programados en este periodo.")
                    else -> s.groups.forEach { group ->
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            SectionLabel(group.title)
                            T("${group.items.size} ${if (group.items.size == 1) "recorrido" else "recorridos"}", 12, FontWeight.Bold, RsuColors.Muted)
                        }
                        group.items.forEach { p ->
                            ProgramCard(p, onClick = { vm.select(p) })
                            Spacer(Modifier.height(10.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    s.selected?.let { p ->
        ModalBottomSheet(
            onDismissRequest = { vm.select(null) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = RsuColors.Surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            ProgramDetail(p, onGoToday = { vm.select(null); onGoToday() })
        }
    }
}

@Composable
private fun ProgramCard(p: Programming, onClick: () -> Unit) {
    val isToday = p.localDate == LocalDate.now()
    AppCard(Modifier.fillMaxWidth().clickable(onClick = onClick), radius = 20.dp) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.size(width = 58.dp, height = 68.dp).clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(RsuColors.BrandDeep, RsuColors.Brand))),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                T(Fmt.weekdayShort(p.localDate), 11, FontWeight.ExtraBold, Color.White.copy(alpha = 0.85f), lineHeight = 13)
                T(p.localDate.dayOfMonth.toString(), 25, FontWeight.ExtraBold, Color.White, lineHeight = 28)
                T(Fmt.monthShort(p.localDate), 10, FontWeight.Bold, Color.White.copy(alpha = 0.85f), lineHeight = 12)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    T(p.zone.name, 17, FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    when {
                        isToday -> StatusChip("Hoy", Tone.Ok)
                        p.isRescheduled -> StatusChip("Reprogramado", Tone.Warn)
                        else -> StatusChip("Programado", Tone.Brand)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalShipping, null, tint = RsuColors.Muted, modifier = Modifier.size(14.dp))
                    T("${p.vehicle.name} · ${p.vehicle.plate}", 12, FontWeight.SemiBold, RsuColors.Muted, maxLines = 1)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Schedule, null, tint = RsuColors.Muted, modifier = Modifier.size(14.dp))
                    T("${p.schedule.name} · ${p.schedule.start} – ${p.schedule.end}", 12, FontWeight.SemiBold, RsuColors.Muted, maxLines = 1)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = RsuColors.Soft)
        }
    }
}

@Composable
private fun ProgramDetail(p: Programming, onGoToday: () -> Unit) {
    val isToday = p.localDate == LocalDate.now()
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column {
                T(Fmt.dateLong(p.localDate), 20, FontWeight.ExtraBold, lineHeight = 25)
                T(p.zone.name + (p.zone.place?.let { " · $it" } ?: ""), 13, FontWeight.SemiBold, RsuColors.Muted)
            }
            when {
                isToday -> StatusChip("Hoy", Tone.Ok)
                p.isRescheduled -> StatusChip("Reprogramado", Tone.Warn)
                else -> StatusChip("Programado", Tone.Brand)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoTile(Icons.Rounded.LocalShipping, p.vehicle.name, Modifier.weight(1f), label = "VEHÍCULO", sub = p.vehicle.plate)
            InfoTile(Icons.Rounded.Schedule, p.schedule.name, Modifier.weight(1f), label = "TURNO", sub = "${p.schedule.start} – ${p.schedule.end}")
        }
        SectionLabel("CUADRILLA")
        p.crew.forEach { m ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(m.initials, crewColor(m), 38.dp)
                Column {
                    T(if (m.you) "${m.name} (Tú)" else m.name, 14, FontWeight.ExtraBold, lineHeight = 18)
                    T(m.roleLabel, 12, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 15)
                }
            }
        }
        if (isToday) {
            Spacer(Modifier.height(4.dp))
            BigButton("Ir a Hoy", onClick = onGoToday, style = ButtonStyle.Brand, height = 52.dp, textSize = 15)
        }
    }
}
