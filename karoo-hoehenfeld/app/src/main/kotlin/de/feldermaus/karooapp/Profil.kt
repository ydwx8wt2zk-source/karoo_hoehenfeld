/*
 * Datei: Profil.kt
 * Version: 1.4.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class HoehenPunkt(val meter: Double, val hoehe: Double)

data class Anstieg(val start: Double, val laenge: Double, val steigung: Double, val hoehenmeter: Double) {
	val ende: Double
		get() = start + laenge
}

data class Route(val punkte: List<HoehenPunkt>, val laenge: Double, val anstiege: List<Anstieg>)

enum class Reichweite(val km: Int?) {
	KM5(5),
	KM10(10),
	KM20(20),
	REST(null),
	;

	fun naechste(): Reichweite = entries[(ordinal + 1) % entries.size]
}

data class ProfilFeld(val symbol: Int, val titel: String, val text: String, val steigung: Double? = null)

// hoehen enthält gleichmäßig verteilte Werte über die gezeigte Strecke
// von zählt ab dem Anfang des gezeigten Stücks
data class Profilanstieg(val von: Double, val nummer: Int, val anzahl: Int, val steigung: Double)

data class ProfilWerte(val titel: String, val km: Double, val hoehen: List<Double>, val hoehenmeter: Int, val felder: List<ProfilFeld>, val start: Double = 0.0, val wind: List<Windstueck> = emptyList(), val anstieg: Profilanstieg? = null)

object Profil {
	const val ABSCHNITTE = 120

	// Google-Polyline mit einer Nachkommastelle, Paare aus Strecke und Höhe
	fun dekodieren(text: String): List<HoehenPunkt> {
		return Polylinie.paare(text).map { HoehenPunkt(it.first / 10.0, it.second / 10.0) }.sortedBy { it.meter }
	}

	fun ausschnitt(route: Route, position: Double, reichweite: Reichweite): ProfilWerte? {
		if (route.punkte.size < 2) return null
		val restGenau = route.laenge - position.coerceIn(0.0, route.laenge)
		val gewuenscht = min(reichweite.km?.times(1000.0) ?: restGenau, restGenau)
		if (gewuenscht < 50) return null
		// In Schritten weiterrücken, damit nicht jede Sekunde neu gezeichnet wird
		val schritt = max(gewuenscht / 100, 20.0)
		val start = floor(position.coerceIn(0.0, route.laenge) / schritt) * schritt
		val laenge = min(gewuenscht, route.laenge - start)
		val hoehen = (0..ABSCHNITTE).map { hoehe(route.punkte, start + laenge * it / ABSCHNITTE) }

		val innen = route.punkte.filter { it.meter > start && it.meter < start + laenge }.map { it.hoehe }
		val verlauf = listOf(hoehen.first()) + innen + hoehen.last()
		val hoehenmeter = verlauf.zipWithNext { a, b -> max(0.0, b - a) }.sum().roundToInt()

		val km = laenge / 1000
		val titel = if (reichweite.km == null) "Rest ${Format.dezimal(km)} km" else "${reichweite.km} km"
		val sortiert = route.anstiege.sortedBy { it.start }
		val naechster = sortiert.withIndex().firstOrNull { it.value.start > start && it.value.start < start + laenge }
		val anstieg = naechster?.let { Profilanstieg(it.value.start - start, it.index + 1, sortiert.size, it.value.steigung) }
		return ProfilWerte(titel, km, hoehen, hoehenmeter, felder(route, start), start, anstieg = anstieg)
	}

	private fun felder(route: Route, position: Double): List<ProfilFeld> {
		val anstieg = route.anstiege.sortedBy { it.start }.firstOrNull { it.ende > position + 20 }
			?: return listOf(
				ProfilFeld(R.drawable.ic_mountain, "in km", Format.LEER),
				ProfilFeld(R.drawable.ic_route, "km lang", Format.LEER),
				ProfilFeld(R.drawable.ic_percentage, "Schnitt", Format.LEER),
			)
		if (anstieg.start > position) {
			return listOf(
				ProfilFeld(R.drawable.ic_mountain, "in km", Format.kilometer(anstieg.start - position)),
				ProfilFeld(R.drawable.ic_route, "km lang", Format.kilometer(anstieg.laenge)),
				ProfilFeld(R.drawable.ic_percentage, "Schnitt", Format.dezimal(anstieg.steigung), anstieg.steigung),
			)
		}
		val rest = anstieg.ende - position
		val hoehenmeter = max(0.0, hoehe(route.punkte, anstieg.ende) - hoehe(route.punkte, position))
		val steigung = hoehenmeter / rest * 100
		return listOf(
			ProfilFeld(R.drawable.ic_mountain, "km hoch", Format.kilometer(rest)),
			ProfilFeld(R.drawable.ic_trending_up, "Hm", Format.ganz(hoehenmeter)),
			ProfilFeld(R.drawable.ic_percentage, "Schnitt", Format.dezimal(steigung), steigung),
		)
	}

	fun hoehe(punkte: List<HoehenPunkt>, meter: Double): Double {
		if (meter <= punkte.first().meter) return punkte.first().hoehe
		if (meter >= punkte.last().meter) return punkte.last().hoehe
		var links = 0
		var rechts = punkte.lastIndex
		while (rechts - links > 1) {
			val mitte = (links + rechts) / 2
			if (punkte[mitte].meter <= meter) links = mitte else rechts = mitte
		}
		val a = punkte[links]
		val b = punkte[rechts]
		val breite = b.meter - a.meter
		return if (breite <= 0) b.hoehe else a.hoehe + (b.hoehe - a.hoehe) * (meter - a.meter) / breite
	}
}
