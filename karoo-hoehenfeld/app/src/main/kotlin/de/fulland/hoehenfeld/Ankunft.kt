/*
 * Datei: Ankunft.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 08:59
 */
package de.fulland.hoehenfeld

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

// Ankunftszeit nach dem bisherigen Tempo einschließlich aller Pausen
object Ankunft {
	private const val MIN_STRECKE = 1000.0
	private const val MIN_ZEIT_MS = 5 * 60 * 1000.0

	fun text(jetzt: Long, strecke: Double?, rest: Double?, gesamtMs: Double?, zone: TimeZone = TimeZone.getDefault()): String {
		if (strecke == null || rest == null || gesamtMs == null) return Format.LEER
		if (strecke < MIN_STRECKE || gesamtMs < MIN_ZEIT_MS || rest < 0) return Format.LEER

		val start = Calendar.getInstance(zone).apply { timeInMillis = jetzt }
		val ziel = Calendar.getInstance(zone).apply { timeInMillis = jetzt + (rest / strecke * gesamtMs).toLong() }
		val uhrzeit = String.format(Locale.ROOT, "%d:%02d", ziel.get(Calendar.HOUR_OF_DAY), ziel.get(Calendar.MINUTE))
		val tage = tag(ziel) - tag(start)
		return if (tage > 0) "$uhrzeit +$tage" else uhrzeit
	}

	private fun tag(zeit: Calendar): Long {
		val versatz = zeit.get(Calendar.ZONE_OFFSET) + zeit.get(Calendar.DST_OFFSET)
		return (zeit.timeInMillis + versatz) / (24 * 60 * 60 * 1000L)
	}
}
