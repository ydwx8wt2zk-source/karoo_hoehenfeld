/*
 * Datei: HalteRoute.kt
 * Version: 1.3.0
 * Geändert: 31.12.2026 16:31
 */
package de.feldermaus.karooapp

import kotlin.math.max
import kotlin.math.min

// Ein Eintrag neben dem Höhenprofil, meter zählt ab der eigenen Stelle
sealed class Routeneintrag {
	abstract val meter: Double

	data class Stopp(val halt: Halt) : Routeneintrag() {
		override val meter: Double
			get() = halt.meter
	}

	data class Berg(override val meter: Double, val nummer: Int, val anzahl: Int, val hoehenmeter: Int, val steigung: Double, val verlauf: List<Int> = emptyList(), val laenge: Double = 0.0) : Routeneintrag()

	data class Ziel(override val meter: Double) : Routeneintrag()
}

// Welche Kachel gerade als großes Infofeld offen ist; schließt sich nach einer Weile von selbst
object HalteInfo {
	private const val OFFEN_MS = 45_000L

	@Volatile
	private var offen: Pair<String, Long>? = null

	fun umschalten(schluessel: String?, jetzt: Long) {
		offen = if (schluessel == null || offen?.first == schluessel) null else schluessel to jetzt
	}

	fun aktuell(jetzt: Long): String? = offen?.takeIf { jetzt - it.second < OFFEN_MS }?.first

	fun schluessel(eintrag: Routeneintrag): String? = when (eintrag) {
		is Routeneintrag.Stopp -> "halt:${eintrag.halt.ort.id}"
		is Routeneintrag.Berg -> "berg:${eintrag.nummer}"
		is Routeneintrag.Ziel -> null
	}
}

// bis ist die Länge des gezeigten Stücks, hoehen sind gleichmäßig von der eigenen Stelle bis dorthin verteilt
data class Routenbild(val bis: Double, val hoehen: List<Int>, val eintraege: List<Routeneintrag>)

object HalteRoute {
	const val PUNKTE = 60
	private const val MINDESTENS = 3_000.0
	private const val LUFT = 1.15
	private const val VERLAUF = 24

	fun bauen(halte: List<Halt>, anstiege: List<Anstieg>, position: Double, laenge: Double, anzahl: Int, hoehe: (Double) -> Double): Routenbild? {
		val rest = laenge - position
		if (rest < 200) return null
		// Anstiege hinter dem Ziel gehören nicht zur Fahrt und zählen auch bei der Nummer nicht mit
		val berge = anstiege.filter { it.start < laenge }.sortedBy { it.start }.let { alle ->
			alle.mapIndexedNotNull { index, anstieg ->
				if (anstieg.start < position || anstieg.start - position >= rest || anstieg.laenge <= 0) return@mapIndexedNotNull null
				Routeneintrag.Berg(anstieg.start - position, index + 1, alle.size, anstieg.hoehenmeter.toInt(), anstieg.hoehenmeter / anstieg.laenge * 100, (0..VERLAUF).map { hoehe(anstieg.start + anstieg.laenge * it / VERLAUF).toInt() }, anstieg.laenge)
			}
		}
		val alle = (halte.filter { it.meter <= rest }.map { Routeneintrag.Stopp(it) } + berge + Routeneintrag.Ziel(rest)).sortedBy { it.meter }
		val gezeigt = alle.take(anzahl.coerceAtLeast(1))
		val bis = if (gezeigt.last() is Routeneintrag.Ziel) rest else min(rest, max(MINDESTENS, gezeigt.last().meter * LUFT))
		val hoehen = (0..PUNKTE).map { hoehe(position + bis * it / PUNKTE).toInt() }
		return Routenbild(bis, hoehen, gezeigt)
	}

	// Verteilt die Kacheln so, dass sie sich nicht überdecken und möglichst neben ihrer Stelle stehen
	fun lagen(ziele: List<Float>, oben: Float, unten: Float, abstand: Float): List<Float> {
		val reihe = ziele.indices.sortedBy { ziele[it] }
		val lage = FloatArray(ziele.size)
		var letzte: Float? = null
		for (i in reihe) {
			val y = if (letzte == null) max(ziele[i], oben) else max(ziele[i], letzte + abstand)
			lage[i] = y
			letzte = y
		}
		var grenze = unten
		for (i in reihe.reversed()) {
			if (lage[i] > grenze) lage[i] = grenze
			grenze = lage[i] - abstand
		}
		return lage.toList()
	}
}
