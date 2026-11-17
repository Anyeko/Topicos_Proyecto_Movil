package pe.gob.rsu.conductor.ui.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import pe.gob.rsu.conductor.R
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.data.model.CrewMember
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.Programming
import pe.gob.rsu.conductor.location.TrackingService
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.Avatar
import pe.gob.rsu.conductor.ui.components.crewColor
import pe.gob.rsu.conductor.ui.components.Badge
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.BigIcon
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.CardDialog
import pe.gob.rsu.conductor.ui.components.Dot
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.InfoTile
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.SectionLabel
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.BatteryOptimization
import pe.gob.rsu.conductor.util.Fmt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenTour: () -> Unit,
    onOpenTourDetail: (Long) -> Unit,
    onGoPrograms: () -> Unit,
    /** El ayudante ve la misma pantalla pero solo mira: no inicia el recorrido, lo sigue en vivo ([onFollow]). */
    assistant: Boolean = false,
    onFollow: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val vm = appViewModel { HomeViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current

    val permissions = remember { permissionsToAsk() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) vm.confirmStart() else vm.locationDenied()
    }

    fun startWithPermission() {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (ok) vm.confirmStart() else launcher.launch(permissions)
    }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is HomeEvent.Message -> snackbar.showSnackbar(event.text)
                is HomeEvent.TourStarted -> {
                    TrackingService.start(context, event.zone)
                    onOpenTour()
                }
            }
        }
    }
    // Ni bien se abre la app: si el ahorro de batería la restringe, se le ofrece al conductor desactivarlo (una vez por apertura).
    val container = remember { (context.applicationContext as RsuApp).container }
    var batteryDialog by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.reload()
        // El ahorro de batería solo le importa al conductor: es quien registra la ruta con el teléfono.
        if (!assistant && BatteryOptimization.shouldAsk(BatteryOptimization.isRestricted(context), container.batteryPromptShown)) {
            container.batteryPromptShown = true
            batteryDialog = true
        }
    }

    val today = s.today

    // Mientras falta que alguien marque asistencia, «Hoy» se actualiza solo cada 30 s (solo con la pantalla a la vista): el botón de
    // iniciar se habilita sin que el conductor tenga que deslizar para actualizar. El ayudante, además, se entera así de que el
    // conductor ya inició el recorrido (aparece «Ver recorrido en vivo») y de cuándo termina.
    val poll = if (assistant) today != null && !today.isFinished && today.localDate == LocalDate.now() else HomeRefresh.shouldPoll(today)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(poll, lifecycleOwner) {
        if (poll) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(HomeRefresh.INTERVAL_MS)
                    vm.reload()
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                HomeHeader(s.driver, s.upcoming, today, online = !s.offline, fallbackName = if (assistant) "Ayudante" else "Conductor")
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.height(2.dp))
                    DateLine(s.updatedAt, onRefresh = vm::refresh)
                    when {
                        s.loading -> Box(Modifier.fillMaxWidth().height(280.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = RsuColors.Brand)
                        }
                        today == null && s.error != null -> ErrorCard(s.error!!, vm::refresh)
                        today == null -> NoProgramToday(s.upcoming.firstOrNull { it.localDate.isAfter(LocalDate.now()) }, onGoPrograms)
                        else -> {
                            StatusBanner(today, assistant)
                            ServiceCard(today)
                            CrewCard(today)
                        }
                    }
                    Spacer(Modifier.height(150.dp))
                }
            }
        }

        if (today != null && !s.loading) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(RsuColors.Bg.copy(alpha = 0f), RsuColors.Bg, RsuColors.Bg)))
                    .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp),
            ) {
                if (assistant) {
                    AssistantCta(
                        today = today,
                        onFollow = { today.tour?.let { onFollow(it.id) } },
                        onDetail = { today.tour?.let { onOpenTourDetail(it.id) } },
                    )
                } else {
                    CtaArea(
                        today = today, checking = s.checking, starting = s.starting,
                        onStart = vm::requestStart, onResume = vm::resumeTour,
                        onDetail = { today.tour?.let { onOpenTourDetail(it.id) } },
                    )
                }
            }
        }
    }

    if (batteryDialog) {
        CardDialog(onDismiss = { batteryDialog = false }) {
            BigIcon(Icons.Rounded.BatteryAlert, RsuColors.Warn, RsuColors.WarnBg)
            Spacer(Modifier.height(16.dp))
            T("Mantenga el registro con la pantalla apagada", 20, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 26)
            Spacer(Modifier.height(8.dp))
            T(
                "El ahorro de batería puede detener el seguimiento del recorrido cuando guarda el teléfono. " +
                    "Permita que la app funcione sin restricciones de batería.",
                14, FontWeight.Medium, RsuColors.Muted, align = TextAlign.Center, lineHeight = 21,
            )
            Spacer(Modifier.height(20.dp))
            BigButton(
                "Desactivar ahorro de batería",
                onClick = {
                    batteryDialog = false
                    BatteryOptimization.request(context)
                },
                height = 52.dp, textSize = 14,
            )
            Spacer(Modifier.height(14.dp))
            T("Ahora no", 14, FontWeight.ExtraBold, RsuColors.Muted, modifier = Modifier.clickable { batteryDialog = false }.padding(8.dp))
        }
    }

    if (s.showValidate && today != null) {
        CardDialog(onDismiss = vm::dismissValidate) {
            BigIcon(Icons.Rounded.CheckCircle, RsuColors.Ok, RsuColors.OkBg)
            Spacer(Modifier.height(16.dp))
            T("¡Todo el personal ha asistido!", 21, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 27)
            Spacer(Modifier.height(8.dp))
            val bold = SpanStyle(fontWeight = FontWeight.ExtraBold, color = RsuColors.Ink)
            T(
                buildAnnotatedString {
                    append("Puede iniciar el recorrido de ")
                    withStyle(bold) { append(today.zone.name) }
                    append(" con el ")
                    withStyle(bold) { append(today.vehicle.name) }
                    append(".")
                },
                14, FontWeight.Medium, RsuColors.Muted, align = TextAlign.Center, lineHeight = 21,
            )
            Spacer(Modifier.height(20.dp))
            BigButton("Aceptar", onClick = { startWithPermission() }, height = 52.dp, textSize = 15)
            Spacer(Modifier.height(14.dp))
            T("Cancelar", 14, FontWeight.ExtraBold, RsuColors.Muted, modifier = Modifier.clickable { vm.dismissValidate() }.padding(8.dp))
        }
    }
}

