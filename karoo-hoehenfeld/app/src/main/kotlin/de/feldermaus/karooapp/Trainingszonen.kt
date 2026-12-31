/*
 * Datei: Trainingszonen.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import kotlin.math.roundToInt

// Zonen aus der eigenen maximalen Herzfrequenz und FTP, ohne Angabe gelten die des Karoo-Profils
object Trainingszonen {
	val PULSNAMEN = listOf("Erholung", "Grundlage", "Aerob", "Schwelle", "Maximal")
	val WATTNAMEN = listOf("Erholung", "Grundlage", "Tempo", "Schwelle", "VO2max", "Anaerob", "Sprint")
	private val PULS = listOf(60, 70, 80, 90, 100)

	// Leistungszonen nach Coggan, die letzte ist nach oben offen
	private val WATT = listOf(55, 75, 90, 105, 120, 150, 1000)

	fun puls(context: Context, profil: List<Int>): List<Int> = Einstellungen.maxPuls(context)?.let { grenzen(it, PULS) } ?: profil

	fun watt(context: Context, profil: List<Int>): List<Int> = Einstellungen.ftp(context)?.let { grenzen(it, WATT) } ?: profil

	private fun grenzen(wert: Int, prozent: List<Int>): List<Int> = prozent.map { (wert * it / 100.0).roundToInt() }

	// Beschriftung der Zone in der Übersicht
	fun bereich(grenzen: List<Int>, zone: Int, offen: Boolean): String = when {
		zone == 0 -> "bis ${grenzen[0]}"
		offen && zone == grenzen.lastIndex -> "ab ${grenzen[zone - 1] + 1}"
		else -> "${grenzen[zone - 1] + 1} – ${grenzen[zone]}"
	}
}
