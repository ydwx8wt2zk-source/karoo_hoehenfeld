/*
 * Datei: MenuTest.kt
 * Version: 1.11.0
 * Geändert: 29.12.2026 16:52
 */
package de.fulland.hoehenfeld

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@Config(sdk = [32], qualifiers = "de-rDE-w256dp-h427dp-300dpi")
class MenuTest {
	// Im Test gibt es keinen Dienst des Karoo, die Verbindung kommt nie zustande
	@Before
	fun ohneKaroo() {
		shadowOf(RuntimeEnvironment.getApplication()).declareActionUnbindable("KarooSystem")
	}

	private fun speichern(name: String, ansicht: View) {
		ansicht.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
		ansicht.layout(0, 0, 480, 800)
		val bild = Bitmap.createBitmap(480, 800, Bitmap.Config.ARGB_8888)
		ansicht.draw(Canvas(bild))
		val datei = File("build/vorschau/$name.png")
		datei.parentFile?.mkdirs()
		datei.outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}

	// Die ganze Seite ohne Scrollen, für die Anleitung
	private fun ganz(name: String, ansicht: View) {
		ansicht.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
		ansicht.layout(0, 0, 480, ansicht.measuredHeight)
		val bild = Bitmap.createBitmap(480, ansicht.measuredHeight, Bitmap.Config.ARGB_8888)
		ansicht.draw(Canvas(bild).apply { drawColor(android.graphics.Color.BLACK) })
		File("build/vorschau").mkdirs()
		File("build/vorschau/$name.png").outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}

	@Test
	fun menu() {
		val app = Robolectric.buildActivity(MainActivity::class.java).setup().get()
		val inhalt = app.findViewById<View>(R.id.menu_kopf).parent as View
		fun titel() = app.findViewById<TextView>(R.id.menu_titel).text.toString()
		speichern("e0", inhalt)
		ganz("w_menu", inhalt)
		for ((nummer, seite) in Menuseite.entries.withIndex()) {
			app.findViewById<View>(seite.kachel).performClick()
			assertEquals(app.getString(seite.titel), titel())
			assertEquals(View.VISIBLE, app.findViewById<View>(seite.inhalt).visibility)
			assertEquals(View.GONE, app.findViewById<View>(R.id.seite_menu).visibility)
			speichern("e${nummer + 1}", inhalt)
			ganz("w_${seite.name.lowercase()}", inhalt)
			@Suppress("DEPRECATION")
			app.onBackPressed()
			assertEquals("KarooApp", titel())
		}
		assertFalse(app.isFinishing)
		@Suppress("DEPRECATION")
		app.onBackPressed()
		assertTrue(app.isFinishing)
	}

	@Test
	fun halteReichweite() {
		val ziel = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.HALTE.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		fun text(id: Int) = app.findViewById<TextView>(id).text.toString()
		assertEquals("600 m" to "5 km", text(R.id.halte_abstand_wert) to text(R.id.halte_umkreis_wert))
		app.findViewById<View>(R.id.halte_abstand_plus).performClick()
		repeat(9) { app.findViewById<View>(R.id.halte_umkreis_minus).performClick() }
		assertEquals("1000 m" to "2 km", text(R.id.halte_abstand_wert) to text(R.id.halte_umkreis_wert))
		assertEquals(1000 to 2, Einstellungen.halteAbstand(app) to Einstellungen.halteUmkreis(app))
	}

	@Test
	fun schalterUndErinnerung() {
		val ziel = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.VERPFLEGUNG.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		val wert = app.findViewById<TextView>(R.id.erinnerung_wert)
		assertEquals("alle 5 min", wert.text.toString())
		repeat(5) { app.findViewById<View>(R.id.erinnerung_plus).performClick() }
		assertEquals("neu starten", wert.text.toString())
		assertTrue(Einstellungen.erinnerungston(app))
		app.findViewById<View>(R.id.erinnerung_ton).performClick()
		assertFalse(Einstellungen.erinnerungston(app))
		// Den unteren Teil der Seite zeigen
		val rolle = app.findViewById<View>(R.id.menu_rolle)
		rolle.scrollTo(0, 400)
		speichern("f1", app.findViewById<View>(R.id.menu_kopf).parent as View)
	}

