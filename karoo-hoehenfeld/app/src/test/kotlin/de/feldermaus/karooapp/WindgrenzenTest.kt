/*
 * Datei: WindgrenzenTest.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class WindgrenzenTest {
	@Test
	fun orangeSchiebtRotMit() {
		assertArrayEquals(intArrayOf(10, 16, 17, 3), Windgrenzen.ordnen(intArrayOf(10, 16, 15, 3), Windgrenzen.GEGEN))
	}

	@Test
	fun rotSchiebtOrangeMit() {
		assertArrayEquals(intArrayOf(10, 8, 9, 3), Windgrenzen.ordnen(intArrayOf(10, 10, 9, 3), Windgrenzen.STARK))
	}

	@Test
	fun grenzenWerdenEingehalten() {
		assertArrayEquals(intArrayOf(1, 39, 40, 0), Windgrenzen.ordnen(intArrayOf(0, 45, 45, -2), Windgrenzen.GEGEN))
	}
}
