/*
 * Datei: AnstiegReceiver.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Wechselt im Anstieg zwischen dem Anstieg und Strecke mit Schnitt, sonst den Geist
class AnstiegReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		// Außerhalb eines Anstiegs wechselt der Tipp den Geist, wenn er auf der Hauptseite steht
		if (!Abbiegen.anstiegUmschalten() && Geist.hauptseite(context) != null) Geist.weiter(context)
	}

	companion object {
		fun klick(context: Context): PendingIntent {
			return PendingIntent.getBroadcast(
				context,
				3,
				Intent(context, AnstiegReceiver::class.java),
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
			)
		}
	}
}
