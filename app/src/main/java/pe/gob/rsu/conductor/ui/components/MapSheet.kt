package pe.gob.rsu.conductor.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pe.gob.rsu.conductor.ui.theme.RsuColors

/** Si el panel de datos está a la vista o minimizado (con el mapa a pantalla completa). Se conserva al girar o al volver a la pantalla. */
@Stable
class MapSheetState(expanded: Boolean = true) {
    var expanded by mutableStateOf(expanded)

    fun toggle() {
        expanded = !expanded
    }
}

@Composable
fun rememberMapSheetState(): MapSheetState = rememberSaveable(
    saver = listSaver(save = { listOf(it.expanded) }, restore = { MapSheetState(it[0]) }),
) { MapSheetState() }

/** El botón redondo del mapa que minimiza el panel (mapa a pantalla completa) o lo vuelve a mostrar. */
@Composable
fun MapSheetToggle(state: MapSheetState, modifier: Modifier = Modifier) {
    MapRoundButton(
        if (state.expanded) Icons.Rounded.Fullscreen else Icons.Rounded.FullscreenExit,
        if (state.expanded) "Ver el mapa en pantalla completa" else "Mostrar los datos",
        state::toggle, modifier,
    )
}

/** Un botón redondo flotante sobre el mapa. */
@Composable
fun MapRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(44.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(RsuColors.Surface).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = RsuColors.Ink) }
}

/**
 * Un mapa a pantalla completa con un panel de datos abajo que se minimiza. El mapa nunca cambia de tamaño (ni se abre otra pantalla
 * con otro mapa): el panel solo se desliza, así que no hay cortes ni lag al esconderlo. Se minimiza tocando o arrastrando el asa, o
 * con [MapSheetToggle].
 *
 * [map] recibe lo que el panel tapa abajo en píxeles ([bottomPx]) y si ya se midió ([ready]): hay que esperar a [ready] para ajustar
 * el mapa a la ruta, o el ajuste se haría sin descontar el panel. [floating] son los botones sobre el mapa. [title] queda a la vista
 * junto al asa aun con el panel minimizado.
 */
@Composable
fun MapWithSheet(
    state: MapSheetState,
    title: String,
    map: @Composable (bottomPx: Int, ready: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    floating: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val navPx = WindowInsets.navigationBars.getBottom(LocalDensity.current)
        var sheetPx by remember { mutableIntStateOf(0) }
        var handlePx by remember { mutableIntStateOf(0) }
        val shown by animateFloatAsState(if (state.expanded) 1f else 0f, tween(SLIDE_MS), label = "map-sheet")

        map(sheetPx, sheetPx > 0)
        floating()

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * SHEET_MAX_FRACTION)
                .onSizeChanged { sheetPx = it.height }
                // Se desliza con la capa gráfica: su tamaño no cambia, así que el mapa no se recalcula en cada cuadro de la animación.
                .graphicsLayer { translationY = (1f - shown) * (sheetPx - handlePx - navPx).coerceAtLeast(0) }
                .shadow(14.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(RsuColors.Surface)
                .navigationBarsPadding(),
        ) {
            // Asa: la barrita, el título (queda a la vista aun minimizado) y la flecha. Tocarla o arrastrarla minimiza o muestra el panel.
            Column(
                Modifier.fillMaxWidth().onSizeChanged { handlePx = it.height }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { state.toggle() }
                    .draggable(
                        rememberDraggableState { }, Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (velocity > DRAG_VELOCITY) state.expanded = false else if (velocity < -DRAG_VELOCITY) state.expanded = true
                        },
                    )
                    .padding(start = 20.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(RsuColors.Disabled))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    T(title, 13, FontWeight.ExtraBold, RsuColors.Muted, Modifier.weight(1f), maxLines = 1)
                    Icon(
                        if (state.expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        if (state.expanded) "Minimizar los datos" else "Mostrar los datos",
                        tint = RsuColors.Muted, modifier = Modifier.size(28.dp),
                    )
                }
            }
            Column(
                // Minimizado, lo que queda sobre el borde de la pantalla (la zona de la barra de navegación) no debe asomar.
                Modifier.weight(1f, fill = false).graphicsLayer { alpha = shown }.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Spacer(Modifier.height(2.dp))
                content()
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Hasta qué parte de la pantalla sube el panel (lo demás es mapa); si hay más datos, el panel se desplaza por dentro. */
private const val SHEET_MAX_FRACTION = 0.6f

/** Duración de la animación del panel al minimizarse o mostrarse. */
private const val SLIDE_MS = 220

/** Velocidad (px/s) con la que hay que arrastrar el asa para minimizar o mostrar el panel. */
private const val DRAG_VELOCITY = 400f
