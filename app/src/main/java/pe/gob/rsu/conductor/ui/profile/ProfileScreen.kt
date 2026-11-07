package pe.gob.rsu.conductor.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Person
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
import pe.gob.rsu.conductor.data.model.Driver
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
import pe.gob.rsu.conductor.ui.theme.RsuColors

class ProfileViewModel(private val container: AppContainer) : ViewModel() {
    val driver: StateFlow<Driver?> = container.session.driver.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Hay un recorrido en curso: no se puede cerrar la sesión hasta finalizarlo. */
    val tourActive: Boolean get() = container.tracking.state.value.active

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            container.repository.logout()
            onDone()
        }
    }
}

@Composable
fun ProfileScreen(onLoggedOut: () -> Unit) {
    val vm = appViewModel { ProfileViewModel(it) }
    val driver by vm.driver.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GradientHeader(Modifier.fillMaxWidth(), bottomRadius = 34.dp) {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 18.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(88.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).border(3.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { T(driver?.initials ?: "", 32, FontWeight.ExtraBold, Color.White) }
                Spacer(Modifier.height(10.dp))
                T(driver?.fullName ?: "", 22, FontWeight.ExtraBold, Color.White, lineHeight = 27)
                Spacer(Modifier.height(6.dp))
                StatusChip("Conductor", Tone.OnDark, Icons.Rounded.LocalShipping)
            }
        }

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.height(2.dp))
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    DataRow(Icons.Rounded.Badge, "DNI", driver?.dni ?: "—")
                    HorizontalDivider(color = RsuColors.Line)
                    DataRow(Icons.Rounded.Mail, "CORREO", driver?.email ?: "—")
                    HorizontalDivider(color = RsuColors.Line)
                    DataRow(Icons.Rounded.Person, "LICENCIA DE CONDUCIR", driver?.license ?: "—")
                    HorizontalDivider(color = RsuColors.Line)
                    DataRow(Icons.Rounded.Call, "TELÉFONO", driver?.phone ?: "—")
                }
            }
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

@Composable
private fun DataRow(icon: ImageVector, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(18.dp))
        }
        Column {
            T(label, 11, FontWeight.Bold, RsuColors.Muted, lineHeight = 14)
            T(value, 14, FontWeight.ExtraBold, lineHeight = 19)
        }
    }
}
