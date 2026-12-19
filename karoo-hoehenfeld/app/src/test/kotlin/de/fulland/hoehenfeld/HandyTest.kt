/*
 * Datei: HandyTest.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 14:18
 */
package de.fulland.hoehenfeld

import android.bluetooth.BluetoothManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class HandyTest {
	private val context = RuntimeEnvironment.getApplication()

	@Test
	fun rechte() {
		assertFalse(Handy.erlaubt(context))
		shadowOf(context).grantPermissions(*Handy.RECHTE)
		assertTrue(Handy.erlaubt(context))
	}

	@Test
	fun ohneBluetooth() {
		shadowOf(context).grantPermissions(*Handy.RECHTE)
		shadowOf((context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter).setEnabled(false)
		val zeilen = mutableListOf<Pair<String, Boolean>>()
		Handy.koppeln(context) { text, fertig -> zeilen += text to fertig }
		ShadowLooper.idleMainLooper()
		assertEquals(listOf("Bluetooth ist am Karoo ausgeschaltet." to true), zeilen)
		assertFalse(Handy.eingerichtet(context))
		assertFalse(Handy.bereit)
		// Ohne Kopplung dürfen die Tasten nichts auslösen
		Handy.lautstaerke(context, true)
		Handy.trennen()
	}
}
