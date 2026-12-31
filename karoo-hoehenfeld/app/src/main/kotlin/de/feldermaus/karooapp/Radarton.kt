/*
 * Datei: Radarton.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.PlayBeepPattern

// Eigener Ton für Autos von hinten, damit das Radar im Karoo stumm bleiben kann
object Radarton {
	private val TOENE = mapOf(
		Radarsignal.LANGSAM to PlayBeepPattern(listOf(PlayBeepPattern.Tone(1800, 220))),
		Radarsignal.SCHNELL to PlayBeepPattern(
			listOf(
				PlayBeepPattern.Tone(2700, 150),
				PlayBeepPattern.Tone(null, 60),
				PlayBeepPattern.Tone(2700, 150),
				PlayBeepPattern.Tone(null, 60),
				PlayBeepPattern.Tone(2700, 150),
			),
		),
		Radarsignal.FREI to PlayBeepPattern(listOf(PlayBeepPattern.Tone(900, 120))),
	)

	@Volatile
	private var karoo: KarooSystemService? = null

	// Entwarnung gibt es nur, wenn vorher auch gewarnt wurde
	private var gewarnt = false

	fun starten(karooSystem: KarooSystemService) {
		karoo = karooSystem
	}

	fun beenden() {
		karoo = null
	}

	fun ton(signal: Radarsignal): PlayBeepPattern = TOENE.getValue(signal)

	// Läuft zweimal je Sekunde mit der Radarleiste
	fun takt(context: Context, jetzt: Long) {
		val signal = Radarverkehr.signal(jetzt, Einstellungen.radarGrenze(context))
		Fahrtverlauf.radar(Radarverkehr.zaehlung())
		if (signal != null && hoerbar(context, signal)) karoo?.dispatch(ton(signal))
	}

	fun hoerbar(context: Context, signal: Radarsignal): Boolean {
		if (signal == Radarsignal.FREI) return (gewarnt && Einstellungen.freiton(context)).also { gewarnt = false }
		if (!Einstellungen.radarton(context) || (signal == Radarsignal.LANGSAM && Einstellungen.radartonNurRot(context))) return false
		gewarnt = true
		return true
	}
}
