/*
 * Datei: HelligkeitTest.kt
 * Version: 1.0.0
 * Geändert: 21.12.2026 07:26
 */
package de.fulland.hoehenfeld

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class HelligkeitTest {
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
		assertEquals(listOf(49 to true, 249 to false), folge)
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
