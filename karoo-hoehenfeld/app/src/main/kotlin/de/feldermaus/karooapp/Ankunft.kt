/*
 * Datei: Ankunft.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

// Ankunftszeit nach dem bisherigen Tempo einschließlich aller Pausen
object Ankunft {
	private const val MIN_STRECKE = 1000.0
	private const val MIN_ZEIT_MS = 5 * 60 * 1000.0

	fun berechnen(jetzt: Long, strecke: Double?, rest: Double?, gesamtMs: Double?): Long? {
		if (strecke == null || rest == null || gesamtMs == null) return null
		if (strecke < MIN_STRECKE || gesamtMs < MIN_ZEIT_MS || rest < 0) return null
		return jetzt + (rest / strecke * gesamtMs).toLong()
	}

	// Uhrzeit, bei einem späteren Tag mit angehängtem +1
	fun text(zeit: Long?, jetzt: Long, zone: TimeZone = TimeZone.getDefault()): String {
		if (zeit == null) return Format.LEER
		val start = Calendar.getInstance(zone).apply { timeInMillis = jetzt }
		val ziel = Calendar.getInstance(zone).apply { timeInMillis = zeit }
		val uhrzeit = String.format(Locale.ROOT, "%d:%02d", ziel.get(Calendar.HOUR_OF_DAY), ziel.get(Calendar.MINUTE))
		val tage = tag(ziel) - tag(start)
		return if (tage > 0) "$uhrzeit +$tage" else uhrzeit
	}

	private fun tag(zeit: Calendar): Long {
		val versatz = zeit.get(Calendar.ZONE_OFFSET) + zeit.get(Calendar.DST_OFFSET)
		return (zeit.timeInMillis + versatz) / (24 * 60 * 60 * 1000L)
	}
}
