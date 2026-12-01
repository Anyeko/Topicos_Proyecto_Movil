package pe.gob.rsu.conductor.ui.citizen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pe.gob.rsu.conductor.alerts.MonthGrid
import pe.gob.rsu.conductor.data.model.CitizenProgramming
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import java.time.LocalDate
import java.time.YearMonth

/** El color con el que se marca un día según el estado de su programación. */
@Composable
private fun dayColor(tone: Tone): Color = when (tone) {
    Tone.Ok -> RsuColors.Ok
    Tone.Warn -> RsuColors.Warn
    Tone.Gray -> RsuColors.Muted
    else -> RsuColors.Brand
}

/**
 * El calendario del mes de la zona: los días en que el camión puede pasar van marcados con el color de su estado (programado, en curso,
 * finalizado o reprogramado). Al tocar un día se ven sus programaciones debajo, y de ahí se abre el detalle.
 */
@Composable
internal fun ZoneCalendar(month: YearMonth, items: List<CitizenProgramming>, onOpen: (Long) -> Unit) {
    val today = LocalDate.now()
    val byDate = remember(items) { items.groupBy { it.localDate } }
    var picked by rememberSaveable(month.toString()) { mutableStateOf<String?>(null) }
    // Sin elegir ninguno: hoy si pasa el camión, o el primer día con recorrido del mes.
    val selected = picked?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today.takeIf { byDate.containsKey(it) } ?: byDate.keys.minOrNull()

    AppCard(Modifier.fillMaxWidth(), radius = 22.dp) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                listOf("L", "M", "M", "J", "V", "S", "D").forEach { day ->
                    T(day, 11, FontWeight.ExtraBold, RsuColors.Soft, Modifier.weight(1f), align = TextAlign.Center)
                }
            }
            MonthGrid.weeks(month).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                            if (date != null) DayCell(date, byDate[date].orEmpty(), isToday = date == today, isSelected = date == selected) {
                                picked = date.toString()
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Legend("Programado", RsuColors.Brand)
                Legend("En curso", RsuColors.Ok)
                Legend("Finalizado", RsuColors.Muted)
                Legend("Reprogramado", RsuColors.Warn)
            }
        }
    }

    val ofDay = selected?.let { byDate[it] }.orEmpty()
    if (selected != null && ofDay.isNotEmpty()) {
        T(Fmt.dateLong(selected).uppercase(), 11, FontWeight.ExtraBold, RsuColors.Soft, letterSpacing = 1f)
        ofDay.forEach { ProgramCard(it, onClick = { onOpen(it.id) }) }
    } else {
        T("Toque un día marcado para ver su programación.", 12, FontWeight.SemiBold, RsuColors.Muted)
    }
}

@Composable
private fun DayCell(date: LocalDate, programmings: List<CitizenProgramming>, isToday: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    val marked = programmings.isNotEmpty()
    val color = programmings.firstOrNull()?.let { dayColor(statusOf(it).second) }
    val shape = RoundedCornerShape(12.dp)
    var modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
    modifier = when {
        isSelected && color != null -> modifier.background(color)
        marked && color != null -> modifier.background(color.copy(alpha = 0.16f))
        else -> modifier
    }
    if (isToday) modifier = modifier.border(2.dp, RsuColors.Brand, shape)
    if (marked) modifier = modifier.clickable(onClick = onClick)

    Box(modifier, contentAlignment = Alignment.Center) {
        T(
            date.dayOfMonth.toString(), 13, if (marked || isToday) FontWeight.ExtraBold else FontWeight.Medium,
            if (isSelected && color != null) Color.White else if (marked) RsuColors.Ink else RsuColors.Muted, align = TextAlign.Center,
        )
        // Más de un recorrido el mismo día (dos turnos): un puntito lo indica.
        if (programmings.size > 1) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(5.dp).clip(CircleShape).background(if (isSelected) Color.White else RsuColors.Ink))
        }
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        T(label, 10, FontWeight.Bold, RsuColors.Muted)
    }
}
