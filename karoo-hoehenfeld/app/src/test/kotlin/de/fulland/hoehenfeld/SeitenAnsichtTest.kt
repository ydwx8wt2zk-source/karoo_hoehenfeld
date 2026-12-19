/*
 * Datei: SeitenAnsichtTest.kt
 * Version: 1.3.0
 * Geändert: 19.12.2026 08:46
 */
package de.fulland.hoehenfeld

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import io.hammerhead.karooext.models.BatteryStatus
import io.hammerhead.karooext.models.SavedDevices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w256dp-h427dp-300dpi")
class SeitenAnsichtTest {
	private val anstieg = SeitenWerte.VORSCHAU.copy(
		geschwindigkeit = 14.2 / 3.6, windrichtung = 200.0, gegenwind = 18.0, wind = 21.0, boeen = 34.0,
		strecke = 118_400.0, restStrecke = 117_100.0, watt = 285.0, puls = 168.0, anstieg = 1846.0, hoehe = 1612.0,
		steigung = 8.4, temperatur = 31.0, gang = 3.0, axsTeile = listOf(AkkuTeile.teil("RED RD XPLR MAX 46T", Akkustufe.TIEF)), radarAkku = Akkustufe.OK, fahrzeit = 8_030_000.0,
	)
	private val abfahrt = SeitenWerte.VORSCHAU.copy(
		geschwindigkeit = 102.3 / 3.6, windrichtung = 98.0, gegenwind = 1.0, wind = 9.0, boeen = 15.0,
		watt = 0.0, kadenz = 0.0, puls = 121.0, steigung = -16.2, temperatur = -3.0, gang = 12.0, axsTeile = listOf(AkkuTeile.teil("RED CONTROLLER (R)", Akkustufe.LEER)), radarAkku = Akkustufe.TIEF, fahrzeit = 8_110_000.0,
	)

	@Test
	fun seitenZeichnen() {
		Locale.setDefault(Locale.GERMANY)
		bild("1_rueckenwind", SeitenWerte.VORSCHAU, false)
		bild("2_anstieg", anstieg, false)
		bild("3_abfahrt_nacht", abfahrt, true)
		bild("4_ohne_daten", SeitenWerte(), false)
		axsBild("5_axs_halb", AxsDataType.VORSCHAU, 480, 363, false)
		axsBild("6_axs_klein", AxsDataType.VORSCHAU, 480, 145, true)
		axsBild("7_axs_leer", emptyList(), 480, 145, false)
	}

	@Test
	fun farbstufen() {
		assertNull(SeitenFarben.zone(100, listOf(110, 128)))
		assertNull(SeitenFarben.zone(0, listOf(110, 128)))
		assertEquals(SeitenFarben.zone(500, listOf(1, 2, 3, 4, 5)), SeitenFarben.wind(15))
		assertEquals(Akkustufe.LEER, Akkustufe.ausStatus(4.0))
		assertNull(Akkustufe.ausStatus(5.0))
		assertEquals("7.3", Format.dezimal(SeitenWerte.VORSCHAU.climbIndex))
		assertNull(SeitenWerte(strecke = 900.0, anstieg = 50.0).climbIndex)
		assertEquals(0.0, SeitenWerte(strecke = 5000.0, anstieg = 0.0).climbIndex)
		assertEquals("0.0", Format.dezimal(-0.04))
	}