private fun permissionsToAsk(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

// ---- cabecera --------------------------------------------------------------------------------------------------

@Composable
private fun HomeHeader(driver: Driver?, upcoming: List<Programming>, today: Programming?, online: Boolean, fallbackName: String = "Conductor") {
    GradientHeader(Modifier.fillMaxWidth()) {
        Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.escudo_municipalidad), "Escudo de la municipalidad", Modifier.height(32.dp))
                    }
                    Column {
                        T(Fmt.greeting(LocalTime.now().hour) + ",", 13, FontWeight.SemiBold, Color.White.copy(alpha = 0.78f), lineHeight = 16)
                        T(driver?.fullName ?: fallbackName, 19, FontWeight.ExtraBold, Color.White, lineHeight = 24, maxLines = 1)
                    }
                }
                Row {
                    StatusChip(if (online) "En línea" else "Sin conexión", Tone.OnDark)
                }
            }
            Spacer(Modifier.height(14.dp))
            WeekStrip(upcoming, today)
        }
    }
}

@Composable
private fun WeekStrip(upcoming: List<Programming>, today: Programming?) {
    val now = LocalDate.now()
    val monday = now.with(DayOfWeek.MONDAY)
    val days = (0..6).map { monday.plusDays(it.toLong()) }
    val withProgram = (upcoming.map { it.localDate } + listOfNotNull(today?.localDate)).toSet()
    val letters = listOf("L", "M", "M", "J", "V", "S", "D")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.12f)).padding(4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        days.forEachIndexed { i, day ->
            val isToday = day == now
            val fg = if (isToday) RsuColors.Ink else Color.White
            val sub = if (isToday) RsuColors.Ink.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.62f)
            Column(
                Modifier.weight(1f).height(58.dp).then(
                    if (isToday) Modifier.shadow(6.dp, RoundedCornerShape(15.dp)).clip(RoundedCornerShape(15.dp)).background(RsuColors.Surface) else Modifier,
                ),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                T(letters[i], 11, FontWeight.Bold, sub, lineHeight = 13)
                T(day.dayOfMonth.toString(), 17, FontWeight.ExtraBold, fg, lineHeight = 21)
                Box(Modifier.height(8.dp), contentAlignment = Alignment.Center) {
                    if (day in withProgram) Dot(if (isToday) RsuColors.Brand else Color.White.copy(alpha = 0.85f), 5.dp)
                }
            }
        }
    }
}

@Composable
private fun DateLine(updatedAt: LocalTime?, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = RsuColors.Muted, modifier = Modifier.size(16.dp))
            T(Fmt.dateLong(LocalDate.now()), 13, FontWeight.Bold, RsuColors.Text, maxLines = 1)
        }
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRefresh).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Refresh, null, tint = RsuColors.Brand, modifier = Modifier.size(14.dp))
            T(if (updatedAt != null) "Actualizado %02d:%02d".format(updatedAt.hour, updatedAt.minute) else "Actualizar", 12, FontWeight.ExtraBold, RsuColors.Brand, maxLines = 1)
        }
    }
}

