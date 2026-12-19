/*
 * Datei: Verbindungen.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 13:19
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState

// Überwacht im Hintergrund, ob die Sensoren der laufenden Fahrt noch senden
object Verbindungen {
	private val TYPEN = mapOf(
		Bereich.SCHALTUNG to DataType.Type.SHIFTING_REAR_GEAR,
		Bereich.LEISTUNG to DataType.Type.POWER,
		Bereich.PULS to DataType.Type.HEART_RATE,
		Bereich.RADAR_LICHT to DataType.Type.RADAR,
	)
	private var karoo: KarooSystemService? = null
	private var consumer: List<String> = emptyList()
	private val waechter = Verbindungswaechter()

	@Synchronized
	fun starten(karooSystem: KarooSystemService) {
		beenden()
		karoo = karooSystem
		consumer = TYPEN.map { (bereich, typ) ->
			karooSystem.addConsumer(OnStreamState.StartStreaming(typ)) { event: OnStreamState ->
				when (event.state) {
					is StreamState.Streaming -> waechter.melden(bereich, true, System.currentTimeMillis())
					is StreamState.Searching, is StreamState.NotAvailable -> waechter.melden(bereich, false, System.currentTimeMillis())
					// Das Radar muss wirklich senden, sonst gilt es als aus
					else -> if (bereich == Bereich.RADAR_LICHT) waechter.melden(bereich, false, System.currentTimeMillis())
				}
			}
		}
	}

	@Synchronized
	fun beenden() {
		consumer.forEach { karoo?.removeConsumer(it) }
		consumer = emptyList()
		karoo = null
	}

	fun fahrt(zustand: RideState) = waechter.fahrt(laeuft = zustand is RideState.Recording, ende = zustand is RideState.Idle, jetzt = System.currentTimeMillis())

	fun getrennt(jetzt: Long): Set<Bereich> = waechter.getrennt(jetzt)

	fun verbunden(bereich: Bereich): Boolean = waechter.verbunden(bereich)

	// Namen der Geräte, deren Abriss noch nicht gemeldet wurde
	fun neuGetrennt(jetzt: Long): String? = waechter.neuGetrennt(jetzt).map(::name).takeIf { it.isNotEmpty() }?.joinToString(", ")

	fun name(bereich: Bereich): String = when (bereich) {
		Bereich.LEISTUNG -> "Powermeter"
		Bereich.PULS -> "Pulsgurt"
		Bereich.RADAR_LICHT -> "Radar"
		else -> bereich.titel
	}
}

class Verbindungswaechter {
	// Wert ist null, solange Daten ankommen, sonst der Zeitpunkt des Abrisses
	private val wegSeit = mutableMapOf<Bereich, Long?>()
	private val gemeldet = mutableSetOf<Bereich>()
	private var laeuft = false
	private var laeuftSeit = 0L

	// Nur Geräte, die schon einmal gesendet haben, können getrennt sein
	@Synchronized
	fun melden(bereich: Bereich, verbunden: Boolean, jetzt: Long) {
		if (verbunden) {
			wegSeit[bereich] = null
			gemeldet -= bereich
		} else if (bereich in wegSeit && wegSeit[bereich] == null) {
			wegSeit[bereich] = jetzt
		}
	}

	@Synchronized
	fun fahrt(laeuft: Boolean, ende: Boolean, jetzt: Long) {
		if (laeuft && !this.laeuft) laeuftSeit = jetzt
		this.laeuft = laeuft
		if (ende) {
			// Für die nächste Fahrt zählt nur, was jetzt noch verbunden ist
			wegSeit.entries.removeAll { it.value != null }
			gemeldet.clear()
		}
	}

	@Synchronized
	fun getrennt(jetzt: Long): Set<Bereich> = wegSeit.filter { (bereich, seit) ->
		if (seit == null) return@filter false
		// Powermeter und Schaltung schlafen im Stand ein, das ist kein Abriss
		val schlaeft = bereich == Bereich.LEISTUNG || bereich == Bereich.SCHALTUNG
		if (schlaeft && !laeuft) return@filter false
		val beginn = if (schlaeft) maxOf(seit, laeuftSeit) else seit
		jetzt - beginn >= if (bereich == Bereich.RADAR_LICHT) RADAR_MS else GEDULD_MS
	}.keys

	@Synchronized
	fun verbunden(bereich: Bereich): Boolean = bereich in wegSeit && wegSeit[bereich] == null

	@Synchronized
	fun neuGetrennt(jetzt: Long): List<Bereich> {
		val neu = getrennt(jetzt) - gemeldet
		gemeldet += neu
		return neu.sorted()
	}

	private companion object {
		const val GEDULD_MS = 10_000L
		const val RADAR_MS = 5_000L
	}
}
