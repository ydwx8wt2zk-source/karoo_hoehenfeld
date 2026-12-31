/*
 * Datei: HelligkeitTest.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class HelligkeitTest {
	// Ein gleichbleibender Wert kommt nur einmal, trotzdem wird es nach zehn Sekunden dunkel
	@Test
	fun gleichbleibend() {
		val r = Helligkeitsrechner()
		r.messen(10f, 0, 50)
		assertFalse(r.dunkel)
		for (s in 1..12) r.halten(s * 1000L, 50)
		assertTrue(r.dunkel)
		// Mit eingestellten 3 Sekunden geht es schneller
		val schnell = Helligkeitsrechner()
		schnell.messen(10f, 0, 50, 3_000, 30_000)
		for (s in 1..4) schnell.halten(s * 1000L, 50, 3_000, 30_000)
		assertTrue(schnell.dunkel)
	}

	@Test
	fun tunnel() {
		val rechner = Helligkeitsrechner()
		val folge = mutableListOf<Pair<Int, Boolean>>()
		fun messen(von: Int, bis: Int, lux: Float) {
			for (sekunde in von until bis) {
				val vorher = rechner.dunkel
				rechner.messen(lux, sekunde * 1_000L, 50)
				if (rechner.dunkel != vorher) folge += sekunde to rechner.dunkel
			}
		}
		// Hell, dann ein Tunnel von einer Minute, eine kurze Lichtung und danach wieder hell
		messen(0, 30, 2_000f)
		messen(30, 90, 10f)
		messen(90, 95, 2_000f)
		messen(95, 120, 10f)
		messen(120, 400, 2_000f)
		assertEquals(listOf(49 to true, 240 to false), folge)
	}

	@Test
	fun tasten() {
		val context = RuntimeEnvironment.getApplication()
		assertEquals(Tastenaktion.RADARTON, Tastenaktion.finden("radarton"))
		val an = Einstellungen.radarton(context)
		Tastenaktion.ausfuehren(context, Tastenaktion.RADARTON, 0L)
		assertEquals(!an, Einstellungen.radarton(context))
		Tastenaktion.ausfuehren(context, Tastenaktion.RADARTON, 0L)
		assertEquals("Rücklicht nicht gekoppelt", Tastenaktion.ausfuehren(context, Tastenaktion.LICHT, 0L)?.let { "${it.title} ${it.detail}" })
		assertEquals("Keine Fahrt", Tastenaktion.ausfuehren(context, Tastenaktion.VERPFLEGUNG, 0L)?.title)
	}
}
