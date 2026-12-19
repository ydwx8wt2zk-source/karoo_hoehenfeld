/*
 * Datei: Verpflegung.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 08:59
 */
package de.fulland.hoehenfeld

import java.util.Locale

// Nächster Zeitpunkt zum Essen oder Trinken, gerechnet nach reiner Fahrzeit
data class Verpflegung(
	val titel: String,
	val essen: Boolean,
	val sekunden: Long,
	val faellig: Boolean,
	val quittiert: Boolean = false,
) {
	val trinken: Boolean
		get() = titel != ESSEN

	val text: String
		get() = when {
			quittiert -> "✓"
			faellig -> "Jetzt"
			else -> String.format(Locale.ROOT, "%d:%02d", sekunden / 60, sekunden % 60)
		}

	companion object {
		private const val TRINKEN = "Trinken"
		private const val ESSEN = "Essen"
		private const val BEIDES = "Beides"

		// Intervall 0 schaltet die jeweilige Erinnerung ab, Startwerte in Sekunden Fahrzeit
		fun naechste(fahrzeitMs: Double?, trinkMinuten: Int, essMinuten: Int, trinkStart: Long = 0, essStart: Long = 0): Verpflegung? {
			val fahrzeit = fahrzeitMs?.takeIf { it.isFinite() && it >= 0 }?.let { (it / 1000).toLong() } ?: return null
			val trinken = rest(fahrzeit, trinkMinuten, trinkStart)
			val essen = rest(fahrzeit, essMinuten, essStart)
			val sekunden = listOfNotNull(trinken, essen).minOrNull() ?: return null
			val titel = when {
				trinken == essen -> BEIDES
				essen == sekunden -> ESSEN
				else -> TRINKEN
			}
			return Verpflegung(titel, essen == sekunden, sekunden, sekunden == 0L)
		}

		// 0 bedeutet fällig und bleibt stehen, bis der Timer zurückgesetzt wird
		private fun rest(fahrzeit: Long, minuten: Int, start: Long): Long? {
			if (minuten <= 0) return null
			// Ein Start nach der aktuellen Fahrzeit stammt aus einer früheren Fahrt
			val vergangen = if (start > fahrzeit) fahrzeit else fahrzeit - start
			return (minuten * 60L - vergangen).coerceAtLeast(0)
		}
	}
}
