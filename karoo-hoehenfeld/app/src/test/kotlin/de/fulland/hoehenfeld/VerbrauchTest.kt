/*
 * Datei: VerbrauchTest.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 14:02
 */
package de.fulland.hoehenfeld

import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

	@Test
	fun medientest() {
		fun dienst(klasse: String, offen: Boolean, recht: String? = null) = ServiceInfo().apply {
			name = klasse
			exported = offen
			permission = recht
		}
		val paket = PackageInfo().apply {
			packageName = "io.hammerhead.test"
			services = arrayOf(dienst("a.MediaA", false), dienst("a.MediaB", true, "x.GEHEIM"), dienst("a.MediaC", true), dienst("a.MediaD", true, "x.NORMAL"), dienst("a.Anderes", true))
		}
		assertEquals(
			listOf("OFFEN · D · MediaC", "OFFEN mit NORMAL · D · MediaD", "geschützt · D · MediaB", "gesperrt · D · MediaA"),
			Medientest.zeilen(paket) { it == "x.NORMAL" },
		)
		assertTrue(Medientest.bericht(context).isNotEmpty())
		assertTrue(Medientest.lauter(context).isNotEmpty())
	}
}
