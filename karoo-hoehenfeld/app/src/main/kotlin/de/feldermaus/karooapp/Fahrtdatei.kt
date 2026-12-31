/*
 * Datei: Fahrtdatei.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.DeveloperField
import io.hammerhead.karooext.models.FieldValue
import io.hammerhead.karooext.models.FitEffect
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.WriteToRecordMesg
import io.hammerhead.karooext.models.WriteToSessionMesg

// Schreibt den Climb-Index in die aufgezeichnete Fahrt, als Verlauf und als Gesamtwert
class Fahrtdatei(private val karooSystem: KarooSystemService) {
	@Volatile
	private var werte = SeitenWerte()

	@Volatile
	private var zustand: RideState = RideState.Idle
	private var letzter: Double? = null

	fun starten(emitter: Emitter<FitEffect>) {
		val consumer = listOf(
			karooSystem.wert(DataType.Type.ELEVATION_GAIN, DataType.Field.ELEVATION_GAIN) { aendern { copy(anstieg = it) } },
			karooSystem.wert(DataType.Type.DISTANCE, DataType.Field.DISTANCE) {
				aendern { copy(strecke = it) }
				if (zustand is RideState.Recording) verlauf(emitter)
			},
			karooSystem.addConsumer { neu: RideState ->
				zustand = neu
				// Der letzte Wert vor dem Beenden zählt für die ganze Fahrt
				if (neu is RideState.Paused) werte.climbIndex?.let { emitter.onNext(WriteToSessionMesg(FieldValue(FELD, it))) }
			},
		)
		emitter.setCancellable { consumer.forEach { karooSystem.removeConsumer(it) } }
	}

	@Synchronized
	private fun aendern(aenderung: SeitenWerte.() -> SeitenWerte) {
		werte = werte.aenderung()
	}

	@Synchronized
	private fun verlauf(emitter: Emitter<FitEffect>) {
		val index = werte.climbIndex ?: return
		if (index == letzter) return
		letzter = index
		val feld = FieldValue(FELD, index)
		emitter.onNext(WriteToRecordMesg(feld))
		emitter.onNext(WriteToSessionMesg(feld))
	}

	private companion object {
		// 136 steht im FIT-Format für eine Kommazahl mit 32 Bit
		val FELD = DeveloperField(0, 136, "Climb_Index", "m/km")
	}
}
