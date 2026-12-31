/*
 * Datei: SeitenWerte.kt
 * Version: 1.14.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import kotlin.math.cos
import kotlin.math.roundToLong

enum class Akkustufe(val text: String, val symbol: Int) {
	VOLL("Voll", R.drawable.ic_akku_4),
	GUT("Gut", R.drawable.ic_akku_3),
	OK("OK", R.drawable.ic_akku_2),
	TIEF("Tief", R.drawable.ic_akku_1),
	LEER("Leer", R.drawable.ic_akku_0),
	;

	companion object {
		// Reihenfolge entspricht BatteryStatus im Karoo-SDK
		fun ausStatus(status: Double?): Akkustufe? {
			return status?.takeIf { it.isFinite() }?.let { entries.getOrNull(it.toInt()) }
		}
	}
}

data class SeitenWerte(
	val geschwindigkeit: Double? = null,
	val schnitt: Double? = null,
	val windrichtung: Double? = null,
	val gegenwind: Double? = null,
	val wind: Double? = null,
	val boeen: Double? = null,
	val strecke: Double? = null,
	val restStrecke: Double? = null,
	val watt: Double? = null,
	val np: Double? = null,
	val kadenz: Double? = null,
	val schnittKadenz: Double? = null,
	val puls: Double? = null,
	val schnittPuls: Double? = null,
	val anstieg: Double? = null,
	val hoehe: Double? = null,
	val steigung: Double? = null,
	val restAnstieg: Double? = null,
	val maximum: Double? = null,
	val temperatur: Double? = null,
	val gang: Double? = null,
	val gangMax: Double? = null,
	val axsTeile: List<AkkuTeil> = emptyList(),
	val radarAkku: Akkustufe? = null,
	val fahrzeit: Double? = null,
	val pause: Verpflegung? = null,
	val pulsZonen: List<Int> = emptyList(),
	val wattZonen: List<Int> = emptyList(),
	val getrennt: Set<Bereich> = emptySet(),
	val aus: Set<Bereich> = emptySet(),
	// null, solange das Rücklicht nichts meldet
	val lichtAn: Boolean? = null,
	val kalorien: Int? = null,
	val wattSekunden: Int = 10,
	val maxWatt: Double? = null,
	val reserve: Double? = null,
	val geist: Geiststand? = null,
	val maxPuls: Double? = null,
	val maxKadenz: Double? = null,
) {
	// Höhenmeter pro Kilometer, erst ab 1 km aussagekräftig
	val climbIndex: Double?
		get() {
			val meter = strecke?.takeIf { it >= 1000 } ?: return null
			return anstieg?.let { (it / (meter / 1000) * 10).roundToLong() / 10.0 }
		}

	// Das Bauteil mit dem niedrigsten Akkustand
	val axsSchwaechstes: AkkuTeil?
		get() = axsTeile.maxByOrNull { it.stufe.ordinal }

	// Aus Richtung und Stärke gerechnet, damit Pfeil und Zahl immer zusammenpassen
	fun mitGegenwind(): SeitenWerte {
		if (windrichtung == null || wind == null) return copy(gegenwind = null)
		return copy(gegenwind = -cos(Math.toRadians(windrichtung)) * wind)
	}

	companion object {
		// Beispielwerte für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = SeitenWerte(
			geschwindigkeit = 31.4 / 3.6,
			schnitt = 27.2 / 3.6,
			windrichtung = 12.0,
			gegenwind = -12.0,
			wind = 14.0,
			boeen = 26.0,
			strecke = 42_600.0,
			restStrecke = 35_800.0,
			watt = 182.0,
			np = 195.0,
			kadenz = 88.0,
			schnittKadenz = 84.0,
			puls = 134.0,
			schnittPuls = 131.0,
			anstieg = 312.0,
			hoehe = 148.0,
			steigung = 0.8,
			restAnstieg = 640.0,
			maximum = 48.3 / 3.6,
			temperatur = 19.0,
			gang = 8.0,
			gangMax = 13.0,
			kalorien = 523,
			axsTeile = AkkuTeile.vorschau(),
			radarAkku = Akkustufe.VOLL,
			maxWatt = 612.0,
			maxPuls = 173.0,
			maxKadenz = 112.0,
			lichtAn = true,
			pause = Verpflegung.naechste(239_000.0, 15, 45),
			pulsZonen = listOf(110, 128, 145, 162, 190),
			wattZonen = listOf(140, 190, 230, 290, 340, 400, 2000),
		)
	}
}
