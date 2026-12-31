/*
 * Datei: Fahrtverlauf.kt
 * Version: 1.5.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.content.Intent
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.UserProfile
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

// Höhen von links nach rechts, stelle ist die eigene Position von 0 bis 1
// abstand: Meter zwischen zwei Punkten, wenn bekannt
data class Hoehenbild(val hoehen: List<Int>, val stelle: Float, val abstand: Double? = null)

// Zählt die Zeit in den Leistungszonen und merkt sich die gefahrenen Höhen, auch wenn die Seite gerade nicht zu sehen ist
object Fahrtverlauf {
	private const val ZEITEN = "zeiten"
	private const val FTPWERTE = "ftp"
	private const val TOURWERTE = "tour"
	private var karoo: KarooSystemService? = null
	private var context: Context? = null
	private var consumer: List<String> = emptyList()
	private var arbeiter: ScheduledExecutorService? = null
	private val zeiten = Zonenzeit()
	private val hoehen = ArrayDeque<Int>()
	private var letzteStrecke: Double? = null
	private val tempo = Tempoverlauf()
	private val ftprechner = Ftprechner()
	private val tourrechner = Tourrechner()

	@Volatile
	private var puls: Double? = null

	@Volatile
	private var profil: UserProfile? = null

	@Volatile
	private var watt: Double? = null

	@Volatile
	private var geschwindigkeit: Double? = null

	@Volatile
	private var hoehe: Double? = null

	@Volatile
	private var zonen: List<Int> = emptyList()

	@Volatile
	private var faehrt = false

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		zeiten.lesen(speicher(context).getString(ZEITEN, null))
		ftprechner.lesen(speicher(context).getString(FTPWERTE, null))
		tourrechner.lesen(speicher(context).getString(TOURWERTE, null))
		consumer = listOf(
			karooSystem.wert(DataType.Type.SMOOTHED_3S_AVERAGE_POWER, DataType.Field.SMOOTHED_3S_AVERAGE_POWER) { watt = it },
			karooSystem.wert(DataType.Type.SMOOTHED_3S_AVERAGE_SPEED, DataType.Field.SMOOTHED_3S_AVERAGE_SPEED) { geschwindigkeit = it },
			karooSystem.wert(DataType.Type.PRESSURE_ELEVATION_CORRECTION, DataType.Field.PRESSURE_ELEVATION) { hoehe = it },
			karooSystem.wert(DataType.Type.DISTANCE, DataType.Field.DISTANCE, ::strecke),
			karooSystem.wert(DataType.Type.ELAPSED_TIME, DataType.Field.ELAPSED_TIME) { zeit -> if (faehrt) zeit?.let(tourrechner::zeit) },
			karooSystem.wert(DataType.Type.ELEVATION_GAIN, DataType.Field.ELEVATION_GAIN) { hm -> if (faehrt) hm?.let(tourrechner::hoehenmeter) },
			karooSystem.wert(DataType.Type.HEART_RATE, DataType.Field.HEART_RATE) { puls = it },
			karooSystem.addConsumer { neu: UserProfile ->
				profil = neu
				zonen = neu.powerZones.map { it.max }
			},
		)
		arbeiter = Executors.newSingleThreadScheduledExecutor().also { it.scheduleAtFixedRate({ takt() }, 1, 1, TimeUnit.SECONDS) }
	}

	@Synchronized
	fun beenden() {
		arbeiter?.shutdownNow()
		arbeiter = null
		consumer.forEach { karoo?.removeConsumer(it) }
		consumer = emptyList()
		karoo = null
	}

	@Synchronized
	fun fahrt(zustand: RideState) {
		faehrt = zustand is RideState.Recording
		if (zustand is RideState.Idle) {
			auswerten()
			zeiten.loeschen()
			hoehen.clear()
			tempo.loeschen()
			letzteStrecke = null
		}
		if (!faehrt) sichern()
	}

	fun radar(zaehlung: Radarzaehlung) = tourrechner.radar(zaehlung)

	fun zonenzeit(): List<Int> = zeiten.minuten()

	fun tempo(): List<Verlaufspunkt> = tempo.punkte()

	// Letzte zehn Kilometer, die eigene Stelle ist der rechte Rand
	@Synchronized
	fun hoehenbild(): Hoehenbild? = hoehen.toList().takeIf { it.size >= 4 }?.let { Hoehenbild(it, 1f, ABSTAND) }

	private fun takt() {
		if (!faehrt) return
		geschwindigkeit?.let { tempo.zaehlen(it * 3.6, hoehe) }
		ftprechner.zaehlen(watt, puls)
		tourrechner.zaehlen(watt)
		if (zeiten.zaehlen(watt, context?.let { Trainingszonen.watt(it, zonen) } ?: zonen) % 30 == 0) sichern()
	}

	@Synchronized
	private fun strecke(meter: Double?) {
		if (meter == null || !faehrt) return
		tourrechner.strecke(meter, hoehe)
		val hier = hoehe?.toInt() ?: return
		val letzte = letzteStrecke
		if (letzte != null && abs(meter - letzte) < ABSTAND) return
		letzteStrecke = meter
		hoehen += hier
		while (hoehen.size > PUNKTE) hoehen.removeFirst()
	}

	// Nach der Fahrt gibt es nur ein Fenster, auch wenn zusätzlich eine FTP-Schätzung wartet
	private fun auswerten() {
		val app = context ?: return
		val ftp = ftpAuswerten(app)
		val tour = tourrechner.auswerten(zeiten.sekunden())
		tourrechner.loeschen()
		tour?.let { Tourspeicher.merken(app, it) }
		if (tour == null && ftp == null) return
		val titel = if (tour == null) "FTP etwa ${ftp?.ftp} W" else "Tour fertig"
		val text = listOfNotNull(tour?.let { "${Format.kilometer(it.meter.toDouble())} km" }, ftp?.takeIf { tour != null }?.let { "FTP etwa ${it.ftp} W" }).joinToString(" · ")
		val ziel = if (tour == null) Menuseite.ZONEN else Menuseite.TOUR
		Hinweisfenster.melden(InRideAlert("tour", if (tour == null) R.drawable.ic_bolt else R.drawable.ic_flag, titel, text, 30_000, R.color.hinweis_trinken, R.color.hinweis_schrift), "Antippen zum Ansehen") {
			app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(Menuseite.SCHLUESSEL, ziel.ordinal))
			null
		}
	}

	// Die Schätzung wartet im Menü, bis sie übernommen oder verworfen ist
	private fun ftpAuswerten(app: Context): Ftpschaetzung? {
		val schaetzung = ftprechner.auswerten(Einstellungen.maxPuls(app) ?: profil?.maxHr ?: 0)
		ftprechner.loeschen()
		return schaetzung?.let { Ftpspeicher.merken(app, it, System.currentTimeMillis()) }
	}

	private fun sichern() {
		context?.let { speicher(it).edit().putString(ZEITEN, zeiten.text()).putString(FTPWERTE, ftprechner.text()).putString(TOURWERTE, tourrechner.text()).apply() }
	}

	private fun speicher(context: Context) = context.getSharedPreferences("verlauf", Context.MODE_PRIVATE)

	private const val ABSTAND = 250.0
	private const val PUNKTE = 40
}

data class Verlaufspunkt(val kmh: Int, val hoehe: Int?)

// Tempo und Höhe der letzten zehn Minuten, ein Punkt ist das mittlere Tempo aus 15 Sekunden. Pausen zählen nicht mit.
class Tempoverlauf {
	private val punkte = ArrayDeque<Verlaufspunkt>()
	private var summe = 0.0
	private var anzahl = 0

	// Einmal pro Sekunde aufrufen
	@Synchronized
	fun zaehlen(kmh: Double, hoehe: Double?) {
		if (!kmh.isFinite()) return
		summe += kmh
		if (++anzahl < SEKUNDEN) return
		punkte += Verlaufspunkt((summe / anzahl).roundToInt(), hoehe?.takeIf { it.isFinite() }?.roundToInt())
		while (punkte.size > PUNKTE) punkte.removeFirst()
		summe = 0.0
		anzahl = 0
	}

	@Synchronized
	fun punkte(): List<Verlaufspunkt> = punkte.toList()

	@Synchronized
	fun loeschen() {
		punkte.clear()
		summe = 0.0
		anzahl = 0
	}

	companion object {
		const val PUNKTE = 40
		private const val SEKUNDEN = 15
	}
}

class Zonenzeit {
	private val sekunden = IntArray(7)
	private var gezaehlt = 0

	// Rollen ohne Treten zählt nicht mit
	@Synchronized
	fun zaehlen(watt: Double?, zonen: List<Int>): Int {
		val zone = Zonen.lage(watt, zonen, 0.0)?.zone ?: return -1
		if (watt == null || watt < 1) return -1
		sekunden[zone.coerceAtMost(sekunden.lastIndex)]++
		return ++gezaehlt
	}

	@Synchronized
	fun minuten(): List<Int> = sekunden.map { (it + 30) / 60 }.let { liste -> liste.take(liste.indexOfLast { it > 0 } + 1) }

	@Synchronized
	fun sekunden(): List<Int> = sekunden.toList()

	@Synchronized
	fun loeschen() = sekunden.fill(0)

	@Synchronized
	fun text(): String = sekunden.joinToString(",")

	@Synchronized
	fun lesen(text: String?) {
		val werte = text?.split(',')?.mapNotNull { it.toIntOrNull() } ?: return
		if (werte.size == sekunden.size) werte.forEachIndexed { index, wert -> sekunden[index] = wert }
	}
}

// Zone ab 0 und die Stelle darin von 0 bis 1
data class Zonenlage(val zone: Int, val stelle: Float)

object Zonen {
	// unten ist der Wert, bei dem die Anzeige der ersten Zone beginnt
	fun lage(wert: Double?, obergrenzen: List<Int>, unten: Double): Zonenlage? {
		if (wert == null || !wert.isFinite() || obergrenzen.isEmpty()) return null
		val zone = obergrenzen.indexOfFirst { wert <= it }.let { if (it < 0) obergrenzen.lastIndex else it }
		val von = if (zone == 0) unten else obergrenzen[zone - 1].toDouble()
		// Die höchste Zone ist nach oben offen
		val bis = if (zone == obergrenzen.lastIndex && zone > 0) von * 1.25 else obergrenzen[zone].toDouble()
		return Zonenlage(zone, if (bis <= von) 0f else ((wert - von) / (bis - von)).toFloat().coerceIn(0f, 1f))
	}
}
