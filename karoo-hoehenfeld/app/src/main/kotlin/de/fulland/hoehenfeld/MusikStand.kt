/*
 * Datei: MusikStand.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 10:09
 */
package de.fulland.hoehenfeld

import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val adresse: String, val name: String, val titel: Int?)

enum class Wiederholung(val wert: String) {
	AUS("off"),
	ALLE("context"),
	TITEL("track"),
	;

	fun naechste(): Wiederholung = entries[(ordinal + 1) % entries.size]
}

// position gilt für den Zeitpunkt zeit
data class Wiedergabe(
	val titel: String,
	val interpret: String,
	val laeuft: Boolean,
	val position: Long,
	val dauer: Long,
	val zeit: Long,
	val zufall: Boolean = false,
	val wiederholung: Wiederholung = Wiederholung.AUS,
	val quelle: String? = null,
	val geraet: String = "",
) {
	fun positionUm(jetzt: Long): Long = (if (laeuft) position + (jetzt - zeit).coerceAtLeast(0) else position).coerceIn(0, dauer.coerceAtLeast(0))
}

enum class Hinweis(val symbol: Int, val titel: String, val text: String) {
	ANMELDEN(R.drawable.ic_login, "Bei Spotify anmelden", "Einmalig in der KarooApp"),
	EMPFANG(R.drawable.ic_wifi_off, "Kein Empfang", "Musik läuft am Handy weiter"),
	GERAET(R.drawable.ic_device_mobile, "Spotify schläft", "Spotify am Handy einmal öffnen"),
	LADEN(R.drawable.ic_music, "Spotify", "Verbindung wird aufgebaut"),
	NICHTS(R.drawable.ic_music, "Nichts läuft", "Antippen startet die letzte Playlist"),
	NICHTS_OHNE(R.drawable.ic_music, "Nichts läuft", "Antippen öffnet die Playlists"),
}

data class MusikStand(
	val angemeldet: Boolean = false,
	val geladen: Boolean = false,
	val empfang: Boolean = true,
	val geraetFehlt: Boolean = false,
	val wiedergabe: Wiedergabe? = null,
	val letzte: String? = null,
	val playlists: List<Playlist> = emptyList(),
	val listeOffen: Boolean = false,
	val listeLaedt: Boolean = false,
	val seite: Int = 0,
) {
	val seiten: Int
		get() = ((playlists.size + PRO_SEITE - 1) / PRO_SEITE).coerceAtLeast(1)

	val sichtbare: List<Playlist>
		get() = playlists.drop(seite * PRO_SEITE).take(PRO_SEITE)

	val quellenName: String?
		get() = wiedergabe?.quelle?.let { quelle -> playlists.firstOrNull { it.adresse == quelle }?.name }

	val hinweis: Hinweis?
		get() = when {
			!angemeldet -> Hinweis.ANMELDEN
			!empfang -> Hinweis.EMPFANG
			geraetFehlt -> Hinweis.GERAET
			wiedergabe != null -> null
			!geladen -> Hinweis.LADEN
			letzte != null -> Hinweis.NICHTS
			else -> Hinweis.NICHTS_OHNE
		}

	companion object {
		const val PRO_SEITE = 5

		// Beispielwerte für die Seitenbearbeitung auf dem Karoo
		val VORSCHAU = MusikStand(
			angemeldet = true,
			geladen = true,
			wiedergabe = Wiedergabe("Titel des Songs", "Interpret", true, 102_000, 221_000, 0, zufall = true, quelle = "a", geraet = "iPhone"),
			playlists = listOf(
				Playlist("a", "Lange Tour", 84),
				Playlist("b", "Berge", 52),
				Playlist("c", "Intervalle", 31),
				Playlist("d", "Heimweg", 40),
				Playlist("e", "Rolle", 217),
				Playlist("f", "Ausfahrt am Sonntag mit richtig langem Namen", 1),
			),
		)
	}
}

// Liest die Antworten der Spotify-Schnittstelle
object SpotifyDaten {
	fun wiedergabe(text: String, jetzt: Long): Wiedergabe {
		val daten = JSONObject(text)
		val stueck = daten.optJSONObject("item")
		val interpreten = stueck?.optJSONArray("artists")?.objekte()?.mapNotNull { it.text("name") }?.joinToString(", ")
		return Wiedergabe(
			titel = stueck?.text("name") ?: "Spotify",
			interpret = interpreten ?: stueck?.optJSONObject("show")?.text("name").orEmpty(),
			laeuft = daten.optBoolean("is_playing"),
			position = daten.optLong("progress_ms"),
			dauer = stueck?.optLong("duration_ms") ?: 0L,
			zeit = jetzt,
			zufall = daten.optBoolean("shuffle_state"),
			wiederholung = Wiederholung.entries.firstOrNull { it.wert == daten.text("repeat_state") } ?: Wiederholung.AUS,
			quelle = daten.optJSONObject("context")?.text("uri"),
			geraet = daten.optJSONObject("device")?.text("name").orEmpty(),
		)
	}

	// Zweiter Wert: ob es eine weitere Seite gibt
	fun playlists(text: String): Pair<List<Playlist>, Boolean> {
		val daten = JSONObject(text)
		val liste = daten.optJSONArray("items")?.objekte().orEmpty().mapNotNull { eintrag ->
			val adresse = eintrag.text("uri") ?: return@mapNotNull null
			// Die Titelzahl steht je nach Stand der Schnittstelle in items oder tracks
			val inhalt = eintrag.optJSONObject("items") ?: eintrag.optJSONObject("tracks")
			Playlist(adresse, eintrag.text("name") ?: "Playlist", inhalt?.takeIf { it.has("total") }?.optInt("total"))
		}
		return liste to (daten.text("next") != null)
	}

	// Das Handy geht vor, sonst das erste steuerbare Gerät
	fun geraet(text: String): String? {
		val geraete = JSONObject(text).optJSONArray("devices")?.objekte().orEmpty().filter { !it.optBoolean("is_restricted") && it.text("id") != null }
		val gewaehlt = geraete.firstOrNull { it.optBoolean("is_active") } ?: geraete.firstOrNull { it.text("type") == "Smartphone" } ?: geraete.firstOrNull()
		return gewaehlt?.text("id")
	}

	private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }

	private fun JSONArray.objekte(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
}
