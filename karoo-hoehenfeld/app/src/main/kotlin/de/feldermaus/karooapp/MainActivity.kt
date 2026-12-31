/*
 * Datei: MainActivity.kt
 * Version: 1.47.0
 * Geändert: 31.12.2026 16:47
 */
package de.feldermaus.karooapp

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.UserProfile
import kotlin.math.roundToInt
import android.view.Gravity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
	private val karooSystem by lazy { KarooSystemService(this) }
	private var ortung: String? = null
	private var profil: UserProfile? = null
	private var seite: Menuseite? = null
	private val uhr = Handler(Looper.getMainLooper())
	private val sensoren = object : Runnable {
		override fun run() {
			findViewById<TextView>(R.id.sensoren_stand).text = Verbindungen.bericht(System.currentTimeMillis())
			Helligkeit.takt(System.currentTimeMillis())
			variaAnzeigen()
			findViewById<TextView>(R.id.licht_jetzt).text = Helligkeit.lux?.let { getString(R.string.licht_jetzt, it.roundToInt().toString()) + getString(if (Helligkeit.dunkel == true) R.string.licht_gilt_dunkel else R.string.licht_gilt_hell) } ?: if (Helligkeit.vorhanden(this@MainActivity)) getString(R.string.licht_jetzt, "–") else getString(R.string.licht_ohne)
			uhr.postDelayed(this, 1_000)
		}
	}

	private val geistTabs = listOf(R.id.geist_bestzeit to Geistart.BESTZEIT, R.id.geist_letzte to Geistart.LETZTE, R.id.geist_tempo to Geistart.TEMPO)
	private var geistLoeschen: Int? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_main)
		Windgrenzen.laden(this)
		Zahlenschrift.holen(this)
		for (eintrag in Menuseite.entries) findViewById<View>(eintrag.kachel).setOnClickListener { oeffnen(eintrag) }
		findViewById<View>(R.id.menu_kopf).setOnClickListener { if (seite != null) oeffnen(null) }
		findViewById<TextView>(R.id.info_version).text = getString(R.string.info_version, packageManager.getPackageInfo(packageName, 0).versionName)

		knopf(R.id.trinken_minus) { Einstellungen.trinkenSetzen(this, Einstellungen.trinkMinuten(this) - it) }
		knopf(R.id.trinken_plus) { Einstellungen.trinkenSetzen(this, Einstellungen.trinkMinuten(this) + it) }
		knopf(R.id.essen_minus) { essenAendern(-it) }
		knopf(R.id.essen_plus) { essenAendern(it) }
		schalter(R.id.essen_energie, Einstellungen.nachEnergie(this)) { Einstellungen.nachEnergieSetzen(this, it) }
		knopf(R.id.puls_minus) { Einstellungen.maxPulsAendern(this, -it, profil?.maxHr ?: 185) }
		knopf(R.id.puls_plus) { Einstellungen.maxPulsAendern(this, it, profil?.maxHr ?: 185) }
		knopf(R.id.ftp_minus) { Einstellungen.ftpAendern(this, -it, profil?.ftp ?: 200) }
		knopf(R.id.ftp_plus) { Einstellungen.ftpAendern(this, it, profil?.ftp ?: 200) }
		findViewById<Button>(R.id.ftp_uebernehmen).setOnClickListener {
			Ftpspeicher.offen(this)?.let { Einstellungen.ftpSetzen(this, it.ftp) }
			Ftpspeicher.erledigt(this)
			anzeigen()
		}
		findViewById<Button>(R.id.ftp_behalten).setOnClickListener {
			Ftpspeicher.erledigt(this)
			anzeigen()
		}
		knopf(R.id.zonen_knopf) { Einstellungen.eigeneZonenLoeschen(this) }
		knopf(R.id.erinnerung_minus) { Einstellungen.erinnerungAendern(this, -1) }
		knopf(R.id.erinnerung_plus) { Einstellungen.erinnerungAendern(this, 1) }
		schalter(R.id.erinnerung_ton, Einstellungen.erinnerungston(this)) { Einstellungen.erinnerungstonSetzen(this, it) }
		schalter(R.id.radar_ueberall, Einstellungen.radarUeberall(this)) { Einstellungen.radarUeberallSetzen(this, it) }
		schalter(R.id.radarton, Einstellungen.radarton(this)) { Einstellungen.radartonSetzen(this, it) }
		schalter(R.id.radarton_rot, Einstellungen.radartonNurRot(this)) { Einstellungen.radartonNurRotSetzen(this, it) }
		schalter(R.id.freiton, Einstellungen.freiton(this)) { Einstellungen.freitonSetzen(this, it) }
		for ((id, signal) in listOf(R.id.probe_langsam to Radarsignal.LANGSAM, R.id.probe_schnell to Radarsignal.SCHNELL, R.id.probe_frei to Radarsignal.FREI)) {
			findViewById<View>(id).setOnClickListener { karooSystem.dispatch(Radarton.ton(signal)) }
		}
		schalter(R.id.anstiegshinweis, Einstellungen.anstiegshinweis(this)) { Einstellungen.anstiegshinweisSetzen(this, it) }
		schalter(R.id.lichtwarnung, Einstellungen.lichtwarnung(this)) { Einstellungen.lichtwarnungSetzen(this, it) }
		findViewById<Button>(R.id.tour_ftp).setOnClickListener { oeffnen(Menuseite.ZONEN) }
		schalter(R.id.bergwarnung, Einstellungen.bergwarnung(this)) { Einstellungen.bergwarnungSetzen(this, it) }
		knopf(R.id.wetterdauer_minus) { Einstellungen.wetterdauerAendern(this, -1) }
		knopf(R.id.wetterdauer_plus) { Einstellungen.wetterdauerAendern(this, 1) }
		for ((art, minus, plus) in WINDKNOEPFE) {
			knopf(minus) { Windgrenzen.aendern(this, art, -1) }
			knopf(plus) { Windgrenzen.aendern(this, art, 1) }
		}
		knopf(R.id.wind_standard) { Windgrenzen.standard(this) }
		wattSchieber()
		radar()
		knopf(R.id.darstellung_minus) { Einstellungen.darstellungAendern(this, -1) }
		knopf(R.id.darstellung_plus) { Einstellungen.darstellungAendern(this, 1) }
		schalter(R.id.regenwarnung, Einstellungen.regenwarnung(this)) { Einstellungen.regenwarnungSetzen(this, it) }
		knopf(R.id.reifen_vorn_minus) { Einstellungen.reifenZielAendern(this, Reifen.VORN, -it, Reifendruck.startwert(Reifen.VORN)) }
		knopf(R.id.reifen_vorn_plus) { Einstellungen.reifenZielAendern(this, Reifen.VORN, it, Reifendruck.startwert(Reifen.VORN)) }
		knopf(R.id.reifen_hinten_minus) { Einstellungen.reifenZielAendern(this, Reifen.HINTEN, -it, Reifendruck.startwert(Reifen.HINTEN)) }
		knopf(R.id.reifen_hinten_plus) { Einstellungen.reifenZielAendern(this, Reifen.HINTEN, it, Reifendruck.startwert(Reifen.HINTEN)) }
		knopf(R.id.reifen_toleranz_minus) { Einstellungen.reifenToleranzAendern(this, -1) }
		knopf(R.id.reifen_toleranz_plus) { Einstellungen.reifenToleranzAendern(this, 1) }
		schalter(R.id.reifenwarnung, Einstellungen.reifenwarnung(this)) { Einstellungen.reifenwarnungSetzen(this, it) }
		knopf(R.id.halte_abstand_minus) { Einstellungen.halteAbstandAendern(this, -1) }
		knopf(R.id.halte_abstand_plus) { Einstellungen.halteAbstandAendern(this, 1) }
		for ((id, art) in geistTabs) findViewById<View>(id).setOnClickListener {
			Einstellungen.geistArtSetzen(this, art)
			anzeigen()
		}
		knopf(R.id.geist_tempo_minus) { Einstellungen.geistTempoAendern(this, -it) }
		knopf(R.id.geist_tempo_plus) { Einstellungen.geistTempoAendern(this, it) }
		schalter(R.id.geist_haupt, Einstellungen.geistHaupt(this)) { Einstellungen.geistHauptSetzen(this, it) }
		knopf(R.id.wprime_minus) { Einstellungen.wPrimeAendern(this, -it) }
		knopf(R.id.wprime_plus) { Einstellungen.wPrimeAendern(this, it) }
		schalter(R.id.lichtsensor, Einstellungen.lichtsensor(this)) { Einstellungen.lichtsensorSetzen(this, it) }
		knopf(R.id.licht_lux_minus) { Einstellungen.lichtLuxAendern(this, -it) }
		knopf(R.id.licht_lux_plus) { Einstellungen.lichtLuxAendern(this, it) }
		knopf(R.id.licht_an_minus) { Einstellungen.lichtAnAendern(this, -it) }
		knopf(R.id.licht_an_plus) { Einstellungen.lichtAnAendern(this, it) }
		knopf(R.id.licht_aus_minus) { Einstellungen.lichtAusAendern(this, -it) }
		knopf(R.id.licht_aus_plus) { Einstellungen.lichtAusAendern(this, it) }
		knopf(R.id.halte_umkreis_minus) { Einstellungen.halteUmkreisAendern(this, -1) }
		knopf(R.id.halte_umkreis_plus) { Einstellungen.halteUmkreisAendern(this, 1) }
		schalter(R.id.wetterbericht, Einstellungen.wetterbericht(this)) { Einstellungen.wetterberichtSetzen(this, it) }
		schalter(R.id.trennhinweis, Einstellungen.trennhinweis(this)) { Einstellungen.trennhinweisSetzen(this, it) }
		schalter(R.id.abbiegeton, Einstellungen.abbiegeton(this)) { Einstellungen.abbiegetonSetzen(this, it) }
		schalter(R.id.abbiegen_ueberall, Einstellungen.abbiegenUeberall(this)) { Einstellungen.abbiegenUeberallSetzen(this, it) }
		knopf(R.id.abbiegen_ab_minus) { Einstellungen.abbiegenAbAendern(this, -it) }
		knopf(R.id.abbiegen_ab_plus) { Einstellungen.abbiegenAbAendern(this, it) }
		findViewById<Button>(R.id.spotify_knopf).setOnClickListener { spotify() }
		findViewById<Button>(R.id.zuhause_knopf).setOnClickListener { zuhause() }
		for (id in listOf(R.id.sperre_knopf, R.id.radar_knopf)) findViewById<Button>(id).setOnClickListener { sperreErlauben() }
		gruppe()
		karooSystem.connect()
		karooSystem.addConsumer { neu: UserProfile ->
			runOnUiThread {
				profil = neu
				if (!isDestroyed) anzeigen()
			}
		}
		anzeigen()
		oeffnen(gewuenscht(savedInstanceState?.getInt(Menuseite.SCHLUESSEL, -1) ?: intent.getIntExtra(Menuseite.SCHLUESSEL, -1)))
		anmeldungPruefen(intent)
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putInt(Menuseite.SCHLUESSEL, seite?.ordinal ?: -1)
	}

	@Deprecated("Reicht für den Karoo, die neue Variante braucht Android 13")
	override fun onBackPressed() {
		@Suppress("DEPRECATION")
		if (seite == null) super.onBackPressed() else oeffnen(null)
	}

	private fun gewuenscht(nummer: Int): Menuseite? = Menuseite.entries.getOrNull(nummer)

	// Ohne Seite erscheint das Menü
	private fun oeffnen(neu: Menuseite?) {
		seite = neu
		findViewById<View>(R.id.seite_menu).visibility = if (neu == null) View.VISIBLE else View.GONE
		for (eintrag in Menuseite.entries) findViewById<View>(eintrag.inhalt).visibility = if (eintrag == neu) View.VISIBLE else View.GONE
		findViewById<View>(R.id.menu_zurueck).visibility = if (neu == null) View.GONE else View.VISIBLE
		findViewById<TextView>(R.id.menu_titel).setText(neu?.titel ?: R.string.app_name)
		findViewById<View>(R.id.menu_rolle).scrollTo(0, 0)
		// Sonst bliebe die Tastatur der Mitfahrer-Seite stehen
		currentFocus?.let { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(it.windowToken, 0) }
		markieren()
	}

	// Wartet eine neue FTP-Schätzung, leuchtet die Kachel grün
	private fun markieren() {
		findViewById<View>(R.id.menu_zonen).setBackgroundResource(if (Ftpspeicher.offen(this) == null) R.drawable.menu_zeile else R.drawable.menu_knopf_gruen)
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		gewuenscht(intent.getIntExtra(Menuseite.SCHLUESSEL, -1))?.let(::oeffnen)
		anmeldungPruefen(intent)
	}

	override fun onResume() {
		super.onResume()
		Radarleiste.menueOffen = true
		Helligkeit.anfordern(this, "menu")
		Radarverkehr.anzeigen = Einstellungen.eigenesRadar(this)
		VariaDirekt.starten(this, VariaDirekt.MENU)
		statusleisteAnzeigen()
		sensoren.run()
		zuhauseAnzeigen()
		val erlaubt = Regensperre.erlaubt(this)
		findViewById<TextView>(R.id.sperre_stand).setText(if (erlaubt) R.string.sperre_an else R.string.sperre_aus)
		findViewById<Button>(R.id.sperre_knopf).visibility = if (erlaubt) View.GONE else View.VISIBLE
		anzeigen()
	}

	override fun onPause() {
		uhr.removeCallbacks(sensoren)
		Helligkeit.freigeben("menu")
		Radarleiste.menueOffen = false
		VariaDirekt.anhalten(VariaDirekt.MENU)
		super.onPause()
	}

	override fun onDestroy() {
		karooSystem.disconnect()
		super.onDestroy()
	}

	private fun zuhause() {
		if (ortung != null) return
		findViewById<TextView>(R.id.zuhause_stand).setText(R.string.zuhause_sucht)
		ortung = karooSystem.addConsumer { ort: OnLocationChanged ->
			runOnUiThread {
				ortung?.let { karooSystem.removeConsumer(it) } ?: return@runOnUiThread
				ortung = null
				Einstellungen.zuhauseSetzen(this, ort.lat, ort.lng)
				if (!isDestroyed) zuhauseAnzeigen()
			}
		}
	}

	private fun zuhauseAnzeigen() {
		if (ortung == null) findViewById<TextView>(R.id.zuhause_stand).setText(if (Einstellungen.zuhause(this) == null) R.string.zuhause_aus else R.string.zuhause_an)
	}

	private fun sperreErlauben() {
		try {
			startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
		} catch (e: ActivityNotFoundException) {
			for (id in listOf(R.id.sperre_stand, R.id.radar_stand)) findViewById<TextView>(id).setText(R.string.sperre_fehlt)
		}
	}

	private fun gruppe() {
		val name = findViewById<EditText>(R.id.gruppe_name)
		val code = findViewById<EditText>(R.id.gruppe_code)
		val stand = findViewById<TextView>(R.id.gruppe_stand)
		name.setText(Gruppeneinstellung.name(this))
		code.setText(Gruppeneinstellung.code(this))
		stand.setText(if (Gruppeneinstellung.eingerichtet(this)) R.string.gruppe_an else R.string.gruppe_aus)
		findViewById<Button>(R.id.gruppe_neu).setOnClickListener { code.setText(Gruppeneinstellung.neuerCode()) }
		findViewById<Button>(R.id.gruppe_pruefen).setOnClickListener {
			Gruppeneinstellung.setzen(this, name.text.toString(), code.text.toString())
			stand.setText(R.string.gruppe_laeuft)
			val dienst = Gruppendienst(applicationContext, KarooNetz(karooSystem))
			Thread {
				val ergebnis = dienst.pruefen(System.currentTimeMillis())
				runOnUiThread {
					if (!isDestroyed) {
						stand.text = ergebnis
						AlertDialog.Builder(this).setTitle(R.string.gruppe_titel).setMessage(ergebnis).setPositiveButton(R.string.schliessen, null).show()
					}
				}
			}.start()
		}
	}

	private fun spotify() {
		if (SpotifyZugang.angemeldet(this)) {
			SpotifyZugang.abmelden(this)
			anzeigen()
			return
		}
		try {
			startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SpotifyZugang.anmeldeAdresse(this))))
		} catch (e: ActivityNotFoundException) {
			spotifyStand(getString(R.string.spotify_browser))
		}
	}

	// Spotify kehrt nach der Anmeldung mit einem einmaligen Code hierher zurück
	private fun anmeldungPruefen(intent: Intent?) {
		val adresse = intent?.data ?: return
		intent.data = null
		oeffnen(Menuseite.SPOTIFY)
		spotifyStand(getString(R.string.spotify_laeuft))
		val netz = KarooNetz(karooSystem)
		Thread {
			val fehler = SpotifyZugang.einloesen(applicationContext, netz, adresse.getQueryParameter("code"), adresse.getQueryParameter("state"))
			runOnUiThread {
				if (!isDestroyed) {
					anzeigen()
					if (fehler != null) spotifyStand(fehler)
				}
			}
		}.start()
	}

	private fun spotifyStand(text: String) {
		findViewById<TextView>(R.id.spotify_stand).text = text
	}

	// Tippen ändert um eine Minute, langes Drücken um fünf
	private fun reifenziel(reifen: Reifen): String {
		val ziel = Einstellungen.reifenZiel(this, reifen) ?: return getString(R.string.reifen_vom_karoo)
		return getString(R.string.reifen_bar, Format.dezimal(ziel / 10.0))
	}

	private fun knopf(id: Int, aktion: (Int) -> Unit) {
		val ansicht = findViewById<View>(id)
		ansicht.setOnClickListener {
			aktion(Einstellungen.SCHRITT)
			anzeigen()
		}
		ansicht.setOnLongClickListener {
			aktion(Einstellungen.SCHRITT_LANG)
			anzeigen()
			true
		}
	}

	// Nach Energie zählen Schritte von 50 kcal, lang gedrückt 250
	private fun essenAendern(schritt: Int) {
		if (Einstellungen.nachEnergie(this)) {
			Einstellungen.essZielSetzen(this, Einstellungen.essZiel(this) + schritt * 50)
		} else {
			Einstellungen.essenSetzen(this, Einstellungen.essMinuten(this) + schritt)
		}
	}

	// Drei Stufen: 3, 10 und 30 Sekunden
	private fun wattSchieber() {
		val wert = findViewById<TextView>(R.id.watt_wert)
		val schieber = findViewById<SeekBar>(R.id.watt_schieber)
		schieber.progress = Einstellungen.WATT_STUFEN.indexOf(Einstellungen.wattSekunden(this))
		wert.text = getString(R.string.sekunden, Einstellungen.wattSekunden(this))
		schieber.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
			override fun onProgressChanged(leiste: SeekBar, stufe: Int, vonHand: Boolean) {
				val sekunden = Einstellungen.WATT_STUFEN[stufe.coerceIn(0, 2)]
				Einstellungen.wattSekundenSetzen(this@MainActivity, sekunden)
				wert.text = getString(R.string.sekunden, sekunden)
			}

			override fun onStartTrackingTouch(leiste: SeekBar) = Unit

			override fun onStopTrackingTouch(leiste: SeekBar) = Unit
		})
	}

	private fun radar() {
		val schieber = findViewById<SeekBar>(R.id.radar_schieber)
		fun zeigen() {
			val grenze = Einstellungen.radarGrenze(this)
			findViewById<TextView>(R.id.radar_wert).text = getString(R.string.radar_schneller, grenze)
			findViewById<TextView>(R.id.radar_gelb).text = getString(R.string.radar_gelb, grenze - 1)
			findViewById<TextView>(R.id.radar_rot).text = getString(R.string.radar_rot, grenze)
		}
		schieber.progress = (Einstellungen.radarGrenze(this) - Einstellungen.RADAR_MIN) / Einstellungen.RADAR_SCHRITT
		zeigen()
		schieber.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
			override fun onProgressChanged(leiste: SeekBar, stufe: Int, vonHand: Boolean) {
				Einstellungen.radarGrenzeSetzen(this@MainActivity, Einstellungen.RADAR_MIN + stufe * Einstellungen.RADAR_SCHRITT)
				zeigen()
			}

			override fun onStartTrackingTouch(leiste: SeekBar) = Unit

			override fun onStopTrackingTouch(leiste: SeekBar) = Unit
		})
	}

	private fun schalter(id: Int, an: Boolean, aktion: (Boolean) -> Unit) {
		val schalter = findViewById<CompoundButton>(id)
		schalter.isChecked = an
		schalter.setOnCheckedChangeListener { _, neu ->
			aktion(neu)
			anzeigen()
		}
	}

	private fun schaetzung() {
		val offen = Ftpspeicher.offen(this)
		findViewById<View>(R.id.ftp_karte).visibility = if (offen == null) View.GONE else View.VISIBLE
		if (offen == null) return
		val bisher = Einstellungen.ftp(this) ?: profil?.ftp?.takeIf { it > 0 }
		findViewById<TextView>(R.id.ftp_karte_wert).text = getString(R.string.ftp_watt, offen.ftp)
		findViewById<TextView>(R.id.ftp_karte_text).text = listOfNotNull(bisher?.let { "bisher $it W" }, if (offen.sicher) "Genauigkeit gut" else "Genauigkeit mittel").joinToString(" · ")
		findViewById<ImageView>(R.id.ftp_karte_bild).setImageBitmap(Ftpbild.zeichnen(this, offen))
		findViewById<TextView>(R.id.ftp_karte_wege).text = listOfNotNull(offen.ausPuls?.let { "Aus Puls und Leistung: $it W" }, offen.aus20?.let { "Aus den besten 20 Minuten: $it W" }).joinToString("\n")
		findViewById<Button>(R.id.ftp_behalten).text = if (bisher == null) getString(R.string.ftp_verwerfen) else getString(R.string.ftp_behalten, getString(R.string.ftp_watt, bisher))
	}

	private fun tour() {
		val tour = Tourspeicher.letzte(this)
		val ftp = Ftpspeicher.offen(this)
		findViewById<View>(R.id.tour_leer).visibility = if (tour == null) View.VISIBLE else View.GONE
		val knopf = findViewById<Button>(R.id.tour_ftp)
		knopf.visibility = if (ftp == null) View.GONE else View.VISIBLE
		if (ftp != null) knopf.text = getString(R.string.tour_ftp, ftp.ftp)
		val bild = findViewById<ImageView>(R.id.tour_bild)
		bild.visibility = if (tour == null) View.GONE else View.VISIBLE
		if (tour == null) return
		bild.setImageBitmap(Tourbild.zeichnen(this, tour, Tourspeicher.vergleich(this)))
		bild.contentDescription = "${Format.kilometer(tour.meter.toDouble())} km, ${Tourbild.dauer(tour.sekunden)} Stunden, ${tour.hoehenmeter} Höhenmeter"
	}

	private fun pulswert(): String = Einstellungen.maxPuls(this)?.let { getString(R.string.puls_bpm, it) } ?: getString(R.string.zonen_karoo)

	private fun ftpwert(): String = Einstellungen.ftp(this)?.let { getString(R.string.ftp_watt, it) } ?: getString(R.string.zonen_karoo)

	// Eine farbige Zeile je Zone mit ihrem Bereich
	private fun tafel(id: Int, grenzen: List<Int>, namen: List<String>, offen: Boolean) {
		val tafel = findViewById<LinearLayout>(id)
		tafel.removeAllViews()
		val dichte = resources.displayMetrics.density
		grenzen.forEachIndexed { zone, _ ->
			val farbe = Farbstil.zone(zone, grenzen.size)
			val zeile = LinearLayout(this)
			zeile.setBackgroundColor(farbe)
			val rand = (8 * dichte).roundToInt()
			zeile.setPadding(rand, rand / 4, rand, rand / 4)
			val name = if (grenzen.size == namen.size) "${zone + 1}  ${namen[zone]}" else "Zone ${zone + 1}"
			for ((text, gewicht) in listOf(name to 1f, Trainingszonen.bereich(grenzen, zone, offen) to 0f)) {
				val feld = TextView(this)
				feld.text = text
				feld.textSize = 13f
				feld.typeface = Typeface.DEFAULT_BOLD
				feld.setTextColor(if (zone == 0) Color.BLACK else Farbstil.auf(farbe))
				zeile.addView(feld, LinearLayout.LayoutParams(if (gewicht > 0) 0 else LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, gewicht))
			}
			val lage = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
			lage.bottomMargin = (2 * dichte).roundToInt()
			tafel.addView(zeile, lage)
		}
	}

	private fun anzeigen() {
		minuten(R.id.trinken_wert, Einstellungen.trinkMinuten(this))
		minuten(R.id.essen_wert, Einstellungen.essMinuten(this))
		if (Einstellungen.nachEnergie(this)) findViewById<TextView>(R.id.essen_wert).text = getString(R.string.kalorien, Einstellungen.essZiel(this))
		schaetzung()
		tour()
		for (id in listOf(R.id.radarton_rot, R.id.freiton)) findViewById<View>(id).visibility = if (Einstellungen.radarton(this)) View.VISIBLE else View.GONE
		findViewById<TextView>(R.id.puls_wert).text = pulswert()
		findViewById<TextView>(R.id.ftp_wert).text = ftpwert()
		tafel(R.id.puls_tafel, Trainingszonen.puls(this, profil?.heartRateZones?.map { it.max }.orEmpty()), Trainingszonen.PULSNAMEN, false)
		tafel(R.id.ftp_tafel, Trainingszonen.watt(this, profil?.powerZones?.map { it.max }.orEmpty()), Trainingszonen.WATTNAMEN, true)
		findViewById<View>(R.id.zonen_knopf).visibility = if (Einstellungen.maxPuls(this) == null && Einstellungen.ftp(this) == null) View.GONE else View.VISIBLE
		val erinnerung = Einstellungen.erinnerung(this)
		findViewById<TextView>(R.id.erinnerung_wert).text = if (erinnerung == 0) getString(R.string.erinnerung_neu) else getString(R.string.erinnerung_alle, erinnerung)
		// Der Hinweis auf die Erlaubnis erscheint nur, wenn sie gebraucht wird
		val fehlt = Einstellungen.radarUeberall(this) && !Regensperre.erlaubt(this)
		for (id in listOf(R.id.radar_stand, R.id.radar_knopf)) findViewById<View>(id).visibility = if (fehlt) View.VISIBLE else View.GONE
		findViewById<TextView>(R.id.darstellung_wert).text = Einstellungen.darstellung(this).text
		findViewById<TextView>(R.id.reifen_vorn_wert).text = reifenziel(Reifen.VORN)
		findViewById<TextView>(R.id.reifen_hinten_wert).text = reifenziel(Reifen.HINTEN)
		findViewById<TextView>(R.id.reifen_toleranz_wert).text = getString(R.string.reifen_toleranz, Format.dezimal(Einstellungen.reifenToleranz(this) / 10.0))
		findViewById<TextView>(R.id.halte_abstand_wert).text = getString(R.string.halte_meter, Einstellungen.halteAbstand(this))
		val art = Einstellungen.geistArt(this)
		for ((id, wert) in geistTabs) findViewById<View>(id).setBackgroundResource(if (wert == art) R.drawable.menu_knopf else R.drawable.menu_zeile)
		findViewById<TextView>(R.id.geist_tempo_wert).text = getString(R.string.geist_kmh, Einstellungen.geistTempo(this))
		findViewById<TextView>(R.id.wprime_wert).text = getString(R.string.wprime_wert, Einstellungen.wPrime(this))
		geistListe()
		findViewById<TextView>(R.id.licht_lux_wert).text = getString(R.string.licht_lux, Einstellungen.lichtLux(this))
		findViewById<TextView>(R.id.abbiegen_ab_wert).text = getString(R.string.abbiegen_meter, Einstellungen.abbiegenAb(this))
		findViewById<TextView>(R.id.licht_an_wert).text = dauerText(Einstellungen.lichtAn(this))
		findViewById<TextView>(R.id.licht_aus_wert).text = dauerText(Einstellungen.lichtAus(this))
		for (id in listOf(R.id.licht_lux_minus, R.id.licht_lux_plus, R.id.licht_an_minus, R.id.licht_an_plus, R.id.licht_aus_minus, R.id.licht_aus_plus)) findViewById<View>(id).isEnabled = Einstellungen.lichtsensor(this)
		findViewById<TextView>(R.id.halte_umkreis_wert).text = getString(R.string.halte_kilometer, Einstellungen.halteUmkreis(this))
		val dauer = Einstellungen.wetterdauer(this)
		for ((art, wert) in WINDWERTE) findViewById<TextView>(wert).text = getString(R.string.wind_kmh, Windgrenzen.wert(art))
		findViewById<TextView>(R.id.wetterdauer_wert).text = if (dauer == 0) getString(R.string.wetterdauer_fest) else getString(R.string.sekunden, dauer)
		val angemeldet = SpotifyZugang.angemeldet(this)
		spotifyStand(getString(if (angemeldet) R.string.spotify_an else R.string.spotify_aus))
		findViewById<Button>(R.id.spotify_knopf).setText(if (angemeldet) R.string.spotify_abmelden else R.string.spotify_anmelden)
		markieren()
	}

	// Die Statusleiste ist eine Bedienungshilfe: einschalten kann sie nur der Nutzer selbst in den Android-Einstellungen
	private fun statusleisteAnzeigen() {
		val knopf = findViewById<TextView>(R.id.statusleiste_knopf) ?: return
		val an = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
			.split(':').any { it.equals("$packageName/${Statusleiste::class.java.name}", true) || it.equals("$packageName/.Statusleiste", true) }
		knopf.text = getString(if (an) R.string.statusleiste_an else R.string.statusleiste_aus) + Statusfehler.lesen(this)?.let { "\nLetzter Fehler: $it" }.orEmpty()
		knopf.setOnClickListener {
			try {
				startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
			} catch (e: Exception) {
				knopf.text = "Bedienungshilfen lassen sich hier nicht öffnen"
			}
		}
	}

	// Je Route eine Zeile mit Papierkorb, gelöscht wird erst beim zweiten Tipp
	// Testbereich „Varia direkt“: neu gebaut nur, wenn sich etwas geändert hat, damit Tipps nicht verloren gehen
	private var variaZuletzt = ""

	private fun variaAnzeigen() {
		val bereich = findViewById<LinearLayout>(R.id.varia_bereich) ?: return
		val stand = VariaDirekt.stand()
		val jetzt = System.currentTimeMillis()
		val teile = mutableListOf<Triple<String, Int, (() -> Unit)?>>()
		// Radaranzeige der App an/aus
		val an = Einstellungen.eigenesRadar(this)
		teile += Triple(getString(if (an) R.string.radar_eigen_an else R.string.radar_eigen_aus), if (an) R.color.menu_an else -1) {
			Einstellungen.eigenesRadarSetzen(this, !an)
			variaAnzeigen()
		}
		teile += Triple(getString(R.string.radar_eigen_hinweis), 0, null)
		teile += Triple(getString(R.string.varia_test), 0, null)
		when (stand.zustand) {
			Variazustand.KEIN_ANT -> teile += Triple(getString(R.string.varia_kein_ant), R.color.hinweis_rot, null)
			Variazustand.SUCHT -> {
				val rest = (((stand.suchtBis ?: jetzt) - jetzt) / 1000).toInt().coerceAtLeast(0)
				teile += Triple(getString(R.string.varia_sucht, rest), -1, null)
				teile += Triple(getString(R.string.varia_suche_hinweis), 0, null)
				if (stand.seiten > 0) {
					val autos = stand.ziele.firstOrNull()?.let { getString(R.string.varia_autos, stand.ziele.size, it.meter.roundToInt(), it.kmh.roundToInt()) } ?: getString(R.string.varia_keine_autos)
					teile += Triple(getString(R.string.varia_werte, autos, stand.seiten), R.color.menu_an, null)
				}
				if (stand.funde.isEmpty()) teile += Triple(getString(R.string.varia_keine), 0, null)
				for (fund in stand.funde) {
					val art = getString(if (fund.radar && fund.licht) R.string.varia_radar_licht else if (fund.radar) R.string.varia_nur_radar else R.string.varia_nur_licht)
					val signal = getString(when {
						fund.rssi == null -> R.string.varia_mittel
						fund.rssi > -60 -> R.string.varia_stark
						fund.rssi > -80 -> R.string.varia_mittel
						else -> R.string.varia_schwach
					})
					teile += Triple(getString(R.string.varia_fund, fund.nummer, art, signal), -1) { VariaDirekt.verbinden(fund.nummer) }
				}
			}
			Variazustand.VERBINDET -> stand.nummer?.let { teile += Triple(getString(R.string.varia_verbindet, it), -1, null) }
			Variazustand.VERBUNDEN -> {
				val dauer = ((jetzt - (stand.seit ?: jetzt)) / 1000).toInt()
				teile += Triple(getString(R.string.varia_verbunden, stand.nummer ?: 0, Tourbild.dauer(dauer)), R.color.menu_an, null)
				val autos = stand.ziele.firstOrNull()?.let { getString(R.string.varia_autos, stand.ziele.size, it.meter.roundToInt(), it.kmh.roundToInt()) } ?: getString(R.string.varia_keine_autos)
				teile += Triple(getString(R.string.varia_werte, autos, stand.seiten), -1, null)
				stand.akku?.let { teile += Triple(getString(R.string.varia_akku, listOf("neu", "gut", "ok", "schwach", "leer")[it - 1]), -1, null) }
			}
			Variazustand.AUS -> Unit
		}
		if (stand.zustand != Variazustand.SUCHT) teile += Triple(getString(R.string.varia_suchen), R.color.hinweis_trinken, VariaDirekt::suchen)
		if (stand.nummer != null && stand.zustand != Variazustand.SUCHT) teile += Triple(getString(R.string.varia_vergessen), -1, VariaDirekt::vergessen)
		if (stand.zustand != Variazustand.AUS) teile += Triple(stand.diagnose, 0, null)
		if (jetzt - Radarverkehr.vomKaroo < 10_000 && !VariaDirekt.radarAktiv(jetzt)) teile += Triple(getString(R.string.varia_karoo), R.color.hinweis_rot, null)
		val zeichen = teile.joinToString("|") { "${it.first}${it.second}${it.third != null}" }
		if (zeichen == variaZuletzt) return
		variaZuletzt = zeichen
		bereich.removeAllViews()
		val dichte = resources.displayMetrics.density
		for ((text, farbe, aktion) in teile) {
			bereich.addView(TextView(this).apply {
				this.text = text
				textSize = if (farbe == 0) 13f else 16f
				setTextColor(getColor(if (farbe == 0) R.color.menu_nebentext else R.color.menu_schrift))
				if (farbe != 0) {
					if (farbe == -1) setBackgroundResource(R.drawable.menu_zeile) else setBackgroundColor(getColor(farbe))
					val rand = (12 * dichte).toInt()
					setPadding(rand, rand, rand, rand)
					minHeight = (52 * dichte).toInt()
					gravity = Gravity.CENTER_VERTICAL
				}
				if (aktion != null) {
					setTypeface(typeface, Typeface.BOLD)
					setOnClickListener {
						aktion()
						variaZuletzt = ""
						variaAnzeigen()
					}
				}
				layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = (6 * dichte).toInt() }
			})
		}
	}

	private fun dauerText(sekunden: Int): String = if (sekunden < 60) getString(R.string.dauer_sekunden, sekunden) else getString(R.string.dauer_minuten, sekunden / 60)

	private fun geistListe() {
		val liste = findViewById<LinearLayout>(R.id.geist_liste)
		liste.removeAllViews()
		val dichte = resources.displayMetrics.density
		val strecken = Geistspeicher.alle(this)
		if (strecken.isEmpty()) {
			liste.addView(TextView(this).apply {
				setText(R.string.geist_leer)
				setTextColor(getColor(R.color.menu_nebentext))
				textSize = 14f
				setPadding(0, 0, 0, (8 * dichte).toInt())
			})
			return
		}
		val datum = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
		for (strecke in strecken) {
			val zeile = LinearLayout(this).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = Gravity.CENTER_VERTICAL
				setBackgroundResource(R.drawable.menu_zeile)
				setPadding((12 * dichte).toInt(), (6 * dichte).toInt(), 0, (6 * dichte).toInt())
				layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = (6 * dichte).toInt() }
			}
			val beste = strecke.beste()
			val text = TextView(this).apply {
				val titel = getString(R.string.geist_route, Format.kilometer(strecke.laenge))
				val zuletzt = strecke.letzte()?.let { datum.format(Date(it.datum)) } ?: ""
				val bestzeit = beste?.let { " · Bestzeit " + Tourbild.dauer(it.dauer) } ?: ""
				this.text = if (geistLoeschen == strecke.kennung) getString(R.string.geist_sicher) else "$titel\n${strecke.fahrten.size}× · zuletzt $zuletzt$bestzeit"
				setTextColor(getColor(R.color.menu_schrift))
				textSize = 15f
				layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
			}
			val weg = ImageView(this).apply {
				setImageResource(R.drawable.ic_trash)
				setColorFilter(getColor(R.color.radar_rot))
				contentDescription = getString(R.string.geist_loeschen)
				val rand = (12 * dichte).toInt()
				setPadding(rand, rand, rand, rand)
				layoutParams = LinearLayout.LayoutParams((52 * dichte).toInt(), (52 * dichte).toInt())
				setOnClickListener {
					if (geistLoeschen == strecke.kennung) {
						Geistspeicher.loeschen(this@MainActivity, strecke.kennung)
						geistLoeschen = null
					} else {
						geistLoeschen = strecke.kennung
					}
					geistListe()
				}
			}
			zeile.addView(text)
			zeile.addView(weg)
			liste.addView(zeile)
		}
	}

	private fun minuten(id: Int, wert: Int) {
		findViewById<TextView>(id).text = if (wert == 0) getString(R.string.intervall_aus) else getString(R.string.intervall_minuten, wert)
	}
}

private val WINDKNOEPFE = listOf(
	Triple(Windgrenzen.RUECKEN, R.id.wind_ruecken_minus, R.id.wind_ruecken_plus),
	Triple(Windgrenzen.GEGEN, R.id.wind_gegen_minus, R.id.wind_gegen_plus),
	Triple(Windgrenzen.STARK, R.id.wind_stark_minus, R.id.wind_stark_plus),
	Triple(Windgrenzen.AB, R.id.wind_ab_minus, R.id.wind_ab_plus),
)

private val WINDWERTE = listOf(
	Windgrenzen.RUECKEN to R.id.wind_ruecken_wert,
	Windgrenzen.GEGEN to R.id.wind_gegen_wert,
	Windgrenzen.STARK to R.id.wind_stark_wert,
	Windgrenzen.AB to R.id.wind_ab_wert,
)
