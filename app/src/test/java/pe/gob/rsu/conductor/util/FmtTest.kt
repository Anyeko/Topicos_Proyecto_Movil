package pe.gob.rsu.conductor.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class FmtTest {
    private val sabado = LocalDate.of(2026, 11, 7)

    @Test
    fun `cronometro con horas minutos y segundos`() {
        assertEquals("00:00:07", Fmt.clock(7))
        assertEquals("00:12:34", Fmt.clock(12 * 60 + 34))
        assertEquals("02:03:04", Fmt.clock(2 * 3600 + 3 * 60 + 4))
    }

    @Test
    fun `los segundos desde una fecha con el desfase horario que manda el sistema`() {
        // Lima es UTC-5: 04:30:12-05:00 es lo mismo que 09:30:12Z.
        val now = Instant.parse("2026-12-01T09:32:12Z").toEpochMilli()

        assertEquals(120L, Fmt.secondsSince("2026-12-01T04:30:12-05:00", now))
        assertEquals(120L, Fmt.secondsSince("2026-12-01T09:30:12Z", now))
        assertEquals(0L, Fmt.secondsSince("2026-12-01T04:32:12-05:00", now))
    }

    @Test
    fun `una fecha vacia o mal escrita no lanza error ni cierra la pantalla`() {
        assertNull(Fmt.secondsSince(null))
        assertNull(Fmt.secondsSince(""))
        assertNull(Fmt.secondsSince("   "))
        assertNull(Fmt.secondsSince("ayer por la tarde"))
        assertNull(Fmt.secondsSince("2026-12-01"))
    }

    @Test
    fun `cronometro no muestra tiempos negativos`() {
        assertEquals("00:00:00", Fmt.clock(-5))
    }

    @Test
    fun `duracion en horas y minutos`() {
        assertEquals("7:53 h", Fmt.hoursMinutes(7 * 3600 + 53 * 60))
        assertEquals("0:01 h", Fmt.hoursMinutes(62))
    }

    @Test
    fun `total de horas`() {
        assertEquals("109 h", Fmt.hoursTotal(109 * 3600L + 1800))
    }

    @Test
    fun `distancia con coma decimal`() {
        assertEquals("34,8 km", Fmt.km(34_800.0))
        assertEquals("0,0 km", Fmt.km(0.0))
        assertEquals("156,4 km", Fmt.km(156_400L))
    }

    @Test
    fun `coordenadas con punto decimal y cuatro decimales`() {
        assertEquals("-6.7835, -79.8466", Fmt.coords(-6.78351, -79.84662))
    }

    @Test
    fun `saludo segun la hora`() {
        assertEquals("Buenos días", Fmt.greeting(6))
        assertEquals("Buenas tardes", Fmt.greeting(12))
        assertEquals("Buenas tardes", Fmt.greeting(18))
        assertEquals("Buenas noches", Fmt.greeting(19))
    }

    @Test
    fun `fechas en espanol`() {
        assertEquals("Sábado", Fmt.weekday(sabado))
        assertEquals("Sábado 7 de noviembre", Fmt.dateLong(sabado))
        assertEquals("07/11/2026", Fmt.dateNumeric(sabado))
        assertEquals("SÁB", Fmt.weekdayShort(sabado))
        assertEquals("NOV", Fmt.monthShort(sabado))
        assertEquals("Noviembre 2026", Fmt.monthYear(YearMonth.of(2026, 11)))
    }

    @Test
    fun `rango de una semana dentro del mismo mes y entre dos meses`() {
        assertEquals("16 al 22 de noviembre", Fmt.weekRange(LocalDate.of(2026, 11, 16)))
        assertEquals("26 de octubre al 1 de noviembre", Fmt.weekRange(LocalDate.of(2026, 10, 26)))
    }

    @Test
    fun `hora sin fecha ISO devuelve guiones`() {
        assertEquals("--:--", Fmt.time(null))
        assertEquals("--:--", Fmt.time(""))
    }
}
