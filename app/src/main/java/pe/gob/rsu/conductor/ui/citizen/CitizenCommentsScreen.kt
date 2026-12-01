package pe.gob.rsu.conductor.ui.citizen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pe.gob.rsu.conductor.AppContainer
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.data.model.CitizenComment
import pe.gob.rsu.conductor.data.model.CommentLocation
import pe.gob.rsu.conductor.data.model.CommentQuota
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.location.GeoPoint
import pe.gob.rsu.conductor.ui.appViewModel
import pe.gob.rsu.conductor.ui.components.AppCard
import pe.gob.rsu.conductor.ui.components.BigButton
import pe.gob.rsu.conductor.ui.components.ButtonStyle
import pe.gob.rsu.conductor.ui.components.EmptyState
import pe.gob.rsu.conductor.ui.components.GradientHeader
import pe.gob.rsu.conductor.ui.components.LocalSnackbar
import pe.gob.rsu.conductor.ui.components.StatusChip
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.components.Tone
import pe.gob.rsu.conductor.ui.components.rememberLocationRequester
import pe.gob.rsu.conductor.ui.theme.RsuColors
import pe.gob.rsu.conductor.util.Fmt
import pe.gob.rsu.conductor.util.Photos
import java.io.File
import java.util.UUID
import kotlin.math.ceil

/** Lo mínimo y lo máximo que admite el sistema en el texto de un comentario. */
const val MIN_COMMENT_BODY = 5
const val MAX_COMMENT_BODY = 1000

/** Cuántas fotos se pueden adjuntar a un comentario. */
const val MAX_COMMENT_PHOTOS = 3

/** Hasta cuándo se busca el GPS al adjuntar la ubicación: con una precisión de [GOOD_FIX_M] o mejor se queda con esa y no espera más. */
private const val LOCATE_TIMEOUT_MS = 12_000L
private const val GOOD_FIX_M = 35f

/** Si la ubicación se tomó hace más de esto (la persona estuvo escribiendo) se intenta renovar al enviar, por hasta [REFRESH_TIMEOUT_MS]. */
private const val STALE_FIX_MS = 120_000L
private const val REFRESH_TIMEOUT_MS = 5_000L

data class CommentsState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** Los comentarios que ya envió, del más reciente al más antiguo. */
    val comments: List<CitizenComment> = emptyList(),
    val quota: CommentQuota = CommentQuota(),
    val loadError: String? = null,
    // El comentario que está escribiendo.
    val body: String = "",
    val photos: List<ByteArray> = emptyList(),
    val photoNote: String? = null,
    /** ¿Quiere adjuntar su ubicación actual a este comentario? Se decide en cada comentario: después de enviarlo vuelve a apagarse. */
    val shareLocation: Boolean = false,
    /** Buscando el GPS. */
    val locating: Boolean = false,
    /** La ubicación ya tomada (con su precisión en metros). */
    val location: GeoPoint? = null,
    val locationNote: String? = null,
    val sending: Boolean = false,
    val error: String? = null,
) {
    /** Se puede enviar con el texto mínimo, sin un envío en marcha ni una ubicación buscándose y mientras quede cupo en la hora. */
    val canSend: Boolean get() = body.trim().length >= MIN_COMMENT_BODY && !sending && !locating && quota.remaining > 0
}

/** La ubicación como la recibe el sistema: la precisión en metros enteros (hacia arriba) y con el tope que admite. */
internal fun GeoPoint.toCommentLocation() = CommentLocation(latitude, longitude, accuracy?.let { ceil(it.toDouble()).toInt().coerceIn(0, 65_535) })

class CommentsViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CommentsState())
    val state: StateFlow<CommentsState> = _state.asStateFlow()

    /** Se emite cuando el comentario se envió. */
    val sent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Identifica este comentario ante el sistema: si el envío se reintenta (se cortó la señal justo al final) el sistema no lo guarda
     * dos veces ni lo cuenta dos veces en el límite. Cambia cuando la persona modifica lo que va a enviar y después de cada envío.
     */
    private var draftId = newId()

    init {
        load(first = true)
    }

    fun refresh() = load(first = false)

    private fun load(first: Boolean) {
        _state.update { it.copy(loading = first, refreshing = !first) }
        viewModelScope.launch {
            try {
                val list = container.citizens.comments()
                _state.update { it.copy(loading = false, refreshing = false, comments = list.data, quota = list.quota, loadError = null) }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, refreshing = false, loadError = if (it.comments.isEmpty()) e.message else null) }
            }
        }
    }

    fun onBody(value: String) {
        draftId = newId()
        _state.update { it.copy(body = value.take(MAX_COMMENT_BODY), error = null) }
    }

    /** Agrega fotos ya reducidas (hasta el máximo); [unreadable] son las que no se pudieron leer. */
    fun addPhotos(photos: List<ByteArray>, unreadable: Int = 0) {
        draftId = newId()
        _state.update {
            val room = (MAX_COMMENT_PHOTOS - it.photos.size).coerceAtLeast(0)
            val kept = photos.take(room)
            val note = when {
                unreadable > 0 -> "No se pudo leer ${if (unreadable == 1) "una foto" else "$unreadable fotos"}. Pruebe con otra."
                kept.size < photos.size -> "Solo se pueden adjuntar $MAX_COMMENT_PHOTOS fotos."
                else -> null
            }
            it.copy(photos = it.photos + kept, photoNote = note, error = null)
        }
    }

    fun removePhoto(index: Int) {
        draftId = newId()
        _state.update { it.copy(photos = it.photos.filterIndexed { i, _ -> i != index }, photoNote = null) }
    }

    /** El momento en que se tomó la ubicación actual (para saber si ya está vieja al enviar). */
    private var locatedAt = 0L

    /** Busca la ubicación actual del teléfono ([gpsOn]: ¿está encendida la ubicación?) y la deja lista para adjuntarla al comentario. */
    fun locate(gpsOn: Boolean) {
        if (!gpsOn) {
            _state.update { it.copy(shareLocation = false, locating = false, location = null, locationNote = "Encienda la ubicación del teléfono para adjuntarla.") }
            return
        }
        draftId = newId()
        _state.update { it.copy(shareLocation = true, locating = true, locationNote = null, error = null) }
        viewModelScope.launch {
            val fix = bestFix(LOCATE_TIMEOUT_MS)
            locatedAt = System.currentTimeMillis()
            _state.update {
                when {
                    // La persona pudo apagar la opción mientras se buscaba: entonces no se adjunta nada.
                    !it.shareLocation -> it.copy(locating = false)
                    fix == null -> it.copy(
                        shareLocation = false, locating = false, location = null,
                        locationNote = "No se pudo obtener su ubicación. Revise que el GPS esté encendido e intente de nuevo.",
                    )
                    else -> it.copy(locating = false, location = fix)
                }
            }
        }
    }

    /** No quiere adjuntar su ubicación (o apagó la opción): no se envía nada de dónde está. */
    fun dropLocation() {
        draftId = newId()
        _state.update { it.copy(shareLocation = false, locating = false, location = null, locationNote = null) }
    }

    fun onLocationDenied() {
        _state.update { it.copy(shareLocation = false, locating = false, location = null, locationNote = "Sin el permiso de ubicación no se puede adjuntar dónde está.") }
    }

    /** La mejor posición que llegue en [timeoutMs]: se queda con la primera que sea buena ([GOOD_FIX_M]) y, si no, con la más precisa. */
    private suspend fun bestFix(timeoutMs: Long): GeoPoint? {
        var best: GeoPoint? = null
        try {
            withTimeoutOrNull(timeoutMs) {
                container.locationSource.updates(1_000).first { fix ->
                    val accuracy = fix.accuracy ?: Float.MAX_VALUE
                    if (accuracy <= (best?.accuracy ?: Float.MAX_VALUE)) best = fix
                    accuracy <= GOOD_FIX_M
                }
            }
        } catch (e: SecurityException) {
            // Sin permiso de ubicación: no hay posición que adjuntar.
        }
        return best
    }

    fun send() {
        val s = _state.value
        if (!s.canSend) return
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            try {
                var spot = if (s.shareLocation) s.location else null
                // Si la ubicación se tomó hace rato (la persona estuvo escribiendo) se intenta renovarla; si no se puede, va la que ya tenía.
                if (spot != null && System.currentTimeMillis() - locatedAt > STALE_FIX_MS) {
                    bestFix(REFRESH_TIMEOUT_MS)?.let { spot = it }
                }
                val result = container.citizens.sendComment(s.body.trim(), s.photos, draftId, spot?.toCommentLocation())
                draftId = newId()
                _state.update {
                    it.copy(
                        sending = false, body = "", photos = emptyList(), photoNote = null,
                        shareLocation = false, location = null, locationNote = null,
                        comments = listOf(result.data) + it.comments.filter { c -> c.id != result.data.id }, quota = result.quota,
                    )
                }
                sent.emit(Unit)
            } catch (e: ApiException) {
                _state.update { it.copy(sending = false, error = e.message) }
                // Al llegar al límite el cupo que se veía estaba desactualizado: se vuelve a pedir para mostrar cuánto falta.
                if (e.code == 429) load(first = false)
            }
        }
    }

    private fun newId() = UUID.randomUUID().toString()
}

