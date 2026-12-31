/*
 * Datei: Windgrenzen.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context

// Ab wie viel km/h Wind die Farben wechseln. Gilt für Kopfzeile, Karte und Windstreifen.
object Windgrenzen {
	const val RUECKEN = 0
	const val GEGEN = 1
	const val STARK = 2
	const val AB = 3

	val STANDARD = intArrayOf(10, 10, 15, 3)
	private val MIN = intArrayOf(1, 1, 2, 0)
	private val MAX = intArrayOf(40, 39, 40, 15)
	private val NAMEN = arrayOf("wind_ruecken", "wind_gegen", "wind_stark", "wind_ab")

	@Volatile
	private var werte = STANDARD.copyOf()

	val ruecken: Int get() = werte[RUECKEN]
	val gegen: Int get() = werte[GEGEN]
	val stark: Int get() = werte[STARK]
	val ab: Int get() = werte[AB]

	fun wert(art: Int): Int = werte[art]

	fun laden(context: Context) {
		val speicher = speicher(context)
		werte = ordnen(IntArray(4) { speicher.getInt(NAMEN[it], STANDARD[it]) }, GEGEN)
	}

	fun aendern(context: Context, art: Int, schritt: Int) {
		val neu = werte.copyOf()
		neu[art] = neu[art] + schritt
		speichern(context, ordnen(neu, art))
	}

	fun standard(context: Context) = speichern(context, STANDARD.copyOf())

	// Rot liegt immer mindestens 1 km/h über Orange. Wer gerade verstellt wird, schiebt den anderen mit.
	fun ordnen(neu: IntArray, art: Int): IntArray {
		for (i in neu.indices) neu[i] = neu[i].coerceIn(MIN[i], MAX[i])
		if (neu[STARK] <= neu[GEGEN]) {
			if (art == STARK) neu[GEGEN] = neu[STARK] - 1 else neu[STARK] = neu[GEGEN] + 1
		}
		return neu
	}

	private fun speichern(context: Context, neu: IntArray) {
		werte = neu
		val editor = speicher(context).edit()
		for (i in neu.indices) editor.putInt(NAMEN[i], neu[i])
		editor.apply()
	}

	private fun speicher(context: Context) = context.getSharedPreferences("einstellungen", Context.MODE_PRIVATE)
}
