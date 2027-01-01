/*
 * Datei: KartenDataType.kt
 * Version: 1.8.0
 * Geändert: 01.01.2027 15:48
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.UserProfile
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KartenDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "kartenfeld") {

	private class Speicher {
		@Volatile
		var werte = SeitenWerte()
			private set

		// Zeit seit dem Start einschließlich Pausen
		@Volatile
		var gesamtzeit: Double? = null

		@Volatile
		var ort: OnLocationChanged? = null

		val watt = ConcurrentHashMap<Int, Double>()

		@Synchronized
		fun aendern(aenderung: SeitenWerte.() -> SeitenWerte) {
			werte = werte.aenderung()
		}
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val speicher = Speicher()
		val consumer = if (config.preview) emptyList() else abonnieren(speicher)

		// Der Karoo nimmt höchstens eine Aktualisierung pro Sekunde an
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Triple<KartenWerte, Boolean, Abbiegehinweis?>? = null
		executor.scheduleWithFixedDelay({
			try {
				val stand = Triple(if (config.preview) VORSCHAU else aktuell(context, speicher), istNacht(context), if (config.preview) null else Abbiegen.hinweis(context))
				if (stand != letzterStand) {
					emitter.updateView(KartenAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.first, stand.second, stand.third))
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Kartenfeld: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumer.forEach { karooSystem.abmelden(it) }
		}
	}

	private fun aktuell(context: Context, speicher: Speicher): KartenWerte {
		val werte = speicher.werte
		val jetzt = System.currentTimeMillis()
		val ankunft = Ankunft.berechnen(jetzt, werte.strecke, werte.restStrecke, speicher.gesamtzeit)
		val untergang = speicher.ort?.let { Sonnenuntergang.berechnen(jetzt, it.lat, it.lng) }
		return KartenWerte(
			werte.copy(getrennt = Verbindungen.getrennt(jetzt), aus = Verbindungen.aus(jetzt), watt = speicher.watt[Einstellungen.wattSekunden(context)], pulsZonen = Trainingszonen.puls(context, werte.pulsZonen), wattZonen = Trainingszonen.watt(context, werte.wattZonen)),
			Ankunft.text(ankunft, jetzt),
			Ankunft.text(untergang, jetzt),
			ankunft != null && untergang != null && ankunft > untergang,
		)
	}

	private fun abonnieren(speicher: Speicher): List<String> {
		return karooSystem.leistung { sekunden, watt -> if (watt == null) speicher.watt.remove(sekunden) else speicher.watt[sekunden] = watt } + listOf(
			karooSystem.wert(DataType.Type.SMOOTHED_3S_AVERAGE_SPEED, DataType.Field.SMOOTHED_3S_AVERAGE_SPEED) { speicher.aendern { copy(geschwindigkeit = it) } },
			karooSystem.wert(DataType.Type.DISTANCE, DataType.Field.DISTANCE) { speicher.aendern { copy(strecke = it) } },
			karooSystem.wert(DataType.Type.DISTANCE_TO_DESTINATION, DataType.Field.DISTANCE_TO_DESTINATION) { speicher.aendern { copy(restStrecke = it) } },
			karooSystem.wert(DataType.Type.RIDE_TIME, DataType.Field.RIDE_TIME) { speicher.gesamtzeit = it },
			// Headwind meldet Fehler als negative Richtung
			karooSystem.wind(Windquelle.RELATIV) { speicher.aendern { copy(windrichtung = it?.takeIf { grad -> grad >= 0 }).mitGegenwind() } },
			karooSystem.wind(Windquelle.STAERKE) { speicher.aendern { copy(wind = it).mitGegenwind() } },
			karooSystem.wert(DataType.Type.TEMPERATURE, DataType.Field.TEMPERATURE) { speicher.aendern { copy(temperatur = it) } },
			karooSystem.wert(DataType.Type.HEART_RATE, DataType.Field.HEART_RATE) { speicher.aendern { copy(puls = it) } },
			karooSystem.wert(DataType.Type.ELEVATION_GRADE, DataType.Field.ELEVATION_GRADE) { speicher.aendern { copy(steigung = it) } },
			karooSystem.wert(DataType.Type.ELEVATION_REMAINING, DataType.Field.ASCENT_REMAINING) { speicher.aendern { copy(restAnstieg = it) } },
			karooSystem.addConsumer { profil: UserProfile ->
				speicher.aendern {
					copy(
						pulsZonen = profil.heartRateZones.map { it.max },
						wattZonen = profil.powerZones.map { it.max },
					)
				}
			},
			karooSystem.addConsumer { ort: OnLocationChanged -> speicher.ort = ort },
		)
	}

	companion object {
		// Beispielwerte für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = KartenWerte(SeitenWerte.VORSCHAU, "12:05", "16:22", false)
	}
}
