package pe.gob.rsu.conductor.util

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Test

/** Las cuentas con las que se reduce la foto de una incidencia (leerla y comprimirla necesita Android: se prueba en el teléfono). */
class PhotosTest {
    @Test
    fun `una foto de 50 megapixeles se lee reducida para no llenar la memoria`() {
        // 8160 x 6120 con lado máximo 1280: se puede leer a 1/4 (2040 px) sin pasarse por debajo de 1280.
        assertEquals(4, Photos.sampleSize(8160, 6120, 1280))
        assertEquals(2, Photos.sampleSize(4000, 3000, 1280))
        assertEquals(1, Photos.sampleSize(1600, 1200, 1280))
    }

    @Test
    fun `una foto pequena se lee entera`() {
        assertEquals(1, Photos.sampleSize(800, 600, 1280))
        assertEquals(1, Photos.sampleSize(1280, 720, 1280))
    }

    @Test
    fun `se reduce hasta que el lado mayor mida lo pedido y nunca se agranda`() {
        assertEquals(0.5f, Photos.scaleFor(2560, 1440, 1280), 0.0001f)
        assertEquals(1280f / 1600f, Photos.scaleFor(1200, 1600, 1280), 0.0001f)
        assertEquals(1f, Photos.scaleFor(1000, 800, 1280), 0f)
        assertEquals(1f, Photos.scaleFor(1280, 960, 1280), 0f)
    }

    @Test
    fun `la marca de orientacion de la camara se convierte en grados`() {
        assertEquals(0, Photos.rotationDegrees(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(90, Photos.rotationDegrees(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(180, Photos.rotationDegrees(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(270, Photos.rotationDegrees(ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(0, Photos.rotationDegrees(ExifInterface.ORIENTATION_UNDEFINED))
    }
}
