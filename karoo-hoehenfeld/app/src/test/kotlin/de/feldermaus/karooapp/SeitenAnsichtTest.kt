/*
 * Datei: SeitenAnsichtTest.kt
 * Version: 1.44.0
 * Geändert: 01.01.2027 16:14
 */
package de.feldermaus.karooapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import io.hammerhead.karooext.models.BatteryStatus
import io.hammerhead.karooext.models.SavedDevices
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
		val musik = MusikStand.VORSCHAU
		musikBild("m1", musik, false)
		musikBild("m2", musik.copy(listeOffen = true), false)
		musikBild("m3", musik.copy(wiedergabe = null, letzte = "a"), false)
		musikBild("m4", musik.copy(empfang = false), false)
		musikBild("m5", MusikStand(), true)
		musikBild("m6", musik.copy(wiedergabe = musik.wiedergabe?.copy(titel = "Ein sehr langer Titel der nicht passt", laeuft = false, wiederholung = Wiederholung.TITEL)), true)
		musikBild("m7", musik.copy(listeOffen = true, seite = 1), true)
		musikBild("m8", musik, false, 365)
		abbiegeBilder()
		musikBild("m9", musik.copy(listeOffen = true), false, 365)
		profilBild("p1", ProfilDataType.BEISPIEL, 1_000.0, Reichweite.KM5, 212, false)
		profilBild("p2", ProfilDataType.BEISPIEL, 0.0, Reichweite.KM20, 212, false)
		profilBild("p3", ProfilDataType.BEISPIEL, 0.0, Reichweite.REST, 365, false)
		profilBild("p4", ProfilDataType.BEISPIEL, 4_500.0, Reichweite.KM10, 365, true)
		profilBild("p5", null, 0.0, Reichweite.KM10, 212, false)
		geraeteBild("g1", GeraeteDataType.VORSCHAU, 85.0, false)
		geraeteBild("g2", GeraeteDataType.VORSCHAU.filter { it.bereich != Bereich.SCHALTUNG }, 12.0, true)
		val viele = (1..14).map { GeraeteZeile(Bereich.WEITERE, "Sensor mit langem Namen $it", R.drawable.ic_access_point, null, false, "kein Stand") }
		geraeteBild("g4", emptyList(), 64.0, false)
		geraeteBild("g3", GeraeteListe.sortieren(GeraeteDataType.VORSCHAU + viele), 50.0, false)
		kartenBild("k0", KartenDataType.VORSCHAU, 120, false)
		kartenBild("k1", KartenDataType.VORSCHAU, 212, false)
		kartenBild("k2", KartenWerte(anstieg, "23:48 +1", "16:22", true), 206, false)
		kartenBild("k3", KartenWerte(abfahrt, "18:07", "16:22", true), 212, true)
		kartenBild("k4", KartenWerte(SeitenWerte(), Format.LEER, Format.LEER, false), 212, false)
	}

	@Test
	fun gangpunkte() {
		assertNull(Gangpunkte.zeichnen(null, 13.0, false, 1f))
		assertNull(Gangpunkte.zeichnen(5.0, null, false, 1f))
		assertNull(Gangpunkte.zeichnen(14.0, 13.0, false, 1f))
		val bild = Gangpunkte.zeichnen(1.0, 13.0, false, 1f)!!
		// Links steht die Pille, rechts daneben reicht kein Punkt bis oben
		assertEquals(SeitenFarben.akkuSymbol(Akkustufe.VOLL, false), bild.getPixel(4, 4))
		assertEquals(0, bild.getPixel(108, 4))
	}

	// Feld ist niedriger als beim Start gemeldet, weil ein Abbiegehinweis eingeblendet ist
	@Test
	fun mitAbbiegehinweis() {
		val context = RuntimeEnvironment.getApplication()
		for ((name, hoehe) in listOf("alt" to 742, "neu" to 638)) {
			speichern("n1_$name", SeitenAnsicht.bauen(context, 480, hoehe, SeitenWerte.VORSCHAU, false), 480, 638)
		}
		for ((name, hoehe) in listOf("alt" to 365, "neu" to 314)) {
			speichern("n2_$name", KartenAnsicht.bauen(context, 480, hoehe * 212 / 365, KartenDataType.VORSCHAU, false), 480, 182)
			speichern("n3_$name", ProfilAnsicht.bauen(context, 480, hoehe, Profil.ausschnitt(ProfilDataType.BEISPIEL, 0.0, Reichweite.KM10), false), 480, 314)
		}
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
	fun hoehenprofil() {
		// Referenzbeispiel aus der Google-Dokumentation, hier mit einer Nachkommastelle gelesen
		val punkte = Profil.dekodieren("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
		assertEquals(3, punkte.size)
		assertEquals(385_000.0, punkte[0].meter, 0.01)
		assertEquals(-1_202_000.0, punkte[0].hoehe, 0.01)

		val route = Route(listOf(HoehenPunkt(0.0, 100.0), HoehenPunkt(5_000.0, 100.0), HoehenPunkt(7_000.0, 200.0), HoehenPunkt(12_000.0, 150.0)), 12_000.0, listOf(Anstieg(5_000.0, 2_000.0, 5.0, 100.0)))
		val start = Profil.ausschnitt(route, 0.0, Reichweite.KM10)!!
		assertEquals("10 km", start.titel)
		assertEquals(100, start.hoehenmeter)
		assertEquals(listOf("5.0", "2.0", "5.0"), start.felder.map { it.text })
		val imAnstieg = Profil.ausschnitt(route, 6_000.0, Reichweite.KM20)!!
		assertEquals(6.0, imAnstieg.km, 0.1)
		assertEquals(listOf("1.0", "50", "5.0"), imAnstieg.felder.map { it.text })
		assertEquals("Rest 4.0 km", Profil.ausschnitt(route, 8_000.0, Reichweite.REST)!!.titel)
		assertEquals("–", Profil.ausschnitt(route, 8_000.0, Reichweite.REST)!!.felder[0].text)
		assertNull(Profil.ausschnitt(route, 12_000.0, Reichweite.REST))
		assertEquals(Reichweite.KM5, Reichweite.REST.naechste())
	}

	@Test
	fun ankunft() {
		val utc = TimeZone.getTimeZone("UTC")
		val zehnUhr = 10 * 3_600_000L
		fun ankunft(strecke: Double, rest: Double?) = Ankunft.text(Ankunft.berechnen(zehnUhr, strecke, rest, 7_200_000.0), zehnUhr, utc)
		// 40 km in 2 h mit Pausen, noch 30 km: 1:30 h
		assertEquals("11:30", ankunft(40_000.0, 30_000.0))
		assertEquals("1:00 +1", ankunft(40_000.0, 300_000.0))
		assertEquals("–", ankunft(500.0, 30_000.0))
		assertEquals("–", ankunft(40_000.0, null))
	}

	@Test
	fun sonnenuntergang() {
		// Referenzwerte für Gütersloh in UTC, 10 Minuten Spielraum
		fun minuten(datum: String): Long {
			val mittag = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse("$datum 11:00")!!.time
			return (Sonnenuntergang.berechnen(mittag, 51.9, 8.38)!! - (mittag - 11 * 3_600_000L)) / 60_000
		}
		assertEquals(15.0 * 60 + 18, minuten("2026-12-19").toDouble(), 10.0)
		assertEquals(19.0 * 60 + 49, minuten("2026-06-21").toDouble(), 10.0)
		assertNull(Sonnenuntergang.berechnen(1_782_000_000_000L, 78.0, 15.0))
	}

	@Test
	fun axsTeile() {
		assertEquals(listOf("Schaltwerk", "Hebel links", "Hebel rechts"), AkkuTeile.vorschau().map { it.name })
		assertEquals("Blip 5797", AkkuTeile.teil("WIRELESS BLIP 5797", Akkustufe.OK).name)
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
		val gekoppelt = SavedDevices(
			listOf(
				geraet("Gravel", "TYPE_SHIFTING_REAR_GEAR_ID", detail(null, null), mapOf("RED CONTROLLER (L)" to detail(BatteryStatus.LOW, alt), "RED RD XPLR MAX 46T" to detail(BatteryStatus.GOOD, jetzt))),
				geraet("Power 20928", "TYPE_POWER_ID", detail(BatteryStatus.CRITICAL, alt)),
				geraet("Power 51689", "TYPE_POWER_ID", detail(BatteryStatus.NEW, jetzt)),
				geraet("Varia", "TYPE_RADAR_ID", detail(BatteryStatus.OK, jetzt)),
				geraet("HRM 123", "TYPE_HEART_RATE_ID", detail(BatteryStatus.OK, jetzt)),
				geraet("Speed 9", "TYPE_SPEED_ID", detail(null, null)),
			),
		)
		// Ohne Verbindungsangabe zählen nur kürzlich gemeldete Geräte
		val liste = GeraeteListe.lesen(gekoppelt, jetzt, Akkustufe.LEER)
		assertEquals(listOf("Schaltwerk", "Hebel links", "Power 51689", "Pulsgurt", "Varia"), liste.map { it.name })
		assertEquals(listOf("Leer", "Tief", "Voll", "OK", "Tief"), liste.map { it.text })
		// Ein zweites Rad, das kurz vorher in der Nähe war, taucht nicht auf
		val zweiRaeder = SavedDevices(gekoppelt.devices + geraet("Rennrad", "TYPE_SHIFTING_REAR_GEAR_ID", detail(null, null), mapOf("RED CONTROLLER (L)" to detail(BatteryStatus.CRITICAL, jetzt - 5_000), "RED CONTROLLER (R)" to detail(BatteryStatus.NEW, jetzt - 5_000))))
		assertEquals(liste.map { it.name to it.text }, GeraeteListe.lesen(zweiRaeder, jetzt, Akkustufe.LEER).map { it.name to it.text })
		assertEquals("Hebel links", SeitenWerte(axsTeile = AkkuTeile.axs(AkkuTeile.lesen(zweiRaeder), jetzt)).axsSchwaechstes?.name)
		assertEquals(Akkustufe.TIEF, SeitenWerte(axsTeile = AkkuTeile.axs(AkkuTeile.lesen(zweiRaeder), jetzt)).axsSchwaechstes?.stufe)
		// Ausgeschaltetes Radar verschwindet samt seinem Licht, trotz frischem Akkustand
		val mitLicht = SavedDevices(gekoppelt.devices + geraet("Varia RTL515", "TYPE_LIGHT_ID", detail(BatteryStatus.NEW, jetzt)) + geraet("Ion Light", "TYPE_LIGHT_ID", detail(BatteryStatus.NEW, jetzt)))
		assertEquals(listOf("Ion Light"), GeraeteListe.lesen(mitLicht, jetzt, null, mapOf(Bereich.RADAR_LICHT to Verbindung(false, null))).filter { it.bereich == Bereich.RADAR_LICHT }.map { it.name })
		// Abgerissene Geräte bleiben mit dem Namen der letzten Quelle stehen
		val abgerissen = GeraeteListe.lesen(gekoppelt, jetzt, null, mapOf(Bereich.LEISTUNG to Verbindung(false, null), Bereich.PULS to Verbindung(false, null)), setOf(Bereich.LEISTUNG, Bereich.PULS), mapOf(Bereich.LEISTUNG to "ANT::Power 20928"))
		assertEquals(listOf("Power 20928" to "getrennt", "Pulsgurt" to "getrennt"), abgerissen.filter { it.getrennt }.map { it.name to it.text })
		assertEquals(1, abgerissen.count { it.bereich == Bereich.PULS })
		// Sendet der andere Powermeter, erscheint nur er; suchende Sensoren fallen weg
		val genau = GeraeteListe.lesen(
			gekoppelt,
			jetzt,
			null,
			mapOf(
				Bereich.LEISTUNG to Verbindung(true, "ANT::Power 20928"),
				Bereich.PULS to Verbindung(false, null),
				Bereich.RADAR_LICHT to Verbindung(true, null),
			),
		)
		assertEquals(listOf("Hebel links", "Schaltwerk", "Power 20928", "Varia"), genau.map { it.name })
		val teile = AkkuTeile.axs(geraete, jetzt)
		assertEquals(listOf("Schaltwerk", "Hebel links", "Powermeter"), teile.map { it.name })
		assertEquals("Hebel links", SeitenWerte(axsTeile = teile).axsSchwaechstes?.name)
		assertEquals(Akkustufe.TIEF, AkkuTeile.radar(geraete, jetzt))
		assertEquals(listOf(Akkustufe.VOLL, Akkustufe.GUT, Akkustufe.TIEF, Akkustufe.LEER, Akkustufe.LEER), Akkustufe.entries.map(AkkuTeile::radarStufe))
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
	fun essenNachEnergie() {
		fun rest(sekunden: Int, kalorien: Double?, start: Long = 0, seit: Long = 0) = Verpflegung.energieRest(sekunden * 1000.0, kalorien, 500, 45, start, seit)
		// 300 kcal in 30 min, noch 200 kcal
		assertEquals(1_200L, rest(1_800, 300.0))
		assertEquals(0L, rest(1_800, 520.0))
		assertEquals(0L, rest(7_200, 1_300.0, 3_600, 700))
		assertNull(rest(1_800, null))
		assertNull(rest(60, 20.0))
		// Beim Rollen spätestens nach 90 Minuten
		assertEquals(600L, rest(4_800, 100.0))
		val pause = Verpflegung.naechste(1_800_000.0, 15, 45, trinkStart = 1_700, essEnergie = 300)!!
		assertEquals(listOf("Essen", "5:00"), listOf(pause.titel, pause.text))
		assertEquals(true, pause.energie)
		assertEquals("Trinken", Verpflegung.naechste(1_800_000.0, 15, 45, trinkStart = 900, essEnergie = 300)?.titel)

		val context = RuntimeEnvironment.getApplication()
		Verpflegungsstand.neueFahrt(context)
		Verpflegungsstand.kalorien = 510.0
		assertEquals(true, Verpflegungsstand.anzeige(context, 2_000_000.0, 100_000)?.faellig)
		Verpflegungsstand.antippen(context, 100_000)
		assertEquals(510L, Einstellungen.essKalorien(context))
		Verpflegungsstand.kalorien = null
		Verpflegungsstand.neueFahrt(context)
		assertEquals(0L, Einstellungen.essKalorien(context))
	}

	@Test
	fun schnellzugriff() {
		val context = RuntimeEnvironment.getApplication()
		assertNull(Schnellzugriff.stand(context, 1_000))
		Schnellzugriff.aktion(context, SchnellAktion.OEFFNEN, 1_000)
		assertEquals(SchnellStand(false, wlan = Wlan.lage(context), musikHinweis = Hinweis.ANMELDEN), Schnellzugriff.stand(context, 2_000))
		assertNull(Schnellzugriff.stand(context, 16_500))
		Schnellzugriff.aktion(context, SchnellAktion.OEFFNEN, 20_000)
		Schnellzugriff.aktion(context, SchnellAktion.KARTE, 21_000)
		assertNull(Schnellzugriff.stand(context, 21_500))
		Einstellungen.zuhauseSetzen(context, 51.9, 8.4)
		assertEquals(51.9 to 8.4, Einstellungen.zuhause(context))
	}

	@Test
	fun verpflegungshinweis() {
		val context = RuntimeEnvironment.getApplication()
		Verpflegungsstand.neueFahrt(context)
		fun hinweis(sekunde: Int) = Verpflegungsstand.erinnern(context, sekunde * 1000.0)?.second
		assertEquals(listOf(900 to "Seit 15 Minuten nichts getrunken", 1_200 to "Seit 20 Minuten nichts getrunken"), (890..1_300).mapNotNull { s -> hinweis(s)?.let { s to it } })
		// Wird dazu das Essen fällig, kommt der Hinweis sofort neu
		Verpflegungsstand.kalorien = 523.0
		assertEquals("Beides ist fällig", (1_301..1_335).firstNotNullOfOrNull { hinweis(it) })
		Einstellungen.startSetzen(context, 1_340, 0, 0)
		assertEquals("520 kcal verbraucht", (1_341..1_375).firstNotNullOfOrNull { hinweis(it) })
		Verpflegungsstand.kalorien = null
		Verpflegungsstand.neueFahrt(context)
	}

	@Test
	fun nebenwerte() {
		val context = RuntimeEnvironment.getApplication()
		val folge = (0..3).map { Einstellungen.nebenwert(context, Messfeld.PULS).also { NebenwertReceiver().onReceive(context, android.content.Intent().putExtra("feld", Messfeld.PULS.ordinal)) } }
		assertEquals(listOf(Nebenwert.SCHNITT, Nebenwert.MAXIMUM, Nebenwert.AUS, Nebenwert.SCHNITT), folge)
		assertEquals(Nebenwert.SCHNITT, Einstellungen.nebenwert(context, Messfeld.WATT))
	}

	@Test
	fun fensterAntippen() {
		val context = RuntimeEnvironment.getApplication()
		Verpflegungsstand.neueFahrt(context)
		assertFalse(Verpflegungsstand.bestaetigen(context, 0))
		Verpflegungsstand.erinnern(context, 905_000.0)
		assertTrue(Verpflegungsstand.bestaetigen(context, 1_000))
		// Ein zweiter Tipp bestätigt nichts, der Timer läuft schon wieder
		assertFalse(Verpflegungsstand.bestaetigen(context, 1_500))
		assertEquals(905L, Einstellungen.trinkStart(context))
		assertTrue(Verpflegungsstand.anzeige(context, 906_000.0, 2_000)?.quittiert == true)
		assertEquals(890L, Verpflegungsstand.anzeige(context, 915_000.0, 20_000)?.sekunden)
		Verpflegungsstand.neueFahrt(context)
	}

	// Mit Handschuhen geht es auch ohne Antippen weiter
	@Test
	fun erinnerungOhneAntippen() {
		val context = RuntimeEnvironment.getApplication()
		Einstellungen.essenSetzen(context, 0)
		Verpflegungsstand.neueFahrt(context)
		fun sekunden(bis: Int) = (0..bis).filter { Verpflegungsstand.erinnern(context, it * 1000.0) != null }
		Einstellungen.erinnerungAendern(context, 1)
		assertEquals(listOf(900, 1_500, 2_100), sekunden(2_200))
		repeat(3) { Einstellungen.erinnerungAendern(context, 1) }
		assertEquals(0, Einstellungen.erinnerung(context))
		Verpflegungsstand.neueFahrt(context)
		assertEquals(listOf(900, 1_800, 2_700), sekunden(2_800))
		Verpflegungsstand.neueFahrt(context)
		// Eine Minute lang steht die Pause noch als fällig da
		assertEquals(listOf(900), sekunden(950))
		assertTrue(Verpflegungsstand.anzeige(context, 950_000.0, 0)?.faellig == true)
		Verpflegungsstand.erinnern(context, 960_000.0)
		assertEquals(840L, Verpflegungsstand.anzeige(context, 960_000.0, 0)?.sekunden)
		Verpflegungsstand.neueFahrt(context)
	}

	@Test
	fun bergbelastung() {
		fun warnungen(watt: Double, amBerg: Boolean, schwelle: Int = 270) = Belastung().let { b -> (0..900).filter { b.melden(watt, schwelle, amBerg, 1_000_000L + it * 1000L) } }
		assertEquals(listOf(180, 480, 780), warnungen(300.0, true))
		assertEquals(emptyList<Int>(), warnungen(300.0, false))
		assertEquals(emptyList<Int>(), warnungen(275.0, true))
		assertEquals(emptyList<Int>(), warnungen(300.0, true, 0))
	}

	@Test
	fun verbindungen() {
		val w = Verbindungswaechter()
		// Nie verbunden ist aus, nicht getrennt
		assertEquals(true, w.aus(Bereich.PULS, 0))
		w.melden(Bereich.PULS, false, 0)
		assertEquals(true, w.aus(Bereich.PULS, 60_000))
		assertEquals(emptySet<Bereich>(), w.getrennt(60_000))
		val alle = listOf(Bereich.SCHALTUNG, Bereich.LEISTUNG, Bereich.PULS, Bereich.RADAR_LICHT)
		alle.forEach { w.melden(it, true, 60_000) }
		assertEquals(false, w.aus(Bereich.PULS, 60_000))
		w.fahrt(laeuft = true, ende = false, jetzt = 60_000)
		w.melden(Bereich.PULS, false, 80_000)
		w.melden(Bereich.PULS, false, 88_000)
		w.melden(Bereich.RADAR_LICHT, false, 80_000)
		assertEquals(emptySet<Bereich>(), w.getrennt(84_000))
		assertEquals(setOf(Bereich.RADAR_LICHT), w.getrennt(85_000))
		assertEquals(listOf(Bereich.RADAR_LICHT), w.neuGetrennt(86_000))
		assertEquals(listOf(Bereich.PULS), w.neuGetrennt(90_000))
		assertEquals(emptyList<Bereich>(), w.neuGetrennt(91_000))
		// Ohne neue Meldung gilt der Puls nach 30 Sekunden als weg, Schaltung und Powermeter nicht
		w.melden(Bereich.PULS, true, 100_000)
		assertEquals(setOf(Bereich.RADAR_LICHT), w.getrennt(129_000))
		assertEquals(setOf(Bereich.RADAR_LICHT, Bereich.PULS), w.getrennt(140_000))
		w.melden(Bereich.PULS, true, 141_000)
		// Im Stand wird die Schaltung markiert, der Hinweis kommt erst in Fahrt
		w.fahrt(laeuft = false, ende = false, jetzt = 141_000)
		w.melden(Bereich.SCHALTUNG, false, 141_000)
		assertEquals(setOf(Bereich.SCHALTUNG, Bereich.RADAR_LICHT), w.getrennt(160_000))
		assertEquals(emptyList<Bereich>(), w.neuGetrennt(160_000))
		w.fahrt(laeuft = true, ende = false, jetzt = 161_000)
		assertEquals(emptyList<Bereich>(), w.neuGetrennt(165_000))
		w.melden(Bereich.PULS, true, 165_000)
		assertEquals(listOf(Bereich.SCHALTUNG), w.neuGetrennt(171_000))
		w.fahrt(laeuft = false, ende = true, jetzt = 171_000)
		assertEquals(emptySet<Bereich>(), w.getrennt(172_000))
		assertEquals(true, w.aus(Bereich.SCHALTUNG, 172_000))
	}

	@Test
	fun akkuwarnung() {
		assertNull(Akkuwarnung.text(GeraeteDataType.VORSCHAU.filter { it.stufe != Akkustufe.LEER }))
		assertEquals("Pulsgurt", Akkuwarnung.text(GeraeteDataType.VORSCHAU))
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
	fun ton() {
		val context = RuntimeEnvironment.getApplication()
		Verpflegungsstand.neueFahrt(context)
		fun ton(sekunde: Int) = Verpflegungsstand.erinnern(context, sekunde * 1000.0) != null
		assertEquals(listOf(900), (890..1000).filter { ton(it) })
		// Nach dem Zurücksetzen Ruhe bis zum nächsten Termin
		Verpflegungsstand.anzeige(context, 1_000_000.0, 0)
		Verpflegungsstand.antippen(context, 10_000)
		assertEquals(listOf(1_900, 2_200), (1_001..2_250).filter { ton(it) })
		Verpflegungsstand.neueFahrt(context)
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

	private fun abbiegeBilder() {
		val context = RuntimeEnvironment.getApplication()
		val fern = Abbiegehinweis.BEISPIEL
		val nah = Abbiegehinweis(R.drawable.ic_arrow_sharp_turn_left, 40, 14, 5, gegenwind = -9, windart = "Rücken", steigung = 0.4)
		val kreisel = Abbiegehinweis(R.drawable.ic_arrow_bear_right, 120, 40, 14, kreisel = true, gegenwind = 3, windart = "Seite", steigung = -11.2)
		val musik = MusikStand.VORSCHAU
		speichern("a1", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, abbiegen = fern), 480, 726)
		speichern("a2", SeitenAnsicht.bauen(context, 480, 726, abfahrt, true, abbiegen = nah), 480, 726)
		speichern("a3", KartenAnsicht.bauen(context, 480, 212, KartenDataType.VORSCHAU, false, fern), 480, 212)
		speichern("a4", KartenAnsicht.bauen(context, 480, 120, KartenDataType.VORSCHAU, false, kreisel), 480, 120)
		val profil = Profil.ausschnitt(ProfilDataType.BEISPIEL, 0.0, Reichweite.KM10)
		speichern("a7", MusikAnsicht.bauen(context, 480, 742, musik, 0, false, null, kreisel), 480, 742)
		speichern("a8", MusikAnsicht.bauen(context, 480, 742, musik.copy(listeOffen = true), 0, true, null, fern), 480, 742)
		speichern("a9", MusikAnsicht.bauen(context, 480, 742, MusikStand(), 0, false, null, fern), 480, 742)
		val wind = listOf(10 to Windart.RUECKEN, 20 to Windart.RUECKEN, 340 to Windart.RUECKEN, 70 to Windart.SEITE, 90 to Windart.SEITE, 150 to Windart.GEGEN, 180 to Windart.STARK, 190 to Windart.STARK, 110 to Windart.SEITE, 30 to Windart.RUECKEN).map { Windstueck(it.first, it.second) }
		speichern("b1", ProfilAnsicht.bauen(context, 480, 365, profil?.copy(wind = wind), false), 480, 365)
		speichern("b2", ProfilAnsicht.bauen(context, 480, 212, profil?.copy(wind = wind), true), 480, 212)
		val form = (0..Anstiegslage.PUNKTE).map { Profil.hoehe(ProfilDataType.BEISPIEL.punkte, 3_400.0 + 2_800.0 * it / Anstiegslage.PUNKTE) }
		val lage = Anstiegslage(1_700, 115, 6.8, 520, 2_800.0, form, 47, 1_020)
		val essen = SeitenWerte.VORSCHAU.copy(pause = Verpflegung.naechste(1_500_000.0, 15, 45, trinkStart = 1_400, essEnergie = 380))
		speichern("b4", SeitenAnsicht.bauen(context, 480, 726, essen, false, anstieg = lage), 480, 726)
		speichern("b5", SeitenAnsicht.bauen(context, 480, 726, abfahrt, true, anstieg = lage.copy(sekunden = 4_980, stelle = 2, hoehenmeter = 1_240)), 480, 726)
		speichern("s1", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, schnell = SchnellStand(true, gruppe = true, sperrbar = true, wlan = Wlanlage.AN, musikLaeuft = true, licht = Lichtstand(Lichtlage.DA, "STEADY4", listOf("STEADY4"))), schnellKlicks = SchnellReceiver.klicks(context)), 480, 726)
		speichern("s2", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, true, schnell = SchnellStand(false, musikHinweis = Hinweis.ANMELDEN, licht = Lichtstand(Lichtlage.DA, "OFF", listOf("STEADY4")))), 480, 726)
		val weg = setOf(Bereich.PULS, Bereich.RADAR_LICHT, Bereich.SCHALTUNG)
		speichern("v1", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU.copy(puls = null, gang = null, getrennt = weg), false), 480, 726)
		speichern("v2", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU.copy(watt = null, kadenz = null, getrennt = setOf(Bereich.LEISTUNG)), true), 480, 726)
		val rund = Instrumente.VORSCHAU
		fun rund(name: String, werte: SeitenWerte, nacht: Boolean, instrumente: Instrumente = rund, abbiegen: Abbiegehinweis? = null) = speichern(name, SeitenAnsicht.bauen(context, 480, 726, werte, nacht, abbiegen = abbiegen, schnellKlicks = SchnellReceiver.klicks(context), instrumente = instrumente), 480, 726)
		rund("u1", SeitenWerte.VORSCHAU, false)
		rund("u2", SeitenWerte.VORSCHAU.copy(steigung = 8.4, watt = 312.0, puls = 168.0, kadenz = 71.0, gegenwind = 9.0, windrichtung = 160.0, geschwindigkeit = 4.5, strecke = 142_600.0, restStrecke = 112_300.0, lichtAn = false), true)
		rund("u3", SeitenWerte(), false, Instrumente())
		rund("u4", SeitenWerte.VORSCHAU.copy(restStrecke = null, restAnstieg = null, steigung = -5.0, kadenz = null, getrennt = setOf(Bereich.LEISTUNG, Bereich.SCHALTUNG), aus = setOf(Bereich.PULS, Bereich.RADAR_LICHT)), false, rund.copy(hoehenbild = Hoehenbild(listOf(80, 82, 85, 90, 88), 1f), verlauf = rund.verlauf.take(12), regen = null))
		rund("x1", SeitenWerte.VORSCHAU.copy(gegenwind = 1.0, wind = 4.0, boeen = 8.0, windrichtung = 95.0), false)
		rund("x2", SeitenWerte.VORSCHAU, false, rund.copy(regen = null))
		rund("x3", SeitenWerte.VORSCHAU.copy(gegenwind = 32.0, wind = 35.0, boeen = 62.0, windrichtung = 170.0, temperatur = -12.0, geschwindigkeit = 28.2), false)
		rund("u5", SeitenWerte.VORSCHAU, false, abbiegen = Abbiegehinweis(R.drawable.ic_flag, 120, 40, 14, ziel = true))
		speichern("l1", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU.copy(lichtAn = false), true), 480, 726)
		speichern("l2", GeraeteAnsicht.bauen(context, 480, 742, 85.0, GeraeteDataType.VORSCHAU, false, Lichtstand(Lichtlage.DA, "STEADY4", listOf("STEADY4"))), 480, 742)
		speichern("l3", GeraeteAnsicht.bauen(context, 480, 742, 85.0, GeraeteDataType.VORSCHAU.take(4), true, Lichtstand(Lichtlage.DA, "OFF", listOf("STEADY4"))), 480, 742)
		speichern("v5", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU.copy(puls = null, gang = null, aus = weg), false), 480, 726)
		speichern("w1", SeitenAnsicht.bauen(context, 480, 726, abfahrt.copy(wattSekunden = 30, kalorien = 2_847), true), 480, 726)
		speichern("v3", KartenAnsicht.bauen(context, 480, 212, KartenWerte(SeitenWerte.VORSCHAU.copy(getrennt = weg), "12:05", "16:22", false), false), 480, 212)
		val getrennteZeilen = GeraeteListe.sortieren(GeraeteDataType.VORSCHAU.map { if (it.bereich == Bereich.PULS || it.bereich == Bereich.RADAR_LICHT) it.copy(stufe = null, aktuell = false, text = SeitenAnsicht.GETRENNT, getrennt = true) else it })
		geraeteBild("v4", getrennteZeilen, 85.0, false)
		val varia = Lichtstand(Lichtlage.DA, "OFF", listOf("STEADY4"), Lichtstufe.AUTO)
		speichern("s5", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, schnell = SchnellStand(true, gruppe = true, sperrbar = true, wlan = Wlanlage.AN, musikLaeuft = true, licht = varia.copy(modus = "STEADY4", grund = "dunkel"))), 480, 726)
		speichern("s7", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, schnell = SchnellStand(true, gruppe = true, sperrbar = true, wlan = Wlanlage.AN, musikLaeuft = true, licht = varia.copy(modus = "STEADY4", stufe = Lichtstufe.AN))), 480, 726)
		speichern("s8", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, schnell = SchnellStand(true, gruppe = true, sperrbar = true, wlan = Wlanlage.AN, musikLaeuft = true, licht = varia.copy(stufe = Lichtstufe.AUS))), 480, 726)
		speichern("s6", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, schnell = SchnellStand(true, licht = Lichtstand(Lichtlage.GETRENNT))), 480, 726)
		speichern("s3", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, schnell = SchnellStand(true, gruppe = true, nachrichten = true), schnellKlicks = SchnellReceiver.klicks(context)), 480, 726)
		speichern("s4", SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, true, schnell = SchnellStand(true, gruppe = true, nachrichten = true, bestaetigen = true, ziel = "Peter")), 480, 726)
		speichern("a0", MusikAnsicht.bauen(context, 480, 742, musik, 0, false), 480, 742)
	}

	private fun musikBild(name: String, stand: MusikStand, nacht: Boolean, hoehe: Int = 742) {
		val context = RuntimeEnvironment.getApplication()
		speichern(name, MusikAnsicht.bauen(context, 480, hoehe, stand, 0, nacht, MusikReceiver.klicks(context)), 480, hoehe)
	}

	private fun profilBild(name: String, route: Route?, position: Double, reichweite: Reichweite, hoehe: Int, nacht: Boolean) {
		val context = RuntimeEnvironment.getApplication()
		val werte = route?.let { Profil.ausschnitt(it, position, reichweite) }
		speichern(name, ProfilAnsicht.bauen(context, 480, hoehe, werte, nacht), 480, hoehe)
	}

	private fun geraeteBild(name: String, geraete: List<GeraeteZeile>, karoo: Double, nacht: Boolean) {
		val context = RuntimeEnvironment.getApplication()
		speichern(name, GeraeteAnsicht.bauen(context, 480, 742, karoo, geraete, nacht), 480, 742)
	}

	private fun kartenBild(name: String, werte: KartenWerte, hoehe: Int, nacht: Boolean) {
		val context = RuntimeEnvironment.getApplication()
		speichern(name, KartenAnsicht.bauen(context, 480, hoehe, werte, nacht), 480, hoehe)
	}

	@Test
	fun farbig() {
		assertEquals(listOf(3, null, 99), listOf(Auto(46, 61), Auto(46), Auto(140, 4)).map { it.sekunden })
		val context = RuntimeEnvironment.getApplication()
		val schrift = Typeface.createFromFile(File("src/test/schrift/IBMPlexSans-Bold.ttf"))
		val grund = Instrumente.VORSCHAU.copy(farbig = true, regen = null, licht = Lichtstufe.AUTO)
		val tag = SeitenWerte.VORSCHAU.copy(temperatur = 4.0)
		val gegen = tag.copy(steigung = 8.4, watt = 312.0, puls = 168.0, kadenz = 71.0, gegenwind = 18.0, windrichtung = 160.0, geschwindigkeit = 4.5, strecke = 142_600.0, restStrecke = 112_300.0)
		fun seite(name: String, w: SeitenWerte, nacht: Boolean, i: Instrumente = grund, abbiegen: Abbiegehinweis? = null, anstieg: Anstiegslage? = null) {
			val views = SeitenAnsicht.bauen(context, 480, 726, w, nacht, abbiegen = abbiegen, anstieg = anstieg, anstiegKlick = AnstiegReceiver.klick(context), schnellKlicks = SchnellReceiver.klicks(context), instrumente = i, lichtKlicks = LichtReceiver.klicks(context), nebenKlicks = NebenwertReceiver.klicks(context))
			val bytes = bilder(speichern(name, views, 480, 726, schrift))
			assertTrue("$name $bytes", bytes < 460_000)
		}
		seite("y1", tag, false)
		val neu = grund.copy(farbig = false, neu = true, landschaft = Landschaft.VORSCHAU_ROUTE)
		val ohneRoute = neu.copy(landschaft = Landschaft.VORSCHAU_OHNE)
		seite("n1", tag, false, neu)
		seite("n2", tag.copy(restStrecke = null), false, ohneRoute)
		seite("n3", gegen.copy(restStrecke = null), true, ohneRoute)
		seite("n4", gegen, true, neu.copy(verkehr = Verkehr(listOf(Auto(46, 14)))))
		seite("y2", gegen, true)
		seite("y3", tag.copy(gegenwind = 1.0, windrichtung = 95.0, wind = 4.0, boeen = 8.0, lichtAn = false), false, grund.copy(regen = Instrumente.VORSCHAU.regen))
		seite("y4", tag, false, grund.copy(verkehr = Verkehr(listOf(Auto(46, 14), Auto(104, 61, true)))))
		seite("y5", tag, false, grund.copy(verkehr = Verkehr(listOf(Auto(118, 22), Auto(136)))))
		seite("y6", tag, false, grund.copy(verkehr = Verkehr(vorbei = true)))
		seite("y7", tag, false, grund.copy(menue = true))
		seite("y8", gegen, true, grund.copy(menue = true, licht = Lichtstufe.AN))
		seite("y9", SeitenWerte(), false, Instrumente(farbig = true))
		seite("y10", tag.copy(getrennt = setOf(Bereich.LEISTUNG, Bereich.PULS)), false)
		seite("z1", tag.copy(geschwindigkeit = 28.5, restStrecke = null, kadenz = null, getrennt = setOf(Bereich.LEISTUNG, Bereich.SCHALTUNG), aus = setOf(Bereich.PULS, Bereich.RADAR_LICHT), lichtAn = null, pause = Verpflegung.naechste(2_710_000.0, 15, 45)), false, grund.copy(hoehenbild = Hoehenbild(listOf(80, 82, 85, 90, 88), 1f), licht = null))
		val form = (0..Anstiegslage.PUNKTE).map { Profil.hoehe(ProfilDataType.BEISPIEL.punkte, 3_400.0 + 2_800.0 * it / Anstiegslage.PUNKTE) }
		val lage = Anstiegslage(1_240, 86, 7.1, 270, 2_800.0, form, 52, 820)
		seite("o1", gegen, false, anstieg = lage)
		seite("o2", gegen.copy(steigung = 12.4), true, grund.copy(regen = Instrumente.VORSCHAU.regen), anstieg = lage.copy(rest = 12_400, hoehenmeter = 1_086, sekunden = 4_980))
		seite("o3", gegen, false, grund.copy(regen = Instrumente.VORSCHAU.regen), Abbiegehinweis.BEISPIEL, lage)
		seite("o4", tag, false, grund.copy(neben = Messfeld.entries.associateWith { Nebenwert.MAXIMUM }))
		seite("o5", tag, false, grund.copy(neben = Messfeld.entries.associateWith { Nebenwert.AUS }))
		seite("z6", gegen.copy(radarAkku = Akkustufe.TIEF, axsTeile = gegen.axsTeile.map { it.copy(stufe = Akkustufe.LEER) }), false)
		seite("z5", tag, false, grund.copy(regen = Instrumente.VORSCHAU.regen), abbiegen = Abbiegehinweis.BEISPIEL)
		seite("z2", tag, false, abbiegen = Abbiegehinweis(R.drawable.ic_flag, 120, 40, 14, ziel = true))
		val zugriff = SchnellStand(true, gruppe = true, sperrbar = true, wlan = Wlanlage.AN, musikLaeuft = true, musikTitel = "Ein ziemlich langer Titel", licht = Lichtstand(Lichtlage.DA, "STEADY4", listOf("STEADY4"), grund = "dunkel"))
		speichern("z3", SeitenAnsicht.bauen(context, 480, 726, tag, false, schnell = zugriff, schnellKlicks = SchnellReceiver.klicks(context)), 480, 726, schrift)
		speichern("z4", SeitenAnsicht.bauen(context, 480, 726, tag, true, schnell = zugriff.copy(nachrichten = true)), 480, 726, schrift)
	}

	@Test
	fun reifen() {
		val context = RuntimeEnvironment.getApplication()
		val gut = ReifenDataType.VORSCHAU
		val verlust = gut + (Reifen.VORN to Reifenstand(3.9, 4.6, 0.3, Drucklage.KRITISCH, "−0.4 in 20 Min.", Verlust(4, 20)))
		val gemischt = mapOf(Reifen.VORN to Reifenstand(2.1, null, 0.3, Drucklage.OHNE_ZIEL, "Vorn"), Reifen.HINTEN to Reifenstand(null, 4.8, 0.3, Drucklage.KEIN_SIGNAL, "Hinten kein Signal"))
		val niedrig = gut + (Reifen.HINTEN to Reifenstand(4.4, 4.8, 0.3, Drucklage.DANEBEN, "Hinten niedrig"))
		for ((name, stand, nacht, groesse) in listOf(Probe("t1", gut, false, 480 to 365), Probe("t2", verlust, false, 480 to 290), Probe("t3", gemischt, true, 480 to 742), Probe("t4", niedrig, false, 480 to 180), Probe("t5", gemischt, true, 480 to 120), Probe("t6", verlust, false, 240 to 180))) {
			val seite = speichern(name, ReifenAnsicht.bauen(context, groesse.first, groesse.second, stand, nacht), groesse.first, groesse.second)
			assertTrue(name, bilder(seite) < 350_000)
		}
	}

	private data class Probe(val name: String, val stand: Map<Reifen, Reifenstand>, val nacht: Boolean, val groesse: Pair<Int, Int>)

	@Test
	fun halte() {
		val context = RuntimeEnvironment.getApplication()
		val alle = Haltesorte.entries.toSet()
		val vorschau = HalteDataType.VORSCHAU
		val schrift = Typeface.createFromFile(File("src/test/schrift/IBMPlexSans-Bold.ttf"))
		assertEquals(5, HalteAnsicht.zeilen(480, 726))
		speichern("h1", HalteAnsicht.bauen(context, 480, 726, vorschau, alle, false, HalteReceiver.filter(context)) { HalteReceiver.ort(context, it) }, 480, 726)
		val umkreis = vorschau.halte.mapIndexed { index, halt -> halt.copy(lage = "Luftlinie", richtung = index * 45) }.take(4)
		speichern("h2", HalteAnsicht.bauen(context, 480, 726, Haltestand(umkreis, null), alle - Haltesorte.MARKT, true), 480, 726)
		val lang = vorschau.halte.map { it.copy(ort = it.ort.copy(name = "Landbäckerei Musterhausen und Söhne"), meter = 123_400.0) }
		speichern("h3", HalteAnsicht.bauen(context, 480, 726, Haltestand(lang, null), alle, false), 480, 726, schrift)
		speichern("h4", HalteAnsicht.bauen(context, 480, 726, Haltestand(emptyList(), Haltelage.SERVER, 503), alle, false), 480, 726)
		speichern("h5", HalteAnsicht.bauen(context, 480, 240, Haltestand(vorschau.halte.take(HalteAnsicht.zeilen(480, 240)), null), alle, false), 480, 240)
		val route = HalteDataType.vorschauRoute(HalteAnsicht.routenZeilen(context, 480, 726))
		assertNotNull(route)
		speichern("h6", HalteAnsicht.bauen(context, 480, 726, vorschau, alle, false, route = route), 480, 726)
		speichern("h7", HalteAnsicht.bauen(context, 480, 726, vorschau, alle, true, route = route), 480, 726)
		val berg = MoeglicherAnstieg(1_800.0, 35, 5.0, listOf(100, 101, 104, 109, 115, 122, 128, 132, 135))
		speichern("h10", HalteAnsicht.bauen(context, 480, 726, vorschau, alle, false, route = route, info = route?.eintraege?.filterIsInstance<Routeneintrag.Stopp>()?.let { "halt:" + it[2].halt.ort.id }), 480, 726)
		speichern("h11", HalteAnsicht.bauen(context, 480, 726, vorschau, alle, true, route = route, info = "berg:1"), 480, 726)
		speichern("h8", HalteAnsicht.bauen(context, 480, 726, vorschau.copy(anstieg = berg), alle, false), 480, 726)
		speichern("h9", HalteAnsicht.bauen(context, 480, 726, Haltestand(emptyList(), Haltelage.LEER, anstieg = berg.copy(steigung = 9.0)), alle, true), 480, 726)
	}

	// Die Schrift des Karoo ist höher als die des Tests, Zahlen dürfen trotzdem nicht abgeschnitten werden
	@Test
	fun hoheSchrift() {
		val context = RuntimeEnvironment.getApplication()
		val schrift = Typeface.createFromFile(File("src/test/schrift/IBMPlexSans-Bold.ttf"))
		for ((name, instrumente) in listOf("u6" to Instrumente.VORSCHAU, "x4" to Instrumente.VORSCHAU.copy(regen = null))) {
			val views = SeitenAnsicht.bauen(context, 480, 726, SeitenWerte.VORSCHAU, false, instrumente = instrumente)
			val seite = speichern(name, views, 480, 726, schrift)
			assertTrue("Bilder zu groß", bilder(seite) < 350_000)
			for (id in listOf(R.id.r_tempo, R.id.r_strecke_wert, R.id.r_schnitt_wert, R.id.r_anstieg_wert, R.id.r_hoehe_wert, R.id.r_steigung_wert, R.id.r_climb_wert, R.id.r_pause_wert)) {
				val text = seite.findViewById<TextView>(id)
				val rahmen = text.parent as View
				val ziffern = Rect().also { text.paint.getTextBounds("08", 0, 2, it) }
				val grundlinie = text.top + text.baseline
				assertTrue("${text.text} oben", grundlinie + ziffern.top >= 0)
				assertTrue("${text.text} unten", grundlinie + ziffern.bottom <= rahmen.height)
				assertTrue("${text.text} Textfeld", text.layout.height <= text.height)
			}
		}
	}

	// Speicher aller gezeichneten Bilder, sie gehen bei jeder Änderung zum Karoo
	private fun bilder(view: View): Int = when (view) {
		is ViewGroup -> (0 until view.childCount).sumOf { bilder(view.getChildAt(it)) }
		is ImageView -> (view.drawable as? BitmapDrawable)?.bitmap?.byteCount ?: 0
		else -> 0
	}

	private fun speichern(name: String, views: RemoteViews, breite: Int, hoehe: Int, schrift: Typeface? = null): View {
		val context = RuntimeEnvironment.getApplication()
		val eltern = FrameLayout(context)
		val view = views.apply(context, eltern)
		eltern.addView(view)
		if (schrift != null) texte(eltern).forEach { it.typeface = schrift }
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
		return eltern
	}

	private fun texte(view: View): List<TextView> = when (view) {
		is TextView -> listOf(view)
		is ViewGroup -> (0 until view.childCount).flatMap { texte(view.getChildAt(it)) }
		else -> emptyList()
	}
}
