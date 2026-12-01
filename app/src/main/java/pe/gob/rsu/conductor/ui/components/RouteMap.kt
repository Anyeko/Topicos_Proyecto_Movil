package pe.gob.rsu.conductor.ui.components

import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import pe.gob.rsu.conductor.R
import pe.gob.rsu.conductor.ui.theme.LocalDarkTheme

/** Una coordenada (latitud, longitud) para dibujar en el mapa. */
typealias LatLng = Pair<Double, Double>

/** Una zona dibujada en el mapa junto a otras (la pantalla de elegir zona): al tocarla se avisa con su [id]. */
data class MapZone(val id: Long, val outline: List<LatLng>)

/**
 * Mapa de OpenStreetMap (osmdroid, sin llave) con la zona, la trayectoria del recorrido, el punto de inicio, el de fin y la
 * ubicación actual. Con [follow] el mapa acompaña a la ubicación actual; con [fitTrail] se ajusta a toda la trayectoria (y a la
 * zona, si la hay). Cada vez que cambia [zoneFocus] el mapa se ajusta a la zona. [accuracyM] dibuja el error de la ubicación
 * actual como un círculo. [incidents] marca dónde ocurrió cada incidencia. [topPaddingPx] y [bottomPaddingPx] son lo que tapan las tarjetas de arriba y abajo: los ajustes del
 * mapa (a la zona o a la trayectoria) dejan todo a la vista fuera de ellas.
 *
 * Con [fitCurrent] el ajuste a la zona incluye también la ubicación actual (si está cerca de ella). Con [centerOn] y [centerTick] el mapa
 * se acerca a un punto, dejándolo en el centro de lo que se ve fuera de las tarjetas.
 *
 * [truck] es el camión recolector (la última posición que registró la app del conductor) y se dibuja encima de todo. [otherZones]
 * son las demás zonas, en un tono suave detrás de [zone]; tocar una avisa con [onZoneClick].
 */
