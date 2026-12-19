/*
 * Datei: Wlan.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 15:59
 */
package de.fulland.hoehenfeld

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.KarooEffect
import timber.log.Timber

enum class Wlanlage(val text: String) {
	AUS("aus"),
	WECHSELT("schaltet …"),
	AN("an"),
}

// Direktes Schalten erlaubt Android nur Apps mit targetSdk bis 28, sonst öffnet sich das Einstellungsfenster
object Wlan {
	// Settings.Panel.ACTION_WIFI, gibt es ab Android 10
	private const val FENSTER = "android.settings.panel.action.WIFI"
	private const val PRUEFEN_MS = 6_000L
	private val uhr = Handler(Looper.getMainLooper())

	fun lage(context: Context): Wlanlage = when (verwaltung(context)?.wifiState) {
		WifiManager.WIFI_STATE_ENABLED -> Wlanlage.AN
		WifiManager.WIFI_STATE_ENABLING, WifiManager.WIFI_STATE_DISABLING -> Wlanlage.WECHSELT
		else -> Wlanlage.AUS
	}

	// Falsch, wenn stattdessen das Einstellungsfenster aufgeht
	@SuppressLint("MissingPermission")
	@Suppress("DEPRECATION")
	fun umschalten(context: Context, senden: (KarooEffect) -> Unit): Boolean {
		val app = context.applicationContext
		val ziel = when (lage(app)) {
			Wlanlage.AUS -> true
			Wlanlage.AN -> false
			Wlanlage.WECHSELT -> return true
		}
		val angenommen = try {
			verwaltung(app)?.setWifiEnabled(ziel) == true
		} catch (e: SecurityException) {
			Timber.w("WLAN: ${e.message}")
			false
		}
		if (!angenommen) {
			if (!fenster(app)) melden(senden)
			return false
		}
		uhr.postDelayed({ if (lage(app) == (if (ziel) Wlanlage.AUS else Wlanlage.AN)) melden(senden) }, PRUEFEN_MS)
		return true
	}

	private fun fenster(context: Context): Boolean = listOf(FENSTER, Settings.ACTION_WIFI_SETTINGS).any { name ->
		try {
			context.startActivity(Intent(name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
			true
		} catch (e: ActivityNotFoundException) {
			false
		} catch (e: SecurityException) {
			false
		}
	}

	private fun melden(senden: (KarooEffect) -> Unit) {
		senden(InRideAlert("wlan", R.drawable.ic_wifi_off, "WLAN reagiert nicht", "Bitte im Control Center schalten", 6_000, R.color.warnung, R.color.warnung_schrift))
	}

	private fun verwaltung(context: Context): WifiManager? = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
}
