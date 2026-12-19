/*
 * Datei: HoehenfeldExtension.kt
 * Version: 1.5.0
 * Geändert: 19.12.2026 08:59
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.models.RideState

class HoehenfeldExtension : KarooExtension("hoehenfeld", "1.5.0") {
	private val karooSystem by lazy { KarooSystemService(this) }

	override val types: List<DataTypeImpl> by lazy {
		listOf(
			HoehenKombiDataType(karooSystem, extension),
			KomplettseiteDataType(karooSystem, extension),
			AxsDataType(karooSystem, extension),
			KartenDataType(karooSystem, extension),
		)
	}

	override fun onCreate() {
		super.onCreate()
		karooSystem.connect()
		// Ohne laufende Fahrt beginnen die Timer wieder bei null
		karooSystem.addConsumer { zustand: RideState ->
			if (zustand is RideState.Idle) Verpflegungsstand.neueFahrt(this)
		}
	}

	override fun onDestroy() {
		karooSystem.disconnect()
		super.onDestroy()
	}
}
