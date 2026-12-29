/*
 * Datei: LaborActivity.kt
 * Version: 1.1.0
 * Geändert: 29.12.2026 16:20
 */
package de.fulland.hoehenfeld

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// Bedienoberfläche des ANT+-Diagnoselabors. Einfach gehalten, alles in einer scrollbaren Spalte.
class LaborActivity : Activity() {
	private val haupt = Handler(Looper.getMainLooper())
	private lateinit var spalte: LinearLayout
	private lateinit var standText: TextView
	private lateinit var protokollText: TextView
	private lateinit var hinweis: TextView
	private val felder = mutableMapOf<String, EditText>()
	private var modus = Labormodus.LICHT
	private var kanaltyp = Laborkanaltyp.SLAVE
	private var reihenfolge = Laborreihenfolge.LICHT_ZUERST
	private var auto = false
	private var bestaetigt = true
	private var sendekanal = "Licht"

	private val takt = object : Runnable {
		override fun run() {
			standText.text = AntLabor.stand()
			protokollText.text = AntLabor.anzeige(40)
			haupt.postDelayed(this, 500)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val gesichert = laden()
		modus = gesichert.modus
		kanaltyp = gesichert.kanaltyp
		reihenfolge = gesichert.reihenfolge
		auto = gesichert.autoAnmeldung
		bestaetigt = gesichert.bestaetigt
		val rollen = ScrollView(this)
		rollen.setBackgroundColor(getColor(R.color.menu_hintergrund))
		spalte = LinearLayout(this).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(10), dp(8), dp(10), dp(24))
		}
		rollen.addView(spalte)
		setContentView(rollen)

		ueberschrift("ANT+-Labor (Diagnose)")
		hinweis = text("Solange das Labor läuft, ist die normale Varia-Verbindung gesperrt. Zum Beenden „Stopp“ oder zurück.", 13f)
		standText = text("", 13f, schrift = Typeface.MONOSPACE)
		zeile(knopf("Start") { starten() }, knopf("Stopp") { AntLabor.anhalten() })

		ueberschrift("Weg wie Laser Fields")
		text("Erst „Start“ mit Modus „Nur ANT+-Licht“, dann hier anmelden. Das Varia muss im Karoo entfernt sein.", 13f)
		zeile(knopf("Anmeldung wie Laser Fields") { AntLabor.laserStarten() })
		zeile(knopf("Licht aus") { AntLabor.laserLicht(false) }, knopf("Licht an") { AntLabor.laserLicht(true) })

		ueberschrift("Verbindung")
		wahl({ "Modus: ${modus.text}" }) { modus = Labormodus.values()[(modus.ordinal + 1) % Labormodus.values().size] }
		feld("nummer", "Gerätenummer", gesichert.nummer.toString())
		feld("sendeart", "Transmission Type (hex)", "0x%02X".format(gesichert.sendeart))
		feld("lichttyp", "Licht-Gerätetyp", gesichert.lichtTyp.toString())
		feld("radartyp", "Radar-Gerätetyp", gesichert.radarTyp.toString())
		feld("controller", "Controller-ID (hex)", "0x%02X".format(gesichert.controller))
		feld("frequenz", "Frequenz", gesichert.frequenz.toString())
		feld("periode", "Kanalperiode", gesichert.periode.toString())
		wahl({ "Kanaltyp: ${kanaltyp.text}" }) { kanaltyp = Laborkanaltyp.values()[(kanaltyp.ordinal + 1) % Laborkanaltyp.values().size] }
		wahl({ "Reihenfolge: ${reihenfolge.text}" }) { reihenfolge = Laborreihenfolge.values()[(reihenfolge.ordinal + 1) % Laborreihenfolge.values().size] }
		feld("verzoegerung", "Verzögerung zwischen Kanälen (ms)", gesichert.verzoegerungMs.toString())
		wahl({ "Automatische Anmeldung: ${if (auto) "an" else "aus"}" }) { auto = !auto }

		ueberschrift("Senden")
		feld("daten", "8 Bytes (hex)", "34 00 20 01 4B 10 01 FF", zahl = false)
		wahl({ "Kanal: $sendekanal" }) { sendekanal = if (sendekanal == "Licht") "Radar" else "Licht" }
		wahl({ "Art: ${if (bestaetigt) "Acknowledged" else "Broadcast"}" }) { bestaetigt = !bestaetigt }
		feld("wiederholungen", "Wiederholungen", gesichert.wiederholungen.toString())
		feld("abstand", "Abstand zwischen Wiederholungen (ms)", gesichert.abstandMs.toString())
		zeile(knopf("Senden") { senden() })
		text("Vorlagen ins Feld:", 13f)
		zeile(
			knopf("33 Anmelden") { einsetzen(Laborvorlagen.anmelden(einstellung() ?: return@knopf, AntLabor.aktuellerLichtTyp)) },
			knopf("32 Abmelden") { einsetzen(Laborvorlagen.abmelden(einstellung() ?: return@knopf, AntLabor.aktuellerLichtIndex)) },
		)
		zeile(
			knopf("34 Aus") { vorlageSchalten(false) },
			knopf("34 An") { vorlageSchalten(true) },
		)
		zeile(
			knopf("70 → Seite 2") { einsetzen(Laborvorlagen.anfrage(AntLabor.aktuellerLichtIndex, 2)) },
			knopf("70 → Seite 7") { einsetzen(Laborvorlagen.anfrage(AntLabor.aktuellerLichtIndex, 7)) },
		)