/** «Comentarios»: el vecino cuenta qué ocurre en su zona (con fotos, hasta 5 por hora) y ve en qué estado va cada uno. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CitizenCommentsScreen() {
    val vm = appViewModel { CommentsViewModel(it) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val container = remember { (context.applicationContext as RsuApp).container }
    // La foto que se está mirando a pantalla completa: el comentario y cuál de sus fotos.
    var viewing by remember { mutableStateOf<Pair<CitizenComment, Int>?>(null) }

    LaunchedEffect(Unit) { vm.sent.collect { snackbar.showSnackbar("¡Gracias! Su comentario fue enviado.") } }

    // Adjuntar la ubicación pide el permiso solo si hace falta y busca el GPS al tenerlo.
    val askLocation = rememberLocationRequester(
        onGranted = { vm.locate(container.locationSource.enabled()) },
        onDenied = vm::onLocationDenied,
    )

    // La cámara guarda la foto en un archivo temporal; la galería entrega direcciones que se copian y se reducen igual.
    var pending by remember { mutableStateOf<Pair<Uri, File>?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val target = pending
        pending = null
        if (taken && target != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { Photos.compress(target.second).also { target.second.delete() } }
                if (bytes != null) vm.addPhotos(listOf(bytes)) else vm.addPhotos(emptyList(), unreadable = 1)
            }
        } else {
            target?.second?.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_COMMENT_PHOTOS)) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { uris.mapNotNull { Photos.compress(context, it) } }
                vm.addPhotos(bytes, unreadable = uris.size - bytes.size)
            }
        }
    }

    PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
            GradientHeader(Modifier.fillMaxWidth()) {
                Column(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp)) {
                    T("Comentarios", 24, FontWeight.ExtraBold, Color.White, lineHeight = 30)
                    T("Cuéntenos qué ocurre con la recolección en su zona", 13, FontWeight.SemiBold, Color.White.copy(alpha = 0.75f))
                }
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.height(2.dp))
                NewComment(
                    s,
                    onBody = vm::onBody,
                    onCamera = {
                        val target = Photos.newCaptureTarget(context)
                        pending = target
                        camera.launch(target.first)
                    },
                    onGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onRemovePhoto = vm::removePhoto,
                    onShareLocation = { on -> if (on) askLocation() else vm.dropLocation() },
                    onRefreshLocation = askLocation,
                    onSend = vm::send,
                )

                T("MIS COMENTARIOS", 11, FontWeight.ExtraBold, RsuColors.Soft, letterSpacing = 1f)
                when {
                    s.loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RsuColors.Brand) }
                    s.loadError != null -> EmptyState(Icons.Rounded.ChatBubbleOutline, "No se pudieron cargar", s.loadError!!)
                    s.comments.isEmpty() -> EmptyState(Icons.Rounded.ChatBubbleOutline, "Aún no ha enviado comentarios", "Lo que escriba aparecerá aquí con su estado: pendiente, en revisión o atendido.")
                    else -> s.comments.forEach { comment -> CommentCard(comment, onPhoto = { index -> viewing = comment to index }) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    viewing?.let { (comment, index) -> PhotoViewer(comment.id, comment.images, index, onClose = { viewing = null }) }
}

@Composable
private fun NewComment(
    s: CommentsState,
    onBody: (String) -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onRemovePhoto: (Int) -> Unit,
    onShareLocation: (Boolean) -> Unit,
    onRefreshLocation: () -> Unit,
    onSend: () -> Unit,
) {
    val full = s.photos.size >= MAX_COMMENT_PHOTOS
    AppCard(Modifier.fillMaxWidth(), radius = 22.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T("Nuevo comentario", 17, FontWeight.ExtraBold)
            OutlinedTextField(
                value = s.body, onValueChange = onBody, modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8,
                shape = RoundedCornerShape(16.dp), enabled = !s.sending,
                placeholder = { T("Escriba aquí qué ocurrió (por ejemplo: el camión no pasó por mi calle)…", 14, FontWeight.Medium, RsuColors.Soft, lineHeight = 19) },
                supportingText = { T("${s.body.length} / $MAX_COMMENT_BODY", 11, FontWeight.SemiBold, RsuColors.Muted) },
                colors = fieldColors(),
            )

            T("FOTOS (OPCIONAL, HASTA $MAX_COMMENT_PHOTOS)", 10, FontWeight.ExtraBold, RsuColors.Muted, letterSpacing = 0.8f)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                s.photos.forEachIndexed { i, bytes -> Thumb(bytes, onRemove = { onRemovePhoto(i) }, enabled = !s.sending) }
                if (!full) {
                    PhotoButton(Icons.Rounded.PhotoCamera, "Cámara", onCamera, enabled = !s.sending)
                    PhotoButton(Icons.Rounded.PhotoLibrary, "Galería", onGallery, enabled = !s.sending)
                }
            }
            s.photoNote?.let { T(it, 12, FontWeight.SemiBold, RsuColors.WarnText, lineHeight = 16) }

            LocationOption(s, onShareLocation, onRefreshLocation)

            QuotaNote(s.quota)

            if (s.error != null) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.BadBg).padding(12.dp)) {
                    T(s.error, 13, FontWeight.SemiBold, RsuColors.BadDark, lineHeight = 18)
                }
            }

            BigButton(
                text = if (s.sending) "Enviando…" else "Enviar comentario",
                onClick = onSend, style = if (s.canSend) ButtonStyle.Brand else ButtonStyle.Off, height = 52.dp, textSize = 15,
            )
        }
    }
}

/**
 * «Adjuntar mi ubicación actual» (opcional): el vecino decide en cada comentario si manda dónde está. Mientras busca el GPS lo dice y, al
 * tenerla, muestra con qué precisión; se puede actualizar o quitar con el mismo interruptor.
 */
