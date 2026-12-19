/*
 * Datei: HoehenfeldExtension.kt
 * Version: 1.4.0
 * Geändert: 19.12.2026 08:46
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension

class HoehenfeldExtension : KarooExtension("hoehenfeld", "1.4.0") {
	private val karooSystem by lazy { KarooSystemService(this) }

	override val types: List<DataTypeImpl> by lazy {
		listOf(
			HoehenKombiDataType(karooSystem, extension),
			KomplettseiteDataType(karooSystem, extension),
			AxsDataType(karooSystem, extension),
		)
	}

	override fun onCreate() {
		super.onCreate()
		karooSystem.connect()
	}

	override fun onDestroy() {
		karooSystem.disconnect()
		super.onDestroy()
	}
}
