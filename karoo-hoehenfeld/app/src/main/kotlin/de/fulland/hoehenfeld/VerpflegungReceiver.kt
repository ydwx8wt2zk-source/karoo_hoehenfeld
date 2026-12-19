/*
 * Datei: VerpflegungReceiver.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 08:56
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Wird beim Antippen des Timers auf der Komplettseite ausgelöst
class VerpflegungReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		Verpflegungsstand.antippen(context, System.currentTimeMillis())
	}

	companion object {
		fun klick(context: Context): PendingIntent {
			return PendingIntent.getBroadcast(
				context,
				0,
				Intent(context, VerpflegungReceiver::class.java),
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
			)
		}
	}
}
