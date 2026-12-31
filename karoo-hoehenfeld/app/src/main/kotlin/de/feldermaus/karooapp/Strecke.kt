/*
 * Datei: Strecke.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class Passage(val stelle: Double, val abstand: Double)

data class Kurve(val winkel: Double, val kreisel: Boolean)

// Verlauf der Route auf der Karte, laenge ist die Streckenlänge laut Karoo
class Strecke(private val punkte: List<Pair<Double, Double>>, laenge: Double?) {
	private val meter = DoubleArray(punkte.size)

	init {
		for (i in 1 until punkte.size) meter[i] = meter[i - 1] + abstand(punkte[i - 1], punkte[i])
		// Auf die Länge des Karoo strecken, damit die Entfernungen zusammenpassen
		val eigene = meter.lastOrNull() ?: 0.0
		if (laenge != null && laenge > 0 && eigene > 0) {
			for (i in meter.indices) meter[i] *= laenge / eigene
		}
	}

	val laenge: Double
		get() = meter.lastOrNull() ?: 0.0

	// Erkennt dieselbe Route wieder, auch wenn der Karoo sie erneut meldet
	val kennung: Int by lazy { punkte.hashCode() }

	// Punkte der Route in festen Abständen, der letzte liegt genau auf bis
	fun stuetzen(von: Double, bis: Double, abstand: Double): List<Pair<Double, Double>> {
		val ende = min(bis, laenge)
		return (generateSequence(max(von, 0.0)) { it + abstand }.takeWhile { it < ende } + ende).map(::punkt).toList()
	}

	// Alle Stellen, an denen die Route am Ort vorbeiführt, mit dem Abstand dort
	fun passagen(ort: Pair<Double, Double>, radius: Double): List<Passage> {
		val breite = cos(Math.toRadians(ort.first)) * GRAD_METER
		val ergebnis = mutableListOf<Passage>()
		var beste: Passage? = null
		for (i in 1 until punkte.size) {
			val ax = (punkte[i - 1].second - ort.second) * breite
			val ay = (punkte[i - 1].first - ort.first) * GRAD_METER
			val dx = (punkte[i].second - punkte[i - 1].second) * breite
			val dy = (punkte[i].first - punkte[i - 1].first) * GRAD_METER
			val quadrat = dx * dx + dy * dy
			val anteil = if (quadrat <= 0) 0.0 else (-(ax * dx + ay * dy) / quadrat).coerceIn(0.0, 1.0)
			val entfernung = hypot(ax + dx * anteil, ay + dy * anteil)
			if (entfernung > radius) {
				beste?.let { ergebnis += it }
				beste = null
			} else if (beste == null || entfernung < beste.abstand) {
				beste = Passage(meter[i - 1] + (meter[i] - meter[i - 1]) * anteil, entfernung)
			}
		}
		beste?.let { ergebnis += it }
		return ergebnis
	}

	// Kompassrichtung zwischen zwei Stellen der Route
	fun richtung(von: Double, bis: Double): Double? {
		val a = punkt(von)
		val b = punkt(bis)
		if (abstand(a, b) < 1) return null
		return (Math.toDegrees(atan2((b.second - a.second) * cos(Math.toRadians(a.first)), b.first - a.first)) + 360) % 360
	}

	// Sucht die stärkste Richtungsänderung rund um die gemeldete Stelle, rechts ist positiv
	fun kurve(stelle: Double): Kurve? {
		kreisel(stelle)?.let { return it }
		val scheitel = schritte(stelle - SUCHE, stelle + SUCHE)
			.mapNotNull { m -> aenderung(m - ARM, m, m, m + ARM)?.let { m to abs(it) } }
			.sortedBy { abs(it.first - stelle) }
			.maxByOrNull { it.second }
			?.first ?: return null
		val winkel = aenderung(scheitel - VERSATZ - ARM, scheitel - VERSATZ, scheitel + VERSATZ, scheitel + VERSATZ + ARM) ?: return null
		return Kurve(winkel, false)
	}

	// Kreisverkehr bei Rechtsverkehr: kurz rechts, dann links herum, dann wieder rechts
	private fun kreisel(stelle: Double): Kurve? {
		val stellen = schritte(stelle - SUCHE, stelle + KREISEL_LAENGE)
		val verlauf = mutableListOf(0.0)
		for (m in stellen) verlauf += verlauf.last() + (aenderung(m - 8, m, m, m + 8)?.div(1.6) ?: 0.0)
		for (hoch in 1 until verlauf.lastIndex) {
			if (stellen[hoch - 1] > stelle + SUCHE) break
			val anstieg = verlauf[hoch] - verlauf.subList(0, hoch).min()
			if (anstieg !in 20.0..110.0) continue
			val tief = (hoch + 1..verlauf.lastIndex).minByOrNull { verlauf[it] } ?: continue
			if (verlauf[hoch] - verlauf[tief] < 50) continue
			val ende = (tief..verlauf.lastIndex).maxByOrNull { verlauf[it] } ?: continue
			if (verlauf[ende] - verlauf[tief] < 20) continue
			val winkel = aenderung(stelle - SUCHE - ARM, stelle - SUCHE, stellen[ende - 1] + VERSATZ, stellen[ende - 1] + VERSATZ + ARM) ?: continue
			return Kurve(winkel, true)
		}
		return null
	}

	// Wind auf einem Stück der Route: Pfeilrichtung und Gegenwindanteil von -1 bis 1
	fun wind(von: Double, bis: Double, herkunft: Double): Pair<Double, Double>? {
		var laengs = 0.0
		var quer = 0.0
		var anzahl = 0
		for (i in 0 until PROBEN) {
			val richtung = richtung(von + (bis - von) * i / PROBEN, von + (bis - von) * (i + 1) / PROBEN) ?: continue
			val winkel = Math.toRadians(herkunft + 180 - richtung)
			laengs += cos(winkel)
			quer += sin(winkel)
			anzahl++
		}
		if (anzahl == 0) return null
		return (Math.toDegrees(atan2(quer, laengs)) + 360) % 360 to -laengs / anzahl
	}

	private fun schritte(von: Double, bis: Double): List<Double> {
		return generateSequence(max(von, 0.0)) { it + 5 }.takeWhile { it <= min(bis, laenge) }.toList()
	}

	private fun aenderung(a: Double, b: Double, c: Double, d: Double): Double? {
		return winkel((richtung(c, d) ?: return null) - (richtung(a, b) ?: return null))
	}

	private fun punkt(stelle: Double): Pair<Double, Double> {
		if (stelle <= 0) return punkte.first()
		if (stelle >= laenge) return punkte.last()
		var links = 0
		var rechts = meter.lastIndex
		while (rechts - links > 1) {
			val mitte = (links + rechts) / 2
			if (meter[mitte] <= stelle) links = mitte else rechts = mitte
		}
		val breite = meter[rechts] - meter[links]
		val anteil = if (breite <= 0) 0.0 else (stelle - meter[links]) / breite
		val a = punkte[links]
		val b = punkte[rechts]
		return (a.first + (b.first - a.first) * anteil) to (a.second + (b.second - a.second) * anteil)
	}

	companion object {
		private const val SUCHE = 30.0
		private const val ARM = 20.0
		private const val PROBEN = 8
		private const val VERSATZ = 10.0
		private const val KREISEL_LAENGE = 90.0
		private const val GRAD_METER = 111_195.0

		fun dekodieren(text: String, laenge: Double?, umgekehrt: Boolean = false): Strecke? {
			val punkte = Polylinie.paare(text).map { it.first / 1e5 to it.second / 1e5 }
			return if (punkte.size < 2) null else Strecke(if (umgekehrt) punkte.reversed() else punkte, laenge)
		}

		// Winkel zwischen -180 und 180 Grad
		fun winkel(grad: Double): Double = ((grad + 180) % 360 + 360) % 360 - 180

		fun abstand(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
			return hypot(b.first - a.first, (b.second - a.second) * cos(Math.toRadians(a.first))) * GRAD_METER
		}
	}
}

// Google-Polylinie als Paare ganzer Zahlen
object Polylinie {
	fun paare(text: String): List<Pair<Long, Long>> {
		val paare = mutableListOf<Pair<Long, Long>>()
		var index = 0
		var erste = 0L
		var zweite = 0L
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
			erste += wert()
			if (index >= text.length) break
			zweite += wert()
			paare += erste to zweite
		}
		return paare
	}
}