	@Test
	fun ftpUebernehmen() {
		val context = RuntimeEnvironment.getApplication()
		val rechner = Ftprechner()
		FahrtverlaufTest.fahrt(rechner, listOf(120, 170, 210, 150, 230, 190, 130, 220))
		Einstellungen.ftpSetzen(context, 240)
		val neu = Ftpspeicher.merken(context, rechner.auswerten(185)!!, 1_000_000)
		assertEquals(neu, Ftpspeicher.offen(context))
		val ziel = Intent(context, MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.ZONEN.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		assertEquals("240 W behalten", app.findViewById<TextView>(R.id.ftp_behalten).text.toString())
		(app.findViewById<View>(R.id.menu_zurueck).parent as View).performClick()
		speichern("j2", app.findViewById<View>(R.id.menu_kopf).parent as View)
		app.findViewById<View>(R.id.menu_zonen).performClick()
		speichern("j1", app.findViewById<View>(R.id.menu_kopf).parent as View)
		ganz("w_ftp", app.findViewById<View>(R.id.menu_kopf).parent as View)
		app.findViewById<View>(R.id.ftp_uebernehmen).performClick()
		assertEquals(neu.ftp, Einstellungen.ftp(app))
		assertEquals(View.GONE, app.findViewById<View>(R.id.ftp_karte).visibility)
		// Die nächste Fahrt wird mit dieser gemittelt, nachgewiesene 20 Minuten gelten mindestens
		assertEquals(neu.ftp - 10, Ftpspeicher.merken(context, neu.copy(ftp = neu.ftp - 20, aus20 = null), 2_000_000).ftp)
		assertEquals(400, Ftpspeicher.merken(context, neu.copy(aus20 = 400), 3_000_000).ftp)
		Ftpspeicher.erledigt(context)
		Einstellungen.eigeneZonenLoeschen(context)
	}

	@Test
	fun eigeneZonen() {
		val ziel = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.ZONEN.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		fun text(id: Int) = app.findViewById<TextView>(id).text.toString()
		val karoo = listOf(100, 120)
		assertEquals("wie im Karoo" to karoo, text(R.id.puls_wert) to Trainingszonen.puls(app, karoo))
		app.findViewById<View>(R.id.puls_plus).performClick()
		repeat(10) { app.findViewById<View>(R.id.ftp_plus).performLongClick() }
		assertEquals("186 bpm" to "250 W", text(R.id.puls_wert) to text(R.id.ftp_wert))
		assertEquals(listOf(112, 130, 149, 167, 186), Trainingszonen.puls(app, karoo))
		assertEquals(listOf("bis 138", "139 – 188", "ab 376"), listOf(0, 1, 6).map { Trainingszonen.bereich(Trainingszonen.watt(app, karoo), it, true) })
		speichern("f9", app.findViewById<View>(R.id.menu_kopf).parent as View)
		app.findViewById<View>(R.id.menu_rolle).scrollTo(0, 500)
		speichern("g9", app.findViewById<View>(R.id.menu_kopf).parent as View)
		ganz("w_eigene", app.findViewById<View>(R.id.menu_kopf).parent as View)
		app.findViewById<View>(R.id.zonen_knopf).performClick()
		assertEquals("wie im Karoo" to karoo, text(R.id.ftp_wert) to Trainingszonen.watt(app, karoo))
	}

	@Test
	fun radarleiste() {
		val context = RuntimeEnvironment.getApplication()
		// Andere Tests lassen das Menü offen
		Radarleiste.menueOffen = false
		val auto = Verkehr(listOf(Auto(46, 14), Auto(104, 61, true)))
		for ((nummer, verkehr) in listOf(auto, Verkehr(listOf(Auto(118, 22))), Verkehr(vorbei = true)).withIndex()) {
			val ansicht = Radaransicht(context).apply { this.verkehr = verkehr }
			ansicht.layout(0, 0, 480, 94)
			val bild = Bitmap.createBitmap(480, 94, Bitmap.Config.ARGB_8888)
			ansicht.draw(Canvas(bild))
			File("build/vorschau").mkdirs()
			File("build/vorschau/f${nummer + 2}.png").outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
		}
		val jetzt = android.os.SystemClock.uptimeMillis()
		fun hinweis(symbol: Int, titel: String, text: String, farbe: Int, dauer: Long? = 10_000) = io.hammerhead.karooext.models.InRideAlert("a", symbol, titel, text, dauer, farbe, if (farbe == R.color.warnung) R.color.warnung_schrift else R.color.hinweis_schrift)
		val bestaetigen = "Antippen zum Bestätigen"
		val fenster = listOf(
			Triple(hinweis(R.drawable.ic_bottle, "Trinken", "Seit 20 Minuten nichts getrunken", R.color.hinweis_trinken), bestaetigen, 2_000),
			Triple(hinweis(R.drawable.ic_bottle, "Essen und Trinken", "Beides ist fällig", R.color.warnung), bestaetigen, 8_000),
			Triple(hinweis(R.drawable.ic_cloud_rain, "Regen in 20 Min.", "leichter Regen\netwa 25 Min.", R.color.hinweis_wetter), null, 5_000),
			Triple(hinweis(R.drawable.ic_activity, "Zu hart am Berg", "3 Minuten über deiner Schwelle von 250 Watt", R.color.hinweis_rot), null, 4_000),
			Triple(hinweis(R.drawable.ic_bolt, "FTP etwa 248 W", "bisher 240 W", R.color.hinweis_trinken), "Antippen zum Ansehen", 3_000),
			Triple(hinweis(R.drawable.ic_alert_triangle, "Peter ist gestürzt", "", R.color.hinweis_rot, null), null, 0),
			Triple(hinweis(R.drawable.ic_bottle, "Trinken", "", R.color.hinweis_trinken), bestaetigen, 0),
		)
		for ((nummer, eintrag) in fenster.withIndex()) {
			val ansicht = Hinweisansicht(context, eintrag.first, eintrag.second, jetzt - eintrag.third).apply { if (nummer == 6) erledigt = "Getrunken" }
			ansicht.layout(0, 0, 480, 150)
			val bild = Bitmap.createBitmap(480, 150, Bitmap.Config.ARGB_8888)
			ansicht.draw(Canvas(bild))
			File("build/vorschau/i$nummer.png").outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
		}
		val form = (0..Anstiegslage.PUNKTE).map { Profil.hoehe(ProfilDataType.BEISPIEL.punkte, 3_400.0 + 2_800.0 * it / Anstiegslage.PUNKTE) }
		val vorschau = Anstiegsvorschau(500, Anstiegslage(2_800, 146, 5.2, null, 2_800.0, form, 0), 9.0)
		for ((name, ansicht) in listOf(
			"i7" to Hinweisansicht(context, Vorausschau.anstiegshinweis(vorschau), null, jetzt - 4_000) { maler, canvas -> Vorausschau.profil(maler, canvas, vorschau.lage) },
			"i8" to Hinweisansicht(context, Vorausschau.abendhinweis("16:16", "16:52"), null, jetzt - 5_000),
			"i9" to Hinweisansicht(context, hinweis(R.drawable.ic_flag, "Tour fertig", "84.6 km · FTP etwa 248 W", R.color.hinweis_trinken), "Antippen zum Ansehen", jetzt - 1_000),
		)) {
			ansicht.layout(0, 0, 480, 150)
			val bild = Bitmap.createBitmap(480, 150, Bitmap.Config.ARGB_8888)
			ansicht.draw(Canvas(bild))
			File("build/vorschau/$name.png").outputStream().use { bild.compress(Bitmap.CompressFormat.PNG, 100, it) }
		}
		// Ohne Erlaubnis, ohne Auto oder bei offenem Menü bleibt der Balken weg
		assertFalse(Radarleiste.sichtbar(context, auto))
		org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
		assertTrue(Radarleiste.sichtbar(context, auto))
		assertFalse(Radarleiste.sichtbar(context, Verkehr()))
		Radarleiste.menueOffen = true
		assertFalse(Radarleiste.sichtbar(context, auto))
		Radarleiste.menueOffen = false
		Einstellungen.radarUeberallSetzen(context, false)
		assertFalse(Radarleiste.sichtbar(context, auto))
		Einstellungen.radarUeberallSetzen(context, true)
	}

	@Test
	fun letzteTour() {
		val context = RuntimeEnvironment.getApplication()
		val tour = Tour(84_600, 11_520, 612, listOf(1_800, 4_100, 2_200, 1_200, 400, 200, 100), listOf(Touranstieg(2_800, 146, 238), Touranstieg(600, 26, 190), Touranstieg(1_400, 92, 251), Touranstieg(900, 41, 260)), 47, 9)
		repeat(3) { Tourspeicher.merken(context, tour.copy(meter = 72_600, sekunden = 10_320, hoehenmeter = 517)) }
		Tourspeicher.merken(context, tour)
		assertEquals(tour, Tourspeicher.letzte(context))
		assertEquals(72_600, Tourspeicher.vergleich(context)?.meter)
		val ziel = Intent(context, MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.TOUR.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		assertEquals(View.GONE, app.findViewById<View>(R.id.tour_leer).visibility)
		speichern("q1", app.findViewById<View>(R.id.menu_kopf).parent as View)
		ganz("w_letzte", app.findViewById<View>(R.id.menu_kopf).parent as View)
		context.getSharedPreferences("tour", 0).edit().clear().commit()
		Tourspeicher.merken(context, Tour(12_300, 2_000, 85))
		val ohne = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		speichern("q2", ohne.findViewById<View>(R.id.menu_kopf).parent as View)
		context.getSharedPreferences("tour", 0).edit().clear().commit()
	}

	@Test
	fun radartonSchalter() {
		val context = RuntimeEnvironment.getApplication()
		fun hoerbar(vararg signale: Radarsignal) = signale.map { Radarton.hoerbar(context, it) }
		assertEquals(listOf(true, true, true, false), hoerbar(Radarsignal.LANGSAM, Radarsignal.SCHNELL, Radarsignal.FREI, Radarsignal.FREI))
		Einstellungen.radartonNurRotSetzen(context, true)
		assertEquals(listOf(false, false, true), hoerbar(Radarsignal.LANGSAM, Radarsignal.FREI, Radarsignal.SCHNELL))
		Einstellungen.radartonSetzen(context, false)
		assertEquals(listOf(false), hoerbar(Radarsignal.SCHNELL))
		Einstellungen.radartonSetzen(context, true)
		Einstellungen.radartonNurRotSetzen(context, false)
	}

	@Test
	fun radargrenze() {
		val ziel = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.RADAR.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		fun text(id: Int) = app.findViewById<TextView>(id).text.toString()
		assertEquals(listOf("30 km/h schneller", "bis 29 km/h schneller", "ab 30 km/h schneller"), listOf(R.id.radar_wert, R.id.radar_gelb, R.id.radar_rot).map(::text))
		app.findViewById<android.widget.SeekBar>(R.id.radar_schieber).progress = 10
		assertEquals(60 to "60 km/h schneller", Einstellungen.radarGrenze(app) to text(R.id.radar_wert))
	}

	@Test
	fun reifenziel() {
		val ziel = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.REIFEN.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		fun text(id: Int) = app.findViewById<TextView>(id).text.toString()
		fun tippen(id: Int) = app.findViewById<View>(id).performClick()
		assertEquals("wie im Karoo", text(R.id.reifen_vorn_wert))
		tippen(R.id.reifen_vorn_minus)
		assertEquals("wie im Karoo", text(R.id.reifen_vorn_wert))
		tippen(R.id.reifen_vorn_plus)
		tippen(R.id.reifen_vorn_plus)
		assertEquals("4.6 bar" to "wie im Karoo", text(R.id.reifen_vorn_wert) to text(R.id.reifen_hinten_wert))
		repeat(40) { tippen(R.id.reifen_vorn_minus) }
		assertEquals("wie im Karoo", text(R.id.reifen_vorn_wert))
		tippen(R.id.reifen_toleranz_plus)
		assertEquals("± 0.4 bar", text(R.id.reifen_toleranz_wert))
	}

	@Test
	fun wetterdauer() {
		val ziel = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(Menuseite.SCHLUESSEL, Menuseite.WETTER.ordinal)
		val app = Robolectric.buildActivity(MainActivity::class.java, ziel).setup().get()
		assertEquals("Wetter", app.findViewById<TextView>(R.id.menu_titel).text.toString())
		val wert = app.findViewById<TextView>(R.id.wetterdauer_wert)
		assertEquals("10 Sekunden", wert.text.toString())
		app.findViewById<View>(R.id.wetterdauer_plus).performClick()
		assertEquals(15, Einstellungen.wetterdauer(app))
		repeat(10) { app.findViewById<View>(R.id.wetterdauer_plus).performClick() }
		assertEquals(0, Einstellungen.wetterdauer(app))
		assertEquals("bis zum Antippen", wert.text.toString())
		repeat(10) { app.findViewById<View>(R.id.wetterdauer_minus).performClick() }
		assertEquals("5 Sekunden", wert.text.toString())
	}
}
