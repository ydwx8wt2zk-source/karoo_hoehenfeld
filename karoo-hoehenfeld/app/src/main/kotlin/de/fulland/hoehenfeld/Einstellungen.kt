/*
 * Datei: Einstellungen.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 07:43
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.content.SharedPreferences

object Einstellungen {
	const val SCHRITT = 5
	const val MAXIMUM = 120
	private const val TRINKEN = "trink_minuten"
	private const val ESSEN = "ess_minuten"

	fun trinkMinuten(context: Context): Int = speicher(context).getInt(TRINKEN, 15)

	fun essMinuten(context: Context): Int = speicher(context).getInt(ESSEN, 45)

	fun trinkenSetzen(context: Context, minuten: Int) = setzen(context, TRINKEN, minuten)

	fun essenSetzen(context: Context, minuten: Int) = setzen(context, ESSEN, minuten)

	private fun setzen(context: Context, name: String, minuten: Int) {
		speicher(context).edit().putInt(name, minuten.coerceIn(0, MAXIMUM)).apply()
	}

	private fun speicher(context: Context): SharedPreferences {
		return context.getSharedPreferences("einstellungen", Context.MODE_PRIVATE)
	}
}
