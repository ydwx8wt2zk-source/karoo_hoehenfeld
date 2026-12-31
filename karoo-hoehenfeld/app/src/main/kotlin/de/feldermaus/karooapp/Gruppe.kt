/*
 * Datei: Gruppe.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.RideState
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

// Nachrichten zwischen Mitfahrern, läuft nur während einer Fahrt und mit eingetragener Gruppe
object Gruppe {
	private const val ABSTAND_S = 15L
	private const val TREFFPUNKT_MS = 60 * 60_000L

	private var context: Context? = null
	private var karoo: KarooSystemService? = null
	private var arbeiter: ScheduledExecutorService? = null
	private var ortung: String? = null

	@Volatile
	private var dienst: Gruppendienst? = null

	@Volatile
	private var unterwegs = false

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		dienst = Gruppendienst(context.applicationContext, KarooNetz(karooSystem))
		arbeiter = Executors.newSingleThreadScheduledExecutor().also {
			it.scheduleWithFixedDelay({ if (bereit()) ausfuehren { dienst -> dienst.abgleichen(System.currentTimeMillis()) } }, ABSTAND_S, ABSTAND_S, TimeUnit.SECONDS)
		}
	}

	@Synchronized
	fun beenden() {
		arbeiter?.shutdownNow()
		arbeiter = null
		ortung?.let { karoo?.removeConsumer(it) }
		ortung = null
		dienst = null
		karoo = null
	}

	@Synchronized
	fun fahrt(zustand: RideState) {
		unterwegs = zustand !is RideState.Idle
		if (unterwegs && ortung == null) {
			ortung = karoo?.addConsumer { ort: OnLocationChanged -> dienst?.eigenerOrt = Ort(ort.lat, ort.lng, ort.orientation) }
		} else if (!unterwegs) {
			ortung?.let { karoo?.removeConsumer(it) }
			ortung = null
		}
	}

	fun treffpunkt(jetzt: Long): Treffpunkt? = dienst?.treffpunkt?.takeIf { jetzt - it.zeit < TREFFPUNKT_MS }

	@Synchronized
	fun senden(nachricht: Nachricht) {
		arbeiter?.execute { ausfuehren { it.senden(nachricht, System.currentTimeMillis()) } }
	}

	private fun bereit(): Boolean = unterwegs && context?.let { Gruppeneinstellung.eingerichtet(it) } == true

	private fun ausfuehren(aufgabe: (Gruppendienst) -> List<Gruppenmeldung>) {
		try {
			val meldungen = aufgabe(dienst ?: return)
			meldungen.forEach { Hinweisfenster.melden(hinweis(it)) }
			val ton = when {
				meldungen.any { it.nachricht == Nachricht.STURZ } -> ALARM
				meldungen.any { it.nachricht != null } -> TON
				else -> null
			}
			if (ton != null) karoo?.dispatch(ton)
		} catch (e: Exception) {
			Timber.w("Gruppe: ${e.message}")
		}
	}

	private fun hinweis(meldung: Gruppenmeldung): InRideAlert {
		val farbe = when {
			meldung.nachricht == Nachricht.STURZ -> R.color.hinweis_rot
			meldung.gut || meldung.nachricht == Nachricht.GUT -> R.color.hinweis_essen
			meldung.nachricht != null -> R.color.hinweis_trinken
			else -> R.color.warnung
		}
		val dauer = when (meldung.nachricht) {
			// Ein Sturz bleibt stehen, bis er weggetippt wird
			Nachricht.STURZ -> null
			null -> 5_000L
			else -> 15_000L
		}
		return InRideAlert(meldung.kennung, meldung.symbol, meldung.titel, meldung.text, dauer, farbe, if (farbe == R.color.warnung) R.color.warnung_schrift else R.color.hinweis_schrift)
	}

	private val TON = PlayBeepPattern(listOf(PlayBeepPattern.Tone(1800, 150), PlayBeepPattern.Tone(null, 80), PlayBeepPattern.Tone(1800, 150), PlayBeepPattern.Tone(null, 80), PlayBeepPattern.Tone(2300, 250)))
	private val ALARM = PlayBeepPattern((1..6).flatMap { listOf(PlayBeepPattern.Tone(2700, 300), PlayBeepPattern.Tone(1700, 300)) })
}
