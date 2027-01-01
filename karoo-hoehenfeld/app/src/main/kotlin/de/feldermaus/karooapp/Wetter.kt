/*
 * Datei: Wetter.kt
 * Version: 1.7.0
 * Geändert: 01.01.2027 15:44
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.RideState
import org.json.JSONException
import org.json.JSONObject
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

// Niederschlag in mm pro Stunde für einen Zeitabschnitt
data class Regenpunkt(val zeit: Long, val dauer: Long, val menge: Double)

// Minuten ab jetzt, beginn 0 heißt es regnet schon, ende null heißt kein Ende in Sicht
data class Regenlage(val beginn: Int, val ende: Int?, val spitze: Double) {
	val staerke: String
		get() = if (spitze < 2.5) "Leichter" else if (spitze < 10) "Kräftiger" else "Starker"
}

data class Wetterstunde(val temperatur: Double, val temperaturSpaeter: Double, val wind: Double, val windSpaeter: Double, val boen: Double, val codes: Set<Int>, val tag: Boolean)

data class Wettermeldung(val titel: String, val text: String, val symbol: Int, val regen: Boolean, val gefahr: Boolean = false)

// Wertet die Antworten der Wetterdienste aus und formuliert die Hinweise
object Wetter {
	private const val MINUTE = 60_000L
	private const val STUNDE = 60 * MINUTE

	// Darunter ist es kaum mehr als feuchte Luft
	private const val NASS = 0.4
	private val GEWITTER = setOf(95, 96, 99)
	private val GLAETTE = setOf(56, 57, 66, 67)
	private val SCHNEE = setOf(71, 73, 75, 77, 85, 86)
	private val NEBEL = setOf(45, 48)

	// Regenradar des Deutschen Wetterdienstes, Mittel über 3 mal 3 Kilometer
	fun radar(text: String): List<Regenpunkt>? = try {
		val liste = JSONObject(text).getJSONArray("radar")
		val format = zeitformat()
		(0 until liste.length()).map { liste.getJSONObject(it) }.map { bild ->
			val zeilen = bild.getJSONArray("precipitation_5")
			val mitte = zeilen.length() / 2
			val werte = (mitte - 1..mitte + 1).mapNotNull { zeilen.optJSONArray(it) }.flatMap { zeile ->
				(zeile.length() / 2 - 1..zeile.length() / 2 + 1).mapNotNull { if (zeile.isNull(it)) null else zeile.optDouble(it) }
			}
			// Hundertstel Millimeter in fünf Minuten
			Regenpunkt(format.parse(bild.getString("timestamp").take(19))!!.time, 5 * MINUTE, if (werte.isEmpty()) 0.0 else werte.average() / 100 * 12)
		}.takeIf { it.isNotEmpty() }
	} catch (e: Exception) {
		null
	}

	fun vorhersage(text: String, jetzt: Long): Pair<Wetterstunde, List<Regenpunkt>>? = try {
		val daten = JSONObject(text).getJSONObject("minutely_15")
		val zeiten = daten.getJSONArray("time")
		val ab = (0 until zeiten.length()).filter { zeiten.getLong(it) * 1000 + 15 * MINUTE > jetzt }
		val stunde = ab.filter { zeiten.getLong(it) * 1000 <= jetzt + STUNDE }
		val erster = stunde.first()
		val letzter = stunde.last()
		fun wert(name: String, stelle: Int): Double = daten.getJSONArray(name).getDouble(stelle)
		Wetterstunde(
			temperatur = wert("temperature_2m", erster),
			temperaturSpaeter = wert("temperature_2m", letzter),
			wind = wert("wind_speed_10m", erster),
			windSpaeter = wert("wind_speed_10m", letzter),
			boen = stunde.maxOf { wert("wind_gusts_10m", it) },
			codes = stunde.map { wert("weather_code", it).toInt() }.toSet(),
			tag = wert("is_day", erster) > 0,
		) to ab.map { Regenpunkt(zeiten.getLong(it) * 1000, 15 * MINUTE, wert("precipitation", it) * 4) }
	} catch (e: JSONException) {
		null
	} catch (e: NoSuchElementException) {
		null
	}

	// Stärke von 0 bis 3 für die nächsten zwölf mal fünf Minuten, null wenn es trocken bleibt
	fun streifen(punkte: List<Regenpunkt>, jetzt: Long): List<Int>? = (0 until 12).map { kasten ->
		val mitte = jetzt + kasten * 5 * MINUTE + 5 * MINUTE / 2
		val menge = punkte.firstOrNull { mitte >= it.zeit && mitte < it.zeit + it.dauer }?.menge ?: 0.0
		if (menge < NASS) 0 else if (menge < 2.5) 1 else if (menge < 10) 2 else 3
	}.takeIf { stufen -> stufen.any { it > 0 } }

	// Regen in der nächsten Stunde, kurze Pausen unter 15 Minuten zählen mit
	fun regen(punkte: List<Regenpunkt>, jetzt: Long): Regenlage? {
		val kommend = punkte.filter { it.zeit + it.dauer > jetzt }.sortedBy { it.zeit }
		val start = kommend.firstOrNull { it.menge >= NASS && it.zeit < jetzt + STUNDE } ?: return null
		var ende = start.zeit + start.dauer
		var spitze = start.menge
		for (punkt in kommend.filter { it.zeit > start.zeit && it.menge >= NASS }) {
			if (punkt.zeit - ende >= 15 * MINUTE) break
			ende = punkt.zeit + punkt.dauer
			spitze = maxOf(spitze, punkt.menge)
		}
		val sicht = kommend.last().zeit + kommend.last().dauer
		return Regenlage(minuten(start.zeit - jetzt), minuten(ende - jetzt).coerceAtLeast(5).takeIf { sicht - ende >= 10 * MINUTE }, spitze)
	}

	private fun minuten(millis: Long): Int = if (millis <= 0) 0 else ceil(millis / (5.0 * MINUTE)).toInt() * 5

	// Der Karoo zeigt nur etwa zwei kurze Zeilen
	fun bericht(stunde: Wetterstunde, regen: Regenlage?): Wettermeldung {
		val schnee = stunde.codes.any { it in SCHNEE }
		val nass = if (schnee) "Schnee" else "Regen"
		val gewitter = stunde.codes.any { it in GEWITTER }
		val glaette = stunde.codes.any { it in GLAETTE }
		val lage = when {
			gewitter -> "Gewitter möglich"
			glaette -> "Glätte möglich"
			regen == null -> if (stunde.codes.any { it in NEBEL }) "Trocken, Nebel" else "Bleibt trocken"
			regen.beginn > 0 -> "$nass in ${regen.beginn} Min."
			regen.ende != null && regen.ende <= 60 -> "$nass noch ${regen.ende} Min."
			else -> "$nass hält an"
		}
		val symbol = when {
			gewitter -> R.drawable.ic_cloud_storm
			glaette || (schnee && regen != null) -> R.drawable.ic_snowflake
			regen != null -> R.drawable.ic_cloud_rain
			stunde.codes.any { it > 1 } -> R.drawable.ic_cloud
			stunde.tag -> R.drawable.ic_sun
			else -> R.drawable.ic_moon
		}
		val wind = if (stunde.boen >= 45) {
			"Böen ${stunde.boen.roundToInt()} km/h"
		} else {
			// Mit Verlauf wird die Zeile zu lang für das Wort davor
			verlauf(stunde.wind, stunde.windSpaeter, 3).let { if ('→' in it) "$it km/h" else "Wind $it km/h" }
		}
		return Wettermeldung("Nächste Stunde", "$lage\n${verlauf(stunde.temperatur, stunde.temperaturSpaeter, 1)}° $wind", symbol, regen != null, gewitter || glaette)
	}

	fun warnung(regen: Regenlage): Wettermeldung {
		val dauer = regen.ende?.let { "etwa ${it - regen.beginn} Min." } ?: "länger anhaltend"
		return Wettermeldung("Regen in ${regen.beginn} Min.", "${regen.staerke} Regen\n$dauer", R.drawable.ic_cloud_rain, true)
	}

	private fun verlauf(jetzt: Double, spaeter: Double, ab: Int): String {
		val von = jetzt.roundToInt()
		val bis = spaeter.roundToInt()
		return if (kotlin.math.abs(bis - von) >= ab) "$von→$bis" else "$von"
	}

	fun zeitformat() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
}

// Fragt die Dienste ab und entscheidet, welcher Hinweis fällig ist
class Wetterdienst(private val netz: Netz) {
	// Wird nach jeder gelungenen Abfrage aufgerufen
	var neueDaten: (List<Regenpunkt>) -> Unit = {}
	private var naechsteAbfrage = 0L
	private var naechsterBericht = 0L

	// 0 nichts gemeldet, 1 angekündigt, 2 steht kurz bevor oder regnet
	private var stufe = 0
	private var angekuendigt = 0L
	private var trocken = 0

	fun start(jetzt: Long) {
		naechsteAbfrage = jetzt
		naechsterBericht = jetzt
		stufe = 0
		trocken = 0
	}

	// Der Wind wird immer gebraucht, daher fragt der Dienst auch ohne Regenhinweise ab
	fun pruefen(jetzt: Long, lat: Double, lng: Double, warnen: Boolean, berichten: Boolean, streifen: Boolean = false): Wettermeldung? {
		if (jetzt < naechsteAbfrage) return null
		// Auf etwa einen Kilometer gerundet, genauer muss es kein Dienst wissen
		val ort = String.format(Locale.ROOT, "%.2f", lat) to String.format(Locale.ROOT, "%.2f", lng)
		val antwort = netz.senden("GET", vorhersageAdresse(ort), KOPF, null).takeIf { it.ok }
		antwort?.let { Windquelle.merken(jetzt, Windquelle.lesen(it.text)) }
		val vorhersage = antwort?.let { Wetter.vorhersage(it.text, jetzt) }
		if (!(warnen || berichten || streifen)) {
			naechsteAbfrage = jetzt + if (antwort == null) FEHLER_MS else ABSTAND_MS
			return null
		}
		val radar = netz.senden("GET", radarAdresse(ort, jetzt), KOPF, null).takeIf { it.ok }?.let { Wetter.radar(it.text) }
		val punkte = radar ?: vorhersage?.second
		if (punkte == null) {
			naechsteAbfrage = jetzt + FEHLER_MS
			return null
		}
		neueDaten(punkte)
		val regen = Wetter.regen(punkte, jetzt)
		naechsteAbfrage = jetzt + if (regen == null) ABSTAND_MS else ABSTAND_MS / 2
		val warnung = regen.takeIf { neuerRegen(it, jetzt) }?.let(Wetter::warnung)
		if (berichten && vorhersage != null && jetzt >= naechsterBericht) {
			naechsterBericht = jetzt + BERICHT_MS
			// Der Bericht nennt den Regen mit, zwei Hinweise auf einmal wären zu viel
			return Wetter.bericht(vorhersage.first, regen)
		}
		return warnung.takeIf { warnen }
	}

	private fun neuerRegen(regen: Regenlage?, jetzt: Long): Boolean {
		if (regen == null) {
			// Erst nach zwei trockenen Abfragen gilt ein Schauer als vorbei
			if (++trocken >= 2) stufe = 0
			return false
		}
		trocken = 0
		val neu = if (regen.beginn <= NAH_MIN) 2 else 1
		if (neu <= stufe) return false
		val melden = regen.beginn > 0 && (stufe == 0 || jetzt - angekuendigt >= ABSTAND_MS)
		stufe = neu
		if (melden) angekuendigt = jetzt
		return melden
	}

	companion object {
		private const val ABSTAND_MS = 10 * 60_000L
		private const val BERICHT_MS = 30 * 60_000L
		private const val FEHLER_MS = 3 * 60_000L
		private const val NAH_MIN = 10
		private val KOPF = mapOf("Accept-Encoding" to "gzip")

		private fun vorhersageAdresse(ort: Pair<String, String>): String {
			return "https://api.open-meteo.com/v1/forecast?latitude=${ort.first}&longitude=${ort.second}" +
				"&minutely_15=temperature_2m,precipitation,weather_code,wind_speed_10m,wind_gusts_10m,wind_direction_10m,is_day&forecast_minutely_15=9&timeformat=unixtime&timezone=UTC"
		}

		private fun radarAdresse(ort: Pair<String, String>, jetzt: Long): String {
			val format = Wetter.zeitformat()
			val von = format.format(Date(jetzt - 5 * 60_000))
			val bis = format.format(Date(jetzt + 100 * 60_000))
			return "https://api.brightsky.dev/radar?lat=${ort.first}&lon=${ort.second}&distance=2000&format=plain&date=${von}Z&last_date=${bis}Z"
		}
	}
}

// Hält die letzte Regenabfrage für den Streifen auf der Hauptseite bereit
object Regenstreifen {
	private const val GUELTIG_MS = 30 * 60_000L

	@Volatile
	private var daten: Pair<Long, List<Regenpunkt>>? = null

	fun merken(jetzt: Long, punkte: List<Regenpunkt>) {
		daten = jetzt to punkte
	}

	fun loeschen() {
		daten = null
	}

	// Minuten bis zum nächsten Regen, solange die Vorhersage gilt
	fun beginn(jetzt: Long): Int? = daten?.takeIf { jetzt - it.first < GUELTIG_MS }?.let { Wetter.regen(it.second, jetzt)?.beginn }

	// Ohne Empfang gilt die letzte Vorhersage noch eine halbe Stunde
	fun stufen(jetzt: Long): List<Int>? = daten?.takeIf { jetzt - it.first < GUELTIG_MS }?.let { Wetter.streifen(it.second, jetzt) }
}

// Läuft während der Fahrt im Hintergrund und blendet die Hinweise auf jeder Seite ein
class Wetterwaechter(private val context: Context, private val karoo: KarooSystemService) {
	private val dienst = Wetterdienst(KarooNetz(karoo)).apply { neueDaten = { Regenstreifen.merken(System.currentTimeMillis(), it) } }
	private var arbeiter: ScheduledExecutorService? = null
	private var ortung: String? = null

	@Volatile
	private var ort: Pair<Double, Double>? = null

	@Synchronized
	fun fahrt(zustand: RideState) {
		if (zustand is RideState.Idle) {
			beenden()
		} else if (arbeiter == null) {
			dienst.start(System.currentTimeMillis())
			ort = null
			ortung = karoo.addConsumer { stelle: OnLocationChanged -> ort = stelle.lat to stelle.lng }
			arbeiter = Executors.newSingleThreadScheduledExecutor().also { it.scheduleWithFixedDelay({ takt() }, 20, 20, TimeUnit.SECONDS) }
		}
	}

	@Synchronized
	fun beenden() {
		arbeiter?.shutdownNow()
		arbeiter = null
		ortung?.let { karoo.removeConsumer(it) }
		ortung = null
		Regenstreifen.loeschen()
	}

	private fun takt() {
		try {
			val (lat, lng) = ort ?: return
			val meldung = dienst.pruefen(System.currentTimeMillis(), lat, lng, Einstellungen.regenwarnung(context), Einstellungen.wetterbericht(context), Einstellungen.darstellung(context) != Darstellung.KLASSISCH) ?: return
			val farbe = if (meldung.gefahr) R.color.warnung else if (meldung.regen) R.color.hinweis_trinken else R.color.hinweis_wetter
			val dauer = Einstellungen.wetterdauer(context).takeIf { it > 0 }?.times(1_000L)
			Hinweisfenster.melden(InRideAlert("wetter", meldung.symbol, meldung.titel, meldung.text, dauer, farbe, if (meldung.gefahr) R.color.warnung_schrift else R.color.hinweis_schrift))
			karoo.dispatch(if (meldung.regen || meldung.gefahr) WARNTON else TON)
		} catch (e: Exception) {
			Timber.w("Wetter: ${e.message}")
		}
	}

	private companion object {
		val TON = PlayBeepPattern(listOf(PlayBeepPattern.Tone(1600, 120)))
		val WARNTON = PlayBeepPattern(listOf(PlayBeepPattern.Tone(1600, 150), PlayBeepPattern.Tone(null, 80), PlayBeepPattern.Tone(1200, 250)))
	}
}
