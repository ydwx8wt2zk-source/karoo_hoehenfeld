/*
 * Datei: FahrtverlaufTest.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 18:59
 */
package de.fulland.hoehenfeld

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FahrtverlaufTest {
	private val zonen = listOf(140, 190, 230, 290, 340, 400, 2000)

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
