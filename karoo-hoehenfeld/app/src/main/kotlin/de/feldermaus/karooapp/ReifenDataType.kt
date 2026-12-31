/*
 * Datei: ReifenDataType.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ReifenDataType(extension: String) : DataTypeImpl(extension, "reifen") {
	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Pair<Map<Reifen, Reifenstand>, Boolean>? = null
		executor.scheduleWithFixedDelay({
			try {
				val stand = (if (config.preview) VORSCHAU else Reifendruck.stand(context, System.currentTimeMillis())) to istNacht(context)
				if (stand != letzterStand) {
					emitter.updateView(ReifenAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.first, stand.second))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Reifen: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)
		emitter.setCancellable { executor.shutdownNow() }
	}

	companion object {
		// Beispiel für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = mapOf(
			Reifen.VORN to Reifenstand(4.6, 4.6, 0.3, Drucklage.GUT, "Vorn stabil"),
			Reifen.HINTEN to Reifenstand(4.8, 4.8, 0.3, Drucklage.GUT, "Hinten stabil"),
		)
	}
}
