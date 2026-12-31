/*
 * Datei: GeistDataType.kt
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

class GeistDataType(extension: String) : DataTypeImpl(extension, "geist") {
	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))
		val klick = if (config.preview) null else GeistReceiver.klick(context)
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Pair<Geiststand?, Boolean>? = null
		executor.scheduleWithFixedDelay({
			try {
				val stand = (if (config.preview) VORSCHAU else Geist.stand()) to istNacht(context)
				if (stand != letzterStand) {
					val hoehen = if (config.preview) ProfilDataType.BEISPIEL.punkte else Abbiegen.hoehen()
					emitter.updateView(GeistAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.first, hoehen, stand.second, klick))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Geist: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)
		emitter.setCancellable { executor.shutdownNow() }
	}

	companion object {
		val VORSCHAU = Geiststand(Geistart.BESTZEIT, 42, 310, 1_789_000_000_000, 27, 4_200.0, 3_890.0, 9_000.0)
	}
}
