/*
 * Datei: Einstellungen.kt
 * Version: 1.2.0
 * Geändert: 19.12.2026 10:00
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.content.SharedPreferences

object Einstellungen {
	const val SCHRITT = 1
	const val SCHRITT_LANG = 5
	const val MAXIMUM = 120
	private const val TRINKEN = "trink_minuten"
	private const val ESSEN = "ess_minuten"
	private const val TRINK_START = "trink_start"
	private const val ESS_START = "ess_start"
	private const val REICHWEITE = "profil_reichweite"

	fun trinkMinuten(context: Context): Int = speicher(context).getInt(TRINKEN, 15)

	fun essMinuten(context: Context): Int = speicher(context).getInt(ESSEN, 45)

	fun trinkenSetzen(context: Context, minuten: Int) = setzen(context, TRINKEN, minuten)

	fun essenSetzen(context: Context, minuten: Int) = setzen(context, ESSEN, minuten)

	fun trinkStart(context: Context): Long = speicher(context).getLong(TRINK_START, 0)

	fun essStart(context: Context): Long = speicher(context).getLong(ESS_START, 0)

	fun startSetzen(context: Context, trinkStart: Long, essStart: Long) {
		speicher(context).edit().putLong(TRINK_START, trinkStart).putLong(ESS_START, essStart).apply()
	}

	fun reichweite(context: Context): Reichweite = Reichweite.entries.getOrElse(speicher(context).getInt(REICHWEITE, 1)) { Reichweite.KM10 }

	fun reichweiteSetzen(context: Context, reichweite: Reichweite) {
		speicher(context).edit().putInt(REICHWEITE, reichweite.ordinal).apply()
	}

	private fun setzen(context: Context, name: String, minuten: Int) {
		speicher(context).edit().putInt(name, minuten.coerceIn(0, MAXIMUM)).apply()
	}

	private fun speicher(context: Context): SharedPreferences {
		return context.getSharedPreferences("einstellungen", Context.MODE_PRIVATE)
	}
}
