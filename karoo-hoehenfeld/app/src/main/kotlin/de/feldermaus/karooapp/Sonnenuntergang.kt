/*
 * Datei: Sonnenuntergang.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

// Berechnet den Sonnenuntergang aus Standort und Datum, ohne Internet
object Sonnenuntergang {
	private const val TAG_MS = 86_400_000.0
	private const val JULIAN_1970 = 2_440_587.5
	private const val JULIAN_2000 = 2_451_545.0

	// Zeitpunkt in Millisekunden, leer bei Polartag oder Polarnacht
	fun berechnen(jetzt: Long, breite: Double, laenge: Double): Long? {
		val tage = ((jetzt / TAG_MS + JULIAN_1970 - JULIAN_2000 - 0.0009 + laenge / 360)).roundToLong()
		val mittag = tage + 0.0009 - laenge / 360
		val anomalie = grad(357.5291 + 0.98560028 * mittag)
		val mitte = 1.9148 * sin(anomalie) + 0.02 * sin(2 * anomalie) + 0.0003 * sin(3 * anomalie)
		val ekliptik = grad(Math.toDegrees(anomalie) + mitte + 180 + 102.9372)
		val transit = JULIAN_2000 + mittag + 0.0053 * sin(anomalie) - 0.0069 * sin(2 * ekliptik)
		val deklinationSinus = sin(ekliptik) * sin(grad(23.44))
		val deklination = asin(deklinationSinus)
		val phi = grad(breite)
		val winkel = (sin(grad(-0.833)) - sin(phi) * deklinationSinus) / (cos(phi) * cos(deklination))
		if (winkel < -1 || winkel > 1) return null
		val untergang = transit + Math.toDegrees(acos(winkel)) / 360
		return ((untergang - JULIAN_1970) * TAG_MS).roundToLong()
	}

	// Wahr, solange die Sonne unter dem Horizont steht
	fun istDunkel(jetzt: Long, breite: Double, laenge: Double): Boolean {
		val tage = jetzt / TAG_MS + JULIAN_1970 - JULIAN_2000
		val anomalie = grad(357.5291 + 0.98560028 * tage)
		val mitte = 1.9148 * sin(anomalie) + 0.02 * sin(2 * anomalie) + 0.0003 * sin(3 * anomalie)
		val ekliptik = grad(Math.toDegrees(anomalie) + mitte + 180 + 102.9372)
		val schiefe = grad(23.44)
		val deklination = asin(sin(ekliptik) * sin(schiefe))
		val rektaszension = atan2(sin(ekliptik) * cos(schiefe), cos(ekliptik))
		val stunde = grad(280.16 + 360.9856235 * tage + laenge) - rektaszension
		val phi = grad(breite)
		return asin(sin(phi) * sin(deklination) + cos(phi) * cos(deklination) * cos(stunde)) < grad(-0.833)
	}

	private fun grad(wert: Double): Double = wert * PI / 180
}
