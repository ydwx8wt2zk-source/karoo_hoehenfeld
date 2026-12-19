/*
 * Datei: GeraeteDataType.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 09:38
 */
package de.fulland.hoehenfeld

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.SavedDevices
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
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
					Stand(speicher.karoo, GeraeteListe.lesen(speicher.geraete, System.currentTimeMillis(), speicher.schaltwerk), nacht)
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
		return listOf(
			karooSystem.addConsumer { geraete: SavedDevices -> speicher.geraete = geraete },
			karooSystem.wert(DataType.Type.BATTERY_PERCENT, DataType.Field.BATTERY_PERCENT) { speicher.karoo = it },
			karooSystem.daten(DataType.Type.SHIFTING_BATTERY) { punkt ->
				speicher.schaltwerk = Akkustufe.ausStatus(punkt?.values?.get(DataType.Field.SHIFTING_BATTERY_STATUS_REAR_DERAILLEUR))
			},
		)
	}

	companion object {
		// Beispielwerte für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = GeraeteListe.sortieren(
			listOf(
				GeraeteZeile(Bereich.SCHALTUNG, "Schaltwerk", R.drawable.ic_settings_bolt, Akkustufe.GUT, true, "Gut"),
				GeraeteZeile(Bereich.SCHALTUNG, "Hebel links", R.drawable.ic_hand_finger, Akkustufe.VOLL, true, "Voll"),
				GeraeteZeile(Bereich.SCHALTUNG, "Hebel rechts", R.drawable.ic_hand_finger, Akkustufe.VOLL, true, "Voll"),
				GeraeteZeile(Bereich.SCHALTUNG, "Blip 5797", R.drawable.ic_circle_dot, Akkustufe.VOLL, true, "Voll"),
				GeraeteZeile(Bereich.SCHALTUNG, "Blip 5810", R.drawable.ic_circle_dot, Akkustufe.OK, true, "OK"),
				GeraeteZeile(Bereich.LEISTUNG, "Power 20928", R.drawable.ic_bolt, Akkustufe.TIEF, true, "Tief"),
				GeraeteZeile(Bereich.LEISTUNG, "Power 51689", R.drawable.ic_bolt, Akkustufe.GUT, false, "vor 6 Tagen"),
				GeraeteZeile(Bereich.PULS, "Pulsgurt", R.drawable.ic_heart, Akkustufe.LEER, true, "Leer"),
				GeraeteZeile(Bereich.RADAR_LICHT, "Varia", R.drawable.ic_radar, Akkustufe.GUT, true, "Gut"),
			),
		)
	}
}
