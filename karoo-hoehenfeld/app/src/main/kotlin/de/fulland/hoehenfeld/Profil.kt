/*
 * Datei: Profil.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 10:00
 */
package de.fulland.hoehenfeld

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
data class ProfilWerte(val titel: String, val km: Double, val hoehen: List<Double>, val hoehenmeter: Int, val felder: List<ProfilFeld>)

object Profil {
	const val ABSCHNITTE = 120

	// Google-Polyline mit einer Nachkommastelle, Paare aus Strecke und Höhe
	fun dekodieren(text: String): List<HoehenPunkt> {
		val punkte = mutableListOf<HoehenPunkt>()
		var index = 0
		var meter = 0L
		var hoehe = 0L
		fun wert(): Long {
			var ergebnis = 0L
			var bits = 0
			while (index < text.length) {
				val zeichen = text[index++].code - 63
				ergebnis = ergebnis or ((zeichen and 0x1F).toLong() shl bits)
				bits += 5
				if (zeichen < 0x20) break
			}
			return if (ergebnis and 1L != 0L) (ergebnis shr 1).inv() else ergebnis shr 1
		}
		while (index < text.length) {
			meter += wert()
			if (index >= text.length) break
			hoehe += wert()
			punkte += HoehenPunkt(meter / 10.0, hoehe / 10.0)
		}
		return punkte.sortedBy { it.meter }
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
		return ProfilWerte(titel, km, hoehen, hoehenmeter, felder(route, start))
	}

	private fun felder(route: Route, position: Double): List<ProfilFeld> {
		val anstieg = route.anstiege.sortedBy { it.start }.firstOrNull { it.ende > position + 20 }
			?: return listOf(
				ProfilFeld(R.drawable.ic_mountain, "Anstieg in km", Format.LEER),
				ProfilFeld(R.drawable.ic_route, "Länge km", Format.LEER),
				ProfilFeld(R.drawable.ic_percentage, "Ø", Format.LEER),
			)
		if (anstieg.start > position) {
			return listOf(
				ProfilFeld(R.drawable.ic_mountain, "Anstieg in km", Format.kilometer(anstieg.start - position)),
				ProfilFeld(R.drawable.ic_route, "Länge km", Format.kilometer(anstieg.laenge)),
				ProfilFeld(R.drawable.ic_percentage, "Ø", Format.dezimal(anstieg.steigung), anstieg.steigung),
			)
		}
		val rest = anstieg.ende - position
		val hoehenmeter = max(0.0, hoehe(route.punkte, anstieg.ende) - hoehe(route.punkte, position))
		val steigung = hoehenmeter / rest * 100
		return listOf(
			ProfilFeld(R.drawable.ic_mountain, "Bis oben km", Format.kilometer(rest)),
			ProfilFeld(R.drawable.ic_trending_up, "Noch Hm", Format.ganz(hoehenmeter)),
			ProfilFeld(R.drawable.ic_percentage, "Ø", Format.dezimal(steigung), steigung),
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
