package pe.gob.rsu.conductor.util

import java.time.LocalDate
import java.time.Month
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Formatos de fecha, hora, duración y distancia en español. */
object Fmt {
    private val es: Locale = Locale.forLanguageTag("es-PE")
    private val numbers: Locale = Locale.forLanguageTag("es-ES")

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase(es) }

    fun weekday(d: LocalDate): String = cap(d.dayOfWeek.getDisplayName(TextStyle.FULL, es))

    /** «VIE» */
    fun weekdayShort(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, es).uppercase(es).trimEnd('.').take(3)

    /** «NOV» */
    fun monthShort(d: LocalDate): String = d.month.getDisplayName(TextStyle.SHORT, es).uppercase(es).trimEnd('.').take(3)

    fun monthName(m: Month): String = m.getDisplayName(TextStyle.FULL, es)

    /** «Viernes 7 de noviembre» */
    fun dateLong(d: LocalDate): String = "${weekday(d)} ${d.dayOfMonth} de ${monthName(d.month)}"

    /** «07/11/2026» */
    fun dateNumeric(d: LocalDate): String = "%02d/%02d/%04d".format(d.dayOfMonth, d.monthValue, d.year)

    /** «Noviembre 2026» */
    fun monthYear(ym: YearMonth): String = "${cap(monthName(ym.month))} ${ym.year}"

    /** «23 al 29 de noviembre» */
    fun weekRange(start: LocalDate): String {
        val end = start.plusDays(6)
        return if (start.month == end.month) "${start.dayOfMonth} al ${end.dayOfMonth} de ${monthName(end.month)}"
        else "${start.dayOfMonth} de ${monthName(start.month)} al ${end.dayOfMonth} de ${monthName(end.month)}"
    }

    /** Hora local «HH:mm» de una fecha ISO 8601. */
    fun time(iso: String?): String {
        if (iso.isNullOrBlank()) return "--:--"
        val t = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toLocalTime()
        return "%02d:%02d".format(t.hour, t.minute)
    }

    /** Fecha y hora local «dd/MM/aaaa HH:mm» de una fecha ISO 8601 (vacío si no se puede leer). */
    fun dateTime(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        val t = runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime() }.getOrNull() ?: return ""
        return "%02d/%02d/%04d %02d:%02d".format(t.dayOfMonth, t.monthValue, t.year, t.hour, t.minute)
    }

    /** Hora local «HH:mm» de un instante en milisegundos. */
    fun timeOf(millis: Long): String {
        val t = java.time.Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime()
        return "%02d:%02d".format(t.hour, t.minute)
    }

    fun millis(iso: String): Long = OffsetDateTime.parse(iso).toInstant().toEpochMilli()

    /**
     * Segundos que pasaron desde una fecha ISO 8601 hasta [nowMillis]; null si no hay fecha o no se puede leer: una fecha mal escrita nunca
     * debe cerrar la pantalla. Se lee como fecha con desfase (el sistema manda «2026-12-01T04:30:12-05:00»): `Instant.parse` solo acepta
     * ese formato desde Android 14 y en un teléfono anterior lanzaba una excepción que cerraba la app.
     */
    fun secondsSince(iso: String?, nowMillis: Long = System.currentTimeMillis()): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { (nowMillis - millis(iso)) / 1000 }.getOrNull()
    }

    /** «00:12:34» */
    fun clock(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
    }

    /** «7:53 h» */
    fun hoursMinutes(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return "%d:%02d h".format(s / 3600, (s % 3600) / 60)
    }

    /** «34,8 km» */
    fun km(meters: Double): String = String.format(numbers, "%.1f km", meters / 1000.0)

    fun km(meters: Long): String = km(meters.toDouble())

    /** «109 h» */
    fun hoursTotal(seconds: Long): String = "${seconds / 3600} h"

    /** «-6.7775, -79.8401» */
    fun coords(lat: Double, lng: Double): String = String.format(Locale.US, "%.4f, %.4f", lat, lng)

    fun greeting(hour: Int): String = when {
        hour < 12 -> "Buenos días"
        hour < 19 -> "Buenas tardes"
        else -> "Buenas noches"
    }

    /** «4.5» (con punto, como en el panel); «—» si nadie lo calificó. */
    fun stars(average: Double?): String = if (average == null) "—" else String.format(Locale.US, "%.1f", average)

    /** «4.5 (124)» o «Sin calificaciones». */
    fun rating(average: Double?, count: Int): String = if (average == null || count == 0) "Sin calificaciones" else "${stars(average)} ($count)"

    /** «06:00 - 14:00» */
    fun range(start: String, end: String): String = "$start - $end"

    /** «Turno: Mañana (06:00 - 14:00)» sin el prefijo: «Mañana (06:00 - 14:00)». */
    fun shift(name: String, start: String, end: String): String = "$name (${range(start, end)})"
}
