/*
 * Datei: SpotifyZugang.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import org.json.JSONException
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

// Anmeldung bei Spotify ohne Geheimnis in der App (PKCE), das Passwort sieht nur Spotify
object SpotifyZugang {
	private const val CLIENT_ID = "3783c51b5df64b6088f313750d002a59"
	private const val RUECKKEHR = "karooapp://spotify"
	private const val ANMELDEN = "https://accounts.spotify.com/authorize"
	private const val TOKEN = "https://accounts.spotify.com/api/token"
	private const val RECHTE = "user-read-playback-state user-modify-playback-state playlist-read-private playlist-read-collaborative"
	private const val VORLAUF_MS = 60_000L
	private const val ZUGRIFF = "zugriff"
	private const val ERNEUERN = "erneuern"
	private const val ABLAUF = "ablauf"
	private const val PRUEFER = "pruefer"
	private const val KENNUNG = "kennung"

	fun angemeldet(context: Context): Boolean = speicher(context).contains(ERNEUERN)

	fun abmelden(context: Context) {
		speicher(context).edit().clear().apply()
	}

	fun anmeldeAdresse(context: Context): String {
		val pruefer = zufall(48)
		val kennung = zufall(16)
		speicher(context).edit().putString(PRUEFER, pruefer).putString(KENNUNG, kennung).commit()
		return Uri.parse(ANMELDEN).buildUpon()
			.appendQueryParameter("response_type", "code")
			.appendQueryParameter("client_id", CLIENT_ID)
			.appendQueryParameter("scope", RECHTE)
			.appendQueryParameter("redirect_uri", RUECKKEHR)
			.appendQueryParameter("code_challenge_method", "S256")
			.appendQueryParameter("code_challenge", text64(MessageDigest.getInstance("SHA-256").digest(pruefer.toByteArray())))
			.appendQueryParameter("state", kennung)
			.build()
			.toString()
	}

	// Liefert bei Erfolg null, sonst einen Text für die Anzeige
	@Synchronized
	fun einloesen(context: Context, netz: Netz, code: String?, kennung: String?): String? {
		val speicher = speicher(context)
		val pruefer = speicher.getString(PRUEFER, null)
		val erwartet = speicher.getString(KENNUNG, null)
		if (code == null) return "Anmeldung abgebrochen."
		if (pruefer == null || erwartet == null || kennung != erwartet) return "Anmeldung ungültig, bitte noch einmal starten."
		speicher.edit().remove(PRUEFER).remove(KENNUNG).commit()
		val antwort = anfragen(
			netz,
			mapOf(
				"grant_type" to "authorization_code",
				"code" to code,
				"redirect_uri" to RUECKKEHR,
				"client_id" to CLIENT_ID,
				"code_verifier" to pruefer,
			),
		)
		return when {
			antwort.ok && merken(context, antwort) -> null
			antwort.keinEmpfang -> "Keine Verbindung, bitte im WLAN noch einmal versuchen."
			else -> "Spotify hat die Anmeldung abgelehnt (${antwort.status})."
		}
	}

	// Gültiger Zugriffsschlüssel oder null, wenn gerade keiner zu bekommen ist
	@Synchronized
	fun schluessel(context: Context, netz: Netz, erzwingen: Boolean = false): String? {
		val speicher = speicher(context)
		val vorhanden = speicher.getString(ZUGRIFF, null)
		if (!erzwingen && vorhanden != null && System.currentTimeMillis() < speicher.getLong(ABLAUF, 0) - VORLAUF_MS) return vorhanden
		val erneuern = speicher.getString(ERNEUERN, null) ?: return null
		val antwort = anfragen(netz, mapOf("grant_type" to "refresh_token", "refresh_token" to erneuern, "client_id" to CLIENT_ID))
		if (antwort.ok && merken(context, antwort)) return speicher.getString(ZUGRIFF, null)
		// Nur wenn Spotify den Zugang wirklich widerrufen hat, ist eine neue Anmeldung nötig
		if (antwort.status == 400 && "invalid_grant" in antwort.text) abmelden(context)
		return null
	}

	private fun anfragen(netz: Netz, felder: Map<String, String>): Antwort {
		val inhalt = felder.entries.joinToString("&") { "${it.key}=${Uri.encode(it.value)}" }
		return netz.senden("POST", TOKEN, mapOf("Content-Type" to "application/x-www-form-urlencoded"), inhalt)
	}

	private fun merken(context: Context, antwort: Antwort): Boolean {
		return try {
			val daten = JSONObject(antwort.text)
			val bearbeiten = speicher(context).edit()
				.putString(ZUGRIFF, daten.getString("access_token"))
				.putLong(ABLAUF, System.currentTimeMillis() + daten.optLong("expires_in", 3600) * 1000)
			// Spotify schickt nicht immer einen neuen Schlüssel zum Erneuern mit
			daten.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { bearbeiten.putString(ERNEUERN, it) }
			bearbeiten.commit()
		} catch (e: JSONException) {
			false
		}
	}

	private fun zufall(laenge: Int): String = text64(ByteArray(laenge).also { SecureRandom().nextBytes(it) })

	private fun text64(daten: ByteArray): String = Base64.encodeToString(daten, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

	private fun speicher(context: Context): SharedPreferences = context.getSharedPreferences("spotify", Context.MODE_PRIVATE)
}
