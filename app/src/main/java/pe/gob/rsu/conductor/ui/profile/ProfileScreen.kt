package pe.gob.rsu.conductor.ui.profile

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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.BuildConfig
import pe.gob.rsu.conductor.data.model.Citizen
import pe.gob.rsu.conductor.data.model.Driver
import pe.gob.rsu.conductor.data.model.Role
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.BigIcon
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.CardDialog
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.theme.NightClock
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.ui.theme.ThemeMode

class ProfileViewModel(private val container: AppContainer) : ViewModel() {
    /** Qué cuenta tiene la sesión abierta: conductor, ayudante o ciudadano. */
    val role: Role = container.session.role ?: Role.DRIVER

    /** Los datos de la cuenta del personal (conductor o ayudante). */
    val driver: StateFlow<Driver?> = container.session.driver.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Los datos del ciudadano (con su zona). */
    val citizen: StateFlow<Citizen?> = container.session.citizen.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Cómo elige la app su tema (se guarda en el teléfono). */
    val themeMode: StateFlow<ThemeMode> = container.session.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.AUTO)

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.session.saveThemeMode(mode) }
    }

    /** Hay un recorrido en curso: no se puede cerrar la sesión hasta finalizarlo (solo el conductor registra la ruta). */
    val tourActive: Boolean get() = role == Role.DRIVER && container.tracking.state.value.active

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            // Primero el servidor olvida este teléfono (y la casa del aviso «se acerca el camión»): ya cerrada la sesión no podría.
            if (container.session.role == Role.CITIZEN) container.push.unregister()
            container.repository.logout()
            onDone()
        }
    }
}

/**
 * El perfil de cualquiera de los tres tipos de cuenta: el conductor ve su licencia y su teléfono, el ayudante su teléfono y el
 * ciudadano su zona (que puede cambiar con [onChangeZone]).
 */
