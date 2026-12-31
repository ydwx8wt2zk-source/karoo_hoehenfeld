/*
 * Datei: ReifendruckTest.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReifendruckTest {
	private val minute = 60_000L
	private val start = 1_000_000_000L

	private fun stand(pruefer: Reifenpruefer, reifen: Reifen, ziel: Double? = null, jetzt: Long = start) = pruefer.stand(reifen, ziel, 0.3, jetzt)

	@Test
	fun lagen() {
		val pruefer = Reifenpruefer()
		assertEquals(Drucklage.KEIN_SIGNAL, stand(pruefer, Reifen.VORN).lage)
		pruefer.melden(Reifen.VORN, 4_620.0, null, null, start)
		assertEquals(Reifenstand(4.6, null, 0.3, Drucklage.OHNE_ZIEL, "Vorn"), stand(pruefer, Reifen.VORN))
		assertEquals("Vorn stabil", stand(pruefer, Reifen.VORN, 4.9).text)
		assertEquals(Drucklage.DANEBEN to "Vorn niedrig", stand(pruefer, Reifen.VORN, 5.0).let { it.lage to it.text })
		assertEquals(Drucklage.KRITISCH to "Vorn zu niedrig", stand(pruefer, Reifen.VORN, 5.5).let { it.lage to it.text })
		assertEquals(Drucklage.DANEBEN to "Vorn hoch", stand(pruefer, Reifen.VORN, 3.5).let { it.lage to it.text })
		// Ziel und Toleranz aus dem Karoo, die eigene Einstellung hat Vorrang
		pruefer.melden(Reifen.HINTEN, 4_400.0, 4_800.0, 500.0, start)
		assertEquals(Reifenstand(4.4, 4.8, 0.5, Drucklage.GUT, "Hinten stabil"), stand(pruefer, Reifen.HINTEN))
		assertEquals(Drucklage.DANEBEN, stand(pruefer, Reifen.HINTEN, 4.8).lage)
		// Unsinnige Werte ändern nichts, nach fünf Minuten Stille fehlt das Signal
		pruefer.melden(Reifen.HINTEN, 99_000.0, null, null, start)
		assertEquals(4.4, stand(pruefer, Reifen.HINTEN).druck!!, 0.0)
		assertEquals(Drucklage.KEIN_SIGNAL, stand(pruefer, Reifen.HINTEN, jetzt = start + 5 * minute).lage)
	}

	private fun fahren(minuten: Int, vorn: (Int) -> Double?, hinten: (Int) -> Double?): List<Pair<Int, Reifen>> {
		val pruefer = Reifenpruefer()
		pruefer.fahrtBeginnt(start)
		val warnungen = mutableListOf<Pair<Int, Reifen>>()
		for (sekunde in 0..minuten * 60 step 10) {
			val jetzt = start + sekunde * 1_000L
			vorn(sekunde)?.let { pruefer.melden(Reifen.VORN, it, null, null, jetzt) }
			hinten(sekunde)?.let { pruefer.melden(Reifen.HINTEN, it, null, null, jetzt) }
			pruefer.warnung(jetzt)?.let { warnungen += sekunde / 60 to it.first }
		}
		return warnungen
	}

	@Test
	fun abkuehlenIstKeinVerlust() {
		// Aus der Wohnung in die Kälte: beide verlieren in 20 Minuten 0,4 bar
		val kalt = { sekunde: Int -> 4_600.0 - 400.0 * minOf(sekunde / 1_200.0, 1.0) }
		assertEquals(emptyList<Pair<Int, Reifen>>(), fahren(60, kalt) { kalt(it) + 200 })
		assertEquals(emptyList<Pair<Int, Reifen>>(), fahren(60, kalt) { null })
	}

	@Test
	fun plattfuss() {
		val fest = { _: Int -> 4_800.0 }
		// Schnell: ein bar in fünf Minuten, schleichend: ein halbes in zwanzig
		val schnell = fahren(8, { 4_600.0 - 1_000.0 * maxOf(0, it - 180) / 300.0 }, fest)
		assertEquals(Reifen.VORN, schnell.single().second)
		assertEquals(4, schnell.single().first)
		val langsam = fahren(30, fest) { 4_600.0 - 500.0 * it / 1_200.0 }
		assertEquals(listOf(Reifen.HINTEN, Reifen.HINTEN), langsam.map { it.second })
		assertEquals(12, langsam.first().first)
		// Ein einzelner Messfehler löst nichts aus
		assertEquals(emptyList<Pair<Int, Reifen>>(), fahren(30, { if (it == 600) 4_200.0 else 4_600.0 }, fest))
	}

	@Test
	fun verlustText() {
		assertEquals("−0.4 in 20 Min.", Verlust(4, 20).text)
		assertNull(Reifenpruefer().verlust(Reifen.VORN, start))
	}
}
