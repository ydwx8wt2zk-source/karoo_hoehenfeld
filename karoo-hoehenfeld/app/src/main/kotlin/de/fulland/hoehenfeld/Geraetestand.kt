/*
 * Datei: Geraetestand.kt
 * Version: 1.2.0
 * Geändert: 19.12.2026 13:19
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.SavedDevices
import io.hammerhead.karooext.models.StreamState
import java.util.concurrent.ConcurrentHashMap

// Verfolgt, welche gekoppelten Geräte gerade verbunden sind
class Geraetestand(private val karooSystem: KarooSystemService) {
	private var consumer: List<String> = emptyList()

	@Volatile
	private var geraete = SavedDevices(emptyList())

	@Volatile
	private var schaltwerk: Akkustufe? = null

	@Volatile
	var karoo: Double? = null
		private set

	private val verbindungen = ConcurrentHashMap<String, Verbindung>()
	private val letzteQuellen = ConcurrentHashMap<Bereich, String>()

	// Für die Schaltung reicht es, wenn einer der beiden Datentypen ankommt
	private fun jeBereich(): Map<Bereich, Verbindung> = TYPEN.mapNotNull { (bereich, typen) ->
		val stand = typen.mapNotNull { verbindungen[it] }
		if (stand.isEmpty() && bereich == Bereich.RADAR_LICHT) return@mapNotNull bereich to Verbindung(false, null)
		if (stand.size < typen.size && stand.none { it.aktiv }) return@mapNotNull null
		bereich to Verbindung(stand.any { it.aktiv }, stand.firstNotNullOfOrNull { it.quelle })
	}.toMap()

	fun liste(jetzt: Long): List<GeraeteZeile> = GeraeteListe.lesen(geraete, jetzt, schaltwerk, jeBereich(), Verbindungen.getrennt(jetzt), letzteQuellen)

	fun starten() {
		beenden()
		val anfragen = TYPEN.flatMap { (bereich, typen) -> typen.map { bereich to it } }.map { (bereich, typ) ->
			karooSystem.addConsumer(OnStreamState.StartStreaming(typ)) { event: OnStreamState ->
				val stand = event.state
				(stand as? StreamState.Streaming)?.dataPoint?.sourceId?.let { letzteQuellen[bereich] = it }
				// Das Radar muss wirklich senden, bei den anderen reicht, dass der Karoo nicht sucht
				val aktiv = if (bereich == Bereich.RADAR_LICHT) stand is StreamState.Streaming else stand !is StreamState.Searching && stand !is StreamState.NotAvailable
				verbindungen[typ] = Verbindung(aktiv, (stand as? StreamState.Streaming)?.dataPoint?.sourceId ?: verbindungen[typ]?.quelle?.takeIf { aktiv })
			}
		}
		consumer = anfragen + listOf(
			karooSystem.addConsumer { geraete: SavedDevices -> this.geraete = geraete },
			karooSystem.wert(DataType.Type.BATTERY_PERCENT, DataType.Field.BATTERY_PERCENT) { karoo = it },
			karooSystem.daten(DataType.Type.SHIFTING_BATTERY) { punkt ->
				schaltwerk = Akkustufe.ausStatus(punkt?.values?.get(DataType.Field.SHIFTING_BATTERY_STATUS_REAR_DERAILLEUR))
			},
		)
	}

	fun beenden() {
		consumer.forEach { karooSystem.removeConsumer(it) }
		consumer = emptyList()
	}

	private companion object {
		private val TYPEN = mapOf(
			Bereich.SCHALTUNG to listOf(DataType.Type.SHIFTING_REAR_GEAR, DataType.Type.SHIFTING_BATTERY),
			Bereich.LEISTUNG to listOf(DataType.Type.POWER),
			Bereich.PULS to listOf(DataType.Type.HEART_RATE),
			Bereich.RADAR_LICHT to listOf(DataType.Type.RADAR),
		)
	}
}
