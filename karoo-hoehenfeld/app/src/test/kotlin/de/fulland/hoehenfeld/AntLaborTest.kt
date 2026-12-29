/*
 * Datei: AntLaborTest.kt
 * Version: 1.1.0
 * Geändert: 29.12.2026 16:20
 */
package de.fulland.hoehenfeld

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AntLaborTest {
	private fun b(vararg w: Int) = ByteArray(w.size) { w[it].toByte() }

	private fun liste(d: ByteArray) = d.map { it.toInt() and 0xFF }

	@Test
	fun hexLesen() {
		assertEquals(listOf(0x34, 0, 0x20, 1, 0x4B, 0x10, 1, 0xFF), liste(Laborhex.lesen("34 00 20 01 4B 10 01 FF")!!))
		assertEquals(listOf(0x34, 0, 0x20, 1, 0x4B, 0x10, 1, 0xFF), liste(Laborhex.lesen("340020014B1001FF")!!))
		assertEquals(listOf(0x34, 0, 0x20, 1, 0x4B, 0x10, 1, 0xFF), liste(Laborhex.lesen("0x34,0x00,0x20,0x01,0x4B,0x10,0x01,0xFF")!!))
		assertNull(Laborhex.lesen("34 00 20"))
		assertNull(Laborhex.lesen("34 00 20 01 4B 10 01 FG"))
		assertNull(Laborhex.lesen("134 00 20 01 4B 10 01 FF"))
		assertEquals(0x85, Laborhex.zahl("0x85"))
		assertEquals(3253, Laborhex.zahl(" 3253 "))
	}

	@Test
	fun folgeLesen() {
		val (schritte, fehler) = Laborhex.folge("# Test\nA:L: 21 01 FF 4B 40 B5 0C 85\nwarte 1000\nB:R: 46 00 FF FF FF 02 07 01\n\n34 00 20 01 4B 10 01 FF")
		assertNull(fehler)
		assertEquals(4, schritte.size)
		val erster = schritte[0] as Laborschritt.Senden
		assertEquals(true, erster.bestaetigt)
		assertEquals("Licht", erster.kanal)
		assertEquals(Laborschritt.Warten(1000), schritte[1])
		val dritter = schritte[2] as Laborschritt.Senden
		assertEquals(false, dritter.bestaetigt)
		assertEquals("Radar", dritter.kanal)
		assertNull((schritte[3] as Laborschritt.Senden).bestaetigt)
		assertNotNull(Laborhex.folge("X: 34 00 20 01 4B 10 01 FF").second)
		assertNotNull(Laborhex.folge("34 00").second)
	}

	@Test
	fun einstellungPruefen() {
		val d = Laboreinstellung()
		assertNull(d.fehler())
		assertEquals(3253, d.nummer)
		assertEquals(0x85, d.sendeart)
		assertEquals(35, d.lichtTyp)
		assertEquals(40, d.radarTyp)
		assertEquals(57, d.frequenz)
		assertEquals(4084, d.periode)
		assertEquals(0x4B, d.controller)
		assertEquals(Labormodus.LICHT, d.modus)
		assertEquals(false, d.autoAnmeldung)
		assertNotNull(d.copy(nummer = 70000).fehler())
		assertNotNull(d.copy(frequenz = 200).fehler())
		assertNotNull(d.copy(wiederholungen = 0).fehler())
	}

	@Test
	fun modi() {
		assertTrue(Labormodus.LICHT.antLicht && !Labormodus.LICHT.antRadar && !Labormodus.LICHT.bleRadar)
		assertTrue(Labormodus.BLE_RADAR_LICHT.antLicht && Labormodus.BLE_RADAR_LICHT.bleRadar && !Labormodus.BLE_RADAR_LICHT.antRadar)
		assertTrue(Labormodus.BLE_RADAR.bleRadar && !Labormodus.BLE_RADAR.antLicht)
		assertEquals(5, Labormodus.values().size)
	}

	@Test
	fun vorlagen() {
		val e = Laboreinstellung()
		assertEquals(listOf(33, 1, 0xFF, 0x4B, 0x40, 0xB5, 0x0C, 0x85), liste(Laborvorlagen.anmelden(e, 2)))
		assertEquals(listOf(34, 0, 0x20, 7, 0x4B, 0x10, 1, 0xFF), liste(Laborvorlagen.schalten(e, 0, 2, 7, false, 4)))
		assertEquals(16, Laborvorlagen.schalten(e, 1, 2, 8, true, 4)[6].toInt())
		assertEquals(listOf(70, 0, 0xFF, 0xFF, 0xFF, 2, 7, 1), liste(Laborvorlagen.anfrage(0, 7)))
		assertEquals(listOf(32, 1, 0x4B, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF), liste(Laborvorlagen.abmelden(e, 1)))
	}

	@Test
	fun seitenBeschreiben() {
		// Beobachtete Seiten des RTL516
		val zustand = Laborseiten.beschreiben(35, b(0x01, 0x00, 0x6A, 0x08, 0x65, 0xFF, 0x10, 0x1A))
		assertTrue(zustand, zustand.contains("Lichtnummer 0") && zustand.contains("Typ 2") && zustand.contains("Modus 4") && zustand.contains("Helligkeit 26 %"))
		val sieben = Laborseiten.beschreiben(35, b(0x07, 0x4B, 0x00, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF))
		assertTrue(sieben, sieben.contains("Garmin-eigen") && sieben.contains("= unsere ID") && sieben.contains("Wert 0") && sieben.contains("Rest leer"))
		assertTrue(Laborseiten.beschreiben(35, b(0x07, 0x22, 0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF), 0x4B).contains("= fremd"))
		assertTrue(Laborseiten.beschreiben(35, b(0x50, 0xFF, 0xFF, 0x42, 0x01, 0x00, 0x08, 0x0E)).contains("Hersteller 1"))
		assertTrue(Laborseiten.beschreiben(35, b(0x51, 0xFF, 0x3C, 0x20, 0xB5, 0x0C, 0xA8, 0xC7)).contains("Software 32"))
		assertTrue(Laborseiten.beschreiben(35, b(0x21, 0x01, 0xFF, 0x4B, 0x40, 0xB5, 0x0C, 0x85)).contains("Hauptlicht 3253/0x85"))
		assertTrue(Laborseiten.beschreiben(40, b(0x30, 0, 0, 0, 0, 0, 0, 0)).startsWith("Radar Ziele 1–4"))
	}

	@Test
	fun laserBefehle() {
		val e = Laboreinstellung()
		// Kanalart 6 statt 5: 0x85 wird zu 0x86
		assertEquals(listOf(33, 1, 0, 0x4B, 0x40, 0xB5, 0x0C, 0x86), liste(Laborvorlagen.laserAnmelden(e, 0x85)))
		assertEquals(listOf(34, 1, 0x20, 9, 0x4B, 0x10, 1, 0xFF), liste(Laborvorlagen.laserSchalten(e, 9, false, 4)))
		assertEquals(18, Laborvorlagen.laserSchalten(e, 10, true, 4)[6].toInt())
		assertEquals(listOf(70, 0xFF, 0xFF, 0xFF, 0xFF, 1, 1, 1), liste(Laborvorlagen.laserHalten))
	}
}
