/*
 * Datei: AnstiegReceiver.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 11:36
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Wechselt im Anstieg zwischen dem Anstieg und Strecke mit Schnitt
class AnstiegReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		Abbiegen.anstiegUmschalten()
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
