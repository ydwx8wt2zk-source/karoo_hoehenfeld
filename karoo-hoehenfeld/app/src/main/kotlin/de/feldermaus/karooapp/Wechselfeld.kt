/*
 * Datei: Wechselfeld.kt
 * Version: 1.1.0
 * Geändert: 01.01.2027 15:48
 */
package de.feldermaus.karooapp

import android.content.Context

// Letzter bekannter Ort, für alle, die ihn nur gelegentlich brauchen
object Standort {
	@Volatile
	var ort: Pair<Double, Double>? = null

	// Fahrtrichtung in Grad, zuletzt bekannt
	@Volatile
	var kurs: Double? = null
}

// Was das Feld unten rechts gerade zeigt
sealed class Wechsel {
	data class Akku(val stufe: Akkustufe) : Wechsel()

	data class Dunkel(val minuten: Int) : Wechsel()

	data class Berg(val meter: Double, val steigung: Double, val geschaetzt: Boolean) : Wechsel()

	data class Stopp(val sorte: Haltesorte, val meter: Double) : Wechsel()
}

// Zeigt das gerade Wichtigste: schwacher Varia-Akku, bald dunkel, sonst der nächste Anstieg, sonst der nächste Halt
object Wechselfeld {
	private const val DUNKEL_MIN = 60

	fun stand(context: Context, jetzt: Long): Wechsel? {
		VariaDirekt.akkustufe(jetzt)?.takeIf { it == Akkustufe.TIEF || it == Akkustufe.LEER }?.let { return Wechsel.Akku(it) }
		val ort = Standort.ort
		ort?.let { Sonnenuntergang.berechnen(jetzt, it.first, it.second) }?.let { untergang ->
			val minuten = ((untergang - jetzt) / 60_000).toInt()
			if (minuten in 1..DUNKEL_MIN) return Wechsel.Dunkel(minuten)
		}
		berg(ort)?.let { return it }
		return Halte.stand(context, 1).halte.firstOrNull()?.let { Wechsel.Stopp(it.ort.sorte, (it.meter / 100).toInt() * 100.0) }
	}

	// Mit Route der nächste Anstieg vor dem Ziel, ohne Route der geschätzte
	private fun berg(ort: Pair<Double, Double>?): Wechsel.Berg? {
		val route = Abbiegen.strecke()
		if (route != null) {
			val (strecke, stelle) = route
			val position = stelle ?: return null
			val anstieg = Abbiegen.anstiege().filter { it.start > position && it.start < strecke.laenge && it.laenge > 0 }.minByOrNull { it.start } ?: return null
			return Wechsel.Berg(((anstieg.start - position) / 100).toInt() * 100.0, anstieg.hoehenmeter / anstieg.laenge * 100, false)
		}
		return Anstiegsschaetzung.aktuell(ort)?.let { Wechsel.Berg((it.meter / 100).toInt() * 100.0, it.steigung, true) }
	}
}
