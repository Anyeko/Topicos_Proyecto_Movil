package pe.gob.rsu.conductor.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pe.gob.rsu.conductor.alerts.Notifier

class PushMessageTest {
    private fun data(type: String = "truck_near", extra: Map<String, String> = emptyMap()) = mapOf(
        "type" to type,
        "title" to "El camión se acerca",
        "body" to "El camión de su zona está a unos 280 m de su casa y se acerca.",
        "zone_id" to "4",
    ) + extra

    @Test
    fun `lee un aviso de que el camion se acerca`() {
        val push = PushMessage.parse(data(extra = mapOf("distance_m" to "280")))!!

        assertEquals(PushMessage.TRUCK_NEAR, push.type)
        assertEquals("El camión se acerca", push.title)
        assertEquals(4L, push.zoneId)
        assertNull(push.tourId)
        // Es el único que suena con prioridad alta.
        assertEquals(Notifier.CH_NEAR, push.channel)
        assertEquals(Notifier.ID_NEAR, push.notificationId)
    }

    @Test
    fun `los avisos de la zona usan su canal y cada tipo reemplaza a su anterior`() {
        val started = PushMessage.parse(data("tour_started", mapOf("tour_id" to "12")))!!
        val finished = PushMessage.parse(data("tour_finished", mapOf("tour_id" to "12")))!!
        val schedule = PushMessage.parse(data("schedule_changed"))!!

        listOf(started, finished, schedule).forEach { assertEquals(Notifier.CH_ZONE, it.channel) }
        assertEquals(12L, started.tourId)
        assertEquals(3, setOf(started.notificationId, finished.notificationId, schedule.notificationId).size)
        assertNotEquals(Notifier.ID_NEAR, started.notificationId)
    }

    @Test
    fun `un mensaje de un tipo desconocido o sin texto no se muestra`() {
        assertNull(PushMessage.parse(data("promocion")))
        assertNull(PushMessage.parse(data() - "title"))
        assertNull(PushMessage.parse(data() - "body"))
        assertNull(PushMessage.parse(data() + ("title" to "   ")))
        assertNull(PushMessage.parse(emptyMap()))
    }

    @Test
    fun `la zona y el recorrido son opcionales y un numero invalido se ignora`() {
        val push = PushMessage.parse(data(extra = mapOf("zone_id" to "abc", "tour_id" to "")))
        assertNotNull(push)
        assertNull(push!!.zoneId)
        assertNull(push.tourId)

        assertNull(PushMessage.parse(data() - "zone_id")!!.zoneId)
    }
}
