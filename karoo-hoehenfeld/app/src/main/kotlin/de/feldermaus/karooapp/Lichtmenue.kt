/*
 * Datei: Lichtmenue.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

enum class Lichtaktion {
	OEFFNEN,
	SCHLIESSEN,
	AUTO,
	AN,
	AUS,
	WEITER,
}

// Auswahl für das Rücklicht auf der Hauptseite, schließt sich nach der Wahl oder von selbst
object Lichtmenue {
	private const val OFFEN_MS = 5_000L

	@Volatile
	private var offenBis = 0L

	fun offen(jetzt: Long): Boolean = jetzt < offenBis

	fun schliessen() {
		offenBis = 0
	}

	fun aktion(aktion: Lichtaktion, jetzt: Long) {
		offenBis = if (aktion == Lichtaktion.OEFFNEN && !offen(jetzt)) jetzt + OFFEN_MS else 0
		when (aktion) {
			Lichtaktion.AUTO -> Licht.waehlen(Lichtstufe.AUTO, jetzt)
			Lichtaktion.AN -> Licht.waehlen(Lichtstufe.AN, jetzt)
			Lichtaktion.AUS -> Licht.waehlen(Lichtstufe.AUS, jetzt)
			Lichtaktion.WEITER -> Licht.weiter(jetzt)
			else -> Unit
		}
	}
}

class LichtReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		Lichtmenue.aktion(Lichtaktion.entries.getOrNull(intent.getIntExtra(AKTION, -1)) ?: return, System.currentTimeMillis())
	}

	companion object {
		private const val AKTION = "aktion"
		private const val ERSTE_NUMMER = 330

		fun klicks(context: Context): Map<Lichtaktion, PendingIntent> = Lichtaktion.entries.associateWith { aktion ->
			PendingIntent.getBroadcast(
				context,
				ERSTE_NUMMER + aktion.ordinal,
				Intent(context, LichtReceiver::class.java).putExtra(AKTION, aktion.ordinal),
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
			)
		}
	}
}
