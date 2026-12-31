/*
 * Datei: Akkuwarnung.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.os.Handler
import android.os.Looper
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.RideState

// Meldet kurz nach dem Losfahren einmal alle verbundenen Geräte mit fast leerem Akku
class Akkuwarnung(private val karooSystem: KarooSystemService) {
	private val uhr = Handler(Looper.getMainLooper())
	private val geraete = Geraetestand(karooSystem)
	private val pruefen = Runnable { pruefen() }
	private var vorher: RideState? = null

	@Synchronized
	fun fahrt(zustand: RideState) {
		// Nur beim echten Start, nicht nach einer Pause
		if (vorher is RideState.Idle && zustand is RideState.Recording) {
			geraete.starten()
			uhr.postDelayed(pruefen, WARTEN_MS)
		} else if (zustand is RideState.Idle) {
			beenden()
		}
		vorher = zustand
	}

	@Synchronized
	fun beenden() {
		uhr.removeCallbacks(pruefen)
		geraete.beenden()
	}

	@Synchronized
	private fun pruefen() {
		val text = text(geraete.liste(System.currentTimeMillis()))
		geraete.beenden()
		if (text == null) return
		Hinweisfenster.melden(InRideAlert("akku", R.drawable.ic_battery_1, "Akku fast leer", text, ANZEIGEN_MS, R.color.warnung, R.color.warnung_schrift))
	}

	companion object {
		private const val WARTEN_MS = 30_000L
		private const val ANZEIGEN_MS = 10_000L

		fun text(geraete: List<GeraeteZeile>): String? {
			return geraete.filter { it.stufe == Akkustufe.LEER }.map { it.name }.distinct().takeIf { it.isNotEmpty() }?.joinToString(", ")
		}
	}
}
