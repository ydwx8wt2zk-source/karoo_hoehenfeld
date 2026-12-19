/*
 * Datei: MusikTest.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 10:07
 */
package de.fulland.hoehenfeld

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusikTest {
	private class Anfrage(val methode: String, val adresse: String, val kopf: Map<String, String>, val inhalt: String?)

	private class TestNetz : Netz {
		val anfragen = mutableListOf<Anfrage>()
		var antworten: (Anfrage) -> Antwort = { Antwort(204) }

		override fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort {
			val anfrage = Anfrage(methode, adresse, kopf, inhalt)
			anfragen += anfrage
			if ("api/token" in adresse) return Antwort(200, """{"access_token":"zugriff${anfragen.size}","expires_in":3600,"refresh_token":"neu"}""")
			return antworten(anfrage)
		}
	}

	private val context = RuntimeEnvironment.getApplication()
	private val netz = TestNetz()
	private val lied = """{"is_playing":true,"progress_ms":60000,"shuffle_state":true,"repeat_state":"context",
		"device":{"name":"iPhone"},"context":{"uri":"spotify:playlist:2"},
		"item":{"name":"Lied","duration_ms":200000,"artists":[{"name":"A"},{"name":"B"}]}}"""
	private val listen = """{"next":null,"items":[{"uri":"spotify:playlist:1","name":"Eins","tracks":{"total":7}},null,
		{"uri":"spotify:playlist:2","name":"Zwei","items":{"total":8}}]}"""

	private fun anmelden() {
		val adresse = Uri.parse(SpotifyZugang.anmeldeAdresse(context))
		assertEquals("karooapp://spotify", adresse.getQueryParameter("redirect_uri"))
		assertEquals(43, adresse.getQueryParameter("code_challenge")?.length)
		assertNull(SpotifyZugang.einloesen(context, netz, "code", adresse.getQueryParameter("state")))
		netz.anfragen.clear()
	}

	private fun steuerung() = MusikSteuerung(context, netz) { it.run() }

	private val jetzt: Long
		get() = System.currentTimeMillis()

	@Test
	fun anmeldung() {
		assertFalse(SpotifyZugang.angemeldet(context))
		assertEquals(Hinweis.ANMELDEN, steuerung().takt(jetzt, true).hinweis)
		SpotifyZugang.anmeldeAdresse(context)
		assertTrue(SpotifyZugang.einloesen(context, netz, "code", "falsch") != null)
		assertTrue(netz.anfragen.isEmpty())
		anmelden()
		assertTrue(SpotifyZugang.angemeldet(context))
	}

	@Test
	fun wiedergabeUndTasten() {
		anmelden()
		netz.antworten = { if (it.methode == "GET") Antwort(200, lied) else Antwort(204) }
		val musik = steuerung()
		musik.takt(jetzt, false)
		assertTrue(netz.anfragen.isEmpty())
		musik.takt(jetzt, true)
		val w = musik.takt(jetzt, true).wiedergabe!!
		assertEquals(1, netz.anfragen.size)
		assertEquals("Bearer zugriff1", netz.anfragen[0].kopf["Authorization"])
		assertEquals(listOf("Lied", "A, B", "iPhone"), listOf(w.titel, w.interpret, w.geraet))
		assertEquals(Wiederholung.ALLE, w.wiederholung)
		assertEquals(65_000L, w.positionUm(w.zeit + 5_000))

		val zeit = jetzt
		musik.aktion(MusikAktion.START, zeit)
		musik.aktion(MusikAktion.START, zeit + 100)
		assertEquals("https://api.spotify.com/v1/me/player/pause", netz.anfragen.last().adresse)
		assertEquals(2, netz.anfragen.size)
		assertFalse(musik.takt(jetzt, true).wiedergabe!!.laeuft)
		musik.aktion(MusikAktion.WIEDERHOLEN, zeit)
		assertTrue(netz.anfragen.last().adresse.endsWith("repeat?state=track"))
		musik.aktion(MusikAktion.ZUFALL, zeit)
		assertTrue(netz.anfragen.last().adresse.endsWith("shuffle?state=false"))
		// Nach dem Befehl kommt die Rückfrage
		assertTrue(musik.takt(jetzt + 2_000, true).wiedergabe != null)
		assertEquals("GET", netz.anfragen.last().methode)
	}

	@Test
	fun playlists() {
		anmelden()
		netz.antworten = { if ("playlists" in it.adresse) Antwort(200, listen) else if (it.methode == "GET") Antwort(200, lied) else Antwort(204) }
		val musik = steuerung()
		musik.takt(jetzt, true)
		musik.aktion(MusikAktion.LISTE_AUF, jetzt)
		val stand = musik.takt(jetzt, true)
		assertEquals(listOf(7, 8), stand.sichtbare.map { it.titel })
		assertEquals("Zwei", stand.quellenName)
		musik.aktion(MusikAktion.EINTRAG_3, jetzt)
		assertTrue(musik.takt(jetzt, true).listeOffen)
		musik.aktion(MusikAktion.EINTRAG_1, jetzt)
		assertTrue("spotify:playlist:1" in netz.anfragen.last().inhalt!!.replace("\\", ""))
		assertFalse(musik.takt(jetzt, true).listeOffen)
		// Playlists und letzte Auswahl bleiben nach einem Neustart erhalten
		val neu = steuerung().takt(jetzt, false)
		assertEquals(2, neu.playlists.size)
		assertEquals("spotify:playlist:1", neu.letzte)
	}

	@Test
	fun schlafendesHandyUndKeinEmpfang() {
		anmelden()
		var geraete = """{"devices":[{"id":"mac","type":"Computer"},{"id":"handy","type":"Smartphone"}]}"""
		netz.antworten = {
			when {
				"devices" in it.adresse -> Antwort(200, geraete)
				it.methode == "GET" -> Antwort(204)
				"device_id" in it.adresse -> Antwort(204)
				else -> Antwort(404)
			}
		}
		context.getSharedPreferences("musik", 0).edit().putString("letzte", "spotify:playlist:9").apply()
		val musik = steuerung()
		musik.takt(jetzt, true)
		assertEquals(Hinweis.NICHTS, musik.takt(jetzt, true).hinweis)
		musik.aktion(MusikAktion.HINWEIS, jetzt)
		assertTrue(netz.anfragen.last().adresse.endsWith("play?device_id=handy"))
		geraete = """{"devices":[]}"""
		musik.aktion(MusikAktion.START, jetzt)
		assertEquals(Hinweis.GERAET, musik.takt(jetzt, true).hinweis)

		netz.antworten = { Antwort(0) }
		musik.aktion(MusikAktion.HINWEIS, jetzt)
		musik.takt(jetzt, true)
		assertEquals(Hinweis.LADEN, musik.takt(jetzt, true).hinweis)
		musik.takt(jetzt + 5_000, true)
		assertEquals(Hinweis.EMPFANG, musik.takt(jetzt, true).hinweis)
	}

	@Test
	fun gepackteAntwort() {
		val daten = ByteArrayOutputStream().also { aus -> GZIPOutputStream(aus).use { it.write("Größe".toByteArray()) } }.toByteArray()
		assertEquals("Größe", KarooNetz.entpacken(daten))
		assertEquals("Größe", KarooNetz.entpacken("Größe".toByteArray()))
		assertEquals("", KarooNetz.entpacken(ByteArray(0)))
	}
}
