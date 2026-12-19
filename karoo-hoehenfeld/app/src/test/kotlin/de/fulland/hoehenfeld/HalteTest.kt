/*
 * Datei: HalteTest.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 19:56
 */
package de.fulland.hoehenfeld

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.file.Files
import java.util.Calendar
import java.util.GregorianCalendar
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HalteTest {
	// Samstag, 19.12.2026
	private fun zeit(stunde: Int, minute: Int = 0, tag: Int = 19, monat: Int = 12): Calendar = GregorianCalendar(2026, monat - 1, tag, stunde, minute)

	private fun angabe(text: String, jetzt: Calendar, ankunft: Int = 10) = Oeffnungszeiten.angabe(text, jetzt, ankunft)

	@Test
	fun oeffnungszeiten() {
		val laden = "Mo-Fr 06:30-18:00; Sa 07:00-13:00; Su,PH 08:00-11:00"
		assertEquals(Zeitangabe("offen bis 13:00", Zeitton.GRUEN, true), angabe(laden, zeit(10)))
		assertEquals(Zeitangabe("schließt in 20 Min.", Zeitton.ORANGE, true), angabe(laden, zeit(12, 40)))
		assertEquals(Zeitangabe("schließt in 20 Min.", Zeitton.ORANGE, false), angabe(laden, zeit(12, 40), 40))
		assertEquals(Zeitangabe("schließt um 13:00", Zeitton.ORANGE, false), angabe(laden, zeit(10), 200))
		assertEquals(Zeitangabe("geschlossen", Zeitton.ROT, false), angabe(laden, zeit(14)))
		assertEquals(Zeitangabe("öffnet um 7:00", Zeitton.ROT, false), angabe(laden, zeit(6)))
		assertEquals(Zeitangabe("öffnet um 7:00", Zeitton.GRUEN, true), angabe(laden, zeit(6, 50), 30))
		assertEquals("offen bis 11:00", angabe(laden, zeit(9, tag = 25)).text)
		assertEquals("immer offen", angabe("24/7", zeit(3)).text)
		// Ergänzende Tage nach einem Komma, Mittagspause und Leerzeichen
		assertEquals("offen bis 16:00", angabe("Mo - Fr 08:00-12:00, 14:00-18:00, Sa 09:00-16:00", zeit(10)).text)
		assertEquals("öffnet um 14:00", angabe("Mo-Sa 08:00-12:00,14:00-18:00", zeit(13)).text)
		assertEquals("offen bis 2:00", angabe("Mo-Su 17:00-02:00", zeit(1)).text)
		assertEquals("geschlossen", angabe("Mo-Fr 08:00-18:00", zeit(10)).text)
		assertEquals("geschlossen", angabe("Mo-Su 08:00-18:00; Sa off", zeit(10)).text)
	}

	@Test
	fun unklareZeiten() {
		for (text in listOf("", "sunrise-sunset", "Apr-Oct: Mo-Su 10:00-18:00", "Mo-Fr 08:00-18:00 \"nach Absprache\"", "Mo-Fr 08:00+", "Mo-Sa 08:00-12:00 || on")) {
			assertNull(text, angabe(text, zeit(10)).offen)
		}
		// Ohne Angabe zum Feiertag
		assertNull(angabe("Mo-Sa 08:00-18:00", zeit(10, tag = 25)).offen)
		assertTrue(Oeffnungszeiten.feiertag(GregorianCalendar(2027, 2, 26)))
		assertTrue(Oeffnungszeiten.feiertag(GregorianCalendar(2027, 4, 6)))
		assertFalse(Oeffnungszeiten.feiertag(zeit(10)))
	}

	// Gerade nach Norden, ein Hundertstel Grad sind 1112 Meter
	private val strecke = Strecke((0..40).map { 51.8 + it / 100.0 to 8.4 }, null)

	private val antwort = """
		C|51.82000|8.40300|Café am Markt|Mo-Su 09:00-18:00
		B|51.85000|8.40000|Bäckerei|Mo-Fr 06:00-18:00
		T|51.86000|8.40000||
		X|51.81000|8.40000|Neue Art|
		F|51.87000|8.40050|Waldfriedhof|
		M|51.83000|8.50000|Zu weit weg|
		B|51.88000|8.40000|Backstube|24/7
	""".trimIndent()

	@Test
	fun auswertung() {
		val orte = Haltesuche.lesen(antwort)
		assertEquals(listOf("Café am Markt", "Bäckerei", "WC", "Waldfriedhof", "Zu weit weg", "Backstube"), orte.map { it.name })
		assertEquals(emptyList<Haltort>(), Haltesuche.lesen(""))
		val voraus = Haltesuche.voraus(Haltesuche.anRoute(orte, strecke, 600), 1_112.0, zeit(10))
		assertEquals(listOf("Café am Markt", "Bäckerei", "WC", "Waldfriedhof", "Backstube"), voraus.map { it.ort.name })
		assertEquals(1_112.0, voraus.first().meter, 5.0)
		assertEquals("200 m abseits", voraus.first().lage)
		assertEquals("an der Route", voraus[1].lage)
		assertEquals("im Winter oft abgestellt", voraus[3].zeit.text)
		// Die geschlossene Bäckerei macht Platz für die offene dahinter
		assertEquals(listOf("Café am Markt", "WC", "Waldfriedhof", "Backstube"), Haltesuche.auswahl(voraus, Haltesorte.entries.toSet(), 4).map { it.ort.name })
		assertEquals(listOf("Bäckerei", "Backstube"), Haltesuche.auswahl(voraus, setOf(Haltesorte.BAECKER), 5).map { it.ort.name })
		// Vorbeigefahren
		assertEquals("Bäckerei", Haltesuche.voraus(Haltesuche.anRoute(orte, strecke, 600), 3_000.0, zeit(10)).first().ort.name)
		val umkreis = Haltesuche.umkreis(orte, 51.82 to 8.39, 0.0, zeit(10)).first()
		assertEquals(90, umkreis.richtung)
		assertEquals(894.0, umkreis.meter, 5.0)
		assertEquals(0, Haltesuche.umkreis(orte, 51.82 to 8.39, 90.0, zeit(10)).first().richtung)
	}

	@Test
	fun hinUndZurueck() {
		val wende = Strecke(((0..10) + (9 downTo 0)).map { 51.8 + it / 100.0 to 8.4 }, null)
		val passagen = wende.passagen(51.82 to 8.401, 500.0)
		assertEquals(listOf(2_224, 20_015), passagen.map { it.stelle.roundToInt() })
	}

	private class Testnetz(var antwort: (String) -> Antwort) : Netz {
		val anfragen = mutableListOf<String>()

		override fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort {
			anfragen += adresse.removePrefix(Halteladen.ADRESSE)
			return antwort(anfragen.last())
		}
	}

	@Test
	fun kacheln() {
		assertEquals("519/41.txt", Kachel.von(51.91, 8.38).name)
		assertEquals("-1/-1.txt", Kachel.von(-0.05, -0.1).name)
		assertEquals(listOf(Kachel(518, 42)), Kachel.rund(51.85 to 8.5, 2_000.0))
		assertEquals(Kachel(518, 42), Kachel.rund(51.85 to 8.5, 20_000.0).first())
		// Genau auf der Grenze zwischen zwei Spalten, von Süden nach Norden
		assertEquals(listOf(517, 518, 519, 520, 521, 522), Halteladen.anRoute(strecke, 0.0, 600).map { it.breite }.distinct().sorted())
		assertEquals(setOf(41, 42), Halteladen.anRoute(strecke, 0.0, 600).map { it.laenge }.toSet())
		assertEquals(518, Halteladen.anRoute(strecke, 5_000.0, 600).first().breite)
	}

	@Test
	fun laden() {
		val ordner = Files.createTempDirectory("halte").toFile()
		val netz = Testnetz { if (it == "518/42.txt") Antwort(200, antwort) else Antwort(404) }
		val laden = Halteladen(netz, ordner)
		val gebraucht = Kachel.rund(51.85 to 8.5, 10_000.0)
		val jetzt = System.currentTimeMillis()
		laden.laden(jetzt, gebraucht)
		assertEquals("518/42.txt", netz.anfragen.first())
		repeat(3) { laden.laden(jetzt, gebraucht) }
		assertEquals(gebraucht.size, netz.anfragen.size)
		assertEquals(emptyList<Kachel>(), laden.fehlend(gebraucht))
		assertEquals(6, laden.orte().size)
		assertEquals(5, laden.anRoute(strecke, 600).size)
		assertNull(laden.fehler)
		// Beim nächsten Start liegt alles schon auf dem Gerät
		val ohneNetz = Testnetz { Antwort(0) }
		val neu = Halteladen(ohneNetz, ordner)
		neu.laden(jetzt, gebraucht.take(2))
		assertEquals(6 to 0, neu.orte().size to ohneNetz.anfragen.size)
		// Nach zwei Wochen wird erneuert, ohne Verbindung bleiben die alten Daten
		val alt = Halteladen(ohneNetz, ordner)
		alt.laden(jetzt + 15 * 24 * 3_600_000L, gebraucht.take(1))
		assertEquals(6 to 1, alt.orte().size to ohneNetz.anfragen.size)
		ordner.deleteRecursively()
	}

	@Test
	fun ohneVerbindung() {
		val netz = Testnetz { Antwort(0) }
		val laden = Halteladen(netz, null)
		val gebraucht = Kachel.rund(51.85 to 8.5, 10_000.0)
		laden.laden(0, gebraucht)
		laden.laden(20_000, gebraucht)
		assertEquals(1, netz.anfragen.size)
		assertEquals(0, laden.fehler)
		netz.antwort = { Antwort(503) }
		laden.laden(30_000, gebraucht)
		assertEquals(503, laden.fehler)
		netz.antwort = { Antwort(200, antwort) }
		laden.laden(60_000, gebraucht)
		assertNull(laden.fehler)
	}
}