// ---- tarjetas --------------------------------------------------------------------------------------------------

@Composable
private fun StatusBanner(p: Programming, assistant: Boolean = false) {
    val active = p.activeTour
    val me = p.crew.firstOrNull { it.you }
    val today = p.localDate == LocalDate.now()
    val (tone, icon, text) = when {
        p.isFinished -> Triple(Tone.Ok, Icons.Rounded.CheckCircle, "Recorrido finalizado a las ${Fmt.time(p.tour?.finishedAt)}")
        active != null -> Triple(Tone.Brand, Icons.Rounded.Route, "Recorrido en curso desde las ${Fmt.time(active.startedAt)}")
        // El ayudante no inicia nada: lo que le importa es si él ya marcó su asistencia y si el conductor ya puede salir.
        assistant && today && me != null && !me.present -> Triple(Tone.Warn, Icons.Rounded.Schedule, "Usted aún no marcó su asistencia")
        assistant && p.allPresent -> Triple(Tone.Ok, Icons.Rounded.CheckCircle, "Todo el personal asistió: falta que el conductor inicie el recorrido")
        p.canStart -> Triple(Tone.Ok, Icons.Rounded.CheckCircle, "Todo el personal asistió")
        p.missing.isNotEmpty() && p.localDate == LocalDate.now() ->
            Triple(Tone.Warn, Icons.Rounded.Schedule, if (p.missing.size == 1) "Falta 1 persona por marcar asistencia" else "Faltan ${p.missing.size} personas por marcar asistencia")
        else -> Triple(Tone.Warn, Icons.Rounded.WarningAmber, p.blockedReason ?: "Todavía no puede iniciar el recorrido")
    }
    val (bg, line, fg) = when (tone) {
        Tone.Ok -> Triple(RsuColors.OkBg, RsuColors.OkLine, RsuColors.OkDark)
        Tone.Brand -> Triple(RsuColors.Brand50, RsuColors.Brand200, RsuColors.Brand700)
        else -> Triple(RsuColors.WarnBg, RsuColors.WarnLine, RsuColors.WarnText)
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(bg).border(1.dp, line, shape).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (tone == Tone.Warn) RsuColors.WarnDark else fg, modifier = Modifier.size(22.dp))
        T(text, 13, FontWeight.ExtraBold, fg, lineHeight = 18)
    }
}

@Composable
private fun ServiceCard(p: Programming) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("RECORRIDO DE HOY")
                StatusChip(statusLabel(p), if (p.isFinished) Tone.Ok else if (p.isRescheduled) Tone.Warn else Tone.Brand)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Place, null, tint = RsuColors.Brand, modifier = Modifier.size(24.dp))
                }
                Column {
                    T(p.zone.name, 23, FontWeight.ExtraBold, lineHeight = 28, maxLines = 1)
                    if (p.zone.place != null) T(p.zone.place, 12, FontWeight.SemiBold, RsuColors.Muted, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoTile(Icons.Rounded.LocalShipping, p.vehicle.name, Modifier.weight(1f), sub = p.vehicle.plate)
                InfoTile(Icons.Rounded.Schedule, p.schedule.name, Modifier.weight(1f), sub = "${p.schedule.start} – ${p.schedule.end}")
            }
        }
    }
}

private fun statusLabel(p: Programming) = when {
    p.isFinished -> "Finalizado"
    p.isRescheduled -> "Reprogramado"
    else -> "Programado"
}

@Composable
private fun CrewCard(p: Programming) {
    val present = p.crew.count { it.present }
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                T("Cuadrilla de hoy", 15, FontWeight.ExtraBold)
                StatusChip("$present de ${p.crew.size} presentes", if (present == p.crew.size) Tone.Ok else Tone.Warn)
            }
            Spacer(Modifier.height(6.dp))
            p.crew.forEach { CrewRow(it) }
        }
    }
}

@Composable
private fun CrewRow(m: CrewMember) {
    val color = crewColor(m)
    val sub = when (m.presence.state) {
        "in" -> "${m.roleLabel} · Entrada ${m.presence.time ?: ""}".trim()
        "out" -> "${m.roleLabel} · Salida ${m.presence.time ?: ""}".trim()
        else -> "${m.roleLabel} · Sin asistencia aún"
    }
    Row(Modifier.fillMaxWidth().height(50.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(m.initials, color, 40.dp, if (m.present) Badge.Ok else Badge.Wait)
            Column {
                T(if (m.you) "${m.name} (Tú)" else m.name, 14, FontWeight.ExtraBold, lineHeight = 18, maxLines = 1)
                T(sub, 12, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 15, maxLines = 1)
            }
        }
        when (m.presence.state) {
            "in" -> StatusChip("Presente", Tone.Ok)
            "out" -> StatusChip("Salió", Tone.Gray)
            else -> StatusChip("Pendiente", Tone.Warn)
        }
    }
}