@Composable
fun RouteMap(
    modifier: Modifier = Modifier,
    trail: List<LatLng> = emptyList(),
    current: LatLng? = null,
    accuracyM: Float? = null,
    zone: List<LatLng> = emptyList(),
    otherZones: List<MapZone> = emptyList(),
    incidents: List<LatLng> = emptyList(),
    truck: LatLng? = null,
    zoneFocus: Int = 0,
    centerOn: LatLng? = null,
    centerTick: Int = 0,
    showStart: Boolean = false,
    showEnd: Boolean = false,
    follow: Boolean = false,
    fitTrail: Boolean = false,
    fitCurrent: Boolean = false,
    topPaddingPx: Int = 0,
    bottomPaddingPx: Int = 0,
    onUserMoved: () -> Unit = {},
    onZoneClick: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val dark = LocalDarkTheme.current
    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            // Los mosaicos gratuitos de OpenStreetMap son imágenes de 256 px. Escalarlos a la densidad de la pantalla
            // (isTilesScaledToDpi) los estira 3 veces o más en un teléfono moderno y el mapa se ve borroso; con un factor fijo
            // más bajo se ven nítidos y los nombres de las calles siguen leyéndose.
            isTilesScaledToDpi = false
            setTilesScaleFactor((density * TILE_SCALE_PER_DENSITY).coerceIn(MIN_TILE_SCALE, MAX_TILE_SCALE))
            minZoomLevel = 4.0
            controller.setZoom(START_ZOOM)
            controller.setCenter(GeoPoint(-6.7775, -79.8401))
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    val firstFit = remember { booleanArrayOf(false) }
    val fitWithCurrent = remember { booleanArrayOf(false) }
    val handledZoneFocus = remember { intArrayOf(0) }
    val handledCenter = remember { intArrayOf(0) }
    val centeredOnMe = remember { booleanArrayOf(false) }

    AndroidView(
        factory = {
            mapView.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_MOVE) onUserMoved()
                false
            }
            mapView
        },
        // El mapa se recorta a su propia área: al ajustarse a una zona osmdroid podía dibujar por encima de los controles de arriba.
        modifier = modifier.clipToBounds(),
        update = { map ->
            // En el tema oscuro (turno de noche) el mapa se oscurece invirtiendo los colores de los mosaicos.
            map.overlayManager.tilesOverlay.setColorFilter(if (dark) TilesOverlay.INVERT_COLORS else null)
            map.overlayManager.tilesOverlay.loadingBackgroundColor = if (dark) 0xFF0B1220.toInt() else 0xFFEAEAEA.toInt()
            map.overlayManager.tilesOverlay.loadingLineColor = if (dark) 0xFF182540.toInt() else 0xFFCCCCCC.toInt()
            map.overlays.clear()
            val points = trail.map { GeoPoint(it.first, it.second) }
            val zonePoints = zone.map { GeoPoint(it.first, it.second) }

            // Las demás zonas, en un tono suave y detrás de todo: tocar una la elige.
            otherZones.filter { it.outline.size >= 3 }.forEach { other ->
                map.overlays.add(Polygon(map).apply {
                    setPoints(other.outline.map { GeoPoint(it.first, it.second) })
                    fillPaint.color = 0x1A0372AE
                    outlinePaint.color = 0xAA0372AE.toInt()
                    outlinePaint.strokeWidth = 2f * density
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    infoWindow = null
                    setOnClickListener { _, _, _ ->
                        onZoneClick(other.id)
                        true
                    }
                })
            }

            // La zona va primero para que la ruta y la ubicación se dibujen encima.
            if (zonePoints.size >= 3) {
                map.overlays.add(Polygon(map).apply {
                    setPoints(zonePoints)
                    fillPaint.color = 0x2616A34A
                    outlinePaint.color = 0xFF16A34A.toInt()
                    outlinePaint.strokeWidth = 3f * density
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    infoWindow = null
                })
            }

            if (points.size >= 2) {
                map.overlays.add(Polyline(map).apply {
                    setPoints(points)
                    outlinePaint.color = AColor.WHITE
                    outlinePaint.strokeWidth = 11f * density
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                })
                map.overlays.add(Polyline(map).apply {
                    setPoints(points)
                    outlinePaint.color = 0xFF0372AE.toInt()
                    outlinePaint.strokeWidth = 6f * density
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                })
            }

            fun pin(point: GeoPoint, res: Int, centered: Boolean = false) {
                map.overlays.add(Marker(map).apply {
                    position = point
                    icon = ContextCompat.getDrawable(context, res)
                    setAnchor(Marker.ANCHOR_CENTER, if (centered) Marker.ANCHOR_CENTER else Marker.ANCHOR_BOTTOM)
                    infoWindow = null
                })
            }

            fun dot(point: GeoPoint, sizeDp: Int, color: Int, strokeDp: Int, strokeColor: Int) {
                map.overlays.add(Marker(map).apply {
                    position = point
                    icon = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color)
                        setStroke((strokeDp * density).toInt(), strokeColor)
                        setSize((sizeDp * density).toInt(), (sizeDp * density).toInt())
                    }
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    infoWindow = null
                })
            }

            if (showStart && points.isNotEmpty()) pin(points.first(), R.drawable.ic_pin_start)
            if (showEnd && points.size > 1) pin(points.last(), R.drawable.ic_pin_end)
            // Dónde ocurrió cada incidencia reportada: un punto naranja.
            incidents.forEach { dot(GeoPoint(it.first, it.second), 22, 0xFFEA580C.toInt(), 3, AColor.WHITE) }
            val here = current?.let { GeoPoint(it.first, it.second) }
            if (here != null) {
                // El error del GPS se dibuja como un círculo: cuanto más grande, menos confiable es la posición.
                if (accuracyM != null && accuracyM > MIN_ACCURACY_CIRCLE_M) {
                    map.overlays.add(Polygon(map).apply {
                        setPoints(Polygon.pointsAsCircle(here, accuracyM.toDouble().coerceAtMost(MAX_ACCURACY_CIRCLE_M)))
                        fillPaint.color = 0x1F0372AE
                        outlinePaint.color = 0x660372AE
                        outlinePaint.strokeWidth = 1.5f * density
                        infoWindow = null
                    })
                } else {
                    dot(here, 52, 0x290372AE, 0, AColor.TRANSPARENT)
                }
                dot(here, 24, 0xFF0372AE.toInt(), 3, AColor.WHITE)
            }
            // El camión va al final para quedar por encima de la ruta y de la ubicación.
            truck?.let { pin(GeoPoint(it.first, it.second), R.drawable.ic_pin_truck, centered = true) }

            fun fitTo(all: List<GeoPoint>, animated: Boolean) {
                map.post {
                    if (all.size == 1 || all.all { it == all.first() }) {
                        map.controller.setCenter(all.first())
                    } else {
                        var box = BoundingBox.fromGeoPoints(all)
                        // Lo que tapan las tarjetas de arriba y abajo no cuenta: se amplía el recuadro hacia ese lado para que
                        // todo quede en la parte visible del mapa.
                        val covered = topPaddingPx + bottomPaddingPx
                        val visible = (map.height - covered).toDouble() / map.height
                        if (covered > 0 && visible > 0.2) {
                            val extra = box.latitudeSpan * (1 / visible - 1)
                            box = BoundingBox(
                                box.latNorth + extra * topPaddingPx / covered, box.lonEast,
                                box.latSouth - extra * bottomPaddingPx / covered, box.lonWest,
                            )
                        }
                        map.zoomToBoundingBox(box, animated, (40 * density).toInt())
                    }
                }
            }

            val otherPoints = otherZones.flatMap { z -> z.outline.map { GeoPoint(it.first, it.second) } }
            val truckPoint = truck?.let { GeoPoint(it.first, it.second) }

            // «Centrar en…» (mi ubicación, el camión): cada vez que sube [centerTick] el mapa se acerca a ese punto.
            if (centerTick != handledCenter[0] && centerOn != null) {
                handledCenter[0] = centerTick
                map.controller.setZoom(maxOf(map.zoomLevelDouble, CENTER_MIN_ZOOM))
                val target = GeoPoint(centerOn.first, centerOn.second)
                // El centro del mapa queda detrás de las tarjetas de abajo (y de arriba): si se centra ahí, el punto se esconde detrás
                // del panel. Se apunta a un punto un poco más abajo para que [centerOn] quede en el centro de lo que sí se ve.
                val shiftPx = (bottomPaddingPx - topPaddingPx) / 2
                val aim = if (map.height > 0 && shiftPx != 0) {
                    val screen = map.projection.toPixels(target, null)
                    val below = map.projection.fromPixels(screen.x, screen.y + shiftPx)
                    GeoPoint(below.latitude, below.longitude)
                } else {
                    target
                }
                map.controller.animateTo(aim)
            }

            // Con [fitCurrent] el ajuste incluye a la persona, pero solo si está cerca de la zona: desde otra ciudad el mapa quedaría tan
            // alejado que la zona no se vería (el botón «Mi ubicación» sí la lleva hasta donde esté).
            val nearHere = here?.takeIf { fitCurrent && zonePoints.size >= 3 && isNear(BoundingBox.fromGeoPoints(zonePoints), it) }

            when {
                // El primer ajuste (a toda la trayectoria, la zona y el camión) se hace una sola vez; después ya no tapa los demás.
                fitTrail && !firstFit[0] && (points.isNotEmpty() || zonePoints.isNotEmpty() || otherPoints.isNotEmpty()) -> {
                    firstFit[0] = true
                    if (here != null) fitWithCurrent[0] = true
                    fitTo(points + zonePoints + otherPoints + listOfNotNull(truckPoint, nearHere), false)
                }
                // La primera posición suele llegar después de abrir el mapa: se ajusta una vez más para que se vean la zona y la persona.
                nearHere != null && firstFit[0] && !fitWithCurrent[0] -> {
                    fitWithCurrent[0] = true
                    fitTo(points + zonePoints + otherPoints + listOfNotNull(truckPoint, nearHere), true)
                }
                zoneFocus != handledZoneFocus[0] && zonePoints.isNotEmpty() -> {
                    handledZoneFocus[0] = zoneFocus
                    fitTo(zonePoints, true)
                }
                follow && here != null -> if (!centeredOnMe[0]) {
                    // La primera vez que se tiene la ubicación se acerca a la calle (antes se veía la zona completa).
                    centeredOnMe[0] = true
                    map.controller.setZoom(START_ZOOM)
                    map.controller.setCenter(here)
                } else {
                    map.controller.animateTo(here)
                }
            }
            // Atribución que exige la licencia de OpenStreetMap, por encima de la tarjeta de abajo.
            map.overlays.add(CopyrightOverlay(context).apply {
                setCopyrightNotice("© OpenStreetMap contributors")
                setAlignBottom(true)
                setAlignRight(false)
                setTextSize(9)
                setTextColor(if (dark) AColor.WHITE else AColor.BLACK)
                setOffset((8 * density).toInt(), bottomPaddingPx + (4 * density).toInt())
            })
            map.invalidate()
        },
    )
}

