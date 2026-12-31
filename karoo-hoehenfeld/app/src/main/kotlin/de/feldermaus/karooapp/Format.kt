/*
 * Datei: Format.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import java.util.Locale
import kotlin.math.roundToLong

object Format {
	const val LEER = "–"

	fun ganz(wert: Double?): String {
		return endlich(wert)?.roundToLong()?.toString()?.replace('-', '−') ?: LEER
	}

	fun dezimal(wert: Double?): String {
		val gerundet = endlich(wert)?.let { (it * 10).roundToLong() / 10.0 } ?: return LEER
		return String.format(Locale.ROOT, "%.1f", gerundet).replace('-', '−')
	}

	fun kilometer(meter: Double?): String = dezimal(meter?.div(1000))

	private fun endlich(wert: Double?): Double? = wert?.takeIf { it.isFinite() }
}
