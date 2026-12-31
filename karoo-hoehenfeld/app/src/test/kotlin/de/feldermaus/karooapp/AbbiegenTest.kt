/*
 * Datei: AbbiegenTest.kt
 * Version: 1.3.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin

class AbbiegenTest {
	// Baut eine Route aus Abschnitten: Richtung in Grad und Länge in Metern
	private fun strecke(vararg teile: Pair<Double, Double>): Strecke {
		var punkt = 51.9 to 8.4
		val punkte = mutableListOf(punkt)
		for ((grad, meter) in teile) {
			val rad = Math.toRadians(grad)
			punkt = (punkt.first + cos(rad) * meter / 111_195) to (punkt.second + sin(rad) * meter / 111_195 / cos(Math.toRadians(punkt.first)))
			punkte += punkt
		}
		return Strecke(punkte, null)
	}

	// Kreisverkehr mit 12 m Radius: Einfahrt rechts, links herum, Ausfahrt rechts
	private fun kreisel(herum: Int): Strecke {
		val ring = (0..herum / 15).map { 60.0 - it * 15 to 3.14 }
		val raus = ring.last().first + 60
		return strecke(0.0 to 500.0, *ring.toTypedArray(), raus to 500.0)
	}

	private fun rechner(strecke: Strecke, position: Double, bisKurve: Double?) = Abbiegerechner().apply {
		route(strecke, listOf(HoehenPunkt(0.0, 100.0), HoehenPunkt(500.0, 100.0), HoehenPunkt(1_000.0, 130.0)), false)
		rest = strecke.laenge - position
		this.bisKurve = bisKurve
	}

	@Test
	fun richtungen() {
		fun symbol(grad: Double, versatz: Double = 0.0) = Abbiegerechner.symbol(strecke(0.0 to 500.0, grad to 500.0).kurve(500.0 + versatz)!!.winkel)
		assertEquals(R.drawable.ic_corner_up_right, symbol(90.0))
		assertEquals(R.drawable.ic_corner_up_right, symbol(90.0, 20.0))
		assertEquals(R.drawable.ic_corner_up_left, symbol(270.0, -20.0))
		assertEquals(R.drawable.ic_arrow_bear_left, symbol(325.0))
		assertEquals(R.drawable.ic_arrow_sharp_turn_right, symbol(140.0))
		assertEquals(R.drawable.ic_arrow_back_up, symbol(178.0))
		assertEquals(R.drawable.ic_arrow_up, symbol(5.0))
		// Weite Kurve in mehreren Stücken
		val weit = strecke(0.0 to 500.0, 22.0 to 8.0, 45.0 to 8.0, 67.0 to 8.0, 90.0 to 500.0)
		assertEquals(90.0, weit.kurve(510.0)!!.winkel, 12.0)
		assertFalse(weit.kurve(510.0)!!.kreisel)
	}

	@Test
	fun kreisverkehr() {
		val geradeaus = kreisel(120).kurve(500.0)!!
		assertTrue(geradeaus.kreisel)
		assertEquals(0.0, geradeaus.winkel, 15.0)
		val links = kreisel(210).kurve(495.0)!!
		assertTrue(links.kreisel)
		assertEquals(-90.0, links.winkel, 20.0)
		// Links abbiegen mit einer folgenden Kurve ist kein Kreisverkehr
		assertFalse(strecke(0.0 to 500.0, 270.0 to 40.0, 300.0 to 500.0).kurve(500.0)!!.kreisel)
	}

	@Test
	fun hinweis() {
		val route = strecke(0.0 to 500.0, 90.0 to 500.0)
		assertNull(rechner(route, 100.0, 400.0).berechnen())
		assertNull(rechner(route, 100.0, null).berechnen())
		val rechner = rechner(route, 250.0, 250.0)
		rechner.tempo = 5.0
		rechner.wind = 20.0
		// Rückenwind vor der Kurve wird zu Seitenwind
		rechner.windrichtung = 0.0
		val quer = rechner.berechnen()!!
		assertEquals(R.drawable.ic_corner_up_right, quer.symbol)
		assertEquals(listOf("250 m", "50 s", "Seite"), listOf(quer.entfernung, quer.dauer, quer.windart))
		assertEquals(6.0, quer.steigung!!, 0.1)
		// Wind weht nach links, nach der Rechtskurve also von vorn
		rechner.windrichtung = 270.0
		assertEquals("−20", rechner.berechnen()!!.windText)
		rechner.windrichtung = 90.0
		assertEquals("+20", rechner.berechnen()!!.windText)

		rechner.route(route, emptyList(), true)
		assertNull(rechner.berechnen())
		assertEquals("Jetzt", rechner(route, 495.0, 5.0).berechnen()!!.entfernung)
		assertTrue(rechner(route, 900.0, 100.0).berechnen()!!.ziel)
	}

	@Test
	fun ton() {
		val route = strecke(0.0 to 500.0, 90.0 to 500.0, 95.0 to 500.0)
		val rechner = rechner(route, 400.0, 100.0)
		rechner.tempo = 5.0
		assertFalse(rechner.tonFaellig())
		rechner.rest = route.laenge - 455
		rechner.bisKurve = 45.0
		assertTrue(rechner.tonFaellig())
		rechner.rest = route.laenge - 470
		rechner.bisKurve = 30.0
		assertFalse(rechner.tonFaellig())
		// Geradeaus bleibt still
		assertFalse(rechner(route, 980.0, 20.0).tonFaellig())
		// Schnell unterwegs kommt der Ton früher
		assertTrue(rechner(route, 400.0, 100.0).apply { tempo = 22.0 }.tonFaellig())
	}

	@Test
	fun anstiegUndWind() {
		val route = strecke(0.0 to 500.0, 90.0 to 500.0, 180.0 to 1_000.0)
		val rechner = rechner(route, 400.0, null)
		val hoehen = listOf(HoehenPunkt(0.0, 100.0), HoehenPunkt(500.0, 100.0), HoehenPunkt(1_500.0, 180.0), HoehenPunkt(2_000.0, 180.0))
		rechner.route(route, hoehen, false, listOf(Anstieg(500.0, 1_000.0, 8.0, 80.0)))
		assertNull(rechner.anstieg())
		// 100 Meter vorher wird er angekündigt, aber nur einmal
		val vorschau = rechner.naechsterAnstieg()!!
		assertEquals(listOf(100, 80, 8), listOf(vorschau.meter, vorschau.lage.hoehenmeter, vorschau.spitze.roundToInt()))
		assertNull(rechner.naechsterAnstieg())
		rechner.rest = route.laenge - 750
		rechner.tempoMelden(3.0, 1_000)
		val lage = rechner.anstieg()!!
		assertEquals(listOf(750, 60, 250, 30), listOf(lage.rest, lage.hoehenmeter, lage.sekunden, lage.stelle))
		assertEquals(8.0, lage.steigung, 0.11)
		rechner.anstiegUmschalten()
		assertNull(rechner.anstieg())
		rechner.anstiegUmschalten()
		assertTrue(rechner.anstieg() != null)
		rechner.rest = route.laenge - 1_490
		assertNull(rechner.anstieg())

		// Nordwind mit 20: erst Gegenwind, dann von links, dann Rückenwind
		rechner.wind = 20.0
		rechner.windherkunft = 0.0
		val wind = rechner.windstreifen(0.0, 2_000.0)
		assertEquals(10, wind.size)
		assertEquals(Windstueck(180, Windart.STARK), wind[0])
		assertEquals(Windstueck(90, Windart.SEITE), wind[3])
		assertEquals(Windstueck(0, Windart.RUECKEN), wind[8])
		rechner.wind = 2.0
		assertTrue(rechner.windstreifen(0.0, 2_000.0).isEmpty())
	}

	@Test
	fun gegenwind() {
		val werte = SeitenWerte(windrichtung = 0.0, wind = 12.0)
		assertEquals(-12.0, werte.mitGegenwind().gegenwind!!, 0.01)
		assertEquals(12.0, werte.copy(windrichtung = 180.0).mitGegenwind().gegenwind!!, 0.01)
		assertNull(werte.copy(windrichtung = null).mitGegenwind().gegenwind)
	}
}
