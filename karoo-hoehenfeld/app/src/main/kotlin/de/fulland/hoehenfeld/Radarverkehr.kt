/*
 * Datei: Radarverkehr.kt
 * Version: 1.5.0
 * Geändert: 29.12.2026 15:45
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
data class Verkehr(val autos: List<Auto> = emptyList(), val vorbei: Boolean = false, val weg: Boolean = false) {
	// Ein schnelles Auto geht vor, auch wenn davor noch ein langsames fährt
	val wichtigstes: Auto?
		get() = autos.firstOrNull { it.schnell } ?: autos.firstOrNull()
}

enum class Radarsignal {
	LANGSAM,
	SCHNELL,
	FREI,
}

// Neue Autos seit der letzten Abfrage, da ist wahr, sobald ein Radar etwas gemeldet hat
data class Radarzaehlung(val da: Boolean, val autos: Int, val schnelle: Int)

// Schätzt für jedes Auto aus den Entfernungen, wie viel schneller es ist
class Verkehrsrechner {
	private class Spur {
		val punkte = ArrayDeque<Pair<Long, Double>>()
		var schnell = false

		// 0 noch nicht gemeldet, 1 langsam, 2 schnell
		var gemeldet = 0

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
	private var verloren: List<Spur> = emptyList()
	private var leerSeit: Long? = null
	private var offen = false
	private var da = false
	private var autos = 0
	private var schnelle = 0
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
		// Setzt das Radar kurz aus, ist es danach noch dasselbe Auto
		verloren = (verloren + bekannt).filter { jetzt - it.punkte.last().first <= AUSSETZER_MS && it.meter > NAH_M }
		spuren = zuordnen((bekannt + verloren).distinct(), neu, jetzt)
		verloren = (verloren - spuren.toSet())
		if (sendet) da = true else offen = false
		leerSeit = if (sendet && neu.isEmpty()) leerSeit ?: jetzt else null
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

	// Jedes Auto meldet sich einmal und noch einmal, wenn sich zeigt, dass es schnell ist
	@Synchronized
	fun signal(jetzt: Long, grenze: Int): Radarsignal? {
		stand(jetzt, grenze)
		var neu = 0
		if (jetzt - gemeldet <= STILLE_MS) {
			for (spur in spuren) {
				// Die Warnstufe des Radars gilt für alle zusammen, bei mehreren Autos zählt erst die Messung
				if (!spur.gemessen && !(spur.schnell && spuren.size == 1)) continue
				val stufe = if (spur.schnell) 2 else 1
				if (stufe <= spur.gemeldet) continue
				if (spur.gemeldet == 0) autos++
				if (stufe == 2) schnelle++
				spur.gemeldet = stufe
				neu = maxOf(neu, stufe)
			}
		}
		if (neu > 0) {
			offen = true
			return if (neu == 2) Radarsignal.SCHNELL else Radarsignal.LANGSAM
		}
		if (!offen || leerSeit?.let { jetzt - it >= FREI_MS } != true) return null
		offen = false
		return Radarsignal.FREI
	}

	@Synchronized
	fun zaehlung(): Radarzaehlung = Radarzaehlung(da, autos, schnelle).also {
		autos = 0
		schnelle = 0
	}

	private companion object {
		const val AUSSETZER_MS = 4_000L
		const val FREI_MS = 2_000L
		const val NAH_M = 20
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
			if (werte != null) vomKaroo = System.currentTimeMillis()
			// Kommt das Radar direkt vom Varia, zählt nur das
			if (VariaDirekt.radarAktiv(System.currentTimeMillis())) return@addConsumer
			rechner.melden(werte != null, werte?.get(DataType.Field.RADAR_THREAT_LEVEL)?.toInt() ?: 0, ZIELE.mapNotNull { werte?.get(it) }, System.currentTimeMillis())
		}
	}

	@Synchronized
	fun beenden() {
		abo?.let { karoo?.removeConsumer(it) }
		abo = null
		karoo = null
	}

	// Wann der Karoo zuletzt Radardaten geliefert hat, also selbst noch mit dem Radar verbunden ist
	@Volatile
	var vomKaroo = 0L
		private set

	// Werte, die die App selbst vom Varia empfängt
	fun direkt(stufe: Int, entfernungen: List<Double>, jetzt: Long) = rechner.melden(true, stufe, entfernungen, jetzt)

	// Ohne Werteleiste liefert die Anzeige nichts, gezählt wird trotzdem
	@Volatile
	var anzeigen = false

	fun stand(jetzt: Long, grenze: Int): Verkehr = if (anzeigen) rechner.stand(jetzt, grenze) else Verkehr()

	// Der Karoo warnt selbst mit Ton, die App bleibt stumm
	@Volatile
	var toene = false

	fun signal(jetzt: Long, grenze: Int): Radarsignal? = if (toene) rechner.signal(jetzt, grenze) else null

	fun zaehlung(): Radarzaehlung = rechner.zaehlung()
}
