/*
 * Datei: LichtTest.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class LichtTest {
	private fun meldung(modus: String, vararg modi: String): ByteArray {
		val paket = Parcel.obtain()
		paket.writeString(modus)
		paket.writeString("TAILLIGHT")
		paket.writeInt(modi.size)
		modi.forEach(paket::writeString)
		return paket.marshall().also { paket.recycle() }
	}

	// Verhält sich wie der Sensordienst des Karoo
	private inner class Steuerung : Binder() {
		var empfaenger: IBinder? = null
		val rufe = mutableListOf<Pair<Int, String?>>()

		init {
			attachInterface(null, "io.hammerhead.sensorservice.LightCommandConnectionAIDL")
		}

		override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
			data.enforceInterface("io.hammerhead.sensorservice.LightCommandConnectionAIDL")
			data.readString()
			assertEquals(1, data.readInt())
			rufe += code to data.readString()
			if (code == 1) {
				data.readString()
				data.readString()
				data.readString()
				repeat(5) { data.readInt() }
				assertEquals(listOf("TYPE_BIKE_LIGHT_ID"), data.readArrayList(null))
				assertEquals(0, data.readArrayList(null)?.size)
				repeat(3) { assertEquals(1, data.readInt()) }
				repeat(2) { assertNull(data.readString()) }
				repeat(5) { assertEquals(-1, data.readInt()) }
				assertNull(data.readString())
				assertEquals(0, data.readInt())
				assertEquals(0, data.createIntArray()?.size)
				assertEquals(-1, data.readInt())
				empfaenger = data.readStrongBinder()
			}
			reply?.writeNoException()
			return true
		}

		fun melden(inhalt: ByteArray) {
			val daten = Parcel.obtain()
			val antwort = Parcel.obtain()
			daten.writeInterfaceToken("io.hammerhead.aidlrx.IParcelableListener")
			daten.writeString("1")
			daten.writeString("LightParameters")
			daten.writeByteArray(inhalt)
			daten.writeInt(0)
			assertTrue(empfaenger!!.transact(1, daten, antwort, 0))
		}
	}

	private class Sensoren(private val nummer: Int, private val steuerung: Binder) : Binder() {
		override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
			if (code != nummer) return false
			reply?.writeNoException()
			reply?.writeStrongBinder(steuerung)
			return true
		}
	}

	@Test
	fun schalten() {
		val steuerung = Steuerung()
		val dienst = Lichtdienst.oeffnen(Sensoren(18, steuerung))!!
		assertFalse(dienst.schalten("OFF"))
		assertTrue(dienst.beobachten("licht-1"))
		assertTrue(dienst.staende.isEmpty())
		steuerung.melden(meldung("STEADY4", "OFF", "STEADY4"))
		val stand = dienst.staende.getValue("licht-1")
		assertEquals(Lichtstand(Lichtlage.DA, "STEADY4", listOf("STEADY4")), stand)
		assertTrue(stand.an)
		assertTrue(dienst.schalten("OFF"))
		assertEquals(listOf(1 to "licht-1", 3 to "licht-1"), steuerung.rufe)
		steuerung.melden(meldung("OFF", "STEADY4"))
		assertFalse(dienst.staende.getValue("licht-1").an)
	}

	@Test
	fun andereSoftware() {
		assertNotNull(Lichtdienst.oeffnen(Sensoren(17, Steuerung())))
		// Unbekannte Nummer oder falscher Gesprächspartner: Taste bleibt ohne Wirkung
		assertNull(Lichtdienst.oeffnen(Sensoren(25, Steuerung())))
		assertNull(Lichtdienst.oeffnen(Sensoren(18, Binder())))
		assertNull(Lichtdienst.lesen(ByteArray(0)))
	}

	@Test
	fun ohneLicht() {
		assertEquals(Lichtlage.FEHLT, Licht.stand(1_000).lage)
		Licht.weiter(1_000)
		assertEquals(Lichtstufe.AUTO, Licht.stand(1_000).stufe)
		assertEquals(listOf(Lichtstufe.AN, Lichtstufe.AUS, Lichtstufe.AUTO), Lichtstufe.entries.map { it.naechste() })
		assertEquals("STEADY4", Lichtstand(Lichtlage.DA, "OFF", listOf("FAST_FLASH", "STEADY4")).leuchten)
	}

	@Test
	fun automatik() {
		val automatik = Lichtautomatik()
		automatik.start(0)
		automatik.radar(sendet = true, auto = false, jetzt = 100)
		assertTrue(automatik.sollAn(1_000))
		assertFalse(automatik.sollAn(9_000))
		// Ein Auto kommt, überholt und ist weg
		automatik.radar(sendet = true, auto = true, jetzt = 60_000)
		assertTrue(automatik.sollAn(60_500))
		assertTrue(automatik.sollAn(90_000))
		automatik.radar(sendet = true, auto = false, jetzt = 95_000)
		assertTrue(automatik.sollAn(102_000))
		assertFalse(automatik.sollAn(103_500))
		// Fällt das Radar unterwegs aus, geht das Licht an und danach wieder aus
		automatik.radar(sendet = false, auto = false, jetzt = 200_000)
		assertFalse(automatik.sollAn(203_000))
		assertTrue(automatik.sollAn(205_500))
		automatik.radar(sendet = true, auto = false, jetzt = 210_000)
		assertFalse(automatik.sollAn(211_000))
	}

	@Test
	fun radarBrauchtLicht() {
		val automatik = Lichtautomatik()
		automatik.start(0)
		automatik.radar(sendet = true, auto = false, jetzt = 100)
		assertFalse(automatik.sollAn(9_000))
		// Verstummt gleich nach dem Ausschalten: Licht bleibt für den Rest der Fahrt an
		automatik.radar(sendet = false, auto = false, jetzt = 12_000)
		assertTrue(automatik.sollAn(17_500))
		automatik.radar(sendet = true, auto = false, jetzt = 18_000)
		assertTrue(automatik.sollAn(100_000))
	}

	@Test
	fun dunkelheit() {
		val automatik = Lichtautomatik()
		automatik.start(0)
		automatik.radar(sendet = true, auto = false, jetzt = 100)
		assertTrue(automatik.sollAn(100_000, dunkel = true))
		assertFalse(automatik.sollAn(101_000, dunkel = false))
		// Beide Berechnungen stimmen beim Wechsel am Abend überein, und am Morgen wird es wieder hell
		for (tag in listOf(1_797_678_000_000L, 1_782_039_600_000L)) {
			val abend = Sonnenuntergang.berechnen(tag, 51.9, 8.38)!!
			assertFalse(Sonnenuntergang.istDunkel(abend - 5 * 60_000, 51.9, 8.38))
			assertTrue(Sonnenuntergang.istDunkel(abend + 5 * 60_000, 51.9, 8.38))
			assertFalse(Sonnenuntergang.istDunkel(tag, 51.9, 8.38))
		}
		// 19.12.2026: Aufgang in Gütersloh gegen 7:30 Uhr UTC
		assertTrue(Sonnenuntergang.istDunkel(1_797_663_600_000L, 51.9, 8.38))
		assertFalse(Sonnenuntergang.istDunkel(1_797_667_200_000L, 51.9, 8.38))
	}
}
