package pe.gob.rsu.conductor.ui.citizen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.data.model.Zone
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.LatLng
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.MapZone
import pe.gob.rsu.conductor.ui.components.RouteMap
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.rememberLocationRequester
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.ZoneFinder

/** Para qué se elige la zona: al registrarse (se devuelve a la pantalla del registro) o para cambiar la del perfil (se guarda ahí mismo). */
enum class PickerMode { REGISTER, CHANGE }

data class ZonePickerState(
    val loading: Boolean = true,
    val zones: List<Zone> = emptyList(),
    val selectedId: Long? = null,
    /** Dónde está el vecino (si pidió «Encontrar mi ubicación»). */
    val me: LatLng? = null,
    val locating: Boolean = false,
    val saving: Boolean = false,
    /** Lo que resultó de buscar la ubicación: la zona en que está o que no cae en ninguna. */
    val found: String? = null,
    val foundOk: Boolean = true,
    val error: String? = null,
    /** Sube cada vez que cambia la zona elegida: el mapa se acerca a ella. */
    val focus: Int = 0,
) {
    val selected: Zone? get() = zones.firstOrNull { it.id == selectedId }
}

class ZonePickerViewModel(private val container: AppContainer, private val mode: PickerMode, initialZoneId: Long?) : ViewModel() {
    private val _state = MutableStateFlow(ZonePickerState(selectedId = initialZoneId))
    val state: StateFlow<ZonePickerState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val zones = container.citizens.zones()
                // Al cambiar de zona se parte de la que el vecino tiene ahora; al registrarse, de la que ya hubiera elegido.
                val preset = _state.value.selectedId ?: if (mode == PickerMode.CHANGE) container.session.citizen.first()?.zone?.id else null
                _state.update { s ->
                    // Si la zona que traía ya no existe, no queda ninguna elegida.
                    val keep = preset?.takeIf { id -> zones.any { it.id == id } }
                    s.copy(loading = false, zones = zones, selectedId = keep, focus = if (keep != null) s.focus + 1 else s.focus)
                }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.message) }
            }
        }
    }

    fun select(id: Long) = _state.update { it.copy(selectedId = id, found = null, focus = it.focus + 1) }

    /** Busca en qué zona está el teléfono ahora y la elige. Hace falta el permiso de ubicación (la pantalla lo pide antes). */
    fun locate(locationEnabled: Boolean) {
        val s = _state.value
        if (s.locating || s.zones.isEmpty()) return
        if (!locationEnabled) {
            _state.update { it.copy(found = "Encienda la ubicación del teléfono e intente de nuevo.", foundOk = false) }
            return
        }
        _state.update { it.copy(locating = true, found = null) }
        viewModelScope.launch {
            val fix = withTimeoutOrNull(FIX_TIMEOUT_MS) { container.locationSource.updates(1_000).first() }
            if (fix == null) {
                _state.update { it.copy(locating = false, found = "No se pudo obtener su ubicación. Pruebe en un lugar abierto o elija su zona de la lista.", foundOk = false) }
                return@launch
            }
            val zone = ZoneFinder.find(_state.value.zones, fix.latitude, fix.longitude)
            _state.update {
                if (zone != null) {
                    it.copy(locating = false, me = fix.latitude to fix.longitude, selectedId = zone.id, focus = it.focus + 1, found = "Usted está en ${zone.name}.", foundOk = true)
                } else {
                    it.copy(
                        locating = false, me = fix.latitude to fix.longitude, found = "Su ubicación actual no está dentro de ninguna zona de recolección. Elija su zona de la lista o del mapa.",
                        foundOk = false,
                    )
                }
            }
        }
    }

    /** «Seleccionar esta zona». Al cambiar la del perfil se guarda en el sistema; al registrarse solo se devuelve. */
    fun confirm(mode: PickerMode, onPicked: (Zone) -> Unit) {
        val zone = _state.value.selected ?: return
        if (mode == PickerMode.REGISTER) {
            onPicked(zone)
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val updated = container.citizens.changeZone(zone.id)
                container.session.updateCitizen(updated)
                _state.update { it.copy(saving = false) }
                onPicked(zone)
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.message) }
            }
        }
    }

    private companion object {
        const val FIX_TIMEOUT_MS = 15_000L
    }
}

/**
 * «Selecciona zona»: el vecino elige la zona donde vive, o la app la averigua con su ubicación («Encontrar mi ubicación»). Si se registra
 * desde otro lugar elige a mano: de la lista o tocando la zona en el mapa.
 */
