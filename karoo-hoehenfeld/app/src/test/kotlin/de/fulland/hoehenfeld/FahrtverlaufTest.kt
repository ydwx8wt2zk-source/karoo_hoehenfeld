/*
 * Datei: FahrtverlaufTest.kt
 * Version: 1.2.0
 * Geändert: 20.12.2026 16:32
 */
package de.fulland.hoehenfeld

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FahrtverlaufTest {
	private val zonen = listOf(140, 190, 230, 290, 340, 400, 2000)

	companion object {
		// Je fünf Minuten gleichmäßige Leistung, der Puls folgt träge. 250 Watt gehören zum Schwellenpuls von 165.
		fun fahrt(rechner: Ftprechner, stufen: List<Int>, puls: Boolean = true) {
			var herz = 80.0
			repeat(480) { rechner.zaehlen(100.0, 100.0) }
			for (stufe in stufen) {
				repeat(300) { sekunde ->
					val watt = stufe + (sekunde * 37 % 21) - 10.0
					herz += (60 + 0.42 * stufe - herz) / 35
					rechner.zaehlen(watt, if (puls) herz + (sekunde % 7 - 3) * 0.5 else null)
				}
			}
		}
	}

	@Test
	fun ftpAusPulsUndLeistung() {
		val rechner = Ftprechner()
		fahrt(rechner, listOf(120, 170, 210, 150, 230, 190, 130, 220))
		val schaetzung = rechner.auswerten(185)!!
		assertTrue(schaetzung.toString(), schaetzung.ftp in 243..257)
		assertTrue(schaetzung.sicher)
		// Auch nach einem Neustart mitten in der Fahrt
		val neu = Ftprechner().apply { lesen(rechner.text()) }
		assertEquals(schaetzung, neu.auswerten(185))
		rechner.loeschen()
		assertNull(rechner.auswerten(185))
	}

	@Test
	fun ftpNichtRaten() {
		fun wert(stufen: List<Int>, maxPuls: Int = 185, puls: Boolean = true) = Ftprechner().also { fahrt(it, stufen, puls) }.auswerten(maxPuls)
		// Gleichmäßig, nur locker, ohne Pulsgurt oder ohne maximale Herzfrequenz
		assertNull(wert(List(8) { 160 }))
		assertNull(wert(listOf(80, 120, 90, 130, 100, 120)))
		assertNull(wert(listOf(120, 170, 210, 150, 230), puls = false))
		assertNull(wert(listOf(120, 170, 210, 150, 230), maxPuls = 0))
		// Harte 20 Minuten sind ein Nachweis
		assertEquals(257, wert(listOf(270, 270, 270, 270, 270))?.ftp)
	}

	@Test
	fun zonenlage() {
		assertEquals(Zonenlage(0, 0.5f), Zonen.lage(70.0, zonen, 0.0))
		assertEquals(Zonenlage(1, 0.5f), Zonen.lage(165.0, zonen, 0.0))
		assertEquals(Zonenlage(6, 1f), Zonen.lage(900.0, zonen, 0.0))
		assertEquals(Zonenlage(4, 1f), Zonen.lage(210.0, listOf(110, 128, 145, 162, 190), 66.0))
		assertNull(Zonen.lage(null, zonen, 0.0))
		assertNull(Zonen.lage(100.0, emptyList(), 0.0))
	}

	@Test
	fun tempoverlauf() {
		val tempo = Tempoverlauf()
		repeat(14) { tempo.zaehlen(20.0, null) }
		assertEquals(emptyList<Verlaufspunkt>(), tempo.punkte())
		tempo.zaehlen(35.0, 81.6)
		assertEquals(listOf(Verlaufspunkt(21, 82)), tempo.punkte())
		repeat(15 * 50) { tempo.zaehlen(30.0, 90.0) }
		assertEquals(List(40) { Verlaufspunkt(30, 90) }, tempo.punkte())
		tempo.loeschen()
		assertEquals(emptyList<Verlaufspunkt>(), tempo.punkte())
	}

	@Test
	fun zonenzeit() {
		val zeit = Zonenzeit()
		repeat(90) { zeit.zaehlen(100.0, zonen) }
		repeat(300) { zeit.zaehlen(250.0, zonen) }
		repeat(600) { zeit.zaehlen(0.0, zonen) }
		zeit.zaehlen(null, zonen)
		assertEquals(listOf(2, 0, 0, 5), zeit.minuten())
		val wieder = Zonenzeit()
		wieder.lesen(zeit.text())
		assertEquals(listOf(2, 0, 0, 5), wieder.minuten())
		wieder.lesen("kaputt")
		wieder.loeschen()
		assertEquals(emptyList<Int>(), wieder.minuten())
	}
}
