/*
 * Datei: Seitendaten.kt
 * Version: 1.1.0
 * Geändert: 01.01.2027 15:48
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.SavedDevices
import io.hammerhead.karooext.models.UserProfile
import kotlin.math.roundToInt
import java.util.concurrent.ConcurrentHashMap

// Gemeinsame Messwerte für die Komplettseite und die einzelnen Datenfelder. Jeder Wert wird nur einmal abonniert.
object Seitendaten {
	class Speicher(start: SeitenWerte) {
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

	private var speicher = Speicher(SeitenWerte())
	private var abos: List<String> = emptyList()
	private var nutzer = 0
	private var system: KarooSystemService? = null

	@Synchronized
	fun anmelden(karooSystem: KarooSystemService) {
		if (nutzer++ > 0) return
		system = karooSystem
		speicher = Speicher(SeitenWerte())
		abos = abonnieren(karooSystem, speicher)
	}

	@Synchronized
	fun abmelden() {
		if (nutzer == 0 || --nutzer > 0) return
		abos.forEach { system?.abmelden(it) }
		abos = emptyList()
	}

	// Rohwerte ergänzt um Akkus, Verbindungen, Zonen und Verpflegung
	fun werte(context: Context, licht: Lichtstand?): SeitenWerte {
		val speicher = speicher
		val jetzt = System.currentTimeMillis()
		return speicher.werte.copy(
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

	private fun abonnieren(karooSystem: KarooSystemService, speicher: Speicher): List<String> {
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
			karooSystem.wind(Windquelle.RELATIV) { speicher.aendern { copy(windrichtung = it?.takeIf { grad -> grad >= 0 }).mitGegenwind() } },
			karooSystem.wind(Windquelle.STAERKE) { speicher.aendern { copy(wind = it).mitGegenwind() } },
			karooSystem.wind(Windquelle.BOEEN) { speicher.aendern { copy(boeen = it) } },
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
