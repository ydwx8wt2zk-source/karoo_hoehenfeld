/*
 * Datei: MusikDataType.kt
 * Version: 1.4.0
 * Geändert: 19.12.2026 14:18
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.ActiveRidePage
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MusikDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "musik") {

	private data class Stand(val musik: MusikStand, val sekunde: Long?, val nacht: Boolean, val laut: Boolean?, val abbiegen: Abbiegehinweis?)

	private class Speicher {
		// Spotify wird nur abgefragt, solange die Seite zu sehen ist
		@Volatile
		var sichtbar = true
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val speicher = Speicher()
		val consumer = if (config.preview) null else seiteBeobachten(speicher)
		val klicks = if (config.preview) null else MusikReceiver.klicks(context)

		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Stand? = null
		executor.scheduleWithFixedDelay({
			try {
				val jetzt = if (config.preview) 0L else System.currentTimeMillis()
				val musik = if (config.preview) MusikStand.VORSCHAU else Musik.takt(speicher.sichtbar)
				val stand = Stand(musik, musik.wiedergabe?.positionUm(jetzt)?.div(1000), istNacht(context), if (config.preview || Handy.eingerichtet(context)) config.preview || Handy.bereit else null, if (config.preview) null else Abbiegen.hinweis())
				if (stand.laut != null && !config.preview && speicher.sichtbar) Handy.bereithalten(context, jetzt)
				if (stand != letzterStand && speicher.sichtbar) {
					emitter.updateView(MusikAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, musik, jetzt, stand.nacht, klicks, stand.abbiegen, stand.laut))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Musikseite: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumer?.let { karooSystem.removeConsumer(it) }
		}
	}

	private fun seiteBeobachten(speicher: Speicher): String {
		val typ = DataType.dataTypeId("hoehenfeld", "musik")
		return karooSystem.addConsumer { seite: ActiveRidePage -> speicher.sichtbar = seite.page.elements.any { it.dataTypeId == typ } }
	}
}

// Nimmt das Antippen der Musikseite entgegen
class MusikReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		when (val aktion = MusikAktion.entries.getOrNull(intent.getIntExtra(AKTION, -1))) {
			null -> Unit
			MusikAktion.LEISER, MusikAktion.LAUTER -> Handy.lautstaerke(context, aktion == MusikAktion.LAUTER)
			else -> Musik.aktion(aktion)
		}
	}

	companion object {
		private const val AKTION = "aktion"
		private const val ERSTE_NUMMER = 100
		private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

		fun klicks(context: Context): MusikKlicks {
			val tasten = MusikAktion.entries.associateWith { aktion ->
				PendingIntent.getBroadcast(context, ERSTE_NUMMER + aktion.ordinal, Intent(context, MusikReceiver::class.java).putExtra(AKTION, aktion.ordinal), FLAGS)
			}
			val app = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS)
			return MusikKlicks(tasten::getValue, app)
		}
	}
}
