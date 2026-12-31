/*
 * Datei: Verbindungen.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState
import java.util.concurrent.ConcurrentHashMap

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
	private val zustaende = ConcurrentHashMap<Bereich, Pair<String, Long>>()

	@Synchronized
	fun starten(karooSystem: KarooSystemService) {
		beenden()
		karoo = karooSystem
		consumer = TYPEN.map { (bereich, typ) ->
			karooSystem.addConsumer(OnStreamState.StartStreaming(typ)) { event: OnStreamState ->
				val jetzt = System.currentTimeMillis()
				waechter.melden(bereich, event.state is StreamState.Streaming, jetzt)
				zustaende[bereich] = event.state.javaClass.simpleName to jetzt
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

	// Liest die App das Radar direkt vom Varia, gilt es als verbunden, auch wenn der Karoo es nicht nutzt
	fun getrennt(jetzt: Long): Set<Bereich> = waechter.getrennt(jetzt).let { if (VariaDirekt.radarAktiv(jetzt)) it - Bereich.RADAR_LICHT else it }

	// Bereiche, die in dieser Fahrt noch gar nicht gesendet haben
	fun aus(jetzt: Long): Set<Bereich> = TYPEN.keys.filter { waechter.aus(it, jetzt) && !(it == Bereich.RADAR_LICHT && VariaDirekt.radarAktiv(jetzt)) }.toSet()

	// Für die Fehlersuche in der App: was der Karoo zuletzt gemeldet hat
	fun bericht(jetzt: Long): String = TYPEN.keys.joinToString("\n") { bereich ->
		val (zustand, zeit) = zustaende[bereich] ?: return@joinToString "${name(bereich)}: keine Meldung"
		"${name(bereich)}: $zustand, vor ${(jetzt - zeit) / 1000} s"
	}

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
	private class Stand(var sendet: Boolean, var seit: Long, var zuletzt: Long, var jeVerbunden: Boolean)

	private val staende = mutableMapOf<Bereich, Stand>()
	private val gemeldet = mutableSetOf<Bereich>()
	private var laeuft = false
	private var laeuftSeit = 0L

	@Synchronized
	fun melden(bereich: Bereich, sendet: Boolean, jetzt: Long) {
		val stand = staende.getOrPut(bereich) { Stand(sendet, jetzt, jetzt, sendet) }
		if (stand.sendet != sendet) {
			stand.sendet = sendet
			stand.seit = jetzt
		}
		if (sendet) {
			stand.zuletzt = jetzt
			stand.jeVerbunden = true
			gemeldet -= bereich
		}
	}

	@Synchronized
	fun fahrt(laeuft: Boolean, ende: Boolean, jetzt: Long) {
		if (laeuft && !this.laeuft) laeuftSeit = jetzt
		this.laeuft = laeuft
		if (ende) {
			// Für die nächste Fahrt zählt nur, was jetzt noch verbunden ist
			staende.forEach { (bereich, stand) -> if (wegSeit(bereich, jetzt) != null) stand.jeVerbunden = false }
			gemeldet.clear()
		}
	}

	// Zeitpunkt des Abrisses, null solange Daten kommen. Beim Puls zählt auch Funkstille, er sendet sonst ständig.
	private fun wegSeit(bereich: Bereich, jetzt: Long): Long? {
		val stand = staende[bereich] ?: return 0
		if (!stand.sendet) return stand.seit
		return stand.zuletzt.takeIf { bereich == Bereich.PULS && jetzt - it >= STILLE_MS }
	}

	@Synchronized
	fun aus(bereich: Bereich, jetzt: Long): Boolean = staende[bereich]?.jeVerbunden != true && wegSeit(bereich, jetzt) != null

	@Synchronized
	fun getrennt(jetzt: Long): Set<Bereich> = staende.filter { (bereich, stand) ->
		if (bereich == Bereich.RADAR_LICHT && VariaDirekt.radarAktiv(jetzt)) return@filter false
		val seit = wegSeit(bereich, jetzt)
		stand.jeVerbunden && seit != null && jetzt - seit >= geduld(bereich)
	}.keys.toSet()

	// Für den einmaligen Hinweis: Powermeter und Schaltung schlafen im Stand ein, das ist kein Abriss
	@Synchronized
	fun neuGetrennt(jetzt: Long): List<Bereich> {
		val neu = getrennt(jetzt).filter { bereich ->
			val schlaeft = bereich == Bereich.LEISTUNG || bereich == Bereich.SCHALTUNG
			bereich !in gemeldet && (!schlaeft || (laeuft && jetzt - laeuftSeit >= geduld(bereich)))
		}
		gemeldet += neu
		return neu.sorted()
	}

	private fun geduld(bereich: Bereich): Long = if (bereich == Bereich.RADAR_LICHT) RADAR_MS else GEDULD_MS

	private companion object {
		const val GEDULD_MS = 10_000L
		const val RADAR_MS = 5_000L
		const val STILLE_MS = 30_000L
	}
}
