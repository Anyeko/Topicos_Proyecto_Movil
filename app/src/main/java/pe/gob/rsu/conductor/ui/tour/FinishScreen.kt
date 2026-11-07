package pe.gob.rsu.conductor.ui.tour

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.location.TrackSnapshot
import pe.gob.rsu.conductor.location.TrackingService
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.BigIcon
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.CardDialog
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt

data class FinishState(
    val programming: Programming? = null,
    val observation: String = "",
    val showConfirm: Boolean = false,
    val submitting: Boolean = false,
    val fieldError: String? = null,
    val error: String? = null,
)

class FinishViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(FinishState())
    val state: StateFlow<FinishState> = _state.asStateFlow()
    val tracking: StateFlow<TrackSnapshot> = container.tracking.state

    /** Se emite cuando el recorrido quedó finalizado en el sistema. */
    val done = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        viewModelScope.launch {
            runCatching { container.repository.today() }.getOrNull()?.let { p -> _state.update { it.copy(programming = p) } }
        }
    }

    fun onObservation(value: String) = _state.update { it.copy(observation = value.take(MAX), fieldError = null, error = null) }

    fun appendPhrase(phrase: String) {
        val current = _state.value.observation.trim()
        onObservation(if (current.isEmpty()) phrase else "$current $phrase")
    }

    fun askConfirm() {
        if (_state.value.observation.isBlank()) {
            _state.update { it.copy(fieldError = "Escriba una observación del recorrido.") }
        } else {
            _state.update { it.copy(showConfirm = true) }
        }
    }

    fun dismissConfirm() = _state.update { it.copy(showConfirm = false) }

    fun confirm() {
        val tour = container.tracking.state.value
        if (!tour.active || _state.value.submitting) return
        _state.update { it.copy(showConfirm = false, submitting = true, error = null) }
        viewModelScope.launch {
            try {
                container.tracking.flush() // los últimos puntos van antes de cerrar el recorrido
                container.repository.finishTour(tour.tourId, _state.value.observation)
                container.session.saveActiveTour(null)
                _state.update { it.copy(submitting = false) }
                done.emit(Unit)
            } catch (e: ApiException) {
                _state.update { it.copy(submitting = false, error = e.message ?: "No se pudo finalizar el recorrido.") }
            }
        }
    }

    /** Se llama cuando la pantalla ya detuvo el servicio de ubicación. */
    fun endTracking() = container.tracking.end()

    companion object {
        const val MAX = 500
    }
}

