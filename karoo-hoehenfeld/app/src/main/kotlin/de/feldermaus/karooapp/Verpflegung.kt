/*
 * Datei: Verpflegung.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min

// Nächster Zeitpunkt zum Essen oder Trinken, gerechnet nach reiner Fahrzeit
data class Verpflegung(
	val titel: String,
	val essen: Boolean,
	val sekunden: Long,
	val faellig: Boolean,
	val quittiert: Boolean = false,
	val energie: Boolean = false,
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

		// essEnergie sind die geschätzten Sekunden bis zur eingestellten Energie und gehen der Zeit vor.
		// Intervall 0 schaltet die jeweilige Erinnerung ab, Startwerte in Sekunden Fahrzeit
		fun naechste(fahrzeitMs: Double?, trinkMinuten: Int, essMinuten: Int, trinkStart: Long = 0, essStart: Long = 0, essEnergie: Long? = null): Verpflegung? {
			val fahrzeit = fahrzeitMs?.takeIf { it.isFinite() && it >= 0 }?.let { (it / 1000).toLong() } ?: return null
			val trinken = rest(fahrzeit, trinkMinuten, trinkStart)
			val essen = essEnergie ?: rest(fahrzeit, essMinuten, essStart)
			val sekunden = listOfNotNull(trinken, essen).minOrNull() ?: return null
			val titel = when {
				trinken == essen && (essEnergie == null || essen == 0L) -> BEIDES
				essen == sekunden -> ESSEN
				else -> TRINKEN
			}
			return Verpflegung(titel, essen == sekunden, sekunden, sekunden == 0L, energie = essEnergie != null)
		}

		// Schätzt aus dem bisherigen Verbrauch die Zeit bis zur nächsten Mahlzeit, null ohne brauchbare Leistungswerte
		fun energieRest(fahrzeitMs: Double?, kalorien: Double?, ziel: Int, essMinuten: Int, essStart: Long, essKalorien: Long): Long? {
			val fahrzeit = fahrzeitMs?.takeIf { it.isFinite() && it >= 0 }?.let { (it / 1000).toLong() } ?: return null
			if (kalorien == null || kalorien < 10 || fahrzeit < 120 || ziel <= 0 || essMinuten <= 0) return null
			val verbraucht = if (essKalorien > kalorien) kalorien else kalorien - essKalorien
			val rest = (ziel - verbraucht).coerceAtLeast(0.0)
			val geschaetzt = ceil(rest * fahrzeit / kalorien / 10).toLong() * 10
			// Beim langen Rollen oder nach Ausfall des Powermeters spätestens nach der doppelten Zeit
			return min(geschaetzt, rest(fahrzeit, essMinuten * 2, essStart) ?: geschaetzt)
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
