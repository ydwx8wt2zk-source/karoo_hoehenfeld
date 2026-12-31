/*
 * Datei: VerbrauchTest.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VerbrauchTest {
	private val context = RuntimeEnvironment.getApplication()

	@Test
	fun kalorien() {
		Verpflegungsstand.neueFahrt(context)
		assertNull(Verpflegungsstand.kalorien)
		Verpflegungsstand.arbeit(40.0)
		assertEquals(40.0, Verpflegungsstand.kalorien)
		Verpflegungsstand.verbrauch(42.0)
		Verpflegungsstand.arbeit(43.0)
		Verpflegungsstand.verbrauch(null)
		assertEquals(42.0, Verpflegungsstand.kalorien)
		Verpflegungsstand.neueFahrt(context)
		assertNull(Verpflegungsstand.kalorien)
	}
}
