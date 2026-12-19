/*
 * Datei: GruppeTest.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 16:51
 */
package de.fulland.hoehenfeld

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GruppeTest {
	private val context = RuntimeEnvironment.getApplication()
	private val anfragen = mutableListOf<JSONObject>()
	private var antwort: (JSONObject) -> Antwort = { antworten() }
	private val netz = object : Netz {
		override fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort {
			val anfrage = JSONObject(inhalt!!)
			anfragen += anfrage
			return antwort(anfrage)
		}
	}

	private fun antworten(letzte: Long = 100, nachrichten: String = "[]", eigene: String = "[]", mitglieder: List<String> = listOf("Jana"), gesendet: Long? = null): Antwort {
		return Antwort(200, """{"letzte":$letzte,"nachrichten":$nachrichten,"eigene":$eigene,"mitglieder":${JSONArray(mitglieder)},"gesendet":$gesendet}""")
	}

	private fun dienst(): Gruppendienst {
		Gruppeneinstellung.setzen(context, "Martin", "abcd2345")
		return Gruppendienst(context, netz)
	}

	@Test
	fun sendenUndBestaetigung() {
		val dienst = dienst()
		dienst.eigenerOrt = Ort(51.9, 8.38, 0.0)
		antwort = { antworten(101, gesendet = 101) }
		assertEquals(listOf("Gesendet"), dienst.senden(Nachricht.STURZ, 0).map { it.titel })
		val anfrage = anfragen.single()
		assertEquals(listOf("ABCD2345", "Martin", "senden", "sturz"), listOf("code", "name", "aktion", "art").map { anfrage.getString(it) })
		assertEquals(51.9, anfrage.getDouble("lat"), 0.0)
		antwort = { antworten(101, eigene = """[{"id":101,"art":"sturz","angekommen":["Jana"]}]""") }
		assertEquals(listOf("Bin gestürzt: bei Jana"), dienst.abgleichen(15_000).map { it.text })
		assertTrue(dienst.abgleichen(30_000).isEmpty())
		assertFalse(anfragen.last().has("aktion"))
		assertEquals(101L, anfragen.last().getLong("seit"))
	}

	@Test
	fun empfangen() {
		val dienst = dienst()
		dienst.eigenerOrt = Ort(51.9, 8.38, 90.0)
		antwort = {
			antworten(
				105,
				"""[{"id":102,"name":"Jana","art":"hunger","lat":null,"lng":null,"alter":900},{"id":103,"name":"Peter","art":"sturz","lat":51.9,"lng":8.3625,"alter":600},
				{"id":104,"name":"Jana","art":"klo","lat":null,"lng":null,"alter":5},{"id":105,"name":"Jana","art":"unbekannt","alter":1}]""",
			)
		}
		val meldungen = dienst.abgleichen(1_000_000)
		// Alte Nachrichten fallen beim ersten Abruf weg, ein Sturz nicht
		assertEquals(listOf("Peter", "Jana"), meldungen.map { it.titel })
		assertEquals("Bin gestürzt\n1.2 km hinter dir\nvor 10 Min.", meldungen[0].text)
		assertEquals("Ich muss aufs Klo", meldungen[1].text)
		assertEquals("Peter", dienst.treffpunkt?.name)
		assertEquals(400_000L, dienst.treffpunkt?.zeit)
	}

	@Test
	fun ohneEmpfang() {
		val dienst = dienst()
		antwort = { Antwort(0) }
		assertEquals(listOf("Kein Empfang"), dienst.senden(Nachricht.HUNGER, 0).map { it.titel })
		assertTrue(dienst.abgleichen(15_000).isEmpty())
		antwort = { antworten(gesendet = 7, mitglieder = emptyList()) }
		assertEquals(listOf("Ich hab Hunger. Gerade ist niemand erreichbar."), dienst.abgleichen(30_000).map { it.text })
		antwort = { Antwort(0) }
		dienst.senden(Nachricht.KLO, 40_000)
		assertEquals(listOf("Nicht gesendet"), dienst.abgleichen(700_000).map { it.titel })
		antwort = { Antwort(400, """{"fehler":"Zu viele Nachrichten."}""") }
		assertEquals(listOf("Zu viele Nachrichten."), dienst.senden(Nachricht.KLO, 800_000).map { it.text })
		assertEquals("Zu viele Nachrichten.", dienst.pruefen(800_000))
		antwort = { antworten() }
		assertEquals("Verbunden. Dabei: Jana", dienst.pruefen(800_000))
	}

	@Test
	fun lage() {
		val eigen = Ort(51.9, 8.38, 90.0)
		assertNull(Lage.text(null, eigen))
		assertEquals("Ganz in deiner Nähe", Lage.text(eigen, Ort(51.9002, 8.38)))
		assertEquals("300 m links von dir", Lage.text(eigen, Ort(51.9027, 8.38)))
		assertEquals("300 m rechts von dir", Lage.text(eigen, Ort(51.8973, 8.38)))
		assertEquals("300 m vor dir", Lage.text(eigen, Ort(51.9, 8.3844)))
		assertEquals("300 m entfernt", Lage.text(eigen.copy(kurs = null), Ort(51.9, 8.3844)))
	}

	@Test
	fun sturzZweimalTippen() {
		dienst()
		Schnellzugriff.aktion(context, SchnellAktion.OEFFNEN, 1_000)
		Schnellzugriff.aktion(context, SchnellAktion.NACHRICHT, 2_000)
		assertEquals(true, Schnellzugriff.stand(context, 2_500)?.nachrichten)
		Schnellzugriff.aktion(context, SchnellAktion.STURZ, 3_000)
		assertEquals(true, Schnellzugriff.stand(context, 3_500)?.bestaetigen)
		assertEquals(false, Schnellzugriff.stand(context, 11_500)?.bestaetigen)
		Schnellzugriff.aktion(context, SchnellAktion.STURZ, 12_000)
		assertEquals(true, Schnellzugriff.stand(context, 12_500)?.bestaetigen)
		Schnellzugriff.aktion(context, SchnellAktion.STURZ, 13_000)
		assertNull(Schnellzugriff.stand(context, 13_500))
		Schnellzugriff.aktion(context, SchnellAktion.OEFFNEN, 14_000)
		assertEquals(false, Schnellzugriff.stand(context, 14_500)?.nachrichten)
	}

	@Test
	fun code() {
		assertTrue((1..50).all { Regex("[A-Z2-9]{8}").matches(Gruppeneinstellung.neuerCode()) })
		assertEquals(Gruppeneinstellung.geraet(context), Gruppeneinstellung.geraet(context))
		assertTrue(Regex("[a-f0-9]{32}").matches(Gruppeneinstellung.geraet(context)))
	}
}
