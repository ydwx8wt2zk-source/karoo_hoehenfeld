/*
 * Datei: RadarverkehrTest.kt
 * Version: 1.0.0
 * Geändert: 20.12.2026 08:55
 */
package de.fulland.hoehenfeld

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarverkehrTest {
	private fun Verkehrsrechner.auto(sekunde: Int, vararg meter: Double, stufe: Int = 1) = melden(true, stufe, meter.toList(), sekunde * 1_000L)

	@Test
	fun annaeherung() {
		val rechner = Verkehrsrechner()
		assertEquals(Verkehr(), rechner.stand(0))
		rechner.auto(1, 140.0)
		assertEquals(Verkehr(listOf(140)), rechner.stand(1_000))
		rechner.auto(2, 130.0)
		rechner.auto(3, 120.0, 0.0, 135.0)
		// 10 Meter je Sekunde sind 36 km/h Unterschied
		assertEquals(Verkehr(listOf(120, 135), 12, 36), rechner.stand(3_000))
		for (sekunde in 4..11) rechner.auto(sekunde, 150.0 - sekunde * 10)
		val nah = rechner.stand(11_000)
		assertEquals(listOf(40), nah.autos)
		assertEquals(4, nah.sekunden)
		assertTrue(nah.nah)
		// Überholt, das Radar meldet nichts mehr
		rechner.auto(12, stufe = 0)
		assertEquals(Verkehr(vorbei = true), rechner.stand(12_000))
		assertEquals(Verkehr(), rechner.stand(15_000))
	}

	@Test
	fun wechselUndAbriss() {
		val rechner = Verkehrsrechner()
		for (sekunde in 0..3) rechner.auto(sekunde, 40.0 - sekunde * 10, 100.0 - sekunde * 5)
		// Das erste ist vorbei, für das zweite beginnt die Schätzung neu
		rechner.auto(4, 80.0)
		assertEquals(Verkehr(listOf(80)), rechner.stand(4_000))
		// In der Ferne verschwunden heißt abgebogen
		rechner.auto(5, stufe = 0)
		assertFalse(rechner.stand(5_000).vorbei)
		// Schnelles Auto laut Radar
		rechner.auto(6, 130.0, stufe = 2)
		assertTrue(rechner.stand(6_000).nah)
		// Gleich schnelle Autos haben keine Ankunftszeit
		for (sekunde in 7..10) rechner.auto(sekunde, 130.0)
		assertNull(rechner.stand(10_000).sekunden)
		// Ohne Meldungen keine alte Entfernung
		assertEquals(Verkehr(), rechner.stand(26_000))
		rechner.auto(27, 30.0)
		rechner.melden(false, 0, emptyList(), 28_000)
		assertEquals(Verkehr(), rechner.stand(28_000))
	}
}
