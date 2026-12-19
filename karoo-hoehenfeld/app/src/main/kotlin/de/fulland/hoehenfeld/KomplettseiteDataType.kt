/*
 * Datei: KomplettseiteDataType.kt
 * Version: 1.4.0
 * Geändert: 19.12.2026 09:02
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.content.res.Configuration
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.SavedDevices
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.UserProfile
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KomplettseiteDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "komplettseite") {

	private class Speicher(start: SeitenWerte) {
		@Volatile
		var werte = start
			private set

		@Volatile
		var geraete: List<AkkuGeraet> = emptyList()

		@Volatile
		var schaltwerk: Akkustufe? = null

		@Synchronized
		fun aendern(aenderung: SeitenWerte.() -> SeitenWerte) {
			werte = werte.aenderung()
		}
	}

	override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
		emitter.onNext(UpdateGraphicConfig(showHeader = false))

		val speicher = Speicher(if (config.preview) SeitenWerte.VORSCHAU else SeitenWerte())
		val consumer = if (config.preview) emptyList() else abonnieren(speicher)

		val klick = if (config.preview) null else VerpflegungReceiver.klick(context)

		// Der Karoo nimmt höchstens eine Aktualisierung pro Sekunde an
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Pair<SeitenWerte, Boolean>? = null
		executor.scheduleWithFixedDelay({
			try {
				val werte = if (config.preview) {
					speicher.werte
				} else {
					val jetzt = System.currentTimeMillis()
					speicher.werte.copy(
						axsTeile = AkkuTeile.mitSchaltwerk(AkkuTeile.axs(speicher.geraete, jetzt), speicher.schaltwerk),
						radarAkku = AkkuTeile.radar(speicher.geraete, jetzt),
						pause = Verpflegungsstand.anzeige(context, speicher.werte.fahrzeit, jetzt),
						// Nur die Anzeige zählt, sonst würde jede Sekunde neu gezeichnet
						fahrzeit = null,
					)
				}
				val stand = werte to istNacht(context)
				if (stand != letzterStand) {
					emitter.updateView(
						SeitenAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.first, stand.second, klick),
					)
					letzterStand = stand
				}
			} catch (e: Exception) {
				Timber.w("Komplettseite: ${e.message}")
			}
		}, 0, 1000, TimeUnit.MILLISECONDS)

		emitter.setCancellable {
			executor.shutdownNow()
			consumer.forEach { karooSystem.removeConsumer(it) }
		}
	}

	private fun abonnieren(speicher: Speicher): List<String> {
		return listOf(
			wert(DataType.Type.SMOOTHED_3S_AVERAGE_SPEED, DataType.Field.SMOOTHED_3S_AVERAGE_SPEED) { speicher.aendern { copy(geschwindigkeit = it) } },
			wert(DataType.Type.AVERAGE_SPEED, DataType.Field.AVERAGE_SPEED) { speicher.aendern { copy(schnitt = it) } },
			wert(DataType.Type.DISTANCE, DataType.Field.DISTANCE) { speicher.aendern { copy(strecke = it) } },
			wert(DataType.Type.DISTANCE_TO_DESTINATION, DataType.Field.DISTANCE_TO_DESTINATION) { speicher.aendern { copy(restStrecke = it) } },
			wert(DataType.Type.SMOOTHED_10S_AVERAGE_POWER, DataType.Field.SMOOTHED_10S_AVERAGE_POWER) { speicher.aendern { copy(watt = it) } },
			wert(DataType.Type.NORMALIZED_POWER, DataType.Field.NORMALIZED_POWER) { speicher.aendern { copy(np = it) } },
			wert(DataType.Type.CADENCE, DataType.Field.CADENCE) { speicher.aendern { copy(kadenz = it) } },
			wert(DataType.Type.AVERAGE_CADENCE, DataType.Field.AVERAGE_CADENCE) { speicher.aendern { copy(schnittKadenz = it) } },
			wert(DataType.Type.HEART_RATE, DataType.Field.HEART_RATE) { speicher.aendern { copy(puls = it) } },
			wert(DataType.Type.AVERAGE_HR, DataType.Field.AVG_HR) { speicher.aendern { copy(schnittPuls = it) } },
			wert(DataType.Type.ELEVATION_GAIN, DataType.Field.ELEVATION_GAIN) { speicher.aendern { copy(anstieg = it) } },
			wert(DataType.Type.PRESSURE_ELEVATION_CORRECTION, DataType.Field.PRESSURE_ELEVATION) { speicher.aendern { copy(hoehe = it) } },
			wert(DataType.Type.ELEVATION_GRADE, DataType.Field.ELEVATION_GRADE) { speicher.aendern { copy(steigung = it) } },
			wert(DataType.Type.MAX_SPEED, DataType.Field.MAX_SPEED) { speicher.aendern { copy(maximum = it) } },
			wert(DataType.Type.TEMPERATURE, DataType.Field.TEMPERATURE) { speicher.aendern { copy(temperatur = it) } },
			wert(DataType.Type.SHIFTING_REAR_GEAR, DataType.Field.SHIFTING_REAR_GEAR) { speicher.aendern { copy(gang = it) } },
			wert(DataType.Type.ELAPSED_TIME, DataType.Field.ELAPSED_TIME) { speicher.aendern { copy(fahrzeit = it) } },
			daten(DataType.Type.SHIFTING_BATTERY) { punkt ->
				speicher.schaltwerk = Akkustufe.ausStatus(punkt?.values?.get(DataType.Field.SHIFTING_BATTERY_STATUS_REAR_DERAILLEUR))
			},
			// Headwind meldet Fehler als negative Richtung
			headwind("headwind") { speicher.aendern { copy(windrichtung = it?.takeIf { grad -> grad >= 0 }) } },
			headwind("headwindSpeed") { speicher.aendern { copy(gegenwind = it) } },
			headwind("windSpeed") { speicher.aendern { copy(wind = it) } },
			headwind("windGusts") { speicher.aendern { copy(boeen = it) } },
			karooSystem.addConsumer { geraete: SavedDevices -> speicher.geraete = AkkuTeile.lesen(geraete) },
			karooSystem.addConsumer { profil: UserProfile ->
				speicher.aendern {
					copy(
						pulsZonen = profil.heartRateZones.map { it.max },
						wattZonen = profil.powerZones.map { it.max },
					)
				}
			},
		)
	}

	private fun headwind(typeId: String, beiWert: (Double?) -> Unit): String {
		return wert(DataType.dataTypeId("karoo-headwind", typeId), DataType.Field.SINGLE, beiWert)
	}

	private fun wert(typeId: String, fieldId: String, beiWert: (Double?) -> Unit): String {
		return daten(typeId) { punkt ->
			beiWert((punkt?.values?.get(fieldId) ?: punkt?.singleValue)?.takeIf { it.isFinite() })
		}
	}

	private fun daten(typeId: String, beiDaten: (DataPoint?) -> Unit): String {
		return karooSystem.addConsumer(OnStreamState.StartStreaming(typeId)) { event: OnStreamState ->
			beiDaten((event.state as? StreamState.Streaming)?.dataPoint)
		}
	}

	private fun istNacht(context: Context): Boolean {
		return context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
	}
}
