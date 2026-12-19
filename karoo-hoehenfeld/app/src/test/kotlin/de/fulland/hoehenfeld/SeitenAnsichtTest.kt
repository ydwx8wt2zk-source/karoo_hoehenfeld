/*
 * Datei: SeitenAnsichtTest.kt
 * Version: 1.4.0
 * Geändert: 19.12.2026 08:59
 */
package de.fulland.hoehenfeld

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w256dp-h427dp-300dpi")
class SeitenAnsichtTest {
	private val anstieg = SeitenWerte.VORSCHAU.copy(
		geschwindigkeit = 14.2 / 3.6, windrichtung = 200.0, gegenwind = 18.0, wind = 21.0, boeen = 34.0,
		strecke = 118_400.0, restStrecke = 117_100.0, watt = 285.0, puls = 168.0, anstieg = 1846.0, hoehe = 1612.0,
		steigung = 8.4, temperatur = 31.0, gang = 3.0, axsTeile = listOf(AkkuTeile.teil("RED RD XPLR MAX 46T", Akkustufe.TIEF)), radarAkku = Akkustufe.OK, pause = Verpflegung.naechste(2_630_000.0, 15, 45, trinkStart = 2_600),
	)
	private val abfahrt = SeitenWerte.VORSCHAU.copy(
		geschwindigkeit = 102.3 / 3.6, windrichtung = 98.0, gegenwind = 1.0, wind = 9.0, boeen = 15.0,
		watt = 0.0, kadenz = 0.0, puls = 121.0, steigung = -16.2, temperatur = -3.0, gang = 12.0, axsTeile = listOf(AkkuTeile.teil("RED CONTROLLER (R)", Akkustufe.LEER)), radarAkku = Akkustufe.TIEF, pause = Verpflegung.naechste(2_710_000.0, 15, 45),
	)

	@Test
	fun seitenZeichnen() {
		Locale.setDefault(Locale.GERMANY)
		bild("1_rueckenwind", SeitenWerte.VORSCHAU, false)
		bild("2_anstieg", anstieg, false)
		bild("3_abfahrt_nacht", abfahrt, true)
		bild("4_ohne_daten", SeitenWerte(), false)
		bild("8_quittiert", SeitenWerte.VORSCHAU.copy(pause = Verpflegung("Trinken", false, 0, faellig = false, quittiert = true)), false)
		kartenBild("k1", KartenDataType.VORSCHAU, 120, false)
		kartenBild("k2", KartenWerte(anstieg, "23:48 +1"), 145, false)
		kartenBild("k3", KartenWerte(abfahrt, "9:07"), 100, true)
		kartenBild("k4", KartenWerte(SeitenWerte(), Format.LEER), 120, false)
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
	fun ankunft() {
		val utc = TimeZone.getTimeZone("UTC")
		val zehnUhr = 10 * 3_600_000L
		// 40 km in 2 h mit Pausen, noch 30 km: 1:30 h
		assertEquals("11:30", Ankunft.text(zehnUhr, 40_000.0, 30_000.0, 7_200_000.0, utc))
		assertEquals("1:00 +1", Ankunft.text(zehnUhr, 40_000.0, 300_000.0, 7_200_000.0, utc))
		assertEquals("–", Ankunft.text(zehnUhr, 500.0, 30_000.0, 7_200_000.0, utc))
		assertEquals("–", Ankunft.text(zehnUhr, 40_000.0, null, 7_200_000.0, utc))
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
		// Bleibt fällig, bis zurückgesetzt wird
		assertEquals("Jetzt", Verpflegung.naechste(900_000.0, 15, 45)?.text)
		assertEquals("Jetzt", Verpflegung.naechste(1_200_000.0, 15, 45)?.text)
		assertEquals("14:00", Verpflegung.naechste(960_000.0, 15, 45, trinkStart = 900)?.text)
		assertEquals("Beides", Verpflegung.naechste(2_800_000.0, 15, 45)?.titel)
		assertEquals("Essen", Verpflegung.naechste(2_800_000.0, 15, 45, trinkStart = 2_700)?.titel)
		assertEquals("14:00", Verpflegung.naechste(60_000.0, 15, 45, trinkStart = 5_000, essStart = 5_000)?.text)
		assertNull(Verpflegung.naechste(0.0, 0, 0))
		assertNull(Verpflegung.naechste(null, 15, 45))
	}

	@Test
	fun timerAntippen() {
		val context = RuntimeEnvironment.getApplication()
		Verpflegungsstand.neueFahrt(context)
		assertEquals("Jetzt", Verpflegungsstand.anzeige(context, 1_000_000.0, 0)?.text)
		Verpflegungsstand.antippen(context, 10_000)
		assertEquals("✓", Verpflegungsstand.anzeige(context, 1_001_000.0, 11_000)?.text)
		// Prellen wird ignoriert
		Verpflegungsstand.antippen(context, 10_300)
		assertEquals("14:54", Verpflegungsstand.anzeige(context, 1_006_000.0, 16_000)?.text)
		// Zweites Antippen innerhalb der Quittung macht rückgängig
		Verpflegungsstand.antippen(context, 20_000)
		assertEquals(1_006L, Einstellungen.trinkStart(context))
		Verpflegungsstand.antippen(context, 22_000)
		assertEquals(1_000L, Einstellungen.trinkStart(context))
		assertEquals(0L, Einstellungen.essStart(context))
		Verpflegungsstand.neueFahrt(context)
		assertEquals(0L, Einstellungen.trinkStart(context))
	}

	@Test
	fun klickAufSeite() {
		val context = RuntimeEnvironment.getApplication()
		Verpflegungsstand.neueFahrt(context)
		Verpflegungsstand.anzeige(context, 1_000_000.0, 0)
		val views = SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, VerpflegungReceiver.klick(context))
		views.apply(context, FrameLayout(context)).findViewById<View>(R.id.zelle_pause).performClick()
		shadowOf(Looper.getMainLooper()).idle()
		assertEquals(1_000L, Einstellungen.trinkStart(context))
	}

	private fun bild(name: String, werte: SeitenWerte, nacht: Boolean) {
		val context = RuntimeEnvironment.getApplication()
		speichern(name, SeitenAnsicht.bauen(context, 480, 726, werte, nacht), 480, 726)
	}

	private fun kartenBild(name: String, werte: KartenWerte, hoehe: Int, nacht: Boolean) {
		val context = RuntimeEnvironment.getApplication()
		speichern(name, KartenAnsicht.bauen(context, 480, hoehe, werte, nacht), 480, hoehe)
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
