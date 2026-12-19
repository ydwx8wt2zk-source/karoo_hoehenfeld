/*
 * Datei: Verpflegungsstand.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 11:36
 */
package de.fulland.hoehenfeld

import android.content.Context

// Merkt sich, wann zuletzt gegessen und getrunken wurde, gerechnet in Sekunden Fahrzeit
object Verpflegungsstand {
	private const val ENTPRELLEN_MS = 700L
	private const val QUITTUNG_MS = 4000L
	private const val TON_ABSTAND = 30L

	private class Quittung(val titel: String, val essen: Boolean, val zeit: Long, val trinkStart: Long, val essStart: Long, val essKalorien: Long, val energie: Boolean)

	private var quittung: Quittung? = null
	private var angezeigt: Verpflegung? = null
	private var fahrzeit: Long? = null
	private var letzterTon: Long? = null

	// Verbrauch dieser Fahrt laut Powermeter
	@Volatile
	var kalorien: Double? = null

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

	// Wahr beim Wechsel auf fällig und danach alle 30 Sekunden Fahrzeit bis zum Zurücksetzen
	@Synchronized
	fun tonFaellig(context: Context, fahrzeitMs: Double?): Boolean {
		val faellig = naechste(context, fahrzeitMs)?.faellig == true
		if (!faellig || fahrzeitMs == null) {
			letzterTon = null
			return false
		}
		val sekunde = (fahrzeitMs / 1000).toLong()
		val vorher = letzterTon
		if (vorher != null && sekunde - vorher in 0 until TON_ABSTAND) return false
		letzterTon = sekunde
		return true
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
		val pause = angezeigt ?: return
		val start = fahrzeit ?: return
		val trinkStart = Einstellungen.trinkStart(context)
		val essStart = Einstellungen.essStart(context)
		val essKalorien = Einstellungen.essKalorien(context)
		Einstellungen.startSetzen(
			context,
			if (pause.trinken) start else trinkStart,
			if (pause.essen) start else essStart,
			if (pause.essen) kalorien?.toLong() ?: 0 else essKalorien,
		)
		quittung = Quittung(pause.titel, pause.essen, jetzt, trinkStart, essStart, essKalorien, pause.energie)
	}

	@Synchronized
	fun neueFahrt(context: Context) {
		Einstellungen.startSetzen(context, 0, 0, 0)
		quittung = null
		letzterTon = null
	}
}
