package pe.gob.rsu.conductor.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pe.gob.rsu.conductor.location.GeoPoint
import pe.gob.rsu.conductor.ui.citizen.CommentsState
import pe.gob.rsu.conductor.ui.citizen.toCommentLocation

/** La ubicación que el vecino adjunta a un comentario: cómo se manda al sistema y cuándo se puede enviar. */
class CommentLocationTest {
    @Test
    fun `la precision se manda en metros enteros hacia arriba`() {
        assertEquals(13, GeoPoint(-6.77, -79.84, 12.3f).toCommentLocation().accuracy)
        assertEquals(12, GeoPoint(-6.77, -79.84, 12f).toCommentLocation().accuracy)
        assertEquals(1, GeoPoint(-6.77, -79.84, 0.2f).toCommentLocation().accuracy)
    }

    @Test
    fun `sin precision se manda solo el punto`() {
        val place = GeoPoint(-6.77, -79.84).toCommentLocation()

        assertEquals(-6.77, place.latitude, 0.0)
        assertEquals(-79.84, place.longitude, 0.0)
        assertNull(place.accuracy)
    }

    @Test
    fun `una precision enorme no pasa el tope que admite el sistema`() {
        assertEquals(65_535, GeoPoint(-6.77, -79.84, 250_000f).toCommentLocation().accuracy)
    }

    @Test
    fun `no se puede enviar mientras se busca la ubicacion`() {
        val ready = CommentsState(loading = false, body = "Hay basura en la esquina.")
        assertEquals(true, ready.canSend)
        assertEquals(false, ready.copy(shareLocation = true, locating = true).canSend)
        assertEquals(true, ready.copy(shareLocation = true, locating = false, location = GeoPoint(-6.77, -79.84, 10f)).canSend)
    }

    @Test
    fun `por defecto un comentario nuevo no lleva ubicacion`() {
        val state = CommentsState()

        assertEquals(false, state.shareLocation)
        assertNull(state.location)
    }
}
