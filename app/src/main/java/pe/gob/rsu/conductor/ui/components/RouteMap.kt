package pe.gob.rsu.conductor.ui.components

import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import pe.gob.rsu.conductor.R

/** Una coordenada (latitud, longitud) para dibujar en el mapa. */
typealias LatLng = Pair<Double, Double>

/**
 * Mapa de OpenStreetMap (osmdroid, sin llave) con la trayectoria del recorrido, el punto de inicio, el de fin y la
 * ubicación actual. Con [follow] el mapa acompaña a la ubicación actual; con [fitTrail] se ajusta a toda la trayectoria.
 */
@Composable
fun RouteMap(
    modifier: Modifier = Modifier,
    trail: List<LatLng> = emptyList(),
    current: LatLng? = null,
    showStart: Boolean = false,
    showEnd: Boolean = false,
    follow: Boolean = false,
    fitTrail: Boolean = false,
    bottomPaddingPx: Int = 0,
    onUserMoved: () -> Unit = {},
) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 4.0
            controller.setZoom(17.0)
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

    AndroidView(
        factory = {
            mapView.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_MOVE) onUserMoved()
                false
            }
            mapView
        },
        modifier = modifier,
        update = { map ->
            map.overlays.clear()
            val points = trail.map { GeoPoint(it.first, it.second) }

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

            fun pin(point: GeoPoint, res: Int) {
                map.overlays.add(Marker(map).apply {
                    position = point
                    icon = ContextCompat.getDrawable(context, res)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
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
            if (current != null) {
                val here = GeoPoint(current.first, current.second)
                dot(here, 52, 0x290372AE, 0, AColor.TRANSPARENT)
                dot(here, 24, 0xFF0372AE.toInt(), 3, AColor.WHITE)
            }

            when {
                fitTrail && points.isNotEmpty() -> if (!firstFit[0]) {
                    firstFit[0] = true
                    map.post {
                        if (points.size == 1 || points.all { it == points.first() }) {
                            map.controller.setCenter(points.first())
                        } else {
                            map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), false, (56 * density).toInt())
                        }
                    }
                }
                follow && current != null -> map.controller.animateTo(GeoPoint(current.first, current.second))
            }
            map.invalidate()
        },
    )
}
