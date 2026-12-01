package pe.gob.rsu.conductor.ui.citizen

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.alerts.Notifier
import pe.gob.rsu.conductor.alerts.Proximity
import pe.gob.rsu.conductor.data.model.TruckAlertState
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.BigIcon
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.CardDialog
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.rememberLocationRequester
import pe.gob.rsu.conductor.ui.theme.RsuColors

/**
 * «Avísame cuando se acerque»: el vecino elige a cuántos METROS de su casa quiere la notificación (200, 300, 500 o 1000) y marca su casa
 * una vez con su ubicación. El aviso vive en el servidor, que mide con cada punto del camión y manda UNA notificación (por Firebase)
 * cuando el camión se acerca a esa distancia; si pasa de largo y se aleja, no avisa. Vale solo para hoy.
 *
 * La casa exacta se queda en el teléfono: al servidor solo viaja una ubicación aproximada, de unos 100 m ([Proximity.roundHome]).
 */
@Composable
internal fun TruckAlertCard() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as RsuApp).container }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val alerts by container.alerts.state.collectAsStateWithLifecycle()
    val serverEnabled by container.push.serverEnabled.collectAsStateWithLifecycle()
    val pushReady = remember { container.push.available() }

    // Lo que dice el servidor (null mientras carga o si no hubo conexión).
    var server by remember { mutableStateOf<TruckAlertState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var meters by rememberSaveable { mutableIntStateOf(Proximity.DEFAULT_M) }
    var consent by remember { mutableStateOf(false) }
    // Qué se estaba haciendo cuando se pidió un permiso: activar el aviso o solo cambiar la casa.
    var activateAfter by remember { mutableStateOf(true) }

    val active = server?.active == true
    // Hace falta que esta instalación traiga Firebase y que el servidor pueda enviar; si todavía no se sabe, se intenta.
    val available = pushReady && (server?.enabled ?: serverEnabled) != false

    LaunchedEffect(Unit) {
        try {
            val state = container.citizens.truckAlert()
            server = state
            if (state.active) state.radiusM?.let { meters = it }
        } catch (e: ApiException) {
            // Sin conexión: se muestra el formulario y el servidor dirá lo que corresponda al activarlo.
        }
    }

    fun say(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    /** Envía la casa (aproximada) y la distancia al servidor. */
    fun send() {
        val home = container.alerts.state.value.home ?: return
        scope.launch {
            busy = true
            try {
                // El teléfono ya debe estar registrado para que el servidor sepa a dónde avisar.
                container.push.sync()
                val state = container.citizens.setTruckAlert(Proximity.roundHome(home.first), Proximity.roundHome(home.second), meters)
                server = state
                say("Listo: le avisaremos hoy cuando el camión se acerque.")
            } catch (e: ApiException) {
                say(e.message ?: "No se pudo activar el aviso. Intente de nuevo.")
            }
            busy = false
        }
    }

    fun cancel() {
        scope.launch {
            busy = true
            try {
                server = container.citizens.cancelTruckAlert()
            } catch (e: ApiException) {
                say(e.message ?: "No se pudo quitar el aviso. Intente de nuevo.")
            }
            busy = false
        }
    }

    fun captureHome() {
        scope.launch {
            busy = true
            val fix = withTimeoutOrNull(LOCATE_TIMEOUT_MS) { container.locationSource.updates(1_000).first() }
            busy = false
            if (fix == null) {
                say("No se pudo obtener su ubicación. Revise que el GPS esté encendido e intente de nuevo.")
            } else {
                container.alerts.setHome(fix.latitude, fix.longitude)
                // Si ya tenía el aviso activo, se corrige con la casa nueva.
                if (activateAfter || active) send() else say("Guardamos su ubicación como su casa.")
            }
        }
    }

    val askLocation = rememberLocationRequester(
        onGranted = {
            if (!container.locationSource.enabled()) say("Encienda la ubicación del teléfono para marcar su casa.") else captureHome()
        },
        onDenied = { say("Sin el permiso de ubicación no se puede marcar su casa.") },
    )

    fun afterPermissions() {
        if (container.alerts.state.value.home == null) askLocation() else send()
    }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) afterPermissions() else say("Active las notificaciones de la app para recibir el aviso.")
    }

    fun startActivation() {
        activateAfter = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifier.canNotify(context)) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            afterPermissions()
        }
    }

    AppCard(Modifier.fillMaxWidth(), radius = 22.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.NotificationsActive, null, tint = RsuColors.Brand, modifier = Modifier.size(20.dp))
                }
                Column {
                    T("Avísame cuando se acerque", 15, FontWeight.ExtraBold, lineHeight = 19)
                    T("Una notificación cuando el camión de su zona se acerque a su casa.", 12, FontWeight.Medium, RsuColors.Muted, lineHeight = 16)
                }
            }

            if (!available) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.WarnBg).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    T(
                        "Este aviso todavía no está disponible: se activará cuando la municipalidad termine de configurar las notificaciones.",
                        12, FontWeight.Bold, RsuColors.Ink, lineHeight = 17,
                    )
                }
            }

            if (active) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.OkBg).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.NotificationsActive, null, tint = RsuColors.OkDark, modifier = Modifier.size(18.dp))
                    T(
                        if (server?.notified == true) {
                            "Ya le avisamos hoy que el camión se acercaba."
                        } else {
                            "Aviso activo hoy: le avisaremos una vez, cuando el camión se acerque a menos de ${Proximity.label(server?.radiusM ?: meters)} de su casa."
                        },
                        13, FontWeight.ExtraBold, RsuColors.OkDark, lineHeight = 18,
                    )
                }
                BigButton(
                    if (busy) "Un momento…" else "Quitar el aviso",
                    onClick = { if (!busy) cancel() },
                    style = ButtonStyle.Ghost, height = 48.dp, textSize = 14,
                )
            } else {
                T("¿A qué distancia de su casa?", 12, FontWeight.ExtraBold, RsuColors.Muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (server?.options?.takeIf { it.isNotEmpty() } ?: Proximity.OPTIONS_M).forEach { option ->
                        val selected = meters == option
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (selected) RsuColors.Brand else RsuColors.Bg)
                                .clickable { meters = option }.padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) { T(Proximity.label(option), 14, FontWeight.ExtraBold, if (selected) Color.White else RsuColors.Ink) }
                    }
                }
                T(
                    "Es la distancia en línea recta, no por las calles. Solo le avisamos cuando el camión se acerca a su casa; si pasa de largo y se aleja, no.",
                    11, FontWeight.Medium, RsuColors.Muted, lineHeight = 15,
                )

                BigButton(
                    if (busy) "Un momento…" else "Activar aviso a ${Proximity.label(meters)}",
                    onClick = { if (!busy) consent = true },
                    style = if (available) ButtonStyle.Brand else ButtonStyle.Off,
                    icon = Icons.Rounded.NotificationsActive, height = 52.dp, textSize = 15,
                )
            }

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy) {
                    activateAfter = false
                    askLocation()
                }.padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Home, null, tint = RsuColors.Brand700, modifier = Modifier.size(18.dp))
                T(
                    if (alerts.home == null) {
                        "Su casa se marca con su ubicación actual."
                    } else {
                        "Su casa está guardada en su teléfono · Usar mi ubicación actual"
                    },
                    12, FontWeight.ExtraBold, RsuColors.Brand700, lineHeight = 16,
                )
            }
        }
    }

    if (consent) {
        CardDialog(onDismiss = { consent = false }) {
            BigIcon(Icons.Rounded.Home, RsuColors.Brand, RsuColors.Brand50)
            Spacer(Modifier.height(16.dp))
            T("Su ubicación y este aviso", 20, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 26)
            Spacer(Modifier.height(8.dp))
            T(
                "Para avisarle, el sistema guardará la ubicación APROXIMADA de su casa (con un margen de unos 100 metros, no la exacta) y a " +
                    "qué distancia quiere el aviso.\n\nSolo vale hoy, y se borra al quitar el aviso o al cerrar sesión. Se usa únicamente para " +
                    "avisarle que el camión de su zona se acerca.",
                14, FontWeight.Medium, RsuColors.Muted, align = TextAlign.Center, lineHeight = 21,
            )
            Spacer(Modifier.height(20.dp))
            BigButton("Entiendo, activar", onClick = {
                consent = false
                startActivation()
            }, height = 52.dp, textSize = 15)
            Spacer(Modifier.height(8.dp))
            BigButton("Cancelar", onClick = { consent = false }, style = ButtonStyle.Ghost, height = 48.dp, textSize = 14)
        }
    }
}

private const val LOCATE_TIMEOUT_MS = 20_000L
