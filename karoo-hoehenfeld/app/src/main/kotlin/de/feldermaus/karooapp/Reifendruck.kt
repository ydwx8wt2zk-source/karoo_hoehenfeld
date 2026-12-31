/*
 * Datei: Reifendruck.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Reifen(val titel: String, val typ: String) {
	VORN("Vorn", DataType.Type.TIRE_PRESSURE_FRONT),
	HINTEN("Hinten", DataType.Type.TIRE_PRESSURE_REAR),
}

enum class Drucklage {
	KEIN_SIGNAL,
	OHNE_ZIEL,
	GUT,
	DANEBEN,
	KRITISCH,
}

// Druckverlust in Zehntel bar über so viele Minuten
data class Verlust(val zehntel: Int, val minuten: Int) {
	val text: String
		get() = "−${zehntel / 10}.${zehntel % 10} in $minuten Min."
}

// Alle Drücke in bar, text steht unter dem Rad
data class Reifenstand(val druck: Double?, val ziel: Double?, val toleranz: Double, val lage: Drucklage, val text: String, val verlust: Verlust? = null)

// Druckverlauf eines Reifens
class Druckverlauf {
	private val werte = ArrayDeque<Pair<Long, Double>>()

	@Synchronized
	fun melden(bar: Double, jetzt: Long) {
		// Ein Wert alle zehn Sekunden genügt
		if (werte.isNotEmpty() && jetzt - werte.last().first < ABSTAND_MS) return
		werte += jetzt to bar
		while (jetzt - werte.first().first > DAUER_MS) werte.removeFirst()
	}

	@Synchronized
	fun loeschen() = werte.clear()

	// Abfall seit dem höchsten Wert der letzten Minuten
	@Synchronized
	fun abfall(jetzt: Long, minuten: Int): Pair<Double, Long>? {
		val fenster = werte.filter { jetzt - it.first <= minuten * 60_000L }
		val hoechster = fenster.maxByOrNull { it.second } ?: return null
		// Mittel der letzten Werte, ein einzelner Ausreißer zählt nicht
		val jetztWert = fenster.takeLast(3).map { it.second }.average()
		return hoechster.second - jetztWert to jetzt - hoechster.first
	}

	private companion object {
		const val ABSTAND_MS = 10_000L
		const val DAUER_MS = 25 * 60_000L
	}
}

class Reifenpruefer {
	private class Rad {
		var druck: Double? = null
		var zeit = 0L
		var ziel: Double? = null
		var toleranz: Double? = null
		val verlauf = Druckverlauf()
		var gewarnt = 0L
	}

	private val raeder = Reifen.entries.associateWith { Rad() }
	private var fahrtSeit = 0L

	// Der Karoo meldet Millibar, unsinnige Werte fallen heraus
	@Synchronized
	fun melden(reifen: Reifen, druck: Double?, ziel: Double?, toleranz: Double?, jetzt: Long) {
		val bar = druck?.div(1_000)?.takeIf { it in 0.0..15.0 } ?: return
		val rad = raeder.getValue(reifen)
		rad.druck = bar
		rad.zeit = jetzt
		rad.ziel = ziel?.div(1_000)?.takeIf { it in 0.5..12.0 }
		rad.toleranz = toleranz?.div(1_000)?.takeIf { it in 0.05..2.0 }
		rad.verlauf.melden(bar, jetzt)
	}

	@Synchronized
	fun fahrtBeginnt(jetzt: Long) {
		fahrtSeit = jetzt
		raeder.values.forEach {
			it.verlauf.loeschen()
			it.gewarnt = 0
		}
	}

	// Letzter bekannter Druck als Startwert für die Einstellungen
	@Synchronized
	fun letzter(reifen: Reifen): Double? = raeder.getValue(reifen).let { it.ziel ?: it.druck }

	// In der Kälte sinken beide Reifen gleichmäßig. Als Verlust zählt nur, was der andere nicht auch hat.
	@Synchronized
	fun verlust(reifen: Reifen, jetzt: Long): Verlust? {
		val rad = raeder.getValue(reifen)
		val anderes = raeder.getValue(Reifen.entries.first { it != reifen })
		val schnell = rad.verlauf.abfall(jetzt, SCHNELL_MIN)
		if (schnell != null && schnell.first >= SCHNELL_BAR) return verlust(schnell)
		val langsam = rad.verlauf.abfall(jetzt, LANGSAM_MIN) ?: return null
		val vergleich = if (frisch(anderes, jetzt)) anderes.verlauf.abfall(jetzt, LANGSAM_MIN)?.first?.coerceAtLeast(0.0) else null
		// Ohne zweiten Sensor erst warten, bis der Reifen draußen abgekühlt ist
		if (vergleich == null && jetzt - fahrtSeit < ABKUEHLEN_MS) return null
		return if (langsam.first - (vergleich ?: 0.0) >= LANGSAM_BAR) verlust(langsam) else null
	}

	private fun verlust(abfall: Pair<Double, Long>) = Verlust((abfall.first * 10).roundToInt(), (abfall.second / 60_000.0).roundToInt().coerceAtLeast(1))

	private fun frisch(rad: Rad, jetzt: Long) = rad.druck != null && jetzt - rad.zeit < STILLE_MS

	// eigenesZiel stammt aus der App, sonst gilt die Einstellung am Sensor
	@Synchronized
	fun stand(reifen: Reifen, eigenesZiel: Double?, eigeneToleranz: Double, jetzt: Long): Reifenstand {
		val rad = raeder.getValue(reifen)
		val ziel = eigenesZiel ?: rad.ziel
		val toleranz = if (eigenesZiel == null && rad.ziel != null) rad.toleranz ?: eigeneToleranz else eigeneToleranz
		val druck = rad.druck?.takeIf { frisch(rad, jetzt) } ?: return Reifenstand(null, ziel, toleranz, Drucklage.KEIN_SIGNAL, "${reifen.titel} kein Signal")
		// Auf ein Zehntel gerundet vergleichen, damit Anzeige und Farbe zusammenpassen
		val gerundet = (druck * 10).roundToInt() / 10.0
		verlust(reifen, jetzt)?.let { return Reifenstand(gerundet, ziel, toleranz, Drucklage.KRITISCH, it.text, it) }
		if (ziel == null) return Reifenstand(gerundet, null, toleranz, Drucklage.OHNE_ZIEL, reifen.titel)
		val unterschied = gerundet - ziel
		val lage = if (abs(unterschied) <= toleranz + 0.001) Drucklage.GUT else if (unterschied < -2 * toleranz - 0.001) Drucklage.KRITISCH else Drucklage.DANEBEN
		val wort = if (lage == Drucklage.GUT) "stabil" else if (lage == Drucklage.KRITISCH) "zu niedrig" else if (unterschied < 0) "niedrig" else "hoch"
		return Reifenstand(gerundet, ziel, toleranz, lage, "${reifen.titel} $wort")
	}

	// Meldet einen Verlust je Reifen höchstens alle 15 Minuten
	@Synchronized
	fun warnung(jetzt: Long): Pair<Reifen, Verlust>? {
		for ((reifen, rad) in raeder) {
			if (!frisch(rad, jetzt) || (rad.gewarnt > 0 && jetzt - rad.gewarnt < WIEDER_MS)) continue
			val verlust = verlust(reifen, jetzt) ?: continue
			rad.gewarnt = jetzt
			return reifen to verlust
		}
		return null
	}

	private companion object {
		const val SCHNELL_MIN = 3
		const val SCHNELL_BAR = 0.25
		const val LANGSAM_MIN = 20
		const val LANGSAM_BAR = 0.3
		const val ABKUEHLEN_MS = 45 * 60_000L
		const val WIEDER_MS = 15 * 60_000L

		// Die Sensoren senden selten und schlafen im Stand ein
		const val STILLE_MS = 5 * 60_000L
	}
}

// Hört im Hintergrund mit, damit der Hinweis auf jeder Seite kommt
object Reifendruck {
	private var karoo: KarooSystemService? = null
	private var context: Context? = null
	private var consumer: List<String> = emptyList()
	private var arbeiter: ScheduledExecutorService? = null
	private val pruefer = Reifenpruefer()
	private var vorher: RideState? = null

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		consumer = Reifen.entries.map { reifen ->
			karooSystem.addConsumer(OnStreamState.StartStreaming(reifen.typ)) { event: OnStreamState ->
				val punkt = (event.state as? StreamState.Streaming)?.dataPoint ?: return@addConsumer
				pruefer.melden(reifen, punkt.values[DataType.Field.TIRE_PRESSURE] ?: punkt.singleValue, punkt.values[DataType.Field.TIRE_PRESSURE_TARGET], punkt.values[DataType.Field.TIRE_PRESSURE_RANGE], System.currentTimeMillis())
			}
		}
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
		if (zustand is RideState.Idle) {
			arbeiter?.shutdownNow()
			arbeiter = null
		} else if (arbeiter == null) {
			if (vorher is RideState.Idle) pruefer.fahrtBeginnt(System.currentTimeMillis())
			arbeiter = Executors.newSingleThreadScheduledExecutor().also { it.scheduleWithFixedDelay({ takt() }, 10, 10, TimeUnit.SECONDS) }
		}
		vorher = zustand
	}

	private fun takt() {
		try {
			val (reifen, verlust) = pruefer.warnung(System.currentTimeMillis()) ?: return
			if (context?.let(Einstellungen::reifenwarnung) != true) return
			Hinweisfenster.melden(InRideAlert("reifen", R.drawable.ic_alert_triangle, "Reifen ${reifen.titel.lowercase()}", "Verliert Luft\n${verlust.text}", 15_000, R.color.hinweis_rot, R.color.hinweis_schrift))
			karoo?.dispatch(TON)
		} catch (e: Exception) {
			Timber.w("Reifendruck: ${e.message}")
		}
	}

	fun stand(context: Context, jetzt: Long): Map<Reifen, Reifenstand> = Reifen.entries.associateWith { reifen ->
		pruefer.stand(reifen, Einstellungen.reifenZiel(context, reifen)?.div(10.0), Einstellungen.reifenToleranz(context) / 10.0, jetzt)
	}

	// Zehntel bar, mit denen die Einstellung beginnt
	fun startwert(reifen: Reifen): Int = pruefer.letzter(reifen)?.let { (it * 10).roundToInt() } ?: 45

	private val TON = PlayBeepPattern(
		listOf(
			PlayBeepPattern.Tone(2200, 250),
			PlayBeepPattern.Tone(null, 100),
			PlayBeepPattern.Tone(1600, 250),
			PlayBeepPattern.Tone(null, 100),
			PlayBeepPattern.Tone(1100, 400),
		),
	)
}
