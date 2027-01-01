/*
 * Datei: WindquelleTest.kt
 * Version: 1.0.0
 * Geändert: 01.01.2027 15:48
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WindquelleTest {
	@Test
	fun liestUndRechnetRelativ() {
		val text = """{"minutely_15":{"time":[1000,1900],"wind_speed_10m":[14.0,16.0],"wind_gusts_10m":[26.0,28.0],"wind_direction_10m":[270.0,280.0]}}"""
		val punkte = Windquelle.lesen(text)
		assertNotNull(punkte)
		Windquelle.merken(1_500_000, punkte)
		Standort.kurs = 90.0
		assertEquals(14.0, Windquelle.wert(Windquelle.STAERKE, 1_500_000)!!, 0.01)
		assertEquals(26.0, Windquelle.wert(Windquelle.BOEEN, 1_500_000)!!, 0.01)
		// Wind von Westen, Fahrt nach Osten: Rückenwind, also 180 Grad
		assertEquals(180.0, Windquelle.wert(Windquelle.RELATIV, 1_500_000)!!, 0.01)
		assertEquals(280.0, Windquelle.wert(Windquelle.HERKUNFT, 2_000_000)!!, 0.01)
	}
}