		ueberschrift("Befehlsfolge")
		text("Eine Zeile je Schritt: 8 Bytes oder „warte 500“. Vorsilben A:/B: für Acknowledged/Broadcast, L:/R: für Licht-/Radarkanal.", 13f)
		feld("folge", "Folge", "A:L: 21 01 FF 4B 40 B5 0C 85\nwarte 1000\nA:L: 46 00 FF FF FF 02 07 01", zahl = false, zeilen = 5)
		zeile(knopf("Folge ausführen") { folgeStarten() })

		ueberschrift("Protokoll")
		zeile(knopf("Exportieren") { exportieren() }, knopf("Leeren") { AntLabor.leeren() })
		protokollText = text("", 11f, schrift = Typeface.MONOSPACE)
	}

	override fun onResume() {
		super.onResume()
		haupt.post(takt)
	}

	override fun onPause() {
		super.onPause()
		haupt.removeCallbacks(takt)
		einstellung()?.let(::sichern)
	}

	override fun onDestroy() {
		super.onDestroy()
		// Beim Verlassen immer die normale Verbindung zurückgeben
		if (isFinishing) AntLabor.anhalten()
	}

	private fun starten() {
		val e = einstellung() ?: return
		sichern(e)
		AntLabor.starten(this, e)
	}

	private fun senden() {
		val e = einstellung() ?: return
		val daten = Laborhex.lesen(felder.getValue("daten").text.toString()) ?: return melden("Bitte genau 8 Bytes in Hex eingeben")
		AntLabor.senden(sendekanal, daten, bestaetigt, e.wiederholungen, e.abstandMs)
	}

	private fun folgeStarten() {
		einstellung() ?: return
		val (schritte, fehler) = Laborhex.folge(felder.getValue("folge").text.toString())
		if (fehler != null) return melden(fehler)
		AntLabor.folge(schritte)
	}

	private fun vorlageSchalten(an: Boolean) {
		val e = einstellung() ?: return
		einsetzen(Laborvorlagen.schalten(e, AntLabor.aktuellerLichtIndex, AntLabor.aktuellerLichtTyp, AntLabor.naechsteFolgenummer(), an, AntLabor.aktuellerModus))
	}

	private fun einsetzen(d: ByteArray) {
		felder.getValue("daten").setText(Laborhex.text(d))
	}

	private fun exportieren() {
		val datei = AntLabor.exportieren(this)
		melden(if (datei != null) "Gespeichert: ${datei.absolutePath}" else "Export fehlgeschlagen")
	}

	private fun melden(text: String) {
		hinweis.text = text
	}

	// Liest alle Felder; bei Fehler Hinweis zeigen und null liefern
	private fun einstellung(): Laboreinstellung? {
		fun z(name: String): Int? = Laborhex.zahl(felder.getValue(name).text.toString())
		val e = Laboreinstellung(
			modus = modus,
			nummer = z("nummer") ?: return null.also { melden("Gerätenummer prüfen") },
			sendeart = z("sendeart") ?: return null.also { melden("Transmission Type prüfen") },
			lichtTyp = z("lichttyp") ?: return null.also { melden("Licht-Gerätetyp prüfen") },
			radarTyp = z("radartyp") ?: return null.also { melden("Radar-Gerätetyp prüfen") },
			controller = z("controller") ?: return null.also { melden("Controller-ID prüfen") },
			kanaltyp = kanaltyp,
			frequenz = z("frequenz") ?: return null.also { melden("Frequenz prüfen") },
			periode = z("periode") ?: return null.also { melden("Kanalperiode prüfen") },
			reihenfolge = reihenfolge,
			verzoegerungMs = z("verzoegerung") ?: return null.also { melden("Verzögerung prüfen") },
			autoAnmeldung = auto,
			bestaetigt = bestaetigt,
			wiederholungen = z("wiederholungen") ?: return null.also { melden("Wiederholungen prüfen") },
			abstandMs = z("abstand") ?: return null.also { melden("Abstand prüfen") },
		)
		e.fehler()?.let {
			melden(it)
			return null
		}
		return e
	}

	private fun sichern(e: Laboreinstellung) {
		getSharedPreferences(SPEICHER, Context.MODE_PRIVATE).edit()
			.putString("modus", e.modus.name).putInt("nummer", e.nummer).putInt("sendeart", e.sendeart)
			.putInt("lichttyp", e.lichtTyp).putInt("radartyp", e.radarTyp).putInt("controller", e.controller)
			.putString("kanaltyp", e.kanaltyp.name).putInt("frequenz", e.frequenz).putInt("periode", e.periode)
			.putString("reihenfolge", e.reihenfolge.name).putInt("verzoegerung", e.verzoegerungMs)
			.putBoolean("auto", e.autoAnmeldung).putBoolean("bestaetigt", e.bestaetigt)
			.putInt("wiederholungen", e.wiederholungen).putInt("abstand", e.abstandMs).apply()
	}

	private fun laden(): Laboreinstellung {
		val s = getSharedPreferences(SPEICHER, Context.MODE_PRIVATE)
		val d = Laboreinstellung()
		return try {
			Laboreinstellung(
				modus = Labormodus.valueOf(s.getString("modus", d.modus.name)!!),
				nummer = s.getInt("nummer", d.nummer),
				sendeart = s.getInt("sendeart", d.sendeart),
				lichtTyp = s.getInt("lichttyp", d.lichtTyp),
				radarTyp = s.getInt("radartyp", d.radarTyp),
				controller = s.getInt("controller", d.controller),
				kanaltyp = Laborkanaltyp.valueOf(s.getString("kanaltyp", d.kanaltyp.name)!!),
				frequenz = s.getInt("frequenz", d.frequenz),
				periode = s.getInt("periode", d.periode),
				reihenfolge = Laborreihenfolge.valueOf(s.getString("reihenfolge", d.reihenfolge.name)!!),
				verzoegerungMs = s.getInt("verzoegerung", d.verzoegerungMs),
				autoAnmeldung = s.getBoolean("auto", d.autoAnmeldung),
				bestaetigt = s.getBoolean("bestaetigt", d.bestaetigt),
				wiederholungen = s.getInt("wiederholungen", d.wiederholungen),
				abstandMs = s.getInt("abstand", d.abstandMs),
			)
		} catch (e: Exception) {
			d
		}
	}

	// Bausteine der Oberfläche
	private fun dp(wert: Int) = (wert * resources.displayMetrics.density).toInt()

	private fun ueberschrift(t: String) = text(t, 17f, fett = true, oben = 14)

	private fun text(t: String, groesse: Float, fett: Boolean = false, oben: Int = 4, schrift: Typeface = Typeface.DEFAULT): TextView {
		val v = TextView(this).apply {
			text = t
			textSize = groesse
			setTextColor(getColor(R.color.menu_schrift))
			typeface = Typeface.create(schrift, if (fett) Typeface.BOLD else Typeface.NORMAL)
			setPadding(0, dp(oben), 0, dp(2))
		}
		spalte.addView(v)
		return v
	}

	private fun knopf(t: String, aktion: () -> Unit) = TextView(this).apply {
		text = t
		textSize = 15f
		gravity = Gravity.CENTER
		setTextColor(getColor(R.color.menu_schrift))
		setBackgroundResource(R.drawable.menu_zeile)
		minHeight = dp(46)
		setPadding(dp(8), dp(6), dp(8), dp(6))
		setOnClickListener { aktion() }
	}

	private fun zeile(vararg knoepfe: View) {
		val z = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
		knoepfe.forEachIndexed { i, k ->
			z.addView(k, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(if (i > 0) dp(6) else 0, dp(4), 0, dp(4)) })
		}
		spalte.addView(z)
	}

	// Taste, die bei jedem Tipp den nächsten Wert zeigt
	private fun wahl(beschriftung: () -> String, weiter: () -> Unit) {
		lateinit var k: TextView
		k = knopf(beschriftung()) {
			weiter()
			k.text = beschriftung()
		}
		k.gravity = Gravity.CENTER_VERTICAL or Gravity.START
		zeile(k)
	}

	private fun feld(name: String, beschriftung: String, wert: String, zahl: Boolean = true, zeilen: Int = 1) {
		text(beschriftung, 13f, oben = 6)
		val f = EditText(this).apply {
			setText(wert)
			textSize = 15f
			setTextColor(getColor(R.color.menu_schrift))
			setBackgroundResource(R.drawable.menu_zeile)
			setPadding(dp(10), dp(8), dp(10), dp(8))
			typeface = Typeface.MONOSPACE
			inputType = if (zeilen > 1) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
			else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
			if (zeilen > 1) minLines = zeilen else setSingleLine()
			if (zahl) gravity = Gravity.START
		}
		felder[name] = f
		spalte.addView(f)
	}

	companion object {
		private const val SPEICHER = "ant_labor"
	}
}
