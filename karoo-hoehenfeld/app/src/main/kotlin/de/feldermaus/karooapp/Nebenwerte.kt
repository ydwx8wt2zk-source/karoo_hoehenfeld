/*
 * Datei: Nebenwerte.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

enum class Messfeld {
	WATT,
	KADENZ,
	PULS,
}

// Was unter der großen Zahl steht, Antippen des Felds schaltet weiter
enum class Nebenwert {
	SCHNITT,
	MAXIMUM,
	AUS,
	;

	fun naechster(): Nebenwert = entries[(ordinal + 1) % entries.size]
}

class NebenwertReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		Einstellungen.nebenwertWeiter(context, Messfeld.entries.getOrNull(intent.getIntExtra(FELD, -1)) ?: return)
	}

	companion object {
		private const val FELD = "feld"
		private const val ERSTE_NUMMER = 340

		fun klicks(context: Context): Map<Messfeld, PendingIntent> = Messfeld.entries.associateWith { feld ->
			PendingIntent.getBroadcast(
				context,
				ERSTE_NUMMER + feld.ordinal,
				Intent(context, NebenwertReceiver::class.java).putExtra(FELD, feld.ordinal),
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
			)
		}
	}
}
