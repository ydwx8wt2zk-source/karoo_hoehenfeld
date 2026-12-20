/*
 * Datei: Radarverkehr.kt
 * Version: 1.0.0
 * Geändert: 20.12.2026 08:51
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.StreamState
import kotlin.math.ceil
import kotlin.math.roundToInt

// autos sind Entfernungen in Metern, das nächste zuerst. sekunden und kmh fehlen, bis sich das Tempo abschätzen lässt.
data class Verkehr(val autos: List<Int> = emptyList(), val sekunden: Int? = null, val kmh: Int? = null, val nah: Boolean = false, val vorbei: Boolean = false)

// Schätzt aus den Entfernungen, wie schnell das nächste Auto aufholt
class Verkehrsrechner {
	private val spur = ArrayDeque<Pair<Long, Double>>()
	private var weiten: List<Double> = emptyList()
	private var stufe = 0
	private var gemeldet = 0L
	private var vorbeiBis = 0L

	@Synchronized
	fun melden(sendet: Boolean, stufe: Int, entfernungen: List<Double>, jetzt: Long) {
		val neu = entfernungen.filter { it.isFinite() && it > 0 }.sorted()
		val vorher = weiten.firstOrNull()
		if (!sendet) vorbeiBis = 0
		// War das letzte Auto schon nah, hat es überholt. Sonst ist es vermutlich abgebogen.
		else if (neu.isEmpty() && vorher != null && vorher < UEBERHOLT_M) vorbeiBis = jetzt + VORBEI_MS
		weiten = if (sendet) neu else emptyList()
		this.stufe = stufe
		gemeldet = jetzt
		val naechstes = weiten.firstOrNull()
		if (naechstes == null) {
			spur.clear()
			return
		}
		// Ein Sprung heißt, dass jetzt ein anderes Auto das nächste ist
		if (spur.isNotEmpty() && (naechstes - spur.last().second > SPRUNG_M || spur.last().second - naechstes > 3 * SPRUNG_M)) spur.clear()
		spur += jetzt to naechstes
		while (jetzt - spur.first().first > SPUR_MS) spur.removeFirst()
	}

	@Synchronized
	fun stand(jetzt: Long): Verkehr {
		// Ohne neue Meldung lieber nichts zeigen als eine alte Entfernung
		if (weiten.isEmpty() || jetzt - gemeldet > STILLE_MS) return Verkehr(vorbei = jetzt < vorbeiBis)
		val naechstes = weiten.first()
		val dauer = (spur.last().first - spur.first().first) / 1000.0
		val tempo = if (dauer >= 1.5) ((spur.first().second - spur.last().second) / dauer).takeIf { it > 1 } else null
		val sekunden = tempo?.let { ceil(naechstes / it).toInt().coerceIn(1, 99) }
		return Verkehr(weiten.map { it.roundToInt() }, sekunden, tempo?.let { (it * 3.6).roundToInt() }, stufe >= 2 || naechstes < NAH_M || (sekunden != null && sekunden <= NAH_S))
	}

	private companion object {
		const val NAH_M = 50
		const val NAH_S = 4
		const val SPRUNG_M = 15
		const val UEBERHOLT_M = 45
		const val SPUR_MS = 3_500L
		const val VORBEI_MS = 3_000L
		const val STILLE_MS = 15_000L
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

	fun stand(jetzt: Long): Verkehr = rechner.stand(jetzt)
}
