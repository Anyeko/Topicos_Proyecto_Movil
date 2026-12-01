package pe.gob.rsu.conductor.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZonedDateTime

class AlertLogicTest {
    // ---- «Avísame cuando se acerque» (en metros) -------------------------------------------------------------------------------

    @Test
    fun `las distancias se eligen en metros y son las que acepta el servidor`() {
        assertEquals(listOf(200, 300, 500, 1000), Proximity.OPTIONS_M)
        assertTrue(Proximity.DEFAULT_M in Proximity.OPTIONS_M)
    }

    @Test
    fun `la distancia se escribe en metros o en kilometros`() {
        assertEquals("200 m", Proximity.label(200))
        assertEquals("500 m", Proximity.label(500))
        assertEquals("1 km", Proximity.label(1000))
        assertEquals("2 km", Proximity.label(2000))
        assertEquals("1500 m", Proximity.label(1500))
    }

    @Test
    fun `la casa sale del telefono redondeada a unos cien metros`() {
        // Tres decimales: la ubicación exacta nunca viaja al servidor.
        assertEquals(-6.759, Proximity.roundHome(-6.75912345), 0.0000001)
        assertEquals(-79.842, Proximity.roundHome(-79.84198765), 0.0000001)
        assertEquals(-6.76, Proximity.roundHome(-6.7600001), 0.0000001)
        // Lo redondeado queda a menos de 80 m de lo real (0,0005° de latitud ≈ 55 m, y lo mismo de longitud).
        val exact = pe.gob.rsu.conductor.util.Geo.distance(-6.75912345, -79.84198765, Proximity.roundHome(-6.75912345), Proximity.roundHome(-79.84198765))
        assertTrue("quedó a $exact m", exact < 80.0)
    }

    // ---- Recordatorio de sacar la basura -----------------------------------------------------------------------------------------

    private val zone = ReminderPlanner.ZONE
    private val monday = LocalDate.of(2027, 3, 1)
    private fun pickup(date: LocalDate, start: String = "06:00") = UpcomingPickup(date, LocalTime.parse(start))

    @Test
    fun `la noche anterior suena a las ocho de la noche del dia antes`() {
        val at = ReminderPlanner.reminderAt(pickup(monday), ReminderLead.NIGHT_BEFORE)!!
        assertEquals(ZonedDateTime.of(2027, 2, 28, 20, 0, 0, 0, zone), at)
    }

    @Test
    fun `dos horas antes suena dos horas antes de que empiece el turno`() {
        assertEquals(ZonedDateTime.of(2027, 3, 1, 4, 0, 0, 0, zone), ReminderPlanner.reminderAt(pickup(monday, "06:00"), ReminderLead.TWO_HOURS))
        assertEquals(ZonedDateTime.of(2027, 3, 1, 12, 30, 0, 0, zone), ReminderPlanner.reminderAt(pickup(monday, "14:30"), ReminderLead.TWO_HOURS))
    }

    @Test
    fun `sin recordatorio no hay hora`() {
        assertNull(ReminderPlanner.reminderAt(pickup(monday), ReminderLead.OFF))
        assertNull(ReminderPlanner.next(listOf(pickup(monday)), ReminderLead.OFF, ZonedDateTime.of(2027, 2, 1, 0, 0, 0, 0, zone)))
    }