@Composable
private fun LocationOption(s: CommentsState, onToggle: (Boolean) -> Unit, onRefresh: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T("UBICACIÓN (OPCIONAL)", 10, FontWeight.ExtraBold, RsuColors.Muted, letterSpacing = 0.8f)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RsuColors.Brand50).padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.MyLocation, null, tint = RsuColors.Brand, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("Adjuntar mi ubicación actual", 14, FontWeight.ExtraBold, RsuColors.Brand700, lineHeight = 18)
                T("Ayuda a ubicar el problema. Solo la ve la municipalidad y usted decide en cada comentario.", 11, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 15)
            }
            Switch(checked = s.shareLocation, onCheckedChange = onToggle, enabled = !s.sending)
        }

        when {
            s.locating -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = RsuColors.Brand, strokeWidth = 2.dp)
                T("Obteniendo su ubicación…", 12, FontWeight.SemiBold, RsuColors.Muted)
            }
            s.shareLocation && s.location != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Check, null, tint = RsuColors.OkDark, modifier = Modifier.size(18.dp))
                val accuracy = s.location.accuracy?.let { " (precisión de ±${ceil(it.toDouble()).toInt()} m)" }.orEmpty()
                T("Ubicación lista$accuracy", 12, FontWeight.SemiBold, RsuColors.OkDark, modifier = Modifier.weight(1f))
                if (!s.sending) {
                    Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onRefresh).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        T("Actualizar", 12, FontWeight.ExtraBold, RsuColors.Brand)
                    }
                }
            }
        }
        s.locationNote?.let { T(it, 12, FontWeight.SemiBold, RsuColors.WarnText, lineHeight = 16) }
    }
}

