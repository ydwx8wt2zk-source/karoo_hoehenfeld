/*
 * Datei: Anstiegsschaetzung.kt
 * Version: 1.1.0
 * Geändert: 01.01.2027 16:05
 */
package de.feldermaus.karooapp

import org.json.JSONObject
import timber.log.Timber
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Ohne Route geschätzt: meter bis zum Beginn, verlauf sind die Höhen des Anstiegs in Schritten von 100 m
data class MoeglicherAnstieg(val meter: Double, val hoehenmeter: Int, val steigung: Double, val verlauf: List<Int>)

// Rechenteil ohne Netz: Straße weiterverfolgen und Anstieg in den Höhen finden
object Wegschaetzung {
	const val VORAUS = 3_000.0
	const val SCHRITT = 100.0
	private const val GRAD_METER = 111_195.0
	private const val FANG = 30.0
	private const val KNICK = 60.0
	private const val MIN_HOEHE = 20
	private const val MIN_STEIGUNG = 3.0
	private const val DELLE = 5

	// Wege aus der Antwort von Overpass mit "out geom"
	fun wege(text: String): List<List<Pair<Double, Double>>> {
		val elemente = JSONObject(text).optJSONArray("elements") ?: return emptyList()
		return (0 until elemente.length()).mapNotNull { i ->
			val geometrie = elemente.getJSONObject(i).optJSONArray("geometry") ?: return@mapNotNull null
			(0 until geometrie.length()).map { geometrie.getJSONObject(it).let { p -> p.getDouble("lat") to p.getDouble("lon") } }.takeIf { it.size >= 2 }
		}
	}

	fun versetzt(von: Pair<Double, Double>, kurs: Double, meter: Double): Pair<Double, Double> {
		val winkel = Math.toRadians(kurs)
		return (von.first + cos(winkel) * meter / GRAD_METER) to (von.second + sin(winkel) * meter / GRAD_METER / cos(Math.toRadians(von.first)))
	}

	fun richtung(a: Pair<Double, Double>, b: Pair<Double, Double>): Double = (Math.toDegrees(atan2((b.second - a.second) * cos(Math.toRadians(a.first)), b.first - a.first)) + 360) % 360

	fun gerade(hier: Pair<Double, Double>, kurs: Double): List<Pair<Double, Double>> = listOf(hier, versetzt(hier, kurs, VORAUS))

	// Folgt der Straße, auf der man fährt; an Kreuzungen geht es dorthin, wo es am geradesten weitergeht
	fun folgen(wege: List<List<Pair<Double, Double>>>, hier: Pair<Double, Double>, kurs: Double): List<Pair<Double, Double>>? {
		fun schluessel(p: Pair<Double, Double>) = (p.first * 1e6).roundToInt() to (p.second * 1e6).roundToInt()
		val nachbarn = HashMap<Pair<Int, Int>, MutableSet<Pair<Double, Double>>>()
		for (weg in wege) {
			for (i in 1 until weg.size) {
				nachbarn.getOrPut(schluessel(weg[i - 1])) { mutableSetOf() } += weg[i]
				nachbarn.getOrPut(schluessel(weg[i])) { mutableSetOf() } += weg[i - 1]
			}
		}
		// Nächstes Wegstück, das ungefähr in Fahrtrichtung zeigt
		var start: Pair<Pair<Double, Double>, Pair<Double, Double>>? = null
		var bester = FANG
		for (weg in wege) {
			for (i in 1 until weg.size) {
				val a = weg[i - 1]
				val b = weg[i]
				val abstand = abstandZuStueck(hier, a, b)
				if (abstand >= bester) continue
				val vor = abs(Strecke.winkel(richtung(a, b) - kurs)) < KNICK
				val zurueck = abs(Strecke.winkel(richtung(b, a) - kurs)) < KNICK
				if (!vor && !zurueck) continue
				bester = abstand
				start = if (vor) a to b else b to a
			}
		}
		val (vorher, erster) = start ?: return null
		val weg = mutableListOf(hier, erster)
		var laenge = Strecke.abstand(hier, erster)
		var zuletzt = vorher
		var jetzt = erster
		val besucht = mutableSetOf(schluessel(vorher), schluessel(erster))
		while (laenge < VORAUS) {
			val richtungJetzt = richtung(zuletzt, jetzt)
			val weiter = nachbarn[schluessel(jetzt)].orEmpty().filter { schluessel(it) !in besucht }
				.map { it to abs(Strecke.winkel(richtung(jetzt, it) - richtungJetzt)) }
				.minByOrNull { it.second }
			if (weiter == null || weiter.second > KNICK) break
			laenge += Strecke.abstand(jetzt, weiter.first)
			weg += weiter.first
			besucht += schluessel(weiter.first)
			zuletzt = jetzt
			jetzt = weiter.first
		}
		return weg.takeIf { laenge >= 500 }
	}

	private fun abstandZuStueck(p: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
		val faktor = cos(Math.toRadians(p.first))
		val ax = (a.second - p.second) * faktor
		val ay = a.first - p.first
		val bx = (b.second - p.second) * faktor
		val by = b.first - p.first
		val dx = bx - ax
		val dy = by - ay
		val laenge = dx * dx + dy * dy
		val t = if (laenge == 0.0) 0.0 else (-(ax * dx + ay * dy) / laenge).coerceIn(0.0, 1.0)
		val x = ax + t * dx
		val y = ay + t * dy
		return kotlin.math.sqrt(x * x + y * y) * GRAD_METER
	}

