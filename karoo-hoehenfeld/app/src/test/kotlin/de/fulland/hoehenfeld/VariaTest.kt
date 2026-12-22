package de.fulland.hoehenfeld

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VariaTest {
	private fun seite(vararg b: Int) = ByteArray(8) { b[it].toByte() }

	@Test
	fun radarziele() {
		// Auto 1 kommt (Stufe 1), 86 m ≈ 28 × 3,125, 6 × 3,04 m/s; Auto 2 schnell, 25 m = 8 × 3,125, 9 × 3,04 m/s
		val stufen = 1 or (2 shl 2)
		val weiten = 28 or (8 shl 6)
		val tempo = 6 or (9 shl 4)
		val ziele = Radarseiten.ziele(seite(48, stufen, 0, weiten and 0xFF, weiten shr 8 and 0xFF, weiten shr 16 and 0xFF, tempo and 0xFF, tempo shr 8 and 0xFF))!!
		assertEquals(2, ziele.size)
		assertEquals(87.5, ziele[0].meter, 0.01)
		assertEquals(6 * 3.04 * 3.6, ziele[0].kmh, 0.01)
		assertEquals(2, ziele[1].stufe)
		assertEquals(25.0, ziele[1].meter, 0.01)
		assertEquals(0, Radarseiten.ziele(seite(49, 0, 0, 0, 0, 0, 0, 0))!!.size)
		assertNull(Radarseiten.ziele(seite(82, 0, 0, 0, 0, 0, 0, 0)))
	}

	@Test
	fun akku() {
		assertEquals(2, Radarseiten.akku(seite(82, 0xFF, 0, 0, 0, 0, 0x0C, 0x20)))
		assertEquals(5, Radarseiten.akku(seite(82, 0xFF, 0, 0, 0, 0, 0x0C, 0x50)))
		assertNull(Radarseiten.akku(seite(48, 0, 0, 0, 0, 0, 0, 0)))
	}

	@Test
	fun lichtbefehle() {
		val aus = Lichtbefehle.schalten(1, 2, 5, 0x4B, false, 1)
		assertEquals(listOf(34, 1, 0x20, 5, 0x4B, 0x10, 1, 0xFF), aus.map { it.toInt() and 0xFF })
		val an = Lichtbefehle.schalten(1, 2, 6, 0x4B, true, 6)
		assertEquals(24, an[6].toInt() and 0xFF)
		val verbinden = Lichtbefehle.verbinden(2, 3253, 5, 0x4B)
		assertEquals(listOf(33, 1, 0xFF, 0x4B, 0x40, 0xB5, 0x0C, 5), verbinden.map { it.toInt() and 0xFF })
	}

	@Test
	fun bluetoothRadar() {
		fun b(vararg w: Int) = ByteArray(w.size) { w[it].toByte() }
		assertEquals(true, BleRadar.istLebenszeichen(b(0x12)))
		// Kopfzeile 0xFD/0, ein Auto bei 40 m, ein ungültiger Eintrag ohne Anwesenheitsbit, ein Auto bei 12 m
		val ziele = BleRadar.ziele(b(0x22, 0xFD, 0, 0, 0x85, 40, 0, 0x10, 30, 0, 0x86, 12, 1))
		assertEquals(listOf(BleZiel(6, 12), BleZiel(5, 40)), ziele)
		assertNull(BleRadar.ziele(b(0x06, 0x30, 5, 0, 0, 9)))
		assertEquals(listOf(6, 9, 1, 0x1F), BleRadar.lichtBefehl(BleRadar.AUS).map { it.toInt() and 0xFF })
	}
}
