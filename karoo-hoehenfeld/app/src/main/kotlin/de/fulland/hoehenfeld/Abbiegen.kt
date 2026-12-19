/*
 * Datei: Abbiegen.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 10:37
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnNavigationState
import kotlin.math.abs
import kotlin.math.cos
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

	val zusatz: String
		get() = listOfNotNull("Ziel".takeIf { ziel }, "Kreisel".takeIf { kreisel }, sekunden?.let { if (kreisel || ziel) "$it Sek." else "in $it Sek." }).joinToString(" · ")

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

// Läuft im Hintergrund mit und liefert allen Seiten denselben Hinweis
object Abbiegen {
	private var karoo: KarooSystemService? = null
	private var consumer: List<String> = emptyList()

	@Volatile
	private var rechner = Abbiegerechner()

	@Synchronized
	fun starten(karooSystem: KarooSystemService) {
		beenden()
		val neu = Abbiegerechner()
		rechner = neu
		karoo = karooSystem
		consumer = listOf(
			karooSystem.wert(DataType.Type.DISTANCE_TO_DESTINATION, DataType.Field.DISTANCE_TO_DESTINATION) { neu.rest = it },
			karooSystem.wert(DataType.Type.DISTANCE_TO_NEXT_TURN, DataType.Field.DISTANCE_TO_NEXT_TURN) { neu.bisKurve = it },
			karooSystem.wert(DataType.Type.SMOOTHED_3S_AVERAGE_SPEED, DataType.Field.SMOOTHED_3S_AVERAGE_SPEED) { neu.tempo = it },
			karooSystem.headwind("headwind") { neu.windrichtung = it?.takeIf { grad -> grad >= 0 } },
			karooSystem.headwind("windSpeed") { neu.wind = it },
			karooSystem.addConsumer { event: OnNavigationState -> neu.route(event.state) },
		)
	}

	@Synchronized
	fun beenden() {
		consumer.forEach { karoo?.removeConsumer(it) }
		consumer = emptyList()
		karoo = null
		rechner = Abbiegerechner()
	}

	fun hinweis(): Abbiegehinweis? = rechner.berechnen()
}

class Abbiegerechner {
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

	private var strecke: Strecke? = null
	private var hoehen: List<HoehenPunkt> = emptyList()
	private var abseits = false

	// Die Kurve einmal bestimmen, damit der Pfeil beim Näherkommen nicht springt
	private var letzte: Pair<Double, Kurve?>? = null

	@Synchronized
	fun route(strecke: Strecke?, hoehen: List<HoehenPunkt>, abseits: Boolean) {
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
			)
			is OnNavigationState.NavigationState.NavigatingToDestination -> route(
				Strecke.dekodieren(zustand.polyline, null),
				zustand.elevationPolyline?.let { Profil.dekodieren(it) }.orEmpty(),
				false,
			)
			else -> route(null, emptyList(), false)
		}
	}

	@Synchronized
	fun berechnen(): Abbiegehinweis? {
		val strecke = strecke ?: return null
		val entfernung = bisKurve?.takeIf { it in 0.0..ANZEIGEN_AB } ?: return null
		val position = strecke.laenge - (rest ?: return null)
		if (abseits || position < -TOLERANZ) return null
		val stelle = position + entfernung
		val meter = (entfernung / 10).roundToInt() * 10
		val anteil = (entfernung / ANZEIGEN_AB * 50).roundToInt() * 2
		val sekunden = tempo?.takeIf { it > 1.5 }?.let { (entfernung / it).roundToInt() }
		if (stelle > strecke.laenge - ZIEL) return Abbiegehinweis(R.drawable.ic_flag, meter, anteil, sekunden, ziel = true)

		val bekannt = letzte?.takeIf { abs(it.first - stelle) < TOLERANZ } ?: (stelle to strecke.kurve(stelle)).also { letzte = it }
		val kurve = bekannt.second ?: return null

		// Windrichtung bezogen auf die Fahrtrichtung nach der Kurve
		val jetzt = strecke.richtung(position - 10, position + 10)
		val danach = strecke.richtung(stelle + 20, stelle + 150)
		val windNach = if (windrichtung != null && jetzt != null && danach != null) windrichtung!! + jetzt - danach else null
		val staerke = wind
		val gegen = if (windNach != null && staerke != null) -cos(Math.toRadians(windNach)) * staerke else null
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

	companion object {
		const val ANZEIGEN_AB = 300.0
		private const val STEIGUNG_AUF = 300.0
		private const val TOLERANZ = 30.0
		private const val ZIEL = 25.0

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
