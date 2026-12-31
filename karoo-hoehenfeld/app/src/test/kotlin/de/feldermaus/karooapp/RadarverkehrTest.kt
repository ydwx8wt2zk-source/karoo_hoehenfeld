/*
 * Datei: RadarverkehrTest.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarverkehrTest {
	private fun Verkehrsrechner.auto(sekunde: Int, vararg meter: Double, stufe: Int = 1) = melden(true, stufe, meter.toList(), sekunde * 1_000L)

	private fun Verkehrsrechner.autos(sekunde: Int, grenze: Int = 30) = stand(sekunde * 1_000L, grenze).autos

	@Test
	fun annaeherung() {
		val rechner = Verkehrsrechner()
		assertEquals(Verkehr(), rechner.stand(0, 30))
		rechner.auto(1, 140.0)
		assertEquals(listOf(Auto(140)), rechner.autos(1))
		rechner.auto(2, 130.0)
		rechner.auto(3, 120.0, 0.0, 135.0)
		// 10 Meter je Sekunde sind 36 km/h Unterschied
		assertEquals(listOf(Auto(120, 36, true), Auto(135)), rechner.autos(3))
		assertEquals(12, rechner.autos(3).first().sekunden)
		for (sekunde in 4..11) rechner.auto(sekunde, 150.0 - sekunde * 10)
		assertEquals(listOf(Auto(40, 36, true)), rechner.autos(11))
		// Mit höherer Grenze bleibt dasselbe Auto gelb, auch wenn es nah ist
		assertEquals(listOf(Auto(40, 36, false)), rechner.autos(11, 45))
		// Überholt, das Radar meldet nichts mehr
		rechner.auto(12, stufe = 0)
		assertEquals(Verkehr(vorbei = true), rechner.stand(12_000, 30))
		assertEquals(Verkehr(), rechner.stand(15_000, 30))
	}

	@Test
	fun signale() {
		val rechner = Verkehrsrechner()
		val folge = mutableListOf<Pair<Int, Radarsignal>>()
		fun pruefen(sekunde: Int) = rechner.signal(sekunde * 1_000L, 30)?.let { folge += sekunde to it }
		// Ein langsames Auto, kurz fällt das Radar aus, danach ein schnelles und die freie Straße
		for (sekunde in 0..8) {
			if (sekunde == 5) rechner.auto(sekunde, stufe = 0) else rechner.auto(sekunde, 140.0 - sekunde * 4)
			pruefen(sekunde)
		}
		for (sekunde in 9..13) {
			rechner.auto(sekunde, 108.0 - (sekunde - 8) * 4, 140.0 - (sekunde - 9) * 15)
			pruefen(sekunde)
		}
		for (sekunde in 14..20) {
			rechner.auto(sekunde, stufe = 0)
			pruefen(sekunde)
		}
		assertEquals(listOf(2 to Radarsignal.LANGSAM, 11 to Radarsignal.SCHNELL, 16 to Radarsignal.FREI), folge)
		assertEquals(Radarzaehlung(true, 2, 1), rechner.zaehlung())
		assertEquals(Radarzaehlung(true, 0, 0), rechner.zaehlung())
		// Allein und mit hoher Warnstufe kommt der Ton sofort
		rechner.auto(30, 140.0, stufe = 2)
		assertEquals(Radarsignal.SCHNELL, rechner.signal(30_000, 30))
	}

	@Test
	fun mehrere() {
		val rechner = Verkehrsrechner()
		// Vorn 18 km/h schneller, dahinter 72 km/h schneller
		for (sekunde in 0..3) rechner.auto(sekunde, 60.0 - sekunde * 5, 140.0 - sekunde * 20)
		val stand = rechner.stand(3_000, 30)
		assertEquals(listOf(Auto(45, 18), Auto(80, 72, true)), stand.autos)
		assertEquals(Auto(80, 72, true), stand.wichtigstes)
		// Das schnelle zieht vorbei, beide behalten ihr Tempo
		rechner.auto(4, 40.0, 60.0)
		rechner.auto(5, 35.0, 40.0)
		rechner.auto(6, 20.0, 30.0)
		assertEquals(listOf(Auto(20, 72, true), Auto(30, 18)), rechner.autos(6))
		rechner.auto(7, 25.0)
		assertEquals(listOf(Auto(25, 18)), rechner.autos(7))
		assertEquals(Auto(25, 18), rechner.stand(7_000, 30).wichtigstes)
	}

	@Test
	fun wechselUndAbriss() {
		val rechner = Verkehrsrechner()
		// Ohne Messung zählt die Warnstufe des Radars
		rechner.auto(5, 130.0, stufe = 2)
		assertTrue(rechner.autos(5).first().schnell)
		// Gleich schnelle Autos haben keine Ankunftszeit und sind gelb
		for (sekunde in 6..9) rechner.auto(sekunde, 130.0, stufe = 2)
		assertEquals(listOf(Auto(130)), rechner.autos(9))
		assertNull(rechner.autos(9).first().sekunden)
		// In der Ferne verschwunden heißt abgebogen
		rechner.auto(10, stufe = 0)
		assertFalse(rechner.stand(10_000, 30).vorbei)
		// Knapp unter der Grenze bleibt ein rotes Auto rot
		for (sekunde in 11..14) rechner.auto(sekunde, 130.0 - (sekunde - 11) * 8.6)
		assertEquals(31 to true, rechner.autos(14).single().let { it.kmh to it.schnell })
		assertEquals(31 to true, rechner.autos(14, 34).single().let { it.kmh to it.schnell })
		assertEquals(31 to false, rechner.autos(14, 40).single().let { it.kmh to it.schnell })
		assertEquals(31 to false, rechner.autos(14, 34).single().let { it.kmh to it.schnell })
		// Ohne Meldungen keine alte Entfernung
		assertEquals(Verkehr(), rechner.stand(30_000, 30))
		rechner.auto(31, 30.0)
		rechner.melden(false, 0, emptyList(), 32_000)
		assertEquals(Verkehr(), rechner.stand(32_000, 30))
	}
}
