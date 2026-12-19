/*
 * Datei: AxsDataType.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 08:46
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.content.res.Configuration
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AxsDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "axs-akkus") {

	private class Speicher {
		@Volatile
		var geraete: List<AkkuGeraet> = emptyList()

		@Volatile
		var schaltwerk: Akkustufe? = null
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val speicher = Speicher()
		val consumer = if (config.preview) emptyList() else abonnieren(speicher)

		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Pair<List<AkkuTeil>, Boolean>? = null
		executor.scheduleWithFixedDelay({
			try {
				val teile = if (config.preview) {
					VORSCHAU
				} else {
					AkkuTeile.mitSchaltwerk(AkkuTeile.axs(speicher.geraete, System.currentTimeMillis()), speicher.schaltwerk)
				}
				val nacht = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
				val stand = teile to nacht
				if (stand != letzterStand) {
					emitter.updateView(AxsAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, teile, nacht))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("AXS-Akkus: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumer.forEach { karooSystem.removeConsumer(it) }
		}
	}

	private fun abonnieren(speicher: Speicher): List<String> {
		return listOf(
			karooSystem.addConsumer { geraete: SavedDevices -> speicher.geraete = AkkuTeile.lesen(geraete) },
			karooSystem.addConsumer(OnStreamState.StartStreaming(DataType.Type.SHIFTING_BATTERY)) { event: OnStreamState ->
				val werte = (event.state as? StreamState.Streaming)?.dataPoint?.values
				speicher.schaltwerk = Akkustufe.ausStatus(werte?.get(DataType.Field.SHIFTING_BATTERY_STATUS_REAR_DERAILLEUR))
			},
		)
	}

	companion object {
		// Beispielwerte für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = listOf(
			AkkuTeile.teil("RED RD XPLR MAX 46T", Akkustufe.GUT),
			AkkuTeile.teil("RED CONTROLLER (L)", Akkustufe.VOLL),
			AkkuTeile.teil("RED CONTROLLER (R)", Akkustufe.OK),
			AkkuTeile.teil("WIRELESS BLIP 5797", Akkustufe.TIEF),
			AkkuTeile.teil("WIRELESS BLIP 5810", Akkustufe.VOLL),
			AkkuTeile.teil("Power 20928", Akkustufe.LEER),
		)
	}
}