@Composable
private fun CtaArea(
    today: Programming,
    checking: Boolean,
    starting: Boolean,
    onStart: () -> Unit,
    onResume: () -> Unit,
    onDetail: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        when {
            today.isFinished -> BigButton("Ver detalle del recorrido", onClick = onDetail, icon = Icons.Rounded.Route)
            today.activeTour != null -> BigButton("Volver al recorrido", onClick = onResume, icon = Icons.Rounded.Route)
            today.canStart -> BigButton(
                text = if (checking) "Comprobando asistencia…" else if (starting) "Iniciando…" else "Iniciar recorrido",
                onClick = onStart,
                style = if (checking || starting) ButtonStyle.Off else ButtonStyle.Go,
                icon = if (checking || starting) null else Icons.Rounded.PlayArrow,
            )
            else -> {
                BigButton("Iniciar recorrido", onClick = {}, style = ButtonStyle.Off, icon = Icons.Rounded.Lock)
                Spacer(Modifier.height(6.dp))
                T(
                    if (today.missing.isNotEmpty()) "Se habilita cuando todo el personal esté presente" else (today.blockedReason ?: "No disponible por ahora"),
                    12, FontWeight.SemiBold, RsuColors.Muted, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Lo que puede hacer el ayudante con el recorrido de hoy: verlo en vivo mientras el conductor lo hace, o su detalle cuando termina.
 * No hay botón de iniciar: eso es solo del conductor, y se le dice.
 */
@Composable
private fun AssistantCta(today: Programming, onFollow: () -> Unit, onDetail: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        when {
            today.isFinished -> BigButton("Ver detalle del recorrido", onClick = onDetail, icon = Icons.Rounded.Route)
            today.activeTour != null -> BigButton("Ver recorrido en vivo", onClick = onFollow, icon = Icons.Rounded.Route)
            else -> {
                BigButton("Esperando al conductor", onClick = {}, style = ButtonStyle.Off, icon = Icons.Rounded.Lock)
                Spacer(Modifier.height(6.dp))
                T(
                    "Solo el conductor inicia el recorrido. Cuando salga, aquí podrá verlo en vivo.",
                    12, FontWeight.SemiBold, RsuColors.Muted, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center,
                )
            }
        }
    }
}

// ---- sin programación y errores --------------------------------------------------------------------------------

@Composable
private fun NoProgramToday(next: Programming?, onGoPrograms: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(10.dp))
        EmptyState(
            Icons.Rounded.LocalShipping, "Hoy no tiene recorrido programado",
            "Disfrute su día libre. Cuando haya un nuevo recorrido para usted, aparecerá aquí.",
        )
        if (next != null) {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionLabel("PRÓXIMA PROGRAMACIÓN")
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.size(width = 58.dp, height = 64.dp).clip(RoundedCornerShape(16.dp))
                                .background(Brush.linearGradient(listOf(RsuColors.BrandDeep, RsuColors.Brand))),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            T(Fmt.weekdayShort(next.localDate), 11, FontWeight.ExtraBold, Color.White.copy(alpha = 0.85f), lineHeight = 13)
                            T(next.localDate.dayOfMonth.toString(), 24, FontWeight.ExtraBold, Color.White, lineHeight = 26)
                            T(Fmt.monthShort(next.localDate), 10, FontWeight.Bold, Color.White.copy(alpha = 0.85f), lineHeight = 12)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            T(next.zone.name, 17, FontWeight.ExtraBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.LocalShipping, null, tint = RsuColors.Muted, modifier = Modifier.size(14.dp))
                                T("${next.vehicle.name} · ${next.vehicle.plate}", 12, FontWeight.SemiBold, RsuColors.Muted)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Schedule, null, tint = RsuColors.Muted, modifier = Modifier.size(14.dp))
                                T("${next.schedule.name} · ${next.schedule.start} – ${next.schedule.end}", 12, FontWeight.SemiBold, RsuColors.Muted)
                            }
                        }
                    }
                    BigButton("Ver mis programaciones", onClick = onGoPrograms, style = ButtonStyle.Ghost, height = 48.dp, textSize = 14)
                }
            }
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.WarningAmber, null, tint = RsuColors.Warn, modifier = Modifier.size(34.dp))
            T("No se pudo cargar su programación", 16, FontWeight.ExtraBold, align = TextAlign.Center)
            T(message, 13, FontWeight.Medium, RsuColors.Muted, align = TextAlign.Center, lineHeight = 19)
            BigButton("Reintentar", onClick = onRetry, icon = Icons.Rounded.Refresh, height = 48.dp, textSize = 14)
        }
    }
}