    @Test
    fun `el proximo recordatorio es el mas cercano que todavia no paso`() {
        val days = listOf(pickup(monday), pickup(monday.plusDays(2)), pickup(monday.plusDays(4)))

        // El sábado 27 a mediodía: el próximo es el del domingo 28 por la noche (para el lunes).
        val first = ReminderPlanner.next(days, ReminderLead.NIGHT_BEFORE, ZonedDateTime.of(2027, 2, 27, 12, 0, 0, 0, zone))!!
        assertEquals(monday, first.first.date)
        assertEquals(ZonedDateTime.of(2027, 2, 28, 20, 0, 0, 0, zone), first.second)

        // Pasado ese aviso, el siguiente es el del martes por la noche (para el miércoles).
        val second = ReminderPlanner.next(days, ReminderLead.NIGHT_BEFORE, ZonedDateTime.of(2027, 2, 28, 20, 0, 1, 0, zone))!!
        assertEquals(monday.plusDays(2), second.first.date)
        assertEquals(ZonedDateTime.of(2027, 3, 2, 20, 0, 0, 0, zone), second.second)

        // Si ya pasaron todos, no hay próximo.
        assertNull(ReminderPlanner.next(days, ReminderLead.NIGHT_BEFORE, ZonedDateTime.of(2027, 3, 10, 0, 0, 0, 0, zone)))
    }

    @Test
    fun `el aviso exacto de ahora no cuenta como proximo`() {
        val at = ZonedDateTime.of(2027, 2, 28, 20, 0, 0, 0, zone)
        assertNull(ReminderPlanner.next(listOf(pickup(monday)), ReminderLead.NIGHT_BEFORE, at))
    }

    @Test
    fun `el mensaje dice cuando pasa el camion y que hay que hacer`() {
        assertEquals("Mañana pasa el camión por su zona (desde las 06:00). Saque la basura esta noche.", ReminderPlanner.message(pickup(monday), ReminderLead.NIGHT_BEFORE))
        assertEquals("Hoy el camión pasa por su zona desde las 14:30. Es hora de sacar la basura.", ReminderPlanner.message(pickup(monday, "14:30"), ReminderLead.TWO_HOURS))
        assertEquals("", ReminderPlanner.message(pickup(monday), ReminderLead.OFF))
    }

    @Test
    fun `los dias guardados se leen igual que se escribieron`() {
        val p = pickup(monday, "06:00")
        assertEquals("2027-03-01|06:00", p.encode())
        assertEquals(p, UpcomingPickup.decode(p.encode()))
        assertNull(UpcomingPickup.decode("basura"))
        assertNull(UpcomingPickup.decode("2027-03-01|no-es-hora"))
    }

    @Test
    fun `la opcion guardada se reconoce y una desconocida es sin recordatorio`() {
        assertEquals(ReminderLead.NIGHT_BEFORE, ReminderLead.of("night"))
        assertEquals(ReminderLead.TWO_HOURS, ReminderLead.of("2h"))
        assertEquals(ReminderLead.OFF, ReminderLead.of(null))
        assertEquals(ReminderLead.OFF, ReminderLead.of("cualquier cosa"))
    }

    // ---- El calendario de la zona -------------------------------------------------------------------------------------------------

    @Test
    fun `el calendario empieza en lunes y deja vacias las casillas antes del dia uno`() {
        // Marzo de 2027 empieza en lunes: ninguna casilla vacía.
        assertEquals(monday, MonthGrid.cells(YearMonth.of(2027, 3)).first())
        // Noviembre de 2026 empieza en domingo: seis casillas vacías (lunes a sábado).
        val november = MonthGrid.cells(YearMonth.of(2026, 11))
        assertEquals(6, november.takeWhile { it == null }.size)
        assertEquals(LocalDate.of(2026, 11, 1), november[6])
        assertEquals(LocalDate.of(2026, 11, 30), november.last())
    }

    @Test
    fun `el calendario se arma en semanas completas de siete dias`() {
        val weeks = MonthGrid.weeks(YearMonth.of(2026, 11))
        assertTrue(weeks.all { it.size == 7 })
        // Seis casillas vacías + 30 días = 36 casillas: seis semanas.
        assertEquals(6, weeks.size)
        assertEquals(30, weeks.flatten().filterNotNull().size)
        // Cada día cae en su columna: el 30 de noviembre de 2026 es lunes (la primera columna).
        assertEquals(LocalDate.of(2026, 11, 30), weeks.last().first())
    }
}
