package pe.gob.rsu.conductor.ui.citizen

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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.TourFollow
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.StarRow
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt

/** Cuántos caracteres admite el comentario (el sistema acepta hasta 300). */
const val MAX_COMMENT = 300

/** La frase que acompaña a cada cantidad de estrellas. */
fun starsLabel(stars: Int): String = when (stars) {
    1 -> "Muy malo"
    2 -> "Malo"
    3 -> "Regular"
    4 -> "Bueno"
    5 -> "Excelente"
    else -> "Toque las estrellas para calificar"
}

data class RateState(
    val loading: Boolean = true,
    /** Los datos del recorrido que se califica (sin su ruta). */
    val tour: TourFollow? = null,
    val stars: Int = 0,
    val comment: String = "",
    val sending: Boolean = false,
    val error: String? = null,
) {
    /** Ya había calificado: se corrige en vez de crear otra. */
    val isEdit: Boolean get() = tour?.rating?.mine != null
    val canSend: Boolean get() = tour != null && tour.canRate && stars in 1..5 && !sending
}

class RateViewModel(private val container: AppContainer, private val tourId: Long) : ViewModel() {
    private val _state = MutableStateFlow(RateState())
    val state: StateFlow<RateState> = _state.asStateFlow()

    /** Se emite cuando la calificación se envió. */
    val done = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                // Solo hacen falta los datos del recorrido, no su ruta: se pide «después del último punto posible».
                val tour = container.citizens.follow(tourId, Long.MAX_VALUE)
                val mine = tour.rating.mine
                _state.update { it.copy(loading = false, tour = tour, stars = mine?.stars ?: 0, comment = mine?.comment.orEmpty()) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    fun onStars(value: Int) = _state.update { it.copy(stars = value, error = null) }

    fun onComment(value: String) = _state.update { it.copy(comment = value.take(MAX_COMMENT), error = null) }

    fun send() {
        val s = _state.value
        if (!s.canSend) return
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            try {
                container.citizens.rate(tourId, s.stars, s.comment)
                _state.update { it.copy(sending = false) }
                done.emit(Unit)
            } catch (e: ApiException) {
                _state.update { it.copy(sending = false, error = e.message) }
            }
        }
    }
}

/** «Calificar servicio»: de 1 a 5 estrellas y un comentario opcional, cuando el recorrido de la zona ya terminó. */
@Composable
fun RateScreen(tourId: Long, onBack: () -> Unit, onDone: () -> Unit) {
    val vm = appViewModel(key = "rate_$tourId") { RateViewModel(it, tourId) }
    val s by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.done.collect { onDone() } }

    Box(Modifier.fillMaxSize().background(RsuColors.Bg)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()) {
            CitizenTopBar("Calificar servicio", onBack)

            when {
                s.loading -> Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                s.tour == null -> EmptyState(Icons.Rounded.Route, "No se pudo cargar el recorrido", s.error ?: "Intente de nuevo.")
                else -> {
                    val tour = s.tour!!
                    Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(22.dp))
                        Box(Modifier.size(84.dp).clip(CircleShape).background(RsuColors.OkBg), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = RsuColors.Ok, modifier = Modifier.size(64.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        T("¡Recorrido finalizado!", 24, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 30)
                        T("Gracias por su colaboración", 15, FontWeight.SemiBold, RsuColors.Muted, align = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))

                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RsuColors.Brand50).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DataLine(Icons.Rounded.CalendarMonth, "Fecha", Fmt.dateNumeric(tour.localDate))
                            DataLine(Icons.Rounded.Schedule, "Turno", Fmt.shift(tour.schedule.name, tour.schedule.start, tour.schedule.end))
                            DataLine(Icons.Rounded.LocalShipping, "Vehículo", "${tour.vehicle.name} (${tour.vehicle.plate})")
                        }

                        Spacer(Modifier.height(22.dp))
                        T("¿Cómo califica el servicio de ese día?", 17, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 22)
                        Spacer(Modifier.height(12.dp))
                        StarRow(s.stars.toDouble(), size = 44.dp, spacing = 6.dp, onSelect = vm::onStars)
                        Spacer(Modifier.height(6.dp))
                        T(starsLabel(s.stars), 13, FontWeight.ExtraBold, if (s.stars == 0) RsuColors.Muted else RsuColors.Brand700)

                        Spacer(Modifier.height(18.dp))
                        OutlinedTextField(
                            value = s.comment, onValueChange = vm::onComment, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 5,
                            shape = RoundedCornerShape(16.dp), enabled = !s.sending,
                            placeholder = { T("Escriba su comentario (opcional)…", 14, FontWeight.Medium, RsuColors.Soft) },
                            supportingText = { T("${s.comment.length} / $MAX_COMMENT", 11, FontWeight.SemiBold, RsuColors.Muted) },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Default),
                            colors = fieldColors(),
                        )

                        if (s.error != null) {
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.BadBg).padding(12.dp)) {
                                T(s.error!!, 13, FontWeight.SemiBold, RsuColors.BadDark, lineHeight = 18)
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        BigButton(
                            text = if (s.sending) "Enviando…" else if (s.isEdit) "Actualizar valoración" else "Enviar valoración",
                            onClick = vm::send, style = if (s.canSend) ButtonStyle.Brand else ButtonStyle.Off,
                        )
                        if (!tour.canRate) {
                            Spacer(Modifier.height(8.dp))
                            T("Solo se puede calificar un recorrido que ya terminó.", 12, FontWeight.SemiBold, RsuColors.Muted, align = TextAlign.Center)
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DataLine(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(20.dp))
        T(buildLabel(label, value), 14, FontWeight.Medium, lineHeight = 19)
    }
}

private fun buildLabel(label: String, value: String) = androidx.compose.ui.text.buildAnnotatedString {
    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.ExtraBold))
    append("$label: ")
    pop()
    append(value)
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = RsuColors.Brand, unfocusedBorderColor = RsuColors.FieldLine,
    focusedContainerColor = RsuColors.Surface, unfocusedContainerColor = RsuColors.Field,
    disabledContainerColor = RsuColors.Field, disabledBorderColor = RsuColors.FieldLine,
    focusedTextColor = RsuColors.Ink, unfocusedTextColor = RsuColors.Ink, disabledTextColor = RsuColors.Muted,
    cursorColor = RsuColors.Brand,
)

/** La barra de arriba de las pantallas del ciudadano: flecha para volver y el título, sobre el degradado de la app. */
@Composable
internal fun CitizenTopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    pe.gob.rsu.conductor.ui.components.GradientHeader(Modifier.fillMaxWidth(), bottomRadius = 24.dp) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", tint = Color.White)
            }
            T(title, 20, FontWeight.ExtraBold, Color.White, modifier = Modifier.weight(1f), maxLines = 1)
            trailing()
        }
    }
}
