/*
 * Datei: Abbiegen.kt
 * Version: 1.13.0
 * Geändert: 01.01.2027 15:44
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnNavigationState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt

// anteil läuft von 100 bei der ersten Anzeige bis 0 an der Kurve; wind und steigung gelten nach der Kurve
data class Abbiegehinweis(
	val symbol: Int,
	val meter: Int,
	val anteil: Int,
	val sekunden: Int? = null,
	val kreisel: Boolean = false,
	val ziel: Boolean = false,
	val gegenwind: Int? = null,
	val windart: String = "",
	val steigung: Double? = null,
) {
	val entfernung: String
		get() = if (meter < 20) "Jetzt" else "$meter m"

	val richtung: String
		get() = when {
			ziel -> "Ziel"
			kreisel -> "Kreisel"
			symbol == R.drawable.ic_corner_up_right -> "rechts"
			symbol == R.drawable.ic_corner_up_left -> "links"
			symbol == R.drawable.ic_arrow_bear_right -> "halb rechts"
			symbol == R.drawable.ic_arrow_bear_left -> "halb links"
			symbol == R.drawable.ic_arrow_sharp_turn_right -> "scharf rechts"
			symbol == R.drawable.ic_arrow_sharp_turn_left -> "scharf links"
			symbol == R.drawable.ic_arrow_back_up -> "wenden"
			else -> "geradeaus"
		}

	val dauer: String
		get() = sekunden?.let { "$it s" }.orEmpty()

	val windText: String
		get() = when {
			gegenwind == null -> Format.LEER
			gegenwind > 0 -> "−$gegenwind"
			gegenwind < 0 -> "+${abs(gegenwind)}"
			else -> "0"
		}

	companion object {
		// Beispielwerte für die Tests
		val BEISPIEL = Abbiegehinweis(R.drawable.ic_corner_up_right, 250, 83, 29, gegenwind = 14, windart = "Gegen", steigung = 6.2)
	}
}

enum class Windart { RUECKEN, SEITE, GEGEN, STARK }

// grad ist die Pfeilrichtung, 0 zeigt nach oben und bedeutet Rückenwind
data class Windstueck(val grad: Int, val art: Windart)

// Laufender Anstieg, rest in Metern bis oben
data class Anstiegslage(
	val rest: Int,
	val hoehenmeter: Int,
	val steigung: Double,
	val sekunden: Int?,
	val laenge: Double,
	val hoehen: List<Double>,
	val stelle: Int,
	val vam: Int? = null,
) {
	companion object {
		const val PUNKTE = 120
	}
}

// Ein Anstieg voraus, meter ist der Weg bis zu seinem Beginn, spitze die steilsten 100 Meter in Prozent
data class Anstiegsvorschau(val meter: Int, val lage: Anstiegslage, val spitze: Double)

// Läuft im Hintergrund mit und liefert allen Seiten denselben Hinweis
object Abbiegen {
	private var karoo: KarooSystemService? = null
	private var consumer: List<String> = emptyList()

	@Volatile
	private var rechner = Abbiegerechner()

	@Synchronized
	fun starten(karooSystem: KarooSystemService, beiKurve: () -> Unit) {
		beenden()
		val neu = Abbiegerechner()
		rechner = neu
		karoo = karooSystem
		consumer = listOf(
			karooSystem.wert(DataType.Type.DISTANCE_TO_DESTINATION, DataType.Field.DISTANCE_TO_DESTINATION) { neu.rest = it },
			karooSystem.wert(DataType.Type.DISTANCE_TO_NEXT_TURN, DataType.Field.DISTANCE_TO_NEXT_TURN) {
				neu.bisKurve = it
				if (neu.tonFaellig()) beiKurve()
			},
			karooSystem.wert(DataType.Type.SMOOTHED_3S_AVERAGE_SPEED, DataType.Field.SMOOTHED_3S_AVERAGE_SPEED) { neu.tempoMelden(it, System.currentTimeMillis()) },
			karooSystem.wind(Windquelle.RELATIV) { neu.windrichtung = it?.takeIf { grad -> grad >= 0 } },
			karooSystem.wind(Windquelle.STAERKE) { neu.wind = it },
			karooSystem.wert(DataType.Type.AVERAGE_VERTICAL_SPEED_30S, DataType.Field.VERTICAL_SPEED) { neu.vam = it },
			karooSystem.wind(Windquelle.HERKUNFT) { neu.windherkunft = it?.takeIf { grad -> grad >= 0 } },
			karooSystem.addConsumer { event: OnNavigationState -> neu.route(event.state) },
		)
	}

	@Synchronized
	fun beenden() {
		consumer.forEach { karoo?.abmelden(it) }
		consumer = emptyList()
		karoo = null
		rechner = Abbiegerechner()
	}

	fun hinweis(context: Context): Abbiegehinweis? {
		rechner.anzeigenAb = Einstellungen.abbiegenAb(context).toDouble()
		return rechner.berechnen()
	}

	fun anstieg(): Anstiegslage? = rechner.anstieg()

	fun restAnstieg(): Double? = rechner.restAnstieg()

	fun naechsterAnstieg(): Anstiegsvorschau? = rechner.naechsterAnstieg()

	fun hoehenbild(): Hoehenbild? = rechner.hoehenbild()

	// Route und die eigene Stelle darauf
	fun strecke(): Pair<Strecke, Double?>? = rechner.strecke()

	fun windstreifen(start: Double, laenge: Double): List<Windstueck> = rechner.windstreifen(start, laenge)

	fun anstiegUmschalten(): Boolean = rechner.anstiegUmschalten()

	fun hoehen(): List<HoehenPunkt> = rechner.hoehen()

	fun anstiege(): List<Anstieg> = rechner.anstiege()
}

class Abbiegerechner {
	// Ab dieser Entfernung vor der Kurve erscheint der Hinweis
	@Volatile
	var anzeigenAb = ANZEIGEN_AB

	@Volatile
	var rest: Double? = null

	@Volatile
	var bisKurve: Double? = null

	@Volatile
	var tempo: Double? = null

	@Volatile
	var windrichtung: Double? = null

	@Volatile
	var wind: Double? = null

	// Himmelsrichtung, aus der der Wind kommt
	@Volatile
	var windherkunft: Double? = null

	// Höhenmeter pro Stunde, Schnitt der letzten 30 Sekunden
	@Volatile
	var vam: Double? = null

	private var anstiege: List<Anstieg> = emptyList()
	private var ausgeblendet: Double? = null
	private val angekuendigt = mutableSetOf<Double>()
	private var mittel: Double? = null
	private var mittelZeit = 0L
	private var letzterTon: Double? = null

	private var strecke: Strecke? = null
	private var hoehen: List<HoehenPunkt> = emptyList()
	private var abseits = false

	// Die Kurve einmal bestimmen, damit der Pfeil beim Näherkommen nicht springt
	private var letzte: Pair<Double, Kurve?>? = null

	@Synchronized
	fun route(strecke: Strecke?, hoehen: List<HoehenPunkt>, abseits: Boolean, anstiege: List<Anstieg> = emptyList()) {
		this.anstiege = anstiege.sortedBy { it.start }
		if (strecke == null) {
			letzterTon = null
			angekuendigt.clear()
		}
		this.strecke = strecke
		this.hoehen = hoehen
		this.abseits = abseits
		letzte = null
	}

	fun route(zustand: OnNavigationState.NavigationState) {
		when (zustand) {
			is OnNavigationState.NavigationState.NavigatingRoute -> route(
				Strecke.dekodieren(zustand.routePolyline, zustand.routeDistance, zustand.reversed),
				zustand.routeElevationPolyline?.let { Profil.dekodieren(it) }.orEmpty(),
				zustand.rejoinPolyline != null || zustand.rejoinDistance != null,
				zustand.climbs.map { Anstieg(it.startDistance, it.length, it.grade, it.totalElevation) },
			)
			is OnNavigationState.NavigationState.NavigatingToDestination -> route(
				Strecke.dekodieren(zustand.polyline, null),
				zustand.elevationPolyline?.let { Profil.dekodieren(it) }.orEmpty(),
				false,
				zustand.climbs.map { Anstieg(it.startDistance, it.length, it.grade, it.totalElevation) },
			)
			else -> route(null, emptyList(), false)
		}
	}

	@Synchronized
	fun strecke(): Pair<Strecke, Double?>? = strecke?.let { it to rest?.let { rest -> (it.laenge - rest).coerceIn(0.0, it.laenge) } }

	@Synchronized
	fun berechnen(): Abbiegehinweis? {
		val strecke = strecke ?: return null
		val entfernung = bisKurve?.takeIf { it in 0.0..anzeigenAb } ?: return null
		val position = strecke.laenge - (rest ?: return null)
		if (abseits || position < -TOLERANZ) return null
		val stelle = position + entfernung
		val meter = (entfernung / 10).roundToInt() * 10
		val anteil = (entfernung / anzeigenAb * 50).roundToInt() * 2
		val sekunden = tempo?.takeIf { it > 1.5 }?.let { (entfernung / it).roundToInt() }
		if (stelle > strecke.laenge - ZIEL) return Abbiegehinweis(R.drawable.ic_flag, meter, anteil, sekunden, ziel = true)

		val bekannt = letzte?.takeIf { abs(it.first - stelle) < TOLERANZ } ?: (stelle to strecke.kurve(stelle)).also { letzte = it }
		val kurve = bekannt.second ?: return null

		val danach = strecke.richtung(stelle + 20, stelle + 150)
		val herkunft = herkunft(strecke, position)
		val staerke = wind
		val gegen = if (herkunft != null && danach != null && staerke != null) cos(Math.toRadians(herkunft - danach)) * staerke else null
		val windart = when {
			gegen == null || staerke == null -> ""
			abs(gegen) < staerke / 2 -> "Seite"
			gegen > 0 -> "Gegen"
			else -> "Rücken"
		}

		val ende = minOf(stelle + STEIGUNG_AUF, strecke.laenge)
		val steigung = if (hoehen.size >= 2 && ende - stelle >= 50) {
			((Profil.hoehe(hoehen, ende) - Profil.hoehe(hoehen, stelle)) / (ende - stelle) * 1000).roundToInt() / 10.0
		} else {
			null
		}
		return Abbiegehinweis(symbol(kurve.winkel), meter, anteil, sekunden, kurve.kreisel, false, gegen?.roundToInt(), windart, steigung)
	}

	// Fehlt die Himmelsrichtung, ergibt sie sich aus dem Windpfeil und der Richtung der Route
	private fun herkunft(strecke: Strecke, position: Double): Double? {
		windherkunft?.let { return it }
		val pfeil = windrichtung ?: return null
		return strecke.richtung(position - 10, position + 10)?.let { it + pfeil + 180 }
	}

	// Wahr, wenn eine echte Kurve nah genug ist, für jede Kurve nur einmal
	@Synchronized
	fun tonFaellig(): Boolean {
		val hinweis = berechnen() ?: return false
		if (hinweis.ziel || (hinweis.symbol == R.drawable.ic_arrow_up && !hinweis.kreisel)) return false
		val entfernung = bisKurve ?: return false
		if (entfernung > maxOf(TON_AB, (tempo ?: 0.0) * TON_SEKUNDEN)) return false
		val stelle = letzte?.first ?: return false
		if (letzterTon?.let { abs(it - stelle) < TOLERANZ } == true) return false
		letzterTon = stelle
		return true
	}

	// Gleitendes Tempo der letzten halben Minute für die Zeit bis zum Gipfel
	@Synchronized
	fun tempoMelden(wert: Double?, jetzt: Long) {
		tempo = wert
		if (wert == null) return
		val alt = mittel
		val vergangen = (jetzt - mittelZeit).coerceIn(0, 10_000) / 1000.0
		mittel = if (alt == null) wert else alt + (wert - alt) * (1 - exp(-vergangen / 30))
		mittelZeit = jetzt
	}

	@Synchronized
	fun anstieg(): Anstiegslage? {
		val (anstieg, position) = laufenderAnstieg() ?: return null
		if (ausgeblendet == anstieg.start) return null
		val rest = anstieg.ende - position
		val hoehenmeter = (Profil.hoehe(hoehen, anstieg.ende) - Profil.hoehe(hoehen, position)).coerceAtLeast(0.0)
		return Anstiegslage(
			rest = (rest / 10).roundToInt() * 10,
			hoehenmeter = hoehenmeter.roundToInt(),
			steigung = (hoehenmeter / rest * 1000).roundToInt() / 10.0,
			sekunden = mittel?.takeIf { it > 0.8 }?.let { (rest / it / 10).roundToInt() * 10 },
			laenge = anstieg.laenge,
			hoehen = (0..Anstiegslage.PUNKTE).map { Profil.hoehe(hoehen, anstieg.start + anstieg.laenge * it / Anstiegslage.PUNKTE) },
			stelle = ((position - anstieg.start) / anstieg.laenge * Anstiegslage.PUNKTE).roundToInt().coerceIn(0, Anstiegslage.PUNKTE),
			vam = vam?.takeIf { it > 0 }?.let { (it / 10).roundToInt() * 10 },
		)
	}

	// Antippen zeigt wieder Strecke und Schnitt, gilt nur für den laufenden Anstieg
	@Synchronized
	// Falsch, wenn gerade kein Anstieg läuft
	fun anstiegUmschalten(): Boolean {
		val (anstieg, _) = laufenderAnstieg() ?: return false
		ausgeblendet = if (ausgeblendet == anstieg.start) null else anstieg.start
		return true
	}

	@Synchronized
	fun hoehen(): List<HoehenPunkt> = hoehen

	@Synchronized
	fun anstiege(): List<Anstieg> = anstiege

	@Synchronized
	fun restAnstieg(): Double? = laufenderAnstieg()?.let { (anstieg, position) -> anstieg.ende - position }

	// Liefert jeden Anstieg nur einmal, kurz bevor er beginnt
	@Synchronized
	fun naechsterAnstieg(): Anstiegsvorschau? {
		val strecke = strecke ?: return null
		if (abseits || hoehen.size < 2) return null
		val position = strecke.laenge - (rest ?: return null)
		val anstieg = anstiege.firstOrNull { it.laenge >= ANSTIEG_KURZ && it.start - position in 50.0..ANSTIEG_VORAUS && it.start !in angekuendigt } ?: return null
		angekuendigt += anstieg.start
		val stueck = anstieg.laenge / Anstiegslage.PUNKTE
		val verlauf = (0..Anstiegslage.PUNKTE).map { Profil.hoehe(hoehen, anstieg.start + stueck * it) }
		val fenster = (100 / stueck).roundToInt().coerceIn(1, Anstiegslage.PUNKTE)
		val spitze = (0..Anstiegslage.PUNKTE - fenster).maxOf { (verlauf[it + fenster] - verlauf[it]) / (fenster * stueck) * 100 }
		val hoehenmeter = verlauf.last() - verlauf.first()
		return Anstiegsvorschau(
			((anstieg.start - position) / 50).roundToInt() * 50,
			Anstiegslage(anstieg.laenge.roundToInt(), hoehenmeter.roundToInt(), hoehenmeter / anstieg.laenge * 100, null, anstieg.laenge, verlauf, 0),
			spitze,
		)
	}

	// Route fünf Kilometer zurück und fünf voraus, in Schritten weitergerückt, damit nicht jede Sekunde neu gezeichnet wird
	@Synchronized
	fun hoehenbild(): Hoehenbild? {
		val strecke = strecke ?: return null
		if (hoehen.size < 2 || abseits) return null
		val position = (strecke.laenge - (rest ?: return null)).coerceIn(0.0, strecke.laenge).let { (it / 100).roundToInt() * 100.0 }
		val von = maxOf(0.0, position - 5_000)
		val bis = minOf(strecke.laenge, position + 5_000)
		if (bis - von < 500) return null
		return Hoehenbild((0..30).map { Profil.hoehe(hoehen, von + (bis - von) * it / 30).roundToInt() }, ((position - von) / (bis - von)).toFloat(), (bis - von) / 30)
	}

	private fun laufenderAnstieg(): Pair<Anstieg, Double>? {
		val strecke = strecke ?: return null
		if (abseits || hoehen.size < 2) return null
		val position = strecke.laenge - (rest ?: return null)
		return anstiege.firstOrNull { it.laenge > 0 && position >= it.start && position < it.ende - ANSTIEG_REST }?.let { it to position }
	}

	@Synchronized
	fun windstreifen(start: Double, laenge: Double): List<Windstueck> {
		val strecke = strecke ?: return emptyList()
		val staerke = wind?.takeIf { it > 0 && it >= Windgrenzen.ab } ?: return emptyList()
		val position = rest?.let { strecke.laenge - it } ?: start
		val herkunft = herkunft(strecke, position) ?: return emptyList()
		return (0 until WIND_STUECKE).map { i ->
			val (grad, anteil) = strecke.wind(start + laenge * i / WIND_STUECKE, start + laenge * (i + 1) / WIND_STUECKE, herkunft) ?: return emptyList()
			val gegen = anteil * staerke
			val art = when {
				abs(anteil) < 0.5 -> Windart.SEITE
				gegen < 0 -> Windart.RUECKEN
				gegen >= Windgrenzen.stark -> Windart.STARK
				else -> Windart.GEGEN
			}
			Windstueck((grad / 10).roundToInt() * 10 % 360, art)
		}
	}

	companion object {
		const val ANZEIGEN_AB = 300.0
		private const val STEIGUNG_AUF = 300.0
		private const val TOLERANZ = 30.0
		private const val ZIEL = 25.0
		private const val TON_AB = 50.0
		private const val TON_SEKUNDEN = 5.0
		const val ANSTIEG_VORAUS = 500.0
		const val ANSTIEG_KURZ = 500.0
		private const val ANSTIEG_REST = 20.0
		private const val WIND_STUECKE = 10

		fun symbol(winkel: Double): Int = when {
			abs(winkel) < 20 -> R.drawable.ic_arrow_up
			abs(winkel) > 165 -> R.drawable.ic_arrow_back_up
			winkel > 120 -> R.drawable.ic_arrow_sharp_turn_right
			winkel > 50 -> R.drawable.ic_corner_up_right
			winkel > 0 -> R.drawable.ic_arrow_bear_right
			winkel < -120 -> R.drawable.ic_arrow_sharp_turn_left
			winkel < -50 -> R.drawable.ic_corner_up_left
			else -> R.drawable.ic_arrow_bear_left
		}
	}
}
