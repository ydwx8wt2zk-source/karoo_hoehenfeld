/*
 * Datei: Verpflegung.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 07:43
 */
package de.fulland.hoehenfeld

import java.util.Locale

// Nächster Zeitpunkt zum Essen oder Trinken, gerechnet nach reiner Fahrzeit
data class Verpflegung(val titel: String, val essen: Boolean, val sekunden: Long, val faellig: Boolean) {
	val text: String
		get() = if (faellig) "Jetzt" else String.format(Locale.GERMANY, "%d:%02d", sekunden / 60, sekunden % 60)

	companion object {
		private const val ANZEIGE_SEKUNDEN = 60L

		// Intervall 0 schaltet die jeweilige Erinnerung ab
		fun naechste(fahrzeitMs: Double?, trinkMinuten: Int, essMinuten: Int): Verpflegung? {
			val fahrzeit = fahrzeitMs?.takeIf { it.isFinite() && it >= 0 }?.let { (it / 1000).toLong() } ?: return null
			val trinken = rest(fahrzeit, trinkMinuten)
			val essen = rest(fahrzeit, essMinuten)
			val sekunden = listOfNotNull(trinken, essen).minOrNull() ?: return null
			val titel = when {
				trinken == essen -> "Beides"
				essen == sekunden -> "Essen"
				else -> "Trinken"
			}
			return Verpflegung(titel, essen == sekunden, sekunden, sekunden == 0L)
		}

		// 0 bedeutet fällig und bleibt eine Minute stehen
		private fun rest(fahrzeit: Long, minuten: Int): Long? {
			if (minuten <= 0) return null
			val intervall = minuten * 60L
			val vergangen = fahrzeit % intervall
			return if (fahrzeit >= intervall && vergangen < ANZEIGE_SEKUNDEN) 0L else intervall - vergangen
		}
	}
}
