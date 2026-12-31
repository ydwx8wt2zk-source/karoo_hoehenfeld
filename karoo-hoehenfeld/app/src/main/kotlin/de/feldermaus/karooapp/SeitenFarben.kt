/*
 * Datei: SeitenFarben.kt
 * Version: 1.13.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.graphics.Color

data class Farbe(val hintergrund: Int, val schrift: Int)

object SeitenFarben {
	val GRUEN = Farbe(Color.rgb(0x15, 0x80, 0x3D), Color.WHITE)
	val GELB = Farbe(Color.rgb(0xFF, 0xD2, 0x1F), Color.BLACK)
	val ORANGE = Farbe(Color.rgb(0xF5, 0x8A, 0x07), Color.BLACK)
	val ROT = Farbe(Color.rgb(0xC6, 0x28, 0x28), Color.WHITE)
	val BLAU = Farbe(Color.rgb(0x1D, 0x5F, 0xBF), Color.WHITE)

	fun normal(nacht: Boolean): Farbe {
		return if (nacht) Farbe(Color.BLACK, Color.WHITE) else Farbe(Color.WHITE, Color.BLACK)
	}

	fun linie(nacht: Boolean): Int {
		return if (nacht) Color.rgb(0x4A, 0x4A, 0x4A) else Color.rgb(0xBD, 0xBD, 0xBD)
	}

	// Hintergrund der Bereichstitel
	fun bereich(nacht: Boolean): Int = if (nacht) Color.rgb(0x2A, 0x2A, 0x2A) else Color.rgb(0xE6, 0xE6, 0xE6)

	// Glühbirne des Rücklichts
	fun licht(an: Boolean, nacht: Boolean): Int = if (!an) grau(nacht) else if (nacht) GELB.hintergrund else Color.rgb(0xC9, 0x8A, 0x00)

	// Schrift für veraltete Angaben
	fun grau(nacht: Boolean): Int = if (nacht) Color.rgb(0x8A, 0x8A, 0x8A) else Color.rgb(0x76, 0x76, 0x76)

	// Nicht gewählte Gänge
	fun gangpunkt(nacht: Boolean): Int = if (nacht) Color.rgb(0x6A, 0x6A, 0x6A) else Color.rgb(0xA8, 0xA8, 0xA8)

	// Positiv ist Gegenwind, negativ ist Rückenwind
	fun wind(gegenwind: Int?): Farbe? = when {
		gegenwind == null -> null
		gegenwind <= -Windgrenzen.ruecken -> GRUEN
		gegenwind >= Windgrenzen.stark -> ROT
		gegenwind >= Windgrenzen.gegen -> ORANGE
		else -> null
	}

	fun steigung(prozent: Double?): Farbe? = when {
		prozent == null -> null
		prozent < -2 -> BLAU
		prozent < 2 -> null
		prozent < 5 -> GRUEN
		prozent < 8 -> GELB
		prozent < 12 -> ORANGE
		else -> ROT
	}

	fun windart(art: Windart): Farbe = when (art) {
		Windart.RUECKEN -> GRUEN
		Windart.SEITE -> Farbe(flach(), Color.BLACK)
		Windart.GEGEN -> ORANGE
		Windart.STARK -> ROT
	}

	// Flache Stücke im Höhenprofil
	fun flach(): Int = Color.rgb(0x9A, 0x9A, 0x9A)

	// obergrenzen enthält das Maximum jeder Zone, beginnend mit Zone 1
	fun zone(wert: Int?, obergrenzen: List<Int>): Farbe? {
		if (wert == null || wert <= 0 || obergrenzen.isEmpty()) return null
		val index = obergrenzen.indexOfFirst { wert <= it }
		return when (if (index < 0) obergrenzen.lastIndex else index) {
			0 -> null
			1 -> BLAU
			2 -> GRUEN
			3 -> ORANGE
			else -> ROT
		}
	}

	fun pause(pause: Verpflegung?): Farbe? = when {
		pause == null -> null
		pause.quittiert -> GRUEN
		pause.faellig -> ROT
		pause.sekunden <= 120 -> ORANGE
		else -> null
	}

	// Höhenmeter pro Kilometer über die ganze Fahrt
	fun climbIndex(wert: Double?): Farbe? = when {
		wert == null || wert < 5 -> null
		wert < 10 -> GRUEN
		wert < 15 -> GELB
		wert < 20 -> ORANGE
		else -> ROT
	}

	// Für Schrift und Symbole auf normalem Hintergrund
	fun warnung(nacht: Boolean): Int = if (nacht) Color.rgb(0xFF, 0x9A, 0x1F) else Color.rgb(0xE0, 0x70, 0x00)

	// Schrift für getrennte Geräte
	fun getrennt(nacht: Boolean): Int = akkuSymbol(Akkustufe.LEER, nacht)

	// Nur das Symbol wird gefärbt, der Hintergrund bleibt normal
	fun akkuSymbol(stufe: Akkustufe?, nacht: Boolean): Int = when (stufe) {
		null -> normal(nacht).schrift
		Akkustufe.TIEF -> warnung(nacht)
		Akkustufe.LEER -> if (nacht) Color.rgb(0xFF, 0x5A, 0x4F) else Color.rgb(0xC6, 0x28, 0x28)
		else -> if (nacht) Color.rgb(0x35, 0xC4, 0x6A) else Color.rgb(0x15, 0x80, 0x3D)
	}
}
