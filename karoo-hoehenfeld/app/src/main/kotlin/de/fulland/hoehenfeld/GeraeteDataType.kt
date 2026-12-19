/*
 * Datei: GeraeteDataType.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 09:46
 */
package de.fulland.hoehenfeld

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.SavedDevices
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class GeraeteDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "geraete") {

	private data class Stand(val karoo: Double?, val geraete: List<GeraeteZeile>, val nacht: Boolean)

	private class Speicher {
		@Volatile
		var geraete = SavedDevices(emptyList())

		@Volatile
		var schaltwerk: Akkustufe? = null

		@Volatile
		var karoo: Double? = null

		val verbindungen = ConcurrentHashMap<String, Verbindung>()

		// Für die Schaltung reicht es, wenn einer der beiden Datentypen ankommt
		fun jeBereich(): Map<Bereich, Verbindung> = TYPEN.mapNotNull { (bereich, typen) ->
			val stand = typen.mapNotNull { verbindungen[it] }
			if (stand.size < typen.size && stand.none { it.aktiv }) return@mapNotNull null
			bereich to Verbindung(stand.any { it.aktiv }, stand.firstNotNullOfOrNull { it.quelle })
		}.toMap()
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val speicher = Speicher()
		val consumer = if (config.preview) emptyList() else abonnieren(speicher)

		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Stand? = null
		executor.scheduleWithFixedDelay({
			try {
				val nacht = istNacht(context)
				val stand = if (config.preview) {
					Stand(85.0, VORSCHAU, nacht)
				} else {
					Stand(speicher.karoo, GeraeteListe.lesen(speicher.geraete, System.currentTimeMillis(), speicher.schaltwerk, speicher.jeBereich()), nacht)
				}
				if (stand != letzterStand) {
					emitter.updateView(GeraeteAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.karoo, stand.geraete, nacht))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Geräte: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumer.forEach { karooSystem.removeConsumer(it) }
		}
	}

	private fun abonnieren(speicher: Speicher): List<String> {
		val verbindungen = TYPEN.values.flatten().map { typ ->
			karooSystem.addConsumer(OnStreamState.StartStreaming(typ)) { event: OnStreamState ->
				val stand = event.state
				val aktiv = stand !is StreamState.Searching && stand !is StreamState.NotAvailable
				speicher.verbindungen[typ] = Verbindung(aktiv, (stand as? StreamState.Streaming)?.dataPoint?.sourceId ?: speicher.verbindungen[typ]?.quelle?.takeIf { aktiv })
			}
		}
		return verbindungen + listOf(
			karooSystem.addConsumer { geraete: SavedDevices -> speicher.geraete = geraete },
			karooSystem.wert(DataType.Type.BATTERY_PERCENT, DataType.Field.BATTERY_PERCENT) { speicher.karoo = it },
			karooSystem.daten(DataType.Type.SHIFTING_BATTERY) { punkt ->
				speicher.schaltwerk = Akkustufe.ausStatus(punkt?.values?.get(DataType.Field.SHIFTING_BATTERY_STATUS_REAR_DERAILLEUR))
			},
		)
	}

	companion object {
		private val TYPEN = mapOf(
			Bereich.SCHALTUNG to listOf(DataType.Type.SHIFTING_REAR_GEAR, DataType.Type.SHIFTING_BATTERY),
			Bereich.LEISTUNG to listOf(DataType.Type.POWER),
			Bereich.PULS to listOf(DataType.Type.HEART_RATE),
			Bereich.RADAR_LICHT to listOf(DataType.Type.RADAR),
		)

		// Beispielwerte für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = GeraeteListe.sortieren(
			listOf(
				GeraeteZeile(Bereich.SCHALTUNG, "Schaltwerk", R.drawable.ic_settings_bolt, Akkustufe.GUT, true, "Gut"),
				GeraeteZeile(Bereich.SCHALTUNG, "Hebel links", R.drawable.ic_hand_finger, Akkustufe.VOLL, true, "Voll"),
				GeraeteZeile(Bereich.SCHALTUNG, "Hebel rechts", R.drawable.ic_hand_finger, Akkustufe.VOLL, true, "Voll"),
				GeraeteZeile(Bereich.SCHALTUNG, "Blip 5797", R.drawable.ic_circle_dot, Akkustufe.VOLL, true, "Voll"),
				GeraeteZeile(Bereich.SCHALTUNG, "Blip 5810", R.drawable.ic_circle_dot, Akkustufe.OK, true, "OK"),
				GeraeteZeile(Bereich.LEISTUNG, "Power 20928", R.drawable.ic_bolt, Akkustufe.TIEF, true, "Tief"),
				GeraeteZeile(Bereich.PULS, "Pulsgurt", R.drawable.ic_heart, Akkustufe.LEER, true, "Leer"),
				GeraeteZeile(Bereich.RADAR_LICHT, "Varia", R.drawable.ic_radar, Akkustufe.GUT, true, "Gut"),
			),
		)
	}
}
