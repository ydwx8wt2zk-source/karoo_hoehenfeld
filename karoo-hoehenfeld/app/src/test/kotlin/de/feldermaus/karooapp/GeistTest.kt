package de.feldermaus.karooapp

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "de-rDE-w256dp-h427dp-300dpi")
class GeistTest {
	@Before
	fun ohneKaroo() {
		shadowOf(RuntimeEnvironment.getApplication()).declareActionUnbindable("KarooSystem")
	}

	// Fährt eine Route mit festem Tempo, eine Pause verschiebt nur die Uhr nicht
	private fun fahren(rechner: Geistrechner, kmh: Double, bis: Double, start: Double = 0.0) {
		var meter = start
		var sekunde = 0.0
		while (meter <= bis) {
			rechner.melden(7, 10_000.0, meter, sekunde, meter)
			sekunde += 1
			meter += kmh / 3.6
		}
	}

	@Test
	fun rechner() {
		val alt = Geistrechner()
		fahren(alt, 25.0, 10_000.0)
		val fahrt = alt.fahrt(1L)
		assertNotNull(fahrt)
		assertTrue(fahrt!!.vollstaendig)
		assertEquals(1440.0, fahrt.dauer.toDouble(), 20.0)

		val neu = Geistrechner()
		fahren(neu, 30.0, 5_000.0)
		val stand = neu.stand(Geistart.BESTZEIT, 27, fahrt, 1L)
		// 5 km bei 30 statt 25 km/h: 120 Sekunden vor und etwa 833 Meter voraus
		assertEquals(120.0, stand.sekunden!!.toDouble(), 3.0)
		assertEquals(833.0, stand.meter!!.toDouble(), 25.0)
		assertEquals(1, stand.lage)
		assertEquals("+2:00", Geiststand.zeitText(120))
		assertEquals("−0:05", Geiststand.zeitText(-5))

		// Tempo 27 ohne Route über die Distanz
		val tempo = Geistrechner()
		for (s in 0..600) tempo.melden(null, null, null, s.toDouble(), s * 25 / 3.6)
		val t = tempo.stand(Geistart.TEMPO, 27, null, null)
		assertTrue((t.sekunden ?: 0) < -40)
		assertNull(t.eigene)

		// Mitten auf der Route einsteigen: verglichen wird ab dem Startpunkt
		val spaet = Geistrechner()
		fahren(spaet, 25.0, 6_000.0, 3_000.0)
		assertEquals(0.0, spaet.stand(Geistart.BESTZEIT, 27, fahrt, 1L).sekunden!!.toDouble(), 3.0)

		// Laufende Fahrt übersteht einen Neustart
		val zweit = Geistrechner()
		zweit.lesen(neu.text())
		assertEquals(neu.text(), zweit.text())
	}

	@Test
	fun speicher() {
		val context = RuntimeEnvironment.getApplication()
		val voll = Geistrechner().also { fahren(it, 25.0, 10_000.0) }.fahrt(1_000L)!!
		val halb = Geistrechner().also { fahren(it, 32.0, 4_000.0) }.fahrt(2_000L)!!
		Geistspeicher.merken(context, 7, 10_000.0, voll)
		Geistspeicher.merken(context, 7, 10_000.0, halb)
		val strecke = Geistspeicher.strecke(context, 7)!!
		assertEquals(2, strecke.fahrten.size)
		// Eine abgebrochene Fahrt wird nie Bestzeit, aber letzte Fahrt
		assertEquals(1_000L, strecke.beste()?.datum)
		assertEquals(2_000L, strecke.letzte()?.datum)
		for (i in 3..9) Geistspeicher.merken(context, 7, 10_000.0, Geistrechner().also { fahren(it, 20.0, 10_000.0) }.fahrt(i * 1_000L)!!)
		val viele = Geistspeicher.strecke(context, 7)!!
		assertEquals(6, viele.fahrten.size)
		assertEquals(1_000L, viele.beste()?.datum)
		Geistspeicher.loeschen(context, 7)
		assertNull(Geistspeicher.strecke(context, 7))
	}

	@Test
	fun reserve() {
		val r = Reserverechner()
		r.melden(200.0, 250, 20_000.0, 0)
		assertEquals(1.0, r.anteil!!, 0.001)
		// 2 Minuten mit 100 Watt über der FTP kosten 12 kJ
		for (s in 1..120) r.melden(350.0, 250, 20_000.0, s * 1000L)
		assertEquals(0.4, r.anteil!!, 0.01)
		// Danach locker: füllt sich, aber langsam
		for (s in 121..420) r.melden(150.0, 250, 20_000.0, s * 1000L)
		assertTrue(r.anteil!! in 0.6..0.95)
		// Lücken zählen höchstens drei Sekunden
		r.melden(1_000.0, 250, 20_000.0, 1_000_000L)
		assertTrue(r.anteil!! > 0.5)
		val hinweis = Kraftreserve.hinweis(0.2, 4_000.0, 100.0)
		assertEquals("Reserve 20 %", hinweis.title)
	}