private val PHRASES = listOf("Sin incidencias.", "Tráfico intenso.", "Vía bloqueada.", "Falla del vehículo.")

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun FinishScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val vm = appViewModel { FinishViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val t by vm.tracking.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        vm.done.collect {
            TrackingService.stop(context)
            vm.endTracking()
            onDone()
        }
    }
    val elapsed by produceState(0L, t.startedAtMillis) {
        while (t.active) {
            value = (System.currentTimeMillis() - t.startedAtMillis) / 1000
            delay(1000)
        }
    }

    Box(Modifier.fillMaxSize().background(RsuColors.Bg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            GradientHeader(Modifier.fillMaxWidth(), bottomRadius = 26.dp) {
                Row(Modifier.statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(enabled = !s.submitting, onClick = onBack), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver al recorrido", tint = Color.White)
                    }
                    T("Finalizar recorrido", 19, FontWeight.ExtraBold, Color.White)
                }
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Spacer(Modifier.height(2.dp))
                SummaryCard(s.programming, t.startedAtMillis, elapsed, t.distanceM)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row {
                            T("Observación del recorrido ", 14, FontWeight.ExtraBold)
                            T("*", 14, FontWeight.ExtraBold, RsuColors.Bad)
                        }
                        T("${s.observation.length}/${FinishViewModel.MAX}", 12, FontWeight.Bold, RsuColors.Muted)
                    }
                    OutlinedTextField(
                        value = s.observation, onValueChange = vm::onObservation, modifier = Modifier.fillMaxWidth().height(120.dp),
                        enabled = !s.submitting, shape = RoundedCornerShape(16.dp), isError = s.fieldError != null,
                        placeholder = { T("Ingrese una observación…", 14, FontWeight.Medium, RsuColors.Soft) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RsuColors.Brand, unfocusedBorderColor = RsuColors.FieldLine,
                            focusedContainerColor = RsuColors.Surface, unfocusedContainerColor = RsuColors.Surface, cursorColor = RsuColors.Brand,
                            focusedTextColor = RsuColors.Ink, unfocusedTextColor = RsuColors.Ink,
                        ),
                    )
                    if (s.fieldError != null) T(s.fieldError!!, 12, FontWeight.Bold, RsuColors.Bad)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PHRASES.forEach { phrase ->
                            val shape = RoundedCornerShape(50)
                            Box(
                                Modifier.clip(shape).background(RsuColors.Surface).border(1.dp, RsuColors.FieldLine, shape)
                                    .clickable(enabled = !s.submitting) { vm.appendPhrase(phrase) }.padding(horizontal = 12.dp, vertical = 7.dp),
                            ) { T(phrase.trimEnd('.'), 12, FontWeight.Bold, RsuColors.Text) }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RsuColors.Brand50).padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Rounded.Info, null, tint = RsuColors.Brand, modifier = Modifier.size(20.dp))
                    T("Al finalizar, la programación de hoy pasará a Finalizada y se detendrá el registro de coordenadas.", 12, FontWeight.SemiBold, RsuColors.Brand700, lineHeight = 18)
                }
                if (s.error != null) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.BadBg).padding(12.dp)) {
                        T(s.error!!, 13, FontWeight.SemiBold, RsuColors.BadDark, lineHeight = 18)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).navigationBarsPadding()) {
                BigButton(
                    text = if (s.submitting) "Finalizando…" else "Finalizar recorrido", onClick = vm::askConfirm,
                    style = if (s.submitting) ButtonStyle.Off else ButtonStyle.Brand, icon = if (s.submitting) null else Icons.Rounded.Flag,
                )
            }
        }
    }

    if (s.showConfirm) {
        CardDialog(onDismiss = vm::dismissConfirm) {
            BigIcon(Icons.Rounded.Flag, RsuColors.Brand, RsuColors.Brand50)
            Spacer(Modifier.height(16.dp))
            T("¿Finalizar recorrido?", 21, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 27)
            Spacer(Modifier.height(8.dp))
            T(
                "Una vez confirmado, se registrará la hora de finalización y se detendrá el registro de coordenadas.", 14, FontWeight.Medium,
                RsuColors.Muted, align = TextAlign.Center, lineHeight = 21,
            )
            Spacer(Modifier.height(20.dp))
            BigButton("Aceptar", onClick = vm::confirm, height = 52.dp, textSize = 15)
            Spacer(Modifier.height(10.dp))
            BigButton("Cancelar", onClick = vm::dismissConfirm, style = ButtonStyle.Ghost, height = 48.dp, textSize = 14)
        }
    }
}

@Composable
private fun SummaryCard(p: Programming?, startedAt: Long, elapsed: Long, distanceM: Double) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(Icons.Rounded.Place, "ZONA", p?.zone?.name ?: "—", null, Modifier.weight(1f))
                Tile(Icons.Rounded.LocalShipping, "VEHÍCULO", p?.vehicle?.name ?: "—", p?.vehicle?.plate, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(Icons.Rounded.Group, "AYUDANTES", p?.assistants?.joinToString("\n") { it.name } ?: "—", null, Modifier.weight(1f))
                Tile(Icons.Rounded.Schedule, "TURNO", p?.schedule?.name ?: "—", p?.schedule?.let { "${it.start} – ${it.end}" }, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T("INICIO", 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
                    T("${Fmt.dateNumeric(java.time.LocalDate.now())} · ${Fmt.timeOf(startedAt)}", 14, FontWeight.ExtraBold)
                }
                Column(Modifier.weight(1f)) {
                    T("DURACIÓN", 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
                    T("${Fmt.clock(elapsed)} · ${Fmt.km(distanceM)}", 14, FontWeight.ExtraBold)
                }
            }
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, value: String, sub: String?, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(RsuColors.Bg).padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(20.dp))
        Column {
            T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
            T(value, 14, FontWeight.ExtraBold, lineHeight = 19)
            if (sub != null) T(sub, 11, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 14)
        }
    }
}