@Composable
fun ZonePickerScreen(mode: PickerMode, initialZoneId: Long?, onBack: () -> Unit, onPicked: (Zone) -> Unit) {
    val vm = appViewModel(key = "zonepicker_${mode}_$initialZoneId") { ZonePickerViewModel(it, mode, initialZoneId) }
    val s by vm.state.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val container = androidx.compose.runtime.remember { (context.applicationContext as pe.gob.rsu.conductor.RsuApp).container }

    val askLocation = rememberLocationRequester(
        onGranted = { vm.locate(container.locationSource.enabled()) },
        onDenied = { scope.launch { snackbar.showSnackbar("Sin el permiso de ubicación elija su zona de la lista.") } },
    )

    Column(Modifier.fillMaxSize().background(RsuColors.Bg)) {
        CitizenTopBar("Selecciona zona", onBack)

        when {
            s.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
            s.zones.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(Icons.Rounded.Place, "No hay zonas disponibles", s.error ?: "La municipalidad todavía no habilitó ninguna zona.")
                    BigButton("Reintentar", onClick = vm::load, height = 48.dp, textSize = 14, modifier = Modifier.padding(horizontal = 24.dp))
                }
            }
            else -> {
                Column(Modifier.fillMaxSize()) {
                    // «Encontrar mi ubicación» y la lista de zonas para elegir a mano.
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FindButton(locating = s.locating, onClick = askLocation)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            s.zones.forEach { z -> ZoneChip(z.name, z.id == s.selectedId) { vm.select(z.id) } }
                        }
                        s.found?.let { FoundNote(it, s.foundOk) }
                    }

                    // El mapa: la zona elegida resaltada y las demás en un tono suave (se pueden tocar).
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        RouteMap(
                            Modifier.fillMaxSize(),
                            zone = s.selected?.outline.orEmpty(),
                            otherZones = s.zones.filter { it.id != s.selectedId }.map { MapZone(it.id, it.outline) },
                            current = s.me, zoneFocus = s.focus, fitTrail = true,
                            onZoneClick = vm::select,
                        )
                    }

                    SelectedCard(s, mode, vm, onPicked)
                }
            }
        }
    }
}

@Composable
private fun FindButton(locating: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(RsuColors.Surface).border(1.5.dp, RsuColors.Brand200, shape)
            .clickable(enabled = !locating, onClick = onClick).padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (locating) CircularProgressIndicator(Modifier.size(20.dp), color = RsuColors.Brand, strokeWidth = 2.5.dp)
        else Icon(Icons.Rounded.MyLocation, null, tint = RsuColors.Brand, modifier = Modifier.size(22.dp))
        Spacer(Modifier.size(10.dp))
        T(if (locating) "Buscando su ubicación…" else "Encontrar mi ubicación", 15, FontWeight.ExtraBold, RsuColors.Brand700)
    }
}

@Composable
private fun ZoneChip(name: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(if (selected) RsuColors.Brand else RsuColors.Surface)
            .border(1.dp, if (selected) RsuColors.Brand else RsuColors.FieldLine, shape).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Place, null, tint = if (selected) androidx.compose.ui.graphics.Color.White else RsuColors.Brand, modifier = Modifier.size(15.dp))
        T(name, 13, FontWeight.ExtraBold, if (selected) androidx.compose.ui.graphics.Color.White else RsuColors.Brand700, maxLines = 1)
    }
}

@Composable
private fun FoundNote(text: String, ok: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (ok) RsuColors.OkBg else RsuColors.WarnBg).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, null, tint = if (ok) RsuColors.OkDark else RsuColors.WarnDark, modifier = Modifier.size(20.dp))
        T(text, 13, FontWeight.ExtraBold, if (ok) RsuColors.OkDark else RsuColors.WarnText, lineHeight = 18)
    }
}

/** La zona elegida: su nombre, qué comprende y el botón para confirmarla. */
@Composable
private fun SelectedCard(s: ZonePickerState, mode: PickerMode, vm: ZonePickerViewModel, onPicked: (Zone) -> Unit) {
    val zone = s.selected
    Column(
        Modifier.fillMaxWidth().shadow(12.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(RsuColors.Surface).navigationBarsPadding().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (zone == null) {
            T("Toque una zona en el mapa o elíjala de la lista.", 14, FontWeight.SemiBold, RsuColors.Muted, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(RsuColors.Brand50), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Place, null, tint = RsuColors.Brand, modifier = Modifier.size(26.dp))
                }
                Column {
                    T(zone.name, 22, FontWeight.ExtraBold, lineHeight = 27)
                    zone.place?.let { T(it, 12, FontWeight.SemiBold, RsuColors.Muted) }
                }
            }
            T(zone.description ?: "Zona de recolección de residuos sólidos.", 13, FontWeight.Medium, RsuColors.Text, lineHeight = 18)
        }
        s.error?.let {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.BadBg).padding(12.dp)) {
                T(it, 13, FontWeight.SemiBold, RsuColors.BadDark, lineHeight = 18)
            }
        }
        BigButton(
            text = if (s.saving) "Guardando…" else "Seleccionar esta zona",
            onClick = { vm.confirm(mode, onPicked) },
            style = if (zone != null && !s.saving) ButtonStyle.Brand else ButtonStyle.Off,
            height = 52.dp, textSize = 15,
        )
    }
}