/** Cuántos comentarios le quedan en la hora; si ya llegó al límite, cuánto falta para poder enviar otro. */
@Composable
private fun QuotaNote(quota: CommentQuota) {
    val blocked = quota.remaining <= 0
    val text = if (blocked) {
        val minutes = (((quota.retryAfter ?: 60L) + 59) / 60).coerceAtLeast(1)
        "Llegó al límite de ${quota.limit} comentarios por hora. Podrá enviar otro en $minutes ${if (minutes == 1L) "minuto" else "minutos"}."
    } else {
        "Le ${if (quota.remaining == 1) "queda 1 comentario" else "quedan ${quota.remaining} comentarios"} esta hora (máximo ${quota.limit} por hora)."
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (blocked) RsuColors.WarnSoft else RsuColors.Brand50).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Schedule, null, tint = if (blocked) RsuColors.WarnDark else RsuColors.Brand700, modifier = Modifier.size(18.dp))
        T(text, 12, FontWeight.SemiBold, if (blocked) RsuColors.WarnText else RsuColors.Brand700, lineHeight = 16)
    }
}

@Composable
private fun PhotoButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, enabled: Boolean) {
    Row(
        Modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(RsuColors.Brand50).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = RsuColors.Brand, modifier = Modifier.size(20.dp))
        T(label, 13, FontWeight.ExtraBold, RsuColors.Brand700)
    }
}

/** La miniatura de una foto adjunta, con su botón para quitarla. */
@Composable
private fun Thumb(bytes: ByteArray, onRemove: () -> Unit, enabled: Boolean) {
    val bitmap = remember(bytes) { decodeThumb(bytes)?.asImageBitmap() }
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(RsuColors.Gray)) {
        if (bitmap != null) Image(bitmap, "Foto adjunta", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(
            Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape).background(RsuColors.Ink.copy(alpha = 0.75f)).clickable(enabled = enabled, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Close, "Quitar la foto", tint = Color.White, modifier = Modifier.size(14.dp)) }
    }
}

/** Una miniatura liviana: la foto ya viene reducida (1280 px), aquí se lee a un cuarto de ese tamaño. */
private fun decodeThumb(bytes: ByteArray): Bitmap? =
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 })

@Composable
private fun CommentCard(c: CitizenComment, onPhoto: (Int) -> Unit) {
    AppCard(Modifier.fillMaxWidth(), radius = 18.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                T(Fmt.dateTime(c.createdAt), 12, FontWeight.SemiBold, RsuColors.Muted)
                when {
                    c.isAttended -> StatusChip(c.statusLabel, Tone.Ok, Icons.Rounded.Check)
                    c.isReviewing -> StatusChip(c.statusLabel, Tone.Brand)
                    else -> StatusChip(c.statusLabel, Tone.Warn)
                }
            }
            T(c.body, 14, FontWeight.Medium, lineHeight = 20)
            when {
                // Las fotos que adjuntó: miniaturas que se abren a pantalla completa al tocarlas.
                c.images.isNotEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    c.images.forEachIndexed { index, image ->
                        CommentPhoto(c.id, image.id, Modifier.size(80.dp).clip(RoundedCornerShape(14.dp)), onClick = { onPhoto(index) })
                    }
                }
                // Un servidor anterior solo dice cuántas fotos tiene, no cuáles.
                c.imagesCount > 0 -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PhotoLibrary, null, tint = RsuColors.Muted, modifier = Modifier.size(16.dp))
                    T("${c.imagesCount} ${if (c.imagesCount == 1) "foto" else "fotos"}", 12, FontWeight.SemiBold, RsuColors.Muted)
                }
            }
            c.location?.let { place ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocationOn, null, tint = RsuColors.Brand, modifier = Modifier.size(16.dp))
                    T("Con su ubicación${place.accuracy?.let { " (±$it m)" }.orEmpty()}", 12, FontWeight.SemiBold, RsuColors.Muted)
                }
            }
        }
    }
}
