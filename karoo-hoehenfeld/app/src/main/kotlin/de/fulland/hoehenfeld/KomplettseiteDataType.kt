/*
 * Datei: KomplettseiteDataType.kt
 * Version: 1.22.0
 * Geändert: 29.12.2026 18:10
 */
package de.fulland.hoehenfeld

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.SavedDevices
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.UserProfile
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber
import kotlin.math.roundToInt
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KomplettseiteDataType(
	private val karooSystem: KarooSystemService,
	extension: String,
) : DataTypeImpl(extension, "komplettseite") {

	private data class Stand(val werte: SeitenWerte, val nacht: Boolean, val abbiegen: Abbiegehinweis?, val anstieg: Anstiegslage?, val schnell: SchnellStand?, val instrumente: Instrumente?)

	private class Speicher(start: SeitenWerte) {
		@Volatile
		var werte = start
			private set

		@Volatile
		var geraete: List<AkkuGeraet> = emptyList()

		@Volatile
		var schaltwerk: Akkustufe? = null

		val watt = ConcurrentHashMap<Int, Double>()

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
		val nebenKlicks = if (config.preview) null else NebenwertReceiver.klicks(context)
		val anstiegKlick = if (config.preview) null else AnstiegReceiver.klick(context)
		val schnellKlicks = if (config.preview) null else SchnellReceiver.klicks(context)
		val lichtKlicks = if (config.preview) null else LichtReceiver.klicks(context)

		// Der Karoo nimmt höchstens eine Aktualisierung pro Sekunde an
		val executor = Executors.newSingleThreadScheduledExecutor()
		var letzterStand: Stand? = null
		executor.scheduleWithFixedDelay({
			try {
				val licht = if (config.preview) null else Licht.anzeige(System.currentTimeMillis()).takeIf { it.lage == Lichtlage.DA }
				val werte = if (config.preview) {
					speicher.werte
				} else {
					val jetzt = System.currentTimeMillis()
					speicher.werte.copy(
						axsTeile = AkkuTeile.mitSchaltwerk(AkkuTeile.axs(speicher.geraete, jetzt), speicher.schaltwerk),
						radarAkku = VariaDirekt.akkustufe(jetzt) ?: AkkuTeile.radar(speicher.geraete, jetzt),
						aus = Verbindungen.aus(jetzt),
						lichtAn = licht?.an,
						pulsZonen = Trainingszonen.puls(context, speicher.werte.pulsZonen),
						wattZonen = Trainingszonen.watt(context, speicher.werte.wattZonen),
						watt = speicher.watt[Einstellungen.wattSekunden(context)],
						wattSekunden = Einstellungen.wattSekunden(context),
						kalorien = Verpflegungsstand.kalorien?.toInt(),
						getrennt = Verbindungen.getrennt(jetzt),
						pause = Verpflegungsstand.anzeige(context, speicher.werte.fahrzeit, jetzt),
						// Nur die Anzeige zählt, sonst würde jede Sekunde neu gezeichnet
						fahrzeit = null,
						reserve = Kraftreserve.anteil(jetzt)?.let { (it * 100).roundToInt() / 100.0 },
						geist = Geist.hauptseite(context),
					)
				}
				val darstellung = Einstellungen.darstellung(context)
				val verkehr = Radarverkehr.stand(System.currentTimeMillis(), Einstellungen.radarGrenze(context))
				// Kommt ein Auto, hat die Straße Vorrang
				if (verkehr.autos.isNotEmpty()) Lichtmenue.schliessen()
				val instrumente = when {
					darstellung == Darstellung.KLASSISCH -> null
					config.preview -> Instrumente.VORSCHAU.copy(farbig = darstellung == Darstellung.FARBIG)
					else -> Instrumente(Fahrtverlauf.zonenzeit(), Abbiegen.hoehenbild() ?: Fahrtverlauf.hoehenbild(), Fahrtverlauf.tempo(), Regenstreifen.stufen(System.currentTimeMillis())).let {
						if (darstellung == Darstellung.FARBIG) it.copy(farbig = true, licht = licht?.stufe, menue = licht != null && Lichtmenue.offen(System.currentTimeMillis()), verkehr = verkehr, neben = Messfeld.entries.associateWith { feld -> Einstellungen.nebenwert(context, feld) }) else it
					}
				}
				if (!config.preview) Abbiegeleiste.eigeneSeite = System.currentTimeMillis()
				val stand = Stand(werte, istNacht(context), if (config.preview) null else Abbiegen.hinweis(context), if (config.preview) null else Abbiegen.anstieg(), if (config.preview) null else Schnellzugriff.stand(context, System.currentTimeMillis()), instrumente)
				if (stand != letzterStand) {
					emitter.updateView(
						SeitenAnsicht.bauen(context, config.viewSize.first, config.viewSize.second, stand.werte, stand.nacht, klick, stand.abbiegen, stand.anstieg, anstiegKlick, stand.schnell, schnellKlicks, stand.instrumente, lichtKlicks, nebenKlicks),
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
		return karooSystem.leistung { sekunden, watt -> if (watt == null) speicher.watt.remove(sekunden) else speicher.watt[sekunden] = watt } + listOf(
			karooSystem.wert(DataType.Type.SMOOTHED_3S_AVERAGE_SPEED, DataType.Field.SMOOTHED_3S_AVERAGE_SPEED) { speicher.aendern { copy(geschwindigkeit = it) } },
			karooSystem.wert(DataType.Type.AVERAGE_SPEED, DataType.Field.AVERAGE_SPEED) { speicher.aendern { copy(schnitt = it) } },
			karooSystem.wert(DataType.Type.DISTANCE, DataType.Field.DISTANCE) { speicher.aendern { copy(strecke = it) } },
			karooSystem.wert(DataType.Type.DISTANCE_TO_DESTINATION, DataType.Field.DISTANCE_TO_DESTINATION) { speicher.aendern { copy(restStrecke = it) } },
			karooSystem.wert(DataType.Type.NORMALIZED_POWER, DataType.Field.NORMALIZED_POWER) { speicher.aendern { copy(np = it) } },
			karooSystem.wert(DataType.Type.CADENCE, DataType.Field.CADENCE) { speicher.aendern { copy(kadenz = it) } },
			karooSystem.wert(DataType.Type.AVERAGE_CADENCE, DataType.Field.AVERAGE_CADENCE) { speicher.aendern { copy(schnittKadenz = it) } },
			karooSystem.wert(DataType.Type.HEART_RATE, DataType.Field.HEART_RATE) { speicher.aendern { copy(puls = it) } },
			karooSystem.wert(DataType.Type.AVERAGE_HR, DataType.Field.AVG_HR) { speicher.aendern { copy(schnittPuls = it) } },
			karooSystem.wert(DataType.Type.ELEVATION_GAIN, DataType.Field.ELEVATION_GAIN) { speicher.aendern { copy(anstieg = it) } },
			karooSystem.wert(DataType.Type.PRESSURE_ELEVATION_CORRECTION, DataType.Field.PRESSURE_ELEVATION) { speicher.aendern { copy(hoehe = it) } },
			karooSystem.wert(DataType.Type.ELEVATION_GRADE, DataType.Field.ELEVATION_GRADE) { speicher.aendern { copy(steigung = it) } },
			karooSystem.wert(DataType.Type.ELEVATION_REMAINING, DataType.Field.ASCENT_REMAINING) { speicher.aendern { copy(restAnstieg = it) } },
			karooSystem.wert(DataType.Type.MAX_POWER, DataType.Field.MAX_POWER) { speicher.aendern { copy(maxWatt = it) } },
			karooSystem.wert(DataType.Type.MAX_HR, DataType.Field.MAX_HR) { speicher.aendern { copy(maxPuls = it) } },
			karooSystem.wert(DataType.Type.MAX_CADENCE, DataType.Field.MAX_CADENCE) { speicher.aendern { copy(maxKadenz = it) } },
			karooSystem.wert(DataType.Type.MAX_SPEED, DataType.Field.MAX_SPEED) { speicher.aendern { copy(maximum = it) } },
			karooSystem.wert(DataType.Type.TEMPERATURE, DataType.Field.TEMPERATURE) { speicher.aendern { copy(temperatur = it) } },
			karooSystem.daten(DataType.Type.SHIFTING_REAR_GEAR) { punkt ->
				val gang = (punkt?.values?.get(DataType.Field.SHIFTING_REAR_GEAR) ?: punkt?.singleValue)?.takeIf { it.isFinite() }
				// Die Gangzahl fehlt in manchen Meldungen, die letzte bekannte gilt weiter
				val gangMax = punkt?.values?.get(DataType.Field.SHIFTING_REAR_GEAR_MAX)?.takeIf { it.isFinite() }
				speicher.aendern { copy(gang = gang, gangMax = gangMax ?: this.gangMax) }
			},
			karooSystem.wert(DataType.Type.ELAPSED_TIME, DataType.Field.ELAPSED_TIME) { speicher.aendern { copy(fahrzeit = it) } },
			karooSystem.daten(DataType.Type.SHIFTING_BATTERY) { punkt ->
				speicher.schaltwerk = Akkustufe.ausStatus(punkt?.values?.get(DataType.Field.SHIFTING_BATTERY_STATUS_REAR_DERAILLEUR))
			},
			// Headwind meldet Fehler als negative Richtung
			karooSystem.headwind("headwind") { speicher.aendern { copy(windrichtung = it?.takeIf { grad -> grad >= 0 }).mitGegenwind() } },
			karooSystem.headwind("windSpeed") { speicher.aendern { copy(wind = it).mitGegenwind() } },
			karooSystem.headwind("windGusts") { speicher.aendern { copy(boeen = it) } },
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
}
