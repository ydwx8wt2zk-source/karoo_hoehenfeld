/*
 * Datei: AnstiegsschaetzungTest.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnstiegsschaetzungTest {
	@Test
	fun findetAnstieg() {
		val hoehen = listOf(50, 50, 51, 50, 54, 60, 66, 72, 70, 76, 80, 79, 77, 77)
		val anstieg = Wegschaetzung.anstieg(hoehen)
		assertNotNull(anstieg)
		assertEquals(100.0, anstieg!!.meter, 0.1)
		assertEquals(30, anstieg.hoehenmeter)
		assertTrue(anstieg.steigung > 3)
	}

	@Test
	fun flachOhneAnstieg() {
		assertNull(Wegschaetzung.anstieg(listOf(50, 51, 52, 51, 53, 52, 54, 53, 55)))
	}

	@Test
	fun folgtDerStrasse() {
		// Straße nach Norden, an der Kreuzung geht eine nach Osten ab, geradeaus weiter
		val nord = (0..40).map { 52.0 + it * 0.001 to 8.4 }
		val ost = (0..10).map { 52.01 to 8.4 + it * 0.001 }
		val weg = Wegschaetzung.folgen(listOf(nord, ost), 52.0002 to 8.4001, 5.0)
		assertNotNull(weg)
		assertTrue(weg!!.last().first > 52.02)
		assertEquals(8.4, weg.last().second, 0.0001)
	}

	@Test
	fun ohneStrasseNichts() {
		assertNull(Wegschaetzung.folgen(emptyList(), 52.0 to 8.4, 0.0))
	}
}