/** ¿El punto está dentro del recuadro o a lo sumo a ≈ 3 km de él? */
private fun isNear(box: BoundingBox, point: GeoPoint, marginDeg: Double = 0.03): Boolean =
    point.latitude in (box.latSouth - marginDeg)..(box.latNorth + marginDeg) &&
        point.longitude in (box.lonWest - marginDeg)..(box.lonEast + marginDeg)

/** Cuánto se agranda un mosaico de 256 px por cada unidad de densidad de pantalla (en un teléfono de 520 dpi: 1,6 veces). */
private const val TILE_SCALE_PER_DENSITY = 0.5f

/** Límites de ese factor: por debajo las letras del mapa se vuelven ilegibles y por encima el mapa se ve borroso. */
private const val MIN_TILE_SCALE = 1.25f
private const val MAX_TILE_SCALE = 2f

/** Zoom con el que abre el mapa y al que vuelve al encontrar la ubicación (con la escala de arriba, unas pocas calles a la vista). */
private const val START_ZOOM = 17.4

/** Al centrar en un punto el mapa se acerca al menos hasta este zoom (unas pocas calles a la vista). */
private const val CENTER_MIN_ZOOM = 16.5

/** Por debajo de este error (m) no se dibuja el círculo: el punto ya dice todo. */
private const val MIN_ACCURACY_CIRCLE_M = 8f

/** Un error mayor se dibuja con este radio (m) para que el círculo no tape todo el mapa. */
private const val MAX_ACCURACY_CIRCLE_M = 3000.0