	// Erster Anstieg mit genug Höhe und Steigung; kleine Dellen unterbrechen ihn nicht
	fun anstieg(hoehen: List<Int>): MoeglicherAnstieg? {
		var i = 0
		while (i < hoehen.size - 1) {
			if (hoehen[i + 1] <= hoehen[i]) {
				i++
				continue
			}
			var spitze = i
			var j = i
			while (j < hoehen.size - 1 && hoehen[j + 1] >= hoehen[spitze] - DELLE) {
				j++
				if (hoehen[j] > hoehen[spitze]) spitze = j
			}
			val gewinn = hoehen[spitze] - hoehen[i]
			val steigung = gewinn / ((spitze - i) * SCHRITT) * 100
			if (gewinn >= MIN_HOEHE && steigung >= MIN_STEIGUNG) return MoeglicherAnstieg(i * SCHRITT, gewinn, steigung, hoehen.subList(i, spitze + 1))
			i = max(spitze, i + 1)
		}
		return null
	}
}

// Holt die Straße voraus und ihre Höhen, wenn keine Route geladen ist
object Anstiegsschaetzung {
	private const val NEU_NACH = 250.0
	private const val PAUSE = 30_000L
	private const val RAND = 0.012
	private const val ARTEN = "^(trunk|primary|secondary|tertiary|unclassified|residential|road|track|cycleway)$"

	private var ursprung: Pair<Double, Double>? = null
	private var letzteAnfrage = 0L
	private var wege: List<List<Pair<Double, Double>>> = emptyList()
	private var gebiet: DoubleArray? = null
	private var vorher: Pair<Double, Double>? = null

	// Höhen der geschätzten Straße voraus in Schritten von 100 m
	@Volatile
	var voraus: List<Int>? = null
		private set

	@Volatile
	private var ergebnis: Pair<Pair<Double, Double>, MoeglicherAnstieg?>? = null

	@Synchronized
	fun vergessen() {
		ursprung = null
		ergebnis = null
		voraus = null
		vorher = null
	}

	// Liefert den Anstieg mit der Entfernung ab der jetzigen Stelle
	fun aktuell(hier: Pair<Double, Double>?): MoeglicherAnstieg? {
		val (von, anstieg) = ergebnis ?: return null
		anstieg ?: return null
		hier ?: return null
		val meter = anstieg.meter - Strecke.abstand(von, hier)
		return if (meter < -anstieg.verlauf.size * Wegschaetzung.SCHRITT) null else anstieg.copy(meter = meter.coerceAtLeast(0.0))
	}

	@Synchronized
	fun takt(netz: Netz, hier: Pair<Double, Double>, kurs: Double?, jetzt: Long) {
		val bewegt = vorher?.let { Strecke.abstand(it, hier) } ?: 0.0
		val richtung = kurs ?: vorher?.takeIf { bewegt > 30 }?.let { Wegschaetzung.richtung(it, hier) }
		if (vorher == null || bewegt > 30) vorher = hier
		richtung ?: return
		val alt = ursprung
		if (alt != null && Strecke.abstand(alt, hier) < NEU_NACH) return
		if (jetzt - letzteAnfrage < PAUSE) return
		letzteAnfrage = jetzt
		try {
			val weg = weg(netz, hier, richtung)
			val stuetzen = Strecke(weg, null).let { it.stuetzen(0.0, it.laenge, Wegschaetzung.SCHRITT) }
			val hoehen = hoehen(netz, stuetzen) ?: return
			ursprung = hier
			ergebnis = hier to Wegschaetzung.anstieg(hoehen)
			voraus = hoehen
		} catch (e: Exception) {
			Timber.w("Anstiegsschätzung: ${e.message}")
		}
	}

	private fun weg(netz: Netz, hier: Pair<Double, Double>, kurs: Double): List<Pair<Double, Double>> {
		val ende = Wegschaetzung.versetzt(hier, kurs, Wegschaetzung.VORAUS)
		val noetig = doubleArrayOf(min(hier.first, ende.first), min(hier.second, ende.second), max(hier.first, ende.first), max(hier.second, ende.second))
		val da = gebiet
		if (da == null || noetig[0] < da[0] || noetig[1] < da[1] || noetig[2] > da[2] || noetig[3] > da[3]) {
			val neu = doubleArrayOf(noetig[0] - RAND, noetig[1] - RAND * 1.6, noetig[2] + RAND, noetig[3] + RAND * 1.6)
			val box = neu.joinToString(",") { String.format(Locale.ROOT, "%.5f", it) }
			val abfrage = "[out:json][timeout:20];way[highway~\"$ARTEN\"]($box);out geom;"
			val antwort = netz.senden("GET", "https://overpass-api.de/api/interpreter?data=" + URLEncoder.encode(abfrage, "UTF-8"), mapOf("Accept-Encoding" to "gzip"), null)
			if (antwort.ok) {
				wege = Wegschaetzung.wege(antwort.text)
				gebiet = neu
			}
		}
		return Wegschaetzung.folgen(wege, hier, kurs) ?: Wegschaetzung.gerade(hier, kurs)
	}

	private fun hoehen(netz: Netz, punkte: List<Pair<Double, Double>>): List<Int>? {
		if (punkte.size < 2) return null
		val breite = punkte.joinToString(",") { String.format(Locale.ROOT, "%.5f", it.first) }
		val laenge = punkte.joinToString(",") { String.format(Locale.ROOT, "%.5f", it.second) }
		val antwort = netz.senden("GET", "https://api.open-meteo.com/v1/elevation?latitude=$breite&longitude=$laenge", mapOf("Accept-Encoding" to "gzip"), null)
		if (!antwort.ok) return null
		val liste = JSONObject(antwort.text).optJSONArray("elevation") ?: return null
		return (0 until liste.length()).map { liste.getDouble(it).roundToInt() }
	}
}
