/*
 * Datei: Musik.kt
 * Version: 1.3.0
 * Geändert: 19.12.2026 14:18
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

enum class MusikAktion {
	ZURUECK,
	START,
	WEITER,
	ZUFALL,
	WIEDERHOLEN,
	LISTE_AUF,
	LISTE_ZU,
	SEITE_HOCH,
	SEITE_RUNTER,
	EINTRAG_1,
	EINTRAG_2,
	EINTRAG_3,
	EINTRAG_4,
	EINTRAG_5,
	HINWEIS,
	LEISER,
	LAUTER,
}

// Gemeinsamer Stand für das Datenfeld und das Antippen
object Musik {
	@Volatile
	private var steuerung: MusikSteuerung? = null
	private var arbeiter: ExecutorService? = null

	@Synchronized
	fun starten(context: Context, netz: Netz) {
		beenden()
		val neu = Executors.newSingleThreadExecutor()
		arbeiter = neu
		steuerung = MusikSteuerung(context.applicationContext, netz) { aufgabe ->
			try {
				neu.execute(aufgabe)
			} catch (e: RejectedExecutionException) {
				Timber.w("Musik: beendet")
			}
		}
	}

	@Synchronized
	fun beenden() {
		arbeiter?.shutdownNow()
		arbeiter = null
		steuerung = null
	}

	fun takt(sichtbar: Boolean): MusikStand = steuerung?.takt(System.currentTimeMillis(), sichtbar) ?: MusikStand()

	fun aktion(aktion: MusikAktion) {
		steuerung?.aktion(aktion, System.currentTimeMillis())
	}
}

// Zeigt jede Eingabe sofort an und schickt sie danach an Spotify
class MusikSteuerung(
	private val context: Context,
	private val netz: Netz,
	private val ausfuehren: (Runnable) -> Unit,
) {
	private var stand = MusikStand(playlists = gemerktePlaylists(), letzte = speicher().getString(LETZTE, null))
	private var naechsteAbfrage = 0L
	private var fragtAb = false
	private var fehlversuche = 0
	private var listeZeit = 0L
	private var letzteAktion: Pair<MusikAktion, Long>? = null

	// Zählt Eingaben, damit eine ältere Antwort die Anzeige nicht zurückdreht
	private var eingaben = 0

	@Synchronized
	fun takt(jetzt: Long, sichtbar: Boolean): MusikStand {
		val angemeldet = SpotifyZugang.angemeldet(context)
		if (angemeldet != stand.angemeldet) {
			stand = MusikStand(angemeldet = angemeldet, playlists = stand.playlists, letzte = stand.letzte)
			naechsteAbfrage = 0
		}
		if (sichtbar && angemeldet && !fragtAb && jetzt >= naechsteAbfrage) {
			fragtAb = true
			val nummer = eingaben
			ausfuehren(Runnable { geschuetzt { abfragen(nummer) } })
		}
		return stand
	}

	@Synchronized
	fun aktion(aktion: MusikAktion, jetzt: Long) {
		val vorher = letzteAktion
		if (aktion in UMSCHALTER && vorher != null && vorher.first == aktion && jetzt - vorher.second in 0..ENTPRELLEN_MS) return
		letzteAktion = aktion to jetzt
		val wiedergabe = stand.wiedergabe
		when (aktion) {
			MusikAktion.ZURUECK -> befehl("POST", "/me/player/previous") { copy(position = 0, zeit = jetzt) }
			MusikAktion.WEITER -> befehl("POST", "/me/player/next") { copy(position = 0, zeit = jetzt) }
			MusikAktion.START -> if (wiedergabe != null) {
				val laeuft = !wiedergabe.laeuft
				befehl("PUT", if (laeuft) "/me/player/play" else "/me/player/pause") { copy(laeuft = laeuft, position = positionUm(jetzt), zeit = jetzt) }
			}
			MusikAktion.ZUFALL -> if (wiedergabe != null) {
				befehl("PUT", "/me/player/shuffle?state=${!wiedergabe.zufall}") { copy(zufall = !zufall) }
			}
			MusikAktion.WIEDERHOLEN -> if (wiedergabe != null) {
				val neu = wiedergabe.wiederholung.naechste()
				befehl("PUT", "/me/player/repeat?state=${neu.wert}") { copy(wiederholung = neu) }
			}
			MusikAktion.LISTE_AUF -> listeOeffnen(jetzt)
			MusikAktion.LISTE_ZU -> stand = stand.copy(listeOffen = false)
			MusikAktion.SEITE_HOCH -> stand = stand.copy(seite = (stand.seite - 1).coerceAtLeast(0))
			MusikAktion.SEITE_RUNTER -> stand = stand.copy(seite = (stand.seite + 1).coerceAtMost(stand.seiten - 1))
			MusikAktion.HINWEIS -> hinweis(jetzt)
			MusikAktion.LEISER, MusikAktion.LAUTER -> Unit
			else -> stand.sichtbare.getOrNull(aktion.ordinal - MusikAktion.EINTRAG_1.ordinal)?.let { abspielen(it.adresse, jetzt) }
		}
	}

	private fun hinweis(jetzt: Long) {
		when (stand.hinweis) {
			Hinweis.NICHTS -> stand.letzte?.let { abspielen(it, jetzt) }
			Hinweis.NICHTS_OHNE -> listeOeffnen(jetzt)
			Hinweis.EMPFANG, Hinweis.GERAET -> {
				stand = stand.copy(empfang = true, geraetFehlt = false, geladen = false, wiedergabe = null)
				naechsteAbfrage = 0
			}
			else -> Unit
		}
	}

	private fun listeOeffnen(jetzt: Long) {
		val laden = stand.playlists.isEmpty() || jetzt - listeZeit > LISTE_ALT_MS
		val aktuelle = stand.playlists.indexOfFirst { it.adresse == stand.wiedergabe?.quelle }.coerceAtLeast(0)
		stand = stand.copy(listeOffen = true, seite = aktuelle / MusikStand.PRO_SEITE, listeLaedt = laden)
		if (laden) ausfuehren(Runnable { geschuetzt { listeLaden() } })
	}

	private fun abspielen(adresse: String, jetzt: Long) {
		merken(adresse)
		val name = stand.playlists.firstOrNull { it.adresse == adresse }?.name ?: "Playlist"
		val neu = (stand.wiedergabe ?: Wiedergabe("", "", true, 0, 0, jetzt)).copy(titel = name, interpret = "Wird gestartet", laeuft = true, position = 0, dauer = 0, zeit = jetzt, quelle = adresse)
		stand = stand.copy(listeOffen = false, wiedergabe = neu)
		befehl("PUT", "/me/player/play", JSONObject().put("context_uri", adresse).toString()) { this }
	}

	private fun befehl(methode: String, pfad: String, inhalt: String? = null, anzeige: Wiedergabe.() -> Wiedergabe) {
		eingaben++
		stand = stand.copy(wiedergabe = stand.wiedergabe?.anzeige())
		// Bis zur Rückfrage nach dem Befehl nicht abfragen
		naechsteAbfrage = Long.MAX_VALUE
		ausfuehren(
			Runnable {
				geschuetzt {
					var antwort = senden(methode, pfad, inhalt)
					if (antwort.status == 404) antwort = aufwecken(methode, pfad, inhalt)
					fertig(antwort)
				}
			},
		)
	}

	// Kein aktives Gerät: den Befehl gezielt an das Handy schicken
	private fun aufwecken(methode: String, pfad: String, inhalt: String?): Antwort {
		val geraete = senden("GET", "/me/player/devices")
		if (!geraete.ok) return geraete
		val id = SpotifyDaten.geraet(geraete.text) ?: return Antwort(404)
		return senden(methode, pfad + (if ('?' in pfad) "&" else "?") + "device_id=" + Uri.encode(id), inhalt)
	}

	@Synchronized
	private fun fertig(antwort: Antwort) {
		val jetzt = System.currentTimeMillis()
		when {
			antwort.keinEmpfang -> {
				stand = stand.copy(empfang = false)
				naechsteAbfrage = jetzt + FEHLER_MS
			}
			antwort.status == 404 -> {
				stand = stand.copy(geraetFehlt = true)
				naechsteAbfrage = jetzt + FEHLER_MS
			}
			else -> naechsteAbfrage = jetzt + (antwort.warten?.times(1000) ?: NACHFRAGE_MS)
		}
	}

	private fun abfragen(nummer: Int) {
		val antwort = senden("GET", "/me/player?additional_types=episode")
		val jetzt = System.currentTimeMillis()
		val neu = if (antwort.status == 200 && antwort.text.isNotBlank()) SpotifyDaten.wiedergabe(antwort.text, jetzt) else null
		synchronized(this) {
			fragtAb = false
			// Inzwischen wurde etwas angetippt, dessen Rückfrage folgt noch
			if (nummer != eingaben) return
			if (antwort.ok) {
				fehlversuche = 0
				// Solange das Handy nach einem Startversuch schläft, bleibt der Hinweis stehen
				stand = stand.copy(geladen = true, empfang = true, geraetFehlt = stand.geraetFehlt && neu == null, wiedergabe = neu)
				neu?.quelle?.takeIf { ":playlist:" in it }?.let(::merken)
				val rest = neu?.takeIf { it.laeuft && it.dauer > 0 }?.let { it.dauer - it.position + NACHFRAGE_MS }
				naechsteAbfrage = jetzt + (rest?.coerceIn(KURZ_MS, ABFRAGE_MS) ?: ABFRAGE_MS)
			} else {
				fehlversuche++
				// Ein einzelner Aussetzer soll nicht gleich gemeldet werden
				if (antwort.keinEmpfang && fehlversuche >= 2) stand = stand.copy(empfang = false)
				naechsteAbfrage = jetzt + (antwort.warten?.times(1000) ?: if (fehlversuche < 2) KURZ_MS else FEHLER_MS)
			}
		}
	}

	private fun listeLaden() {
		val liste = mutableListOf<Playlist>()
		var vollstaendig = false
		for (seite in 0 until LISTE_ANFRAGEN) {
			val antwort = senden("GET", "/me/playlists?limit=$LISTE_GROESSE&offset=${seite * LISTE_GROESSE}")
			if (!antwort.ok) break
			val (teil, weitere) = SpotifyDaten.playlists(antwort.text)
			liste += teil
			if (!weitere || seite == LISTE_ANFRAGEN - 1) {
				vollstaendig = true
				break
			}
		}
		synchronized(this) {
			stand = stand.copy(listeLaedt = false)
			if (!vollstaendig) return
			listeZeit = System.currentTimeMillis()
			stand = stand.copy(playlists = liste).let { it.copy(seite = it.seite.coerceAtMost(it.seiten - 1)) }
			val text = JSONArray(liste.map { JSONArray(listOf(it.adresse, it.name, it.titel ?: -1)) }).toString()
			speicher().edit().putString(PLAYLISTS, text).apply()
		}
	}

	private fun senden(methode: String, pfad: String, inhalt: String? = null): Antwort {
		val schluessel = SpotifyZugang.schluessel(context, netz) ?: return Antwort(0)
		val antwort = netz.senden(methode, API + pfad, kopf(schluessel), inhalt)
		if (antwort.status != 401) return antwort
		val neuer = SpotifyZugang.schluessel(context, netz, erzwingen = true) ?: return Antwort(0)
		return netz.senden(methode, API + pfad, kopf(neuer), inhalt)
	}

	private fun kopf(schluessel: String): Map<String, String> {
		return mapOf("Authorization" to "Bearer $schluessel", "Content-Type" to "application/json", "Accept-Encoding" to "gzip")
	}

	private fun geschuetzt(aufgabe: () -> Unit) {
		try {
			aufgabe()
		} catch (e: Exception) {
			Timber.w("Musik: ${e.message}")
			synchronized(this) {
				fragtAb = false
				stand = stand.copy(listeLaedt = false)
				naechsteAbfrage = System.currentTimeMillis() + FEHLER_MS
			}
		}
	}

	private fun merken(adresse: String) {
		if (adresse == stand.letzte) return
		stand = stand.copy(letzte = adresse)
		speicher().edit().putString(LETZTE, adresse).apply()
	}

	private fun gemerktePlaylists(): List<Playlist> {
		return try {
			val liste = JSONArray(speicher().getString(PLAYLISTS, null) ?: return emptyList())
			(0 until liste.length()).map { index ->
				val eintrag = liste.getJSONArray(index)
				Playlist(eintrag.getString(0), eintrag.getString(1), eintrag.getInt(2).takeIf { it >= 0 })
			}
		} catch (e: JSONException) {
			emptyList()
		}
	}

	private fun speicher() = context.getSharedPreferences("musik", Context.MODE_PRIVATE)

	private companion object {
		const val API = "https://api.spotify.com/v1"
		const val LETZTE = "letzte"
		const val PLAYLISTS = "playlists"
		const val LISTE_GROESSE = 20
		const val LISTE_ANFRAGEN = 10
		const val LISTE_ALT_MS = 10 * 60_000L
		const val ABFRAGE_MS = 20_000L
		const val FEHLER_MS = 15_000L
		const val KURZ_MS = 4_000L
		const val NACHFRAGE_MS = 1_500L
		const val ENTPRELLEN_MS = 400L
		val UMSCHALTER = setOf(MusikAktion.START, MusikAktion.ZUFALL, MusikAktion.WIEDERHOLEN)
	}
}
