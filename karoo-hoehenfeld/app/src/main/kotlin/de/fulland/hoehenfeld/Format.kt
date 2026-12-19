/*
 * Datei: Format.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 07:40
 */
package de.fulland.hoehenfeld

import java.util.Locale
import kotlin.math.roundToLong

object Format {
	const val LEER = "–"

	fun ganz(wert: Double?): String {
		return endlich(wert)?.roundToLong()?.toString()?.replace('-', '−') ?: LEER
	}

	fun komma(wert: Double?): String {
		val gerundet = endlich(wert)?.let { (it * 10).roundToLong() / 10.0 } ?: return LEER
		return String.format(Locale.getDefault(), "%.1f", gerundet).replace('-', '−')
	}

	fun kilometer(meter: Double?): String = komma(meter?.div(1000))

	private fun endlich(wert: Double?): Double? = wert?.takeIf { it.isFinite() }
}