	@Test
	fun axsTeile() {
		assertEquals(listOf("Schaltwerk", "Hebel links", "Hebel rechts", "Blip 5797", "Blip 5810", "Powermeter"), AxsDataType.VORSCHAU.map { it.name })
		assertNull(AkkuTeile.teil("12345", Akkustufe.TIEF).kurzname)

		fun detail(status: BatteryStatus?, zeit: Long?) = SavedDevices.SavedDevice.DeviceDetail(status, zeit, null, null)
		fun geraet(name: String, typ: String, detail: SavedDevices.SavedDevice.DeviceDetail, teile: Map<String, SavedDevices.SavedDevice.DeviceDetail>? = null) =
			SavedDevices.SavedDevice(name, "ANT_PLUS", name, true, detail, teile, listOf(typ), null)
		val jetzt = 1_000_000_000L
		val alt = jetzt - 13 * 60 * 60 * 1000L
		val geraete = AkkuTeile.lesen(
			SavedDevices(
				listOf(
					geraet("Gravel", "TYPE_SHIFTING_REAR_GEAR_ID", detail(null, null), mapOf("RED RD XPLR MAX 46T" to detail(BatteryStatus.GOOD, jetzt), "RED CONTROLLER (L)" to detail(BatteryStatus.LOW, alt))),
					geraet("Power 20928", "TYPE_POWER_ID", detail(BatteryStatus.CRITICAL, alt)),
					geraet("Power 51689", "TYPE_POWER_ID", detail(BatteryStatus.NEW, jetzt)),
					geraet("Varia", "TYPE_RADAR_ID", detail(BatteryStatus.OK, jetzt)),
					geraet("Brustgurt", "TYPE_HEART_RATE_ID", detail(BatteryStatus.CRITICAL, jetzt)),
				),
			),
		)
		val teile = AkkuTeile.axs(geraete, jetzt)
		assertEquals(listOf("Schaltwerk", "Hebel links", "Powermeter"), teile.map { it.name })
		assertEquals("Hebel links", SeitenWerte(axsTeile = teile).axsSchwaechstes?.name)
		assertEquals(Akkustufe.OK, AkkuTeile.radar(geraete, jetzt))
		assertEquals(Akkustufe.LEER, AkkuTeile.mitSchaltwerk(teile, Akkustufe.LEER).first().stufe)
	}

	@Test
	fun verpflegung() {
		val start = Verpflegung.naechste(0.0, 15, 45)
		assertEquals("15:00", start?.text)
		assertEquals(false, start?.essen)
		assertEquals("Jetzt", Verpflegung.naechste(900_000.0, 15, 45)?.text)
		assertEquals("14:00", Verpflegung.naechste(960_000.0, 15, 45)?.text)
		// Bei gleichem Zeitpunkt steht beides im Titel
		assertEquals("Beides", Verpflegung.naechste(2_650_000.0, 15, 45)?.titel)
		assertEquals("Beides", Verpflegung.naechste(2_700_000.0, 15, 45)?.titel)
		assertEquals("Essen", Verpflegung.naechste(0.0, 0, 45)?.titel)
		assertNull(Verpflegung.naechste(0.0, 0, 0))
		assertNull(Verpflegung.naechste(null, 15, 45))
	}

	private fun bild(name: String, werte: SeitenWerte, nacht: Boolean) {
		val context = RuntimeEnvironment.getApplication()
		speichern(name, SeitenAnsicht.bauen(context, 480, 726, werte, nacht), 480, 726)
	}

	private fun axsBild(name: String, teile: List<AkkuTeil>, breite: Int, hoehe: Int, nacht: Boolean) {
		val context = RuntimeEnvironment.getApplication()
		speichern(name, AxsAnsicht.bauen(context, breite, hoehe, teile, nacht), breite, hoehe)
	}

	private fun speichern(name: String, views: RemoteViews, breite: Int, hoehe: Int) {
		val context = RuntimeEnvironment.getApplication()
		val eltern = FrameLayout(context)
		val view = views.apply(context, eltern)
		eltern.addView(view)
		eltern.measure(
			View.MeasureSpec.makeMeasureSpec(breite, View.MeasureSpec.EXACTLY),
			View.MeasureSpec.makeMeasureSpec(hoehe, View.MeasureSpec.EXACTLY),
		)
		eltern.layout(0, 0, breite, hoehe)
		val bitmap = Bitmap.createBitmap(breite, hoehe, Bitmap.Config.ARGB_8888)
		eltern.draw(Canvas(bitmap))
		val datei = File("build/vorschau/$name.png")
		datei.parentFile?.mkdirs()
		datei.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}
}
