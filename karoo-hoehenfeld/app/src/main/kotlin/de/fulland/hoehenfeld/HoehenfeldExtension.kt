/*
 * Datei: HoehenfeldExtension.kt
 * Version: 1.11.0
 * Geändert: 19.12.2026 10:41
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState

class HoehenfeldExtension : KarooExtension("hoehenfeld", "1.11.0") {
	private val karooSystem by lazy { KarooSystemService(this) }

	@Volatile
	private var faehrt = false

	override val types: List<DataTypeImpl> by lazy {
		listOf(
			KomplettseiteDataType(karooSystem, extension),
			KartenDataType(karooSystem, extension),
			GeraeteDataType(karooSystem, extension),
			ProfilDataType(karooSystem, extension),
			MusikDataType(karooSystem, extension),
		)
	}

	override fun onCreate() {
		super.onCreate()
		karooSystem.connect()
		Abbiegen.starten(karooSystem)
		Musik.starten(this, KarooNetz(karooSystem))
		// Ohne laufende Fahrt beginnen die Timer wieder bei null
		karooSystem.addConsumer { zustand: RideState ->
			faehrt = zustand is RideState.Recording
			if (zustand is RideState.Idle) Verpflegungsstand.neueFahrt(this)
		}
		// Läuft im Hintergrund, damit der Ton auf jeder Seite kommt
		karooSystem.addConsumer(OnStreamState.StartStreaming(DataType.Type.ELAPSED_TIME)) { event: OnStreamState ->
			val fahrzeit = (event.state as? StreamState.Streaming)?.dataPoint?.values?.get(DataType.Field.ELAPSED_TIME)
			if (faehrt && Verpflegungsstand.tonFaellig(this, fahrzeit)) karooSystem.dispatch(TON)
		}
	}

	override fun onDestroy() {
		Abbiegen.beenden()
		Handy.trennen()
		Musik.beenden()
		karooSystem.disconnect()
		super.onDestroy()
	}

	private companion object {
		// Zwei kurze, ansteigende Töne
		val TON = PlayBeepPattern(
			listOf(
				PlayBeepPattern.Tone(2000, 200),
				PlayBeepPattern.Tone(null, 100),
				PlayBeepPattern.Tone(2600, 350),
			),
		)
	}
}