@Composable
fun ProfileScreen(onLoggedOut: () -> Unit, onChangeZone: () -> Unit = {}) {
    val vm = appViewModel { ProfileViewModel(it) }
    val driver by vm.driver.collectAsStateWithLifecycle()
    val citizen by vm.citizen.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }

    val name = citizen?.fullName ?: driver?.fullName ?: ""
    val initials = citizen?.initials ?: driver?.initials ?: ""

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GradientHeader(Modifier.fillMaxWidth(), bottomRadius = 34.dp) {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 18.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(88.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).border(3.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { T(initials, 32, FontWeight.ExtraBold, Color.White) }
                Spacer(Modifier.height(10.dp))
                T(name, 22, FontWeight.ExtraBold, Color.White, lineHeight = 27)
                Spacer(Modifier.height(6.dp))
                when (vm.role) {
                    Role.DRIVER -> StatusChip("Conductor", Tone.OnDark, Icons.Rounded.LocalShipping)
                    Role.ASSISTANT -> StatusChip("Ayudante", Tone.OnDark, Icons.Rounded.Groups)
                    Role.CITIZEN -> StatusChip("Ciudadano", Tone.OnDark, Icons.Rounded.Person)
                }
            }
        }

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.height(2.dp))
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    if (vm.role == Role.CITIZEN) {
                        DataRow(Icons.Rounded.Badge, "DNI", citizen?.dni ?: "—")
                        HorizontalDivider(color = RsuColors.Line)
                        DataRow(Icons.Rounded.Mail, "CORREO", citizen?.email ?: "—")
                        HorizontalDivider(color = RsuColors.Line)
                        DataRow(Icons.Rounded.Place, "MI ZONA", citizen?.zone?.name ?: "Sin zona elegida", action = "Cambiar", onAction = onChangeZone)
                    } else {
                        DataRow(Icons.Rounded.Badge, "DNI", driver?.dni ?: "—")
                        HorizontalDivider(color = RsuColors.Line)
                        DataRow(Icons.Rounded.Mail, "CORREO", driver?.email ?: "—")
                        if (vm.role == Role.DRIVER) {
                            HorizontalDivider(color = RsuColors.Line)
                            DataRow(Icons.Rounded.Person, "LICENCIA DE CONDUCIR", driver?.license ?: "—")
                        }
                        HorizontalDivider(color = RsuColors.Line)
                        DataRow(Icons.Rounded.Call, "TELÉFONO", driver?.phone ?: "—")
                    }
                }
            }
            AppearanceCard(selected = themeMode, onSelect = vm::setThemeMode)
            AppCard(Modifier.fillMaxWidth(), radius = 18.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    T("Versión de la app", 12, FontWeight.Bold, RsuColors.Muted)
                    T(BuildConfig.VERSION_NAME, 13, FontWeight.ExtraBold)
                }
            }
            Spacer(Modifier.height(6.dp))
            BigButton(
                "Cerrar sesión",
                onClick = {
                    if (vm.tourActive) scope.launch { snackbar.showSnackbar("Finalice el recorrido en curso antes de cerrar sesión.") } else confirm = true
                },
                style = ButtonStyle.DangerOutline, icon = Icons.AutoMirrored.Rounded.Logout, height = 52.dp, textSize = 15,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirm) {
        CardDialog(onDismiss = { confirm = false }) {
            BigIcon(Icons.AutoMirrored.Rounded.Logout, RsuColors.Bad, RsuColors.BadBg)
            Spacer(Modifier.height(16.dp))
            T("¿Cerrar sesión?", 21, FontWeight.ExtraBold, align = TextAlign.Center, lineHeight = 27)
            Spacer(Modifier.height(8.dp))
            T("Tendrá que ingresar de nuevo con su correo y contraseña.", 14, FontWeight.Medium, RsuColors.Muted, align = TextAlign.Center, lineHeight = 21)
            Spacer(Modifier.height(20.dp))
            BigButton("Cerrar sesión", onClick = { confirm = false; vm.logout(onLoggedOut) }, style = ButtonStyle.Stop, height = 52.dp, textSize = 15)
            Spacer(Modifier.height(10.dp))
            BigButton("Cancelar", onClick = { confirm = false }, style = ButtonStyle.Ghost, height = 48.dp, textSize = 14)
        }
    }
}

/** Apariencia: claro, oscuro o automático (oscuro en el turno de noche, de 22:00 a 06:00). */
@Composable
private fun AppearanceCard(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    AppCard(Modifier.fillMaxWidth(), radius = 18.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.DarkMode, null, tint = RsuColors.Brand, modifier = Modifier.size(18.dp))
                }
                Column {
                    T("APARIENCIA", 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
                    T("Tema de la aplicación", 14, FontWeight.ExtraBold, lineHeight = 19)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.Gray).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ThemeMode.entries.forEach { mode ->
                    val on = mode == selected
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) RsuColors.Surface else Color.Transparent)
                            .clickable { onSelect(mode) }.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { T(mode.label, 13, FontWeight.ExtraBold, if (on) RsuColors.Brand else RsuColors.Muted) }
                }
            }
            Spacer(Modifier.height(8.dp))
            T(
                if (selected == ThemeMode.AUTO) "Pasa solo al tema oscuro de ${NightClock.NIGHT_STARTS_AT}:00 a 0${NightClock.NIGHT_ENDS_AT}:00, para el turno de noche."
                else "Se mantiene siempre en el tema ${selected.label.lowercase()}.",
                12, FontWeight.Medium, RsuColors.Muted, lineHeight = 17,
            )
        }
    }
}

/** Un dato del perfil. Con [action] lleva un enlace a su derecha («Cambiar»). */
@Composable
private fun DataRow(icon: ImageVector, label: String, value: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
            T(value, 14, FontWeight.ExtraBold, lineHeight = 19)
        }
        if (action != null) {
            T(action, 13, FontWeight.ExtraBold, RsuColors.Brand700, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onAction).padding(8.dp))
        }
    }
}
