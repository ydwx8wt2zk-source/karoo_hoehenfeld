/*
 * Datei: WetterTest.kt
 * Version: 1.3.0
 * Geändert: 01.01.2027 15:48
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WetterTest {
	private val start = 1_797_696_000_000L
	private val minute = 60_000L

	// Aufbau wie in den echten Antworten, regen nennt die nassen Minuten ab start
	private fun radar(regen: IntRange?, staerke: Int = 10): String {
		val bilder = (-5..100 step 5).joinToString(",") { versatz ->
			val wert = if (regen != null && versatz in regen) staerke else 0
			val zeit = Wetter.zeitformat().format(Date(start + versatz * minute))
			"""{"timestamp":"$zeit+00:00","source":"x","precipitation_5":[${(1..5).joinToString(",") { "[$wert,$wert,$wert,$wert,$wert]" }}]}"""
		}
		return """{"radar":[$bilder],"latlon_position":{"x":1.8,"y":2.4}}"""
	}

	private fun vorhersage(codes: String = "3,3,3,3,3,3,3,3,3", regen: String = "0,0,0,0,0,0,0,0,0", boen: Double = 27.0): String {
		val zeiten = (0..8).joinToString(",") { "${start / 1000 + it * 900}" }
		return """{"minutely_15":{"time":[$zeiten],"temperature_2m":[8.4,8.2,8.2,7.1,6.1,6,6,6,6],"precipitation":[$regen],"weather_code":[$codes],
			"wind_speed_10m":[11.4,11.4,12,13,15.8,16,16,16,16],"wind_gusts_10m":[$boen,$boen,$boen,$boen,$boen,$boen,$boen,$boen,$boen],"is_day":[1,1,1,1,1,1,1,1,1]}}"""
	}

	private fun lage(text: String, jetzt: Long = start) = Wetter.regen(Wetter.radar(text)!!, jetzt)?.let { it.copy(spitze = Math.round(it.spitze * 10) / 10.0) }

	@Test
	fun regenlage() {
		assertNull(lage(radar(null)))
		assertEquals(Regenlage(20, 45, 1.2), lage(radar(20..40)))
		assertEquals(Regenlage(0, 25, 1.2), lage(radar(-5..20)))
		// Kein Ende in Sicht, und Regen nach mehr als einer Stunde zählt noch nicht
		assertNull(lage(radar(30..100))!!.ende)
		assertNull(lage(radar(70..100)))
		assertNull(lage(radar(20..40, staerke = 2)))
		assertEquals("Starker", lage(radar(20..40, staerke = 100))!!.staerke)
		assertNull(Wetter.radar("""{"detail":"outside"}"""))
	}

	@Test
	fun streifen() {
		fun stufen(text: String, jetzt: Long = start) = Wetter.streifen(Wetter.radar(text)!!, jetzt)
		assertNull(stufen(radar(null)))
		assertNull(stufen(radar(70..100)))
		assertEquals(listOf(0, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 0), stufen(radar(20..30)))
		// Fünf Minuten später rückt alles ein Kästchen nach links
		assertEquals(listOf(0, 0, 0, 2, 2, 2, 0, 0, 0, 0, 0, 0), stufen(radar(20..30, staerke = 50), start + 5 * minute))
		assertEquals(3, stufen(radar(0..5, staerke = 100))!!.first())
		Regenstreifen.merken(start, Wetter.radar(radar(20..60))!!)
		assertEquals(12, Regenstreifen.stufen(start)!!.size)
		assertNull(Regenstreifen.stufen(start + 31 * minute))
		Regenstreifen.loeschen()
		assertNull(Regenstreifen.stufen(start))
	}

	@Test
	fun texte() {
		fun text(regen: Regenlage?, codes: String = "3,3,3,3,3,3,3,3,3", boen: Double = 27.0) = Wetter.bericht(Wetter.vorhersage(vorhersage(codes, boen = boen), start)!!.first, regen).text
		assertEquals("Bleibt trocken\n8→6° 11→16 km/h", text(null))
		assertEquals("Regen in 20 Min.\n8→6° Böen 61 km/h", text(Regenlage(20, 45, 1.2), boen = 61.0))
		assertEquals("Regen noch 25 Min.\n8→6° 11→16 km/h", text(Regenlage(0, 25, 1.2)))
		assertEquals("Schnee hält an\n8→6° 11→16 km/h", text(Regenlage(0, null, 1.2), "3,71,71,71,71,71,71,71,71"))
		assertEquals("Gewitter möglich\n8→6° 11→16 km/h", text(null, "3,3,95,3,3,3,3,3,3"))
		val warnung = Wetter.warnung(Regenlage(20, 45, 4.0))
		assertEquals("Regen in 20 Min." to "Kräftiger Regen\netwa 25 Min.", warnung.titel to warnung.text)
	}

	@Test
	fun ablauf() {
		var radar: Antwort = Antwort(200, radar(null))
		var vorhersage = Antwort(200, vorhersage())
		val adressen = mutableListOf<String>()
		val dienst = Wetterdienst(object : Netz {
			override fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort {
				adressen += adresse
				return if ("radar" in adresse) radar else vorhersage
			}
		})
		fun pruefen(minuten: Int) = dienst.pruefen(start + minuten * minute, 51.9123, 8.3789, warnen = true, berichten = true)?.titel
		dienst.start(start)
		assertEquals("Nächste Stunde", pruefen(0))
		assertTrue(adressen.all { "51.91" in it && "8.38" in it && "51.912" !in it })
		assertNull(pruefen(5))
		assertEquals(2, adressen.size)
		assertNull(pruefen(10))
		// Regen taucht auf, wird angekündigt und kurz vorher noch einmal
		radar = Antwort(200, radar(50..70))
		assertEquals("Regen in 30 Min.", pruefen(20))
		assertNull(pruefen(25))
		assertEquals("Nächste Stunde", pruefen(30))
		assertEquals("Regen in 10 Min.", pruefen(40))
		assertNull(pruefen(45))
		assertNull(pruefen(52))
		// Ohne Empfang alle drei Minuten ein neuer Versuch, der Bericht kommt dann nach
		radar = Antwort(0)
		vorhersage = Antwort(0)
		assertNull(pruefen(60))
		radar = Antwort(404, "{}")
		vorhersage = Antwort(200, vorhersage())
		assertNull(pruefen(62))
		assertEquals("Nächste Stunde", pruefen(63))
	}

	// Ohne Regenhinweise wird nur noch die Vorhersage für den Wind geholt, gemeldet wird nichts
	@Test
	fun ausgeschaltet() {
		val adressen = mutableListOf<String>()
		val dienst = Wetterdienst(object : Netz {
			override fun senden(methode: String, adresse: String, kopf: Map<String, String>, inhalt: String?): Antwort {
				adressen += adresse
				return Antwort(200, vorhersage())
			}
		})
		dienst.start(start)
		assertNull(dienst.pruefen(start, 51.9, 8.4, warnen = false, berichten = false))
		assertEquals(1, adressen.size)
		assertTrue(adressen.single().contains("open-meteo"))
	}
}
