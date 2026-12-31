/*
 * Datei: Kraftreserve.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.UserProfile
import kotlin.math.roundToInt

// W′-Balance nach Skiba: Über der FTP leert sich die Reserve, darunter füllt sie sich langsam wieder
class Reserverechner {
	var joule = 0.0
		private set
	private var voll = 0.0
	private var zuletzt: Long? = null

	@Synchronized
	fun melden(watt: Double, ftp: Int, kapazitaet: Double, jetzt: Long) {
		if (voll <= 0) joule = kapazitaet else if (kapazitaet != voll) joule *= kapazitaet / voll
		voll = kapazitaet
		val dauer = zuletzt?.let { (jetzt - it).coerceIn(0, 3_000) / 1000.0 } ?: 0.0
		zuletzt = jetzt
		joule = if (watt > ftp) joule - (watt - ftp) * dauer else joule + (ftp - watt) * dauer * (voll - joule) / voll
		joule = joule.coerceIn(0.0, voll)
	}

	val anteil: Double?
		get() = if (voll > 0) joule / voll else null

	@Synchronized
	fun loeschen() {
		joule = 0.0
		voll = 0.0
		zuletzt = null
	}
}

object Kraftreserve {
	private val rechner = Reserverechner()
	private var context: Context? = null
	private var karoo: KarooSystemService? = null
	private var abos: List<String> = emptyList()
	private var gewarnt = false

	@Volatile
	private var profilFtp = 0

	@Volatile
	private var faehrt = false

	@Volatile
	private var gemessen = 0L

	@Volatile
	private var watt = 0.0

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		abos = listOf(
			karooSystem.addConsumer { profil: UserProfile -> profilFtp = profil.ftp },
			karooSystem.wert(DataType.Type.POWER, DataType.Field.POWER) { messen(it) },
		)
	}

	@Synchronized
	fun beenden() {
		abos.forEach { karoo?.removeConsumer(it) }
		abos = emptyList()
		karoo = null
	}

	// Jede Fahrt beginnt mit voller Reserve
	fun fahrt(zustand: RideState) {
		val neu = zustand !is RideState.Idle
		if (neu && !faehrt) {
			rechner.loeschen()
			gewarnt = false
		}
		faehrt = neu
	}

	// Leer ohne Leistung, ohne FTP oder ohne Fahrt
	fun anteil(jetzt: Long = System.currentTimeMillis()): Double? = rechner.anteil?.takeIf { faehrt && jetzt - gemessen < STILLE_MS }

	private fun ftp(app: Context): Int = Einstellungen.ftp(app) ?: profilFtp

	private fun messen(wert: Double?) {
		val app = context ?: return
		if (!faehrt || wert == null) return
		val ftp = ftp(app).takeIf { it > 0 } ?: return
		val jetzt = System.currentTimeMillis()
		watt = wert
		gemessen = jetzt
		rechner.melden(wert, ftp, Einstellungen.wPrime(app) * 1000.0, jetzt)
		val anteil = rechner.anteil ?: return
		if (anteil > WIEDER) gewarnt = false
		if (anteil >= WARNEN || gewarnt || !Einstellungen.bergwarnung(app)) return
		gewarnt = true
		Hinweisfenster.melden(hinweis(anteil, rechner.joule, wert - ftp))
	}

	fun hinweis(anteil: Double, joule: Double, ueber: Double): InRideAlert {
		val text = if (ueber > 20) {
			val minuten = (joule / ueber / 60).roundToInt()
			if (minuten < 1) "So geht es keine Minute mehr" else "Noch etwa $minuten Minute${if (minuten == 1) "" else "n"} so"
		} else {
			"Weg vom Gas, dann füllt sie sich"
		}
		return InRideAlert("reserve", R.drawable.ic_battery_charging, "Reserve ${(anteil * 100).roundToInt()} %", text, 8_000, R.color.hinweis_rot, R.color.hinweis_schrift)
	}

	private const val WARNEN = 0.25
	private const val WIEDER = 0.6
	private const val STILLE_MS = 10_000L
}
