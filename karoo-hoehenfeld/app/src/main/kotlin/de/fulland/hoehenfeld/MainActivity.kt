/*
 * Datei: MainActivity.kt
 * Version: 1.14.0
 * Geändert: 19.12.2026 14:18
 */
package de.fulland.hoehenfeld

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.RequestBluetooth

class MainActivity : Activity() {
	private val karooSystem by lazy { KarooSystemService(this) }
	private var ortung: String? = null
	private val uhr = Handler(Looper.getMainLooper())
	private val sensoren = object : Runnable {
		override fun run() {
			findViewById<TextView>(R.id.sensoren_stand).text = Verbindungen.bericht(System.currentTimeMillis())
			uhr.postDelayed(this, 1_000)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_main)

		knopf(R.id.trinken_minus) { Einstellungen.trinkenSetzen(this, Einstellungen.trinkMinuten(this) - it) }
		knopf(R.id.trinken_plus) { Einstellungen.trinkenSetzen(this, Einstellungen.trinkMinuten(this) + it) }
		knopf(R.id.essen_minus) { essenAendern(-it) }
		knopf(R.id.essen_plus) { essenAendern(it) }
		schalter(R.id.essen_energie, Einstellungen.nachEnergie(this)) { Einstellungen.nachEnergieSetzen(this, it) }
		schalter(R.id.bergwarnung, Einstellungen.bergwarnung(this)) { Einstellungen.bergwarnungSetzen(this, it) }
		wattSchieber()
		schalter(R.id.trennhinweis, Einstellungen.trennhinweis(this)) { Einstellungen.trennhinweisSetzen(this, it) }
		schalter(R.id.abbiegeton, Einstellungen.abbiegeton(this)) { Einstellungen.abbiegetonSetzen(this, it) }
		findViewById<Button>(R.id.spotify_knopf).setOnClickListener { spotify() }
		findViewById<Button>(R.id.zuhause_knopf).setOnClickListener { zuhause() }
		findViewById<Button>(R.id.handy_knopf).setOnClickListener { handy() }
		gruppe()
		karooSystem.connect()
		anzeigen()
		anmeldungPruefen(intent)
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		anmeldungPruefen(intent)
	}

	override fun onResume() {
		super.onResume()
		sensoren.run()
		zuhauseAnzeigen()
	}

	override fun onPause() {
		uhr.removeCallbacks(sensoren)
		super.onPause()
	}

	override fun onDestroy() {
		Handy.abbrechen()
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

	private fun handy() {
		when {
			Handy.eingerichtet(this) -> {
				Handy.entfernen(this)
				anzeigen()
				handyStand(getString(R.string.handy_geloescht))
			}
			!Handy.erlaubt(this) -> requestPermissions(Handy.RECHTE, 1)
			else -> handyKoppeln()
		}
	}

	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (Handy.erlaubt(this)) handyKoppeln() else handyStand(getString(R.string.handy_verboten))
	}

	// Jeder Schritt erscheint in einem Fenster, damit klar ist, woran es hängt
	private fun handyKoppeln() {
		val text = TextView(this).apply {
			setPadding(40, 20, 40, 20)
			textSize = 15f
			setText(R.string.handy_start)
		}
		val rolle = ScrollView(this).apply { addView(text) }
		val fenster = AlertDialog.Builder(this)
			.setTitle(R.string.handy_titel)
			.setView(rolle)
			.setPositiveButton(R.string.schliessen, null)
			.setOnDismissListener { if (!isDestroyed) Handy.abbrechen() }
			.show()
		fenster.setCanceledOnTouchOutside(false)
		window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		// Der Karoo schaltet Bluetooth für Apps erst auf Anfrage frei
		karooSystem.dispatch(RequestBluetooth(Handy.KENNUNG))
		uhr.postDelayed({
			if (isDestroyed || !fenster.isShowing) return@postDelayed
			Handy.koppeln(this) { zeile, fertig ->
				if (!isDestroyed) {
					text.append("\n\n$zeile")
					rolle.post { rolle.fullScroll(View.FOCUS_DOWN) }
					if (fertig) {
						window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
						anzeigen()
					}
				}
			}
		}, 2_000)
	}

	private fun handyStand(text: String) {
		findViewById<TextView>(R.id.handy_stand).text = text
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

	private fun schalter(id: Int, an: Boolean, aktion: (Boolean) -> Unit) {
		val schalter = findViewById<Switch>(id)
		schalter.isChecked = an
		schalter.setOnCheckedChangeListener { _, neu ->
			aktion(neu)
			anzeigen()
		}
	}

	private fun anzeigen() {
		minuten(R.id.trinken_wert, Einstellungen.trinkMinuten(this))
		minuten(R.id.essen_wert, Einstellungen.essMinuten(this))
		if (Einstellungen.nachEnergie(this)) findViewById<TextView>(R.id.essen_wert).text = getString(R.string.kalorien, Einstellungen.essZiel(this))
		val angemeldet = SpotifyZugang.angemeldet(this)
		spotifyStand(getString(if (angemeldet) R.string.spotify_an else R.string.spotify_aus))
		findViewById<Button>(R.id.spotify_knopf).setText(if (angemeldet) R.string.spotify_abmelden else R.string.spotify_anmelden)
		val handy = Handy.eingerichtet(this)
		handyStand(getString(if (handy) R.string.handy_an else R.string.handy_aus))
		findViewById<Button>(R.id.handy_knopf).setText(if (handy) R.string.handy_trennen else R.string.handy_koppeln)
	}

	private fun minuten(id: Int, wert: Int) {
		findViewById<TextView>(id).text = if (wert == 0) getString(R.string.intervall_aus) else getString(R.string.intervall_minuten, wert)
	}
}