	@Test
	fun bilder() {
		val context = RuntimeEnvironment.getApplication()
		val schrift = Typeface.createFromFile(File("src/test/schrift/IBMPlexSans-Bold.ttf"))
		val hoehen = ProfilDataType.BEISPIEL.punkte
		val vor = GeistDataType.VORSCHAU
		val zurueck = vor.copy(art = Geistart.LETZTE, sekunden = -95, meter = -540, gegner = 4_740.0)
		val gleich = vor.copy(sekunden = 4, meter = 30, gegner = 4_170.0)
		val tempo = Geiststand(Geistart.TEMPO, -38, -290, null, 27, null, null, null)
		fun feld(name: String, stand: Geiststand, hoehe: Int, nacht: Boolean) = speichern(name, GeistAnsicht.zeichnen(context, 480, hoehe, stand, hoehen, nacht))
		feld("geist_1", vor, 365, false)
		feld("geist_2", zurueck, 365, false)
		feld("geist_3", gleich, 365, true)
		feld("geist_4", tempo, 365, false)
		feld("geist_5", vor, 742, false)
		feld("geist_6", zurueck, 120, false)
		val tag = SeitenWerte.VORSCHAU.copy(temperatur = 4.0)
		val grund = Instrumente.VORSCHAU.copy(farbig = true, regen = null, licht = Lichtstufe.AUTO)
		seite("geist_7", SeitenAnsicht.bauen(context, 480, 726, tag.copy(geist = vor), false, instrumente = grund), schrift)
		seite("geist_8", SeitenAnsicht.bauen(context, 480, 726, tag.copy(geist = zurueck), true, instrumente = grund), schrift)
		val form = (0..Anstiegslage.PUNKTE).map { Profil.hoehe(hoehen, 3_400.0 + 2_800.0 * it / Anstiegslage.PUNKTE) }
		val lage = Anstiegslage(1_240, 86, 7.1, 270, 2_800.0, form, 52, 820)
		val berg = tag.copy(steigung = 8.4, watt = 352.0)
		seite("geist_9", SeitenAnsicht.bauen(context, 480, 726, berg.copy(reserve = 0.62), false, anstieg = lage, instrumente = grund), schrift)
		seite("geist_a", SeitenAnsicht.bauen(context, 480, 726, berg.copy(reserve = 0.18), false, anstieg = lage, instrumente = grund), schrift)

		seite("geist_r", SeitenAnsicht.bauen(context, 480, 726, tag, false, abbiegen = Abbiegehinweis.BEISPIEL, instrumente = Instrumente.VORSCHAU), schrift)
		seite("geist_k", SeitenAnsicht.bauen(context, 480, 726, tag, false, abbiegen = Abbiegehinweis.BEISPIEL), schrift)
		seite("geist_f", SeitenAnsicht.bauen(context, 480, 726, tag.copy(geist = vor), false, abbiegen = Abbiegehinweis.BEISPIEL, instrumente = grund), schrift)
		Geistspeicher.merken(context, 11, 62_400.0, Geistrechner().also { r -> var m = 0.0; var s = 0.0; while (m < 62_400) { r.melden(11, 62_400.0, m, s, m); m += 7.4; s += 1 } }.fahrt(1_789_000_000_000)!!)
		val app = Robolectric.buildActivity(MainActivity::class.java, Intent(context, MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.GEIST.ordinal)).setup().get()
		menu("geist_m", app.findViewById<View>(R.id.menu_kopf).parent as View)
		val zonen = Robolectric.buildActivity(MainActivity::class.java, Intent(context, MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.ZONEN.ordinal)).setup().get()
		menu("geist_z", zonen.findViewById<View>(R.id.menu_kopf).parent as View)
	}

	private fun speichern(name: String, bild: Bitmap) {
		File("build/vorschau").mkdirs()
		File("build/vorschau/$name.png").outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}

	private fun seite(name: String, views: android.widget.RemoteViews, schrift: Typeface) {
		val context = RuntimeEnvironment.getApplication()
		val ansicht = views.apply(context, android.widget.FrameLayout(context))
		ansicht.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(726, View.MeasureSpec.EXACTLY))
		ansicht.layout(0, 0, 480, 726)
		val bild = Bitmap.createBitmap(480, 726, Bitmap.Config.ARGB_8888)
		ansicht.draw(Canvas(bild))
		speichern(name, bild)
	}

	private fun menu(name: String, ansicht: View) {
		ansicht.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
		ansicht.layout(0, 0, 480, ansicht.measuredHeight)
		val bild = Bitmap.createBitmap(480, ansicht.measuredHeight, Bitmap.Config.ARGB_8888)
		ansicht.draw(Canvas(bild).apply { drawColor(android.graphics.Color.BLACK) })
		speichern(name, bild)
	}
}
