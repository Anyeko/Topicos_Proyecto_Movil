package pe.gob.rsu.conductor.ui.citizen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.gob.rsu.conductor.RsuApp
import pe.gob.rsu.conductor.data.model.CommentImage
import pe.gob.rsu.conductor.data.repo.ApiException
import pe.gob.rsu.conductor.ui.components.T
import pe.gob.rsu.conductor.ui.theme.RsuColors

/**
 * Las fotos de los comentarios ya descargadas (por número de foto): al cambiar de pestaña, deslizar el visor o volver a abrir la lista no
 * se piden otra vez. Tiene un tope de memoria; lo más antiguo se descarta solo.
 */
object CommentPhotoCache {
    private val cache = object : LruCache<Long, ByteArray>(8 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: ByteArray): Int = value.size
    }

    fun get(id: Long): ByteArray? = cache.get(id)

    fun put(id: Long, bytes: ByteArray) {
        cache.put(id, bytes)
    }
}

/** Lado más largo (px) con el que se decodifica una miniatura y la foto abierta: la foto original es de 1 280 px. */
private const val THUMB_PX = 320
private const val FULL_PX = 1600

/** Decodifica la foto a un tamaño que cabe en [maxSide] px (lo más grande que se pueda sin pasarse), sin cargar la grande entera. */
internal fun decodeScaled(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/**
 * Una foto de un comentario propio. La descarga del servidor (solo su dueño puede) y la muestra: [full] la deja grande (para el visor)
 * y [fit] la muestra entera en lugar de recortarla. Si falla la descarga muestra un aviso y se vuelve a intentar al tocarla.
 */
@Composable
fun CommentPhoto(
    commentId: Long,
    imageId: Long,
    modifier: Modifier = Modifier,
    full: Boolean = false,
    fit: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as RsuApp).container }
    var bitmap by remember(imageId, full) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(imageId, full) { mutableStateOf(false) }
    var attempt by remember(imageId, full) { mutableIntStateOf(0) }

    LaunchedEffect(imageId, full, attempt) {
        failed = false
        val bytes = CommentPhotoCache.get(imageId) ?: try {
            container.citizens.commentImage(commentId, imageId).also { CommentPhotoCache.put(imageId, it) }
        } catch (e: ApiException) {
            null
        }
        val decoded = bytes?.let { withContext(Dispatchers.Default) { decodeScaled(it, if (full) FULL_PX else THUMB_PX) } }
        if (decoded == null) failed = true else bitmap = decoded
    }

    Box(
        modifier.background(if (full) Color.Black else RsuColors.Gray).let { base ->
            when {
                failed -> base.clickable { attempt++ }
                onClick != null && bitmap != null -> base.clickable(onClick = onClick)
                else -> base
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val shown = bitmap
        when {
            shown != null -> Image(
                shown.asImageBitmap(), "Foto del comentario", Modifier.fillMaxSize(),
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            )
            failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(6.dp)) {
                Icon(Icons.Rounded.BrokenImage, null, tint = RsuColors.Muted, modifier = Modifier.size(22.dp))
                T("Toque para reintentar", 9, FontWeight.SemiBold, RsuColors.Muted, lineHeight = 11)
            }
            else -> CircularProgressIndicator(Modifier.size(20.dp), color = RsuColors.Brand, strokeWidth = 2.dp)
        }
    }
}

/** Las fotos de un comentario a pantalla completa: se pasa de una a otra deslizando; la cruz (o atrás) lo cierra. */
@Composable
fun PhotoViewer(commentId: Long, images: List<CommentImage>, start: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val pager = rememberPagerState(initialPage = start.coerceIn(0, (images.size - 1).coerceAtLeast(0)), pageCount = { images.size })
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                CommentPhoto(commentId, images[page].id, Modifier.fillMaxSize(), full = true, fit = true)
            }
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).size(40.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, "Cerrar", tint = Color.White, modifier = Modifier.size(22.dp)) }
            if (images.size > 1) {
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                    T("${pager.currentPage + 1} de ${images.size}", 13, FontWeight.ExtraBold, Color.White)
                }
            }
        }
    }
}
