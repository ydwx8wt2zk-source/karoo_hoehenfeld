/*
 * Datei: Radarverkehr.kt
 * Version: 1.1.0
 * Geändert: 20.12.2026 15:13
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.StreamState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

// kmh ist der Unterschied zum eigenen Tempo und fehlt, bis er sich abschätzen lässt
data class Auto(val meter: Int, val kmh: Int? = null, val schnell: Boolean = false) {
	val sekunden: Int?
		get() = kmh?.takeIf { it > 0 }?.let { ceil(meter * 3.6 / it).toInt().coerceIn(1, 99) }
}

// autos sind nach Entfernung geordnet, das nächste zuerst
data class Verkehr(val autos: List<Auto> = emptyList(), val vorbei: Boolean = false) {
	// Ein schnelles Auto geht vor, auch wenn davor noch ein langsames fährt
	val wichtigstes: Auto?
		get() = autos.firstOrNull { it.schnell } ?: autos.firstOrNull()
}

// Schätzt für jedes Auto aus den Entfernungen, wie viel schneller es ist
class Verkehrsrechner {
	private class Spur {
		val punkte = ArrayDeque<Pair<Long, Double>>()
		var schnell = false

		val meter: Double
			get() = punkte.last().second

		val gemessen: Boolean
			get() = punkte.last().first - punkte.first().first >= MESSDAUER_MS

		// Meter je Sekunde, positiv heißt es kommt näher
		val tempo: Double
			get() {
				val dauer = punkte.last().first - punkte.first().first
				return if (dauer > 0) (punkte.first().second - meter) * 1000 / dauer else 0.0
			}

		// Für die Zuordnung reicht schon der erste Eindruck vom Tempo
		fun erwartet(jetzt: Long): Double = meter - tempo * (jetzt - punkte.last().first) / 1000
	}

	private var spuren: List<Spur> = emptyList()
	private var stufe = 0
	private var gemeldet = 0L
	private var vorbeiBis = 0L

	@Synchronized
	fun melden(sendet: Boolean, stufe: Int, entfernungen: List<Double>, jetzt: Long) {
		val neu = if (sendet) entfernungen.filter { it.isFinite() && it > 0 }.sorted() else emptyList()
		// Nach einer langen Lücke sind es andere Autos
		val bekannt = if (jetzt - gemeldet > LUECKE_MS) emptyList() else spuren
		val vorher = bekannt.firstOrNull()?.meter
		if (!sendet) vorbeiBis = 0
		// War das letzte Auto schon nah, hat es überholt. Sonst ist es vermutlich abgebogen.
		else if (neu.isEmpty() && vorher != null && vorher < UEBERHOLT_M) vorbeiBis = jetzt + VORBEI_MS
		spuren = zuordnen(bekannt, neu, jetzt)
		this.stufe = stufe
		gemeldet = jetzt
	}

	// Das Radar nennt nur Entfernungen. Jede gehört zu dem Auto, das jetzt dort erwartet wird.
	private fun zuordnen(bekannt: List<Spur>, neu: List<Double>, jetzt: Long): List<Spur> {
		val paare = bekannt.flatMap { spur -> neu.indices.map { Triple(spur, it, neu[it] - spur.erwartet(jetzt)) } }
			.filter { (spur, index, _) -> neu[index] - spur.meter <= SPRUNG_M && spur.meter - neu[index] <= 3 * SPRUNG_M }
			.sortedBy { abs(it.third) }
		val vergeben = mutableMapOf<Int, Spur>()
		for ((spur, index, _) in paare) if (index !in vergeben && spur !in vergeben.values) vergeben[index] = spur
		return neu.mapIndexed { index, meter ->
			(vergeben[index] ?: Spur()).apply {
				punkte += jetzt to meter
				while (jetzt - punkte.first().first > SPUR_MS) punkte.removeFirst()
			}
		}
	}

	// grenze ist der Unterschied in km/h, ab dem ein Auto als schnell gilt
	@Synchronized
	fun stand(jetzt: Long, grenze: Int): Verkehr {
		// Ohne neue Meldung lieber nichts zeigen als eine alte Entfernung
		if (spuren.isEmpty() || jetzt - gemeldet > STILLE_MS) return Verkehr(vorbei = jetzt < vorbeiBis)
		return Verkehr(
			spuren.map { spur ->
				val kmh = (spur.tempo * 3.6).roundToInt().takeIf { spur.gemessen && it > 3 }
				// Solange die Messung fehlt, zählt die Warnstufe des Radars. Etwas Spielraum verhindert Flackern.
				spur.schnell = if (spur.gemessen) (kmh ?: 0) >= grenze - (if (spur.schnell) SPIELRAUM else 0) else stufe >= 2
				Auto(spur.meter.roundToInt(), kmh, spur.schnell)
			},
		)
	}

	private companion object {
		const val SPRUNG_M = 15
		const val UEBERHOLT_M = 45
		const val MESSDAUER_MS = 1_500L
		const val SPUR_MS = 3_500L
		const val VORBEI_MS = 3_000L
		const val LUECKE_MS = 5_000L
		const val STILLE_MS = 15_000L
		const val SPIELRAUM = 4
	}
}

object Radarverkehr {
	private val ZIELE = (1..8).map { "FIELD_RADAR_TARGET_${it}_RANGE_ID" }
	private val rechner = Verkehrsrechner()
	private var karoo: KarooSystemService? = null
	private var abo: String? = null

	@Synchronized
	fun starten(karooSystem: KarooSystemService) {
		beenden()
		karoo = karooSystem
		abo = karooSystem.addConsumer(OnStreamState.StartStreaming(DataType.Type.RADAR)) { event: OnStreamState ->
			val werte = (event.state as? StreamState.Streaming)?.dataPoint?.values
			rechner.melden(werte != null, werte?.get(DataType.Field.RADAR_THREAT_LEVEL)?.toInt() ?: 0, ZIELE.mapNotNull { werte?.get(it) }, System.currentTimeMillis())
		}
	}

	@Synchronized
	fun beenden() {
		abo?.let { karoo?.removeConsumer(it) }
		abo = null
		karoo = null
	}

	fun stand(jetzt: Long, grenze: Int): Verkehr = rechner.stand(jetzt, grenze)
}
