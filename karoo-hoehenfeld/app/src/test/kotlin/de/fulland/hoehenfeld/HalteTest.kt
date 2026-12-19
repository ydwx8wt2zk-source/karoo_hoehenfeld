/*
 * Datei: HalteTest.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 19:42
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
import java.net.URLDecoder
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

	private fun zeile(id: Int, lat: Double, lng: Double, amenity: String = "", shop: String = "", landuse: String = "", access: String = "", name: String = "", zeiten: String = "") = "node|$id|$lat|$lng|$amenity|$shop|$landuse|$access|$name|$zeiten"

	private val antwort = listOf(
		zeile(1, 51.82, 8.403, amenity = "cafe", name = "Café am Markt", zeiten = "Mo-Su 09:00-18:00"),
		zeile(2, 51.85, 8.4, shop = "bakery", name = "Bäckerei", zeiten = "Mo-Fr 06:00-18:00"),
		zeile(3, 51.86, 8.4, amenity = "toilets"),
		zeile(4, 51.81, 8.4, amenity = "toilets", access = "customers"),
		zeile(5, 51.87, 8.4005, landuse = "cemetery", name = "Waldfriedhof"),
		zeile(6, 51.83, 8.5, shop = "supermarket", name = "Zu weit weg"),
		zeile(7, 51.88, 8.4, shop = "bakery", name = "Backstube", zeiten = "24/7"),
	).joinToString("\n")

	@Test
	fun auswertung() {
		val orte = Haltesuche.lesen(antwort)!!
		assertEquals(listOf("Café am Markt", "Bäckerei", "WC", "Waldfriedhof", "Zu weit weg", "Backstube"), orte.map { it.name })
		assertNull(Haltesuche.lesen("<?xml version=\"1.0\"?><html>rate_limited</html>"))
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

	private class Testnetz(var antwort: Antwort) : Netz {
		val anfragen = mutableListOf<Pair<String, String>>()

		override fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort {
			anfragen += adresse to URLDecoder.decode(inhalt!!.removePrefix("data="), "UTF-8")
			return antwort
		}
	}

	@Test
	fun ladenEntlangDerRoute() {
		val netz = Testnetz(Antwort(200, antwort))
		val laden = Halteladen(netz)
		assertFalse(laden.fertig(null, strecke, 0.0))
		laden.laden(0, null, strecke, 0.0)
		assertTrue("around:600,51.8000,8.4000,51.8036,8.4000" in netz.anfragen.single().second)
		assertTrue(netz.anfragen.single().second.length < 8_000)
		laden.laden(5_000, null, strecke, 0.0)
		assertEquals(1, netz.anfragen.size)
		// Die Route ist 44 Kilometer lang, das sind zwei Stücke
		laden.laden(20_000, null, strecke, 100.0)
		laden.laden(40_000, null, strecke, 200.0)
		laden.laden(60_000, null, strecke, 5_000.0)
		assertEquals(2, netz.anfragen.size)
		assertTrue(laden.fertig(null, strecke, 5_000.0))
		assertEquals(5, laden.anRoute(strecke).size)
	}

	@Test
	fun andereReichweite() {
		val netz = Testnetz(Antwort(200, antwort))
		val laden = Halteladen(netz)
		laden.laden(0, 51.8 to 8.4, null, 0.0)
		laden.reichweite(600, 5_000.0)
		assertTrue(laden.fertig(51.8 to 8.4, null, 0.0))
		laden.reichweite(200, 10_000.0)
		assertFalse(laden.fertig(51.8 to 8.4, null, 0.0))
		laden.laden(20_000, 51.8 to 8.4, null, 0.0)
		assertTrue("around:10000," in netz.anfragen.last().second)
		laden.laden(40_000, null, strecke, 0.0)
		assertTrue("around:200," in netz.anfragen.last().second)
	}

	@Test
	fun ladenImUmkreis() {
		val netz = Testnetz(Antwort(0))
		val laden = Halteladen(netz)
		laden.laden(0, null, null, 0.0)
		assertEquals(0, netz.anfragen.size)
		laden.laden(0, 51.8 to 8.4, null, 0.0)
		assertTrue(laden.gescheitert)
		laden.laden(30_000, 51.8 to 8.4, null, 0.0)
		assertEquals(1, netz.anfragen.size)
		// Überlastet, danach ist der andere Server dran
		netz.antwort = Antwort(504, "<html>")
		laden.laden(60_000, 51.8 to 8.4, null, 0.0)
		netz.antwort = Antwort(200, antwort)
		laden.laden(120_000, 51.8 to 8.4, null, 0.0)
		assertFalse(laden.gescheitert)
		assertEquals(netz.anfragen[0].first, netz.anfragen[1].first)
		assertTrue(netz.anfragen[1].first != netz.anfragen[2].first)
		assertTrue("around:5000,51.8000,8.4000)" in netz.anfragen[2].second)
		// Erst nach gut zwei Kilometern wird neu gesucht
		laden.laden(200_000, 51.815 to 8.4, null, 0.0)
		assertEquals(3, netz.anfragen.size)
		laden.laden(300_000, 51.83 to 8.4, null, 0.0)
		assertEquals(4, netz.anfragen.size)
	}

	@Test
	fun grosseStadt() {
		val viele = (1..Haltesuche.GRENZE).joinToString("\n") { zeile(it, 51.8, 8.4, amenity = "cafe") }
		val netz = Testnetz(Antwort(200, viele))
		val laden = Halteladen(netz)
		repeat(4) { laden.laden(it * 20_000L, null, strecke, 0.0) }
		val laengen = netz.anfragen.map { it.second.length }
		assertTrue(laengen[1] < laengen[0] && laengen[2] < laengen[1])
		assertFalse(laden.fertig(null, strecke, 0.0))
	}
}
