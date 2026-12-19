/*
 * Datei: MusikDataType.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 10:07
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
import io.hammerhead.karooext.models.UserProfile
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MusikDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "musik") {

	private data class Stand(val musik: MusikStand, val sekunde: Long?, val werte: SeitenWerte, val nacht: Boolean)

	private class Speicher {
		@Volatile
		var werte = SeitenWerte()
			private set

		// Spotify wird nur abgefragt, solange die Seite zu sehen ist
		@Volatile
		var sichtbar = true

		@Synchronized
		fun aendern(aenderung: SeitenWerte.() -> SeitenWerte) {
			werte = werte.aenderung()
		}
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val speicher = Speicher()
		val consumer = if (config.preview) emptyList() else abonnieren(speicher)
		val klicks = if (config.preview) null else MusikReceiver.klicks(context)

		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Stand? = null
		executor.scheduleWithFixedDelay({
			try {
				val jetzt = if (config.preview) 0L else System.currentTimeMillis()
				val musik = if (config.preview) MusikStand.VORSCHAU else Musik.takt(speicher.sichtbar)
				val werte = if (config.preview) {
					SeitenWerte.VORSCHAU
				} else {
					speicher.werte.copy(pause = Verpflegungsstand.anzeige(context, speicher.werte.fahrzeit, jetzt), fahrzeit = null)
				}
				val stand = Stand(musik, musik.wiedergabe?.positionUm(jetzt)?.div(1000), werte, istNacht(context))
				if (stand != letzterStand && speicher.sichtbar) {
					emitter.updateView(MusikAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, musik, jetzt, werte, stand.nacht, klicks))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Musikseite: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumer.forEach { karooSystem.removeConsumer(it) }
		}
	}

	private fun abonnieren(speicher: Speicher): List<String> {
		val typ = DataType.dataTypeId("hoehenfeld", "musik")
		return listOf(
			karooSystem.wert(DataType.Type.SMOOTHED_3S_AVERAGE_SPEED, DataType.Field.SMOOTHED_3S_AVERAGE_SPEED) { speicher.aendern { copy(geschwindigkeit = it) } },
			karooSystem.wert(DataType.Type.SMOOTHED_10S_AVERAGE_POWER, DataType.Field.SMOOTHED_10S_AVERAGE_POWER) { speicher.aendern { copy(watt = it) } },
			karooSystem.wert(DataType.Type.HEART_RATE, DataType.Field.HEART_RATE) { speicher.aendern { copy(puls = it) } },
			karooSystem.wert(DataType.Type.ELAPSED_TIME, DataType.Field.ELAPSED_TIME) { speicher.aendern { copy(fahrzeit = it) } },
			karooSystem.addConsumer { profil: UserProfile ->
				speicher.aendern { copy(pulsZonen = profil.heartRateZones.map { it.max }, wattZonen = profil.powerZones.map { it.max }) }
			},
			karooSystem.addConsumer { seite: ActiveRidePage -> speicher.sichtbar = seite.page.elements.any { it.dataTypeId == typ } },
		)
	}
}

// Nimmt das Antippen der Musikseite entgegen
class MusikReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		MusikAktion.entries.getOrNull(intent.getIntExtra(AKTION, -1))?.let(Musik::aktion)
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
			return MusikKlicks(tasten::getValue, app, VerpflegungReceiver.klick(context))
		}
	}
}
