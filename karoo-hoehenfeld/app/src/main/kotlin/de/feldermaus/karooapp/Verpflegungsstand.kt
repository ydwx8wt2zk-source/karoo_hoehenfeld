/*
 * Datei: Verpflegungsstand.kt
 * Version: 1.5.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context

// Merkt sich, wann zuletzt gegessen und getrunken wurde, gerechnet in Sekunden Fahrzeit
object Verpflegungsstand {
	private const val ENTPRELLEN_MS = 700L
	private const val QUITTUNG_MS = 4000L
	private const val NEUSTART = 60L

	private class Quittung(val titel: String, val essen: Boolean, val zeit: Long, val trinkStart: Long, val essStart: Long, val essKalorien: Long, val energie: Boolean)

	private var quittung: Quittung? = null
	private var angezeigt: Verpflegung? = null
	private var fahrzeit: Long? = null
	private var letzterHinweis: Pair<String, Long>? = null

	// Verbrauch dieser Fahrt, null solange der Karoo noch keinen Wert geliefert hat
	@Volatile
	var kalorien: Double? = null

	@Volatile
	private var direkt = false

	// Aussetzer lassen den letzten Wert stehen
	fun verbrauch(kcal: Double?) {
		if (kcal == null) return
		direkt = true
		kalorien = kcal
	}

	// Geleistete Arbeit in kJ entspricht beim Radfahren ungefähr den verbrannten kcal
	fun arbeit(kj: Double?) {
		if (kj != null && !direkt) kalorien = kj
	}

	private fun naechste(context: Context, fahrzeitMs: Double?): Verpflegung? {
		val essMinuten = Einstellungen.essMinuten(context)
		val essStart = Einstellungen.essStart(context)
		val energie = if (Einstellungen.nachEnergie(context)) {
			Verpflegung.energieRest(fahrzeitMs, kalorien, Einstellungen.essZiel(context), essMinuten, essStart, Einstellungen.essKalorien(context))
		} else {
			null
		}
		return Verpflegung.naechste(fahrzeitMs, Einstellungen.trinkMinuten(context), essMinuten, Einstellungen.trinkStart(context), essStart, energie)
	}

	// Liefert die Anzeige und merkt sie sich für das Antippen
	@Synchronized
	fun anzeige(context: Context, fahrzeitMs: Double?, jetzt: Long): Verpflegung? {
		fahrzeit = fahrzeitMs?.takeIf { it.isFinite() && it >= 0 }?.let { (it / 1000).toLong() }
		angezeigt = naechste(context, fahrzeitMs)
		val aktuell = quittung?.takeIf { jetzt - it.zeit in 0..QUITTUNG_MS } ?: return angezeigt
		return Verpflegung(aktuell.titel, aktuell.essen, 0, faellig = false, quittiert = true, energie = aktuell.energie)
	}

	// Text für Ton und Hinweisfenster, beim Fälligwerden und danach im eingestellten Abstand
	@Synchronized
	fun erinnern(context: Context, fahrzeitMs: Double?): Pair<Verpflegung, String>? {
		fahrzeitMs?.takeIf { it.isFinite() && it >= 0 }?.let { fahrzeit = (it / 1000).toLong() }
		val pause = naechste(context, fahrzeitMs)?.takeIf { it.faellig }
		if (pause == null || fahrzeitMs == null) {
			letzterHinweis = null
			return null
		}
		val sekunde = (fahrzeitMs / 1000).toLong()
		fahrzeit = sekunde
		val vorher = letzterHinweis?.takeIf { it.first == pause.titel && it.second <= sekunde }
		if (vorher != null) {
			val abstand = Einstellungen.erinnerung(context)
			val vergangen = sekunde - vorher.second
			// Eine Minute lang bleibt die Pause noch als fällig stehen, gezählt wird ab der Erinnerung
			if (abstand == 0 && vergangen >= NEUSTART) {
				zuruecksetzen(context, pause, vorher.second)
				letzterHinweis = null
			}
			if (abstand == 0 || vergangen < abstand * 60) return null
		}
		letzterHinweis = pause.titel to sekunde
		fun minuten(start: Long): Long = (if (start > sekunde) sekunde else sekunde - start) / 60
		val text = when {
			pause.trinken && pause.essen -> "Beides ist fällig"
			pause.trinken -> "Seit ${minuten(Einstellungen.trinkStart(context))} Minuten nichts getrunken"
			pause.energie -> "${((kalorien ?: 0.0) - Einstellungen.essKalorien(context)).coerceAtLeast(0.0).toLong() / 10 * 10} kcal verbraucht"
			else -> "Seit ${minuten(Einstellungen.essStart(context))} Minuten nichts gegessen"
		}
		return pause to text
	}

	// Setzt den angezeigten Timer zurück, ein zweites Antippen macht das rückgängig
	@Synchronized
	fun antippen(context: Context, jetzt: Long) {
		val letzte = quittung
		if (letzte != null && jetzt - letzte.zeit in 0..ENTPRELLEN_MS) return
		if (letzte != null && jetzt - letzte.zeit in 0..QUITTUNG_MS) {
			Einstellungen.startSetzen(context, letzte.trinkStart, letzte.essStart, letzte.essKalorien)
			quittung = null
			return
		}
		erledigen(context, angezeigt ?: return, jetzt)
	}

	// Taste am Lenker: erledigt die fällige oder sonst die nächste Pause, ohne Rückgängig
	@Synchronized
	fun taste(context: Context, jetzt: Long): String? {
		val pause = naechste(context, fahrzeit?.times(1000.0)) ?: return null
		erledigen(context, pause, jetzt)
		return if (pause.trinken && pause.essen) "Erledigt" else if (pause.trinken) "Getrunken" else "Gegessen"
	}

	// Antippen des Hinweisfensters, gilt nur für eine Pause, die noch fällig ist
	@Synchronized
	fun bestaetigen(context: Context, jetzt: Long): Boolean {
		val pause = naechste(context, fahrzeit?.times(1000.0))?.takeIf { it.faellig } ?: return false
		erledigen(context, pause, jetzt)
		return true
	}

	private fun erledigen(context: Context, pause: Verpflegung, jetzt: Long) {
		val start = fahrzeit ?: return
		val trinkStart = Einstellungen.trinkStart(context)
		val essStart = Einstellungen.essStart(context)
		val essKalorien = Einstellungen.essKalorien(context)
		zuruecksetzen(context, pause, start)
		quittung = Quittung(pause.titel, pause.essen, jetzt, trinkStart, essStart, essKalorien, pause.energie)
	}

	private fun zuruecksetzen(context: Context, pause: Verpflegung, start: Long) {
		Einstellungen.startSetzen(
			context,
			if (pause.trinken) start else Einstellungen.trinkStart(context),
			if (pause.essen) start else Einstellungen.essStart(context),
			if (pause.essen) kalorien?.toLong() ?: 0 else Einstellungen.essKalorien(context),
		)
	}

	@Synchronized
	fun neueFahrt(context: Context) {
		Einstellungen.startSetzen(context, 0, 0, 0)
		quittung = null
		kalorien = null
		direkt = false
		letzterHinweis = null
	}
}
