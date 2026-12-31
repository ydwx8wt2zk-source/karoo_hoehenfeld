/*
 * Datei: WlanTest.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.net.wifi.WifiManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class WlanTest {
	private val context = RuntimeEnvironment.getApplication()

	@Test
	fun umschalten() {
		@Suppress("DEPRECATION")
		(context.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled = false
		assertEquals(Wlanlage.AUS, Wlan.lage(context))
		assertTrue(Wlan.umschalten(context) {})
		assertEquals(Wlanlage.AN, Wlan.lage(context))
		assertTrue(Wlan.umschalten(context) {})
		assertEquals(Wlanlage.AUS, Wlan.lage(context))
	}

	@Test
	fun bleibtKurzOffen() {
		Schnellzugriff.aktion(context, SchnellAktion.OEFFNEN, 1_000)
		Schnellzugriff.aktion(context, SchnellAktion.TITEL, 2_000)
		assertEquals(false, Schnellzugriff.stand(context, 6_500)?.musikLaeuft)
		assertNull(Schnellzugriff.stand(context, 7_500))
	}
}
