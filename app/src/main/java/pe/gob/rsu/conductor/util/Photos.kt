package pe.gob.rsu.conductor.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * La foto de una incidencia: la cámara del teléfono la guarda en un archivo temporal de la app y aquí se reduce (lado mayor de
 * [MAX_SIDE_PX], JPEG) antes de enviarla, para que pese unos 300 KB aunque la cámara sea de 50 megapíxeles.
 */
object Photos {
    /** Lado mayor de la foto que se envía. */
    const val MAX_SIDE_PX = 1280

    /** Calidad del JPEG (0 a 100). */
    const val JPEG_QUALITY = 80

    private const val FOLDER = "photos"

    /** Un archivo temporal nuevo donde la cámara guardará la foto y la dirección con la que se le entrega (FileProvider). */
    fun newCaptureTarget(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, FOLDER).apply { mkdirs() }
        val file = File.createTempFile("incidencia_", ".jpg", dir)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) to file
    }

    /**
     * Una foto elegida de la galería (una dirección content://): se copia a un archivo temporal y se reduce igual que la de la cámara.
     * Null si no se puede leer o no es una imagen.
     */
    fun compress(context: Context, uri: Uri, maxSide: Int = MAX_SIDE_PX, quality: Int = JPEG_QUALITY): ByteArray? {
        val dir = File(context.cacheDir, FOLDER).apply { mkdirs() }
        val file = File.createTempFile("comentario_", ".jpg", dir)
        return try {
            val copied = context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            if (copied == null) null else compress(file, maxSide, quality)
        } catch (e: Exception) {
            null
        } finally {
            file.delete()
        }
    }

    /** Borra las fotos temporales (ya se enviaron o se descartaron). */
    fun cleanup(context: Context) {
        File(context.cacheDir, FOLDER).listFiles()?.forEach { it.delete() }
    }

    /**
     * Lee la foto, la gira según su orientación (los teléfonos guardan las fotos «acostadas» con una marca de giro), la reduce y la
     * devuelve como JPEG. Null si el archivo no es una imagen legible.
     */
    fun compress(file: File, maxSide: Int = MAX_SIDE_PX, quality: Int = JPEG_QUALITY): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null

        val degrees = rotationDegrees(runCatching { ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL))
        val scale = scaleFor(decoded.width, decoded.height, maxSide)

        val matrix = Matrix().apply {
            if (degrees != 0) postRotate(degrees.toFloat())
            if (scale < 1f) postScale(scale, scale)
        }
        val result = if (degrees != 0 || scale < 1f) Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true) else decoded

        return ByteArrayOutputStream().use { out ->
            result.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }.also {
            if (result !== decoded) result.recycle()
            decoded.recycle()
        }
    }

    /** Potencia de 2 con la que se lee la imagen para no cargar la foto entera en memoria: la mayor que deja el lado mayor ≥ [maxSide]. */
    fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= maxSide) sample *= 2
        return sample
    }

    /** Cuánto reducir una imagen (1 = nada) para que su lado mayor sea [maxSide]. */
    fun scaleFor(width: Int, height: Int, maxSide: Int): Float {
        val longest = maxOf(width, height)
        return if (longest > maxSide) maxSide.toFloat() / longest else 1f
    }

    /** Grados que hay que girar la foto según su marca de orientación (EXIF). */
    fun rotationDegrees(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
