/*
 * Datei: GeraeteDataType.kt
 * Version: 1.4.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class GeraeteDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "geraete") {

	private data class Stand(val karoo: Double?, val geraete: List<GeraeteZeile>, val nacht: Boolean, val licht: Lichtstand?)

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val geraete = Geraetestand(karooSystem)
		if (!config.preview) geraete.starten()

		val lichtKlick = if (config.preview) null else LichtReceiver.klicks(context)[Lichtaktion.WEITER]
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Stand? = null
		executor.scheduleWithFixedDelay({
			try {
				val nacht = istNacht(context)
				val stand = if (config.preview) {
					Stand(85.0, VORSCHAU, nacht, Lichtstand(Lichtlage.DA, "STEADY4", listOf("STEADY4")))
				} else {
					val jetzt = System.currentTimeMillis()
					Stand(geraete.karoo, geraete.liste(jetzt), nacht, Licht.anzeige(jetzt).takeIf { it.lage == Lichtlage.DA })
				}
				if (stand != letzterStand) {
					emitter.updateView(GeraeteAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.karoo, stand.geraete, nacht, stand.licht, lichtKlick))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Geräte: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			geraete.beenden()
		}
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
				GeraeteZeile(Bereich.PULS, "Pulsgurt", R.drawable.ic_heart, Akkustufe.LEER, true, "Leer"),
				GeraeteZeile(Bereich.RADAR_LICHT, "Varia", R.drawable.ic_radar, Akkustufe.GUT, true, "Gut"),
			),
		)
	}
}
