/*
 * Datei: SchnellAnsicht.kt
 * Version: 1.8.0
 * Geändert: 19.12.2026 18:20
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

// Füllt die Tasten des Schnellzugriffs auf der Komplettseite
object SchnellAnsicht {
	private class Taste(val aktion: SchnellAktion, val flaeche: Int, val symbol: Int, val text: Int, val zusatz: Int, val name: String, val hinweis: String = "", val farbe: Farbe? = null)

	fun fuellen(views: RemoteViews, stand: SchnellStand?, nacht: Boolean, faktor: Float, klicks: Map<SchnellAktion, PendingIntent>?) {
		views.setViewVisibility(R.id.seite_inhalt, if (stand == null) View.VISIBLE else View.GONE)
		views.setViewVisibility(R.id.schnell, if (stand != null && !stand.nachrichten) View.VISIBLE else View.GONE)
		views.setViewVisibility(R.id.nachricht, if (stand?.nachrichten == true) View.VISIBLE else View.GONE)
		klicks?.get(SchnellAktion.OEFFNEN)?.let { views.setOnClickPendingIntent(R.id.windkopf, it) }
		if (stand == null) return

		if (stand.nachrichten) {
			nachrichten(views, stand, nacht, faktor, klicks)
			return
		}
		val normal = SeitenFarben.normal(nacht)
		views.setInt(R.id.schnell_zu, "setBackgroundColor", normal.hintergrund)
		views.setInt(R.id.schnell_zu_symbol, "setColorFilter", normal.schrift)
		views.setInt(R.id.schnell_titel, "setBackgroundColor", normal.hintergrund)
		views.setTextColor(R.id.schnell_titel, normal.schrift)
		views.setTextViewTextSize(R.id.schnell_titel, TypedValue.COMPLEX_UNIT_PX, 32f * faktor)
		klicks?.get(SchnellAktion.SCHLIESSEN)?.let { views.setOnClickPendingIntent(R.id.schnell_zu, it) }
		views.setImageViewResource(R.id.schnell_wlan_symbol, if (stand.wlan == Wlanlage.AUS) R.drawable.ic_wifi_off else R.drawable.ic_wifi)
		musik(views, stand, nacht, faktor, klicks)

		views.setImageViewResource(R.id.schnell_licht_symbol, if (stand.licht.an) R.drawable.ic_bulb else R.drawable.ic_bulb_off)

		for (taste in tasten(stand, nacht)) {
			val farbe = taste.farbe ?: normal
			views.setInt(taste.flaeche, "setBackgroundColor", farbe.hintergrund)
			views.setInt(taste.symbol, "setColorFilter", farbe.schrift)
			text(views, taste.text, taste.name, 25f * faktor, farbe)
			text(views, taste.zusatz, taste.hinweis, 17f * faktor, farbe)
			views.setViewVisibility(taste.zusatz, if (taste.hinweis.isEmpty()) View.GONE else View.VISIBLE)
			klicks?.get(taste.aktion)?.let { views.setOnClickPendingIntent(taste.flaeche, it) }
		}
	}

	private fun nachrichten(views: RemoteViews, stand: SchnellStand, nacht: Boolean, faktor: Float, klicks: Map<SchnellAktion, PendingIntent>?) {
		val normal = SeitenFarben.normal(nacht)
		views.setInt(R.id.nachricht_zu, "setBackgroundColor", normal.hintergrund)
		views.setInt(R.id.nachricht_zu_symbol, "setColorFilter", normal.schrift)
		klicks?.get(SchnellAktion.SCHLIESSEN)?.let { views.setOnClickPendingIntent(R.id.nachricht_zu, it) }
		// Hat sich jemand gemeldet, führt die Titelzeile zu ihm
		val titel = if (stand.ziel == null) normal else SeitenFarben.BLAU
		views.setInt(R.id.nachricht_titel, "setBackgroundColor", titel.hintergrund)
		text(views, R.id.nachricht_titel, stand.ziel?.let { "Zu $it" } ?: "Nachricht", 32f * faktor, titel)
		klicks?.get(if (stand.ziel == null) SchnellAktion.NACHRICHT else SchnellAktion.ZIEL)?.let { views.setOnClickPendingIntent(R.id.nachricht_titel, it) }
		for (taste in NACHRICHTEN) {
			val sturz = taste.aktion == SchnellAktion.STURZ
			val farbe = when {
				sturz && stand.bestaetigen -> SeitenFarben.ORANGE
				else -> taste.farbe ?: normal
			}
			views.setInt(taste.flaeche, "setBackgroundColor", farbe.hintergrund)
			views.setInt(taste.symbol, "setColorFilter", farbe.schrift)
			text(views, taste.text, if (sturz && stand.bestaetigen) "Noch mal\ntippen" else taste.name, 25f * faktor, farbe)
			klicks?.get(taste.aktion)?.let { views.setOnClickPendingIntent(taste.flaeche, it) }
		}
	}

	private val NACHRICHTEN = listOf(
		Taste(SchnellAktion.VERLOREN, R.id.nachricht_verloren, R.id.nachricht_verloren_symbol, R.id.nachricht_verloren_text, 0, "Hab dich\nverloren"),
		Taste(SchnellAktion.STURZ, R.id.nachricht_sturz, R.id.nachricht_sturz_symbol, R.id.nachricht_sturz_text, 0, "Bin gestürzt", farbe = SeitenFarben.ROT),
		Taste(SchnellAktion.LANGSAMER, R.id.nachricht_langsamer, R.id.nachricht_langsamer_symbol, R.id.nachricht_langsamer_text, 0, "Mach mal\nlangsamer"),
		Taste(SchnellAktion.HUNGER, R.id.nachricht_hunger, R.id.nachricht_hunger_symbol, R.id.nachricht_hunger_text, 0, "Ich hab\nHunger"),
		Taste(SchnellAktion.KLO, R.id.nachricht_klo, R.id.nachricht_klo_symbol, R.id.nachricht_klo_text, 0, "Ich muss\naufs Klo"),
		Taste(SchnellAktion.GUT, R.id.nachricht_gut, R.id.nachricht_gut_symbol, R.id.nachricht_gut_text, 0, "Alles gut", farbe = SeitenFarben.GRUEN),
	)

	// Schmale Zeile für Spotify, grün solange es etwas zu steuern gibt
	private fun musik(views: RemoteViews, stand: SchnellStand, nacht: Boolean, faktor: Float, klicks: Map<SchnellAktion, PendingIntent>?) {
		val grau = SeitenFarben.normal(nacht).copy(schrift = SeitenFarben.grau(nacht))
		val name = when (stand.musikHinweis) {
			Hinweis.ANMELDEN -> "Anmelden"
			Hinweis.EMPFANG -> "Kein Empfang"
			Hinweis.GERAET -> "Spotify schläft"
			Hinweis.LADEN -> "Lädt …"
			else -> if (stand.musikLaeuft) "Pause" else "Abspielen"
		}
		val startbar = stand.musikHinweis == null || stand.musikHinweis == Hinweis.NICHTS
		views.setImageViewResource(R.id.schnell_musik_symbol, if (stand.musikLaeuft) R.drawable.ic_player_pause else R.drawable.ic_player_play)
		zeile(views, R.id.schnell_musik, R.id.schnell_musik_symbol, R.id.schnell_musik_text, name, faktor, if (startbar) SeitenFarben.GRUEN else grau, klicks?.get(SchnellAktion.MUSIK))
		zeile(views, R.id.schnell_titelweiter, R.id.schnell_titelweiter_symbol, R.id.schnell_titelweiter_text, "Weiter", faktor, if (stand.musikHinweis == null) SeitenFarben.GRUEN else grau, klicks?.get(SchnellAktion.TITEL))
	}

	private fun zeile(views: RemoteViews, flaeche: Int, symbol: Int, text: Int, name: String, faktor: Float, farbe: Farbe, klick: PendingIntent?) {
		views.setInt(flaeche, "setBackgroundColor", farbe.hintergrund)
		views.setInt(symbol, "setColorFilter", farbe.schrift)
		text(views, text, name, 24f * faktor, farbe)
		klick?.let { views.setOnClickPendingIntent(flaeche, it) }
	}

	private fun licht(licht: Lichtstand): String = when (licht.lage) {
		Lichtlage.FEHLT -> "nicht gekoppelt"
		Lichtlage.SUCHT -> "verbindet …"
		Lichtlage.GETRENNT -> "getrennt"
		Lichtlage.DEFEKT -> "geht nicht"
		Lichtlage.DA -> when (licht.stufe) {
			Lichtstufe.AUTO -> if (licht.an) "Auto · ${licht.grund ?: "an"}" else "Auto · aus"
			Lichtstufe.AN -> if (licht.an) "immer an" else "schaltet …"
			Lichtstufe.AUS -> if (licht.an) "schaltet …" else "immer aus"
		}
	}

	private fun tasten(stand: SchnellStand, nacht: Boolean): List<Taste> {
		val lichtfarbe = when {
			stand.licht.an -> SeitenFarben.GELB
			stand.licht.lage == Lichtlage.DA -> null
			else -> SeitenFarben.normal(nacht).copy(schrift = SeitenFarben.grau(nacht))
		}
		return listOf(
			Taste(SchnellAktion.CENTER, R.id.schnell_center, R.id.schnell_center_symbol, R.id.schnell_center_text, R.id.schnell_center_zusatz, "Control Center"),
			Taste(SchnellAktion.WLAN, R.id.schnell_wlan, R.id.schnell_wlan_symbol, R.id.schnell_wlan_text, R.id.schnell_wlan_zusatz, "WLAN", stand.wlan.text, if (stand.wlan == Wlanlage.AN) SeitenFarben.BLAU else null),
			Taste(SchnellAktion.KARTE, R.id.schnell_karte, R.id.schnell_karte_symbol, R.id.schnell_karte_text, R.id.schnell_karte_zusatz, "Karte"),
			Taste(SchnellAktion.HAUSE, R.id.schnell_hause, R.id.schnell_hause_symbol, R.id.schnell_hause_text, R.id.schnell_hause_zusatz, "Nach Hause", if (stand.zuhause) "" else "nicht gesetzt"),
			Taste(SchnellAktion.BILDSCHIRM, R.id.schnell_bildschirm, R.id.schnell_bildschirm_symbol, R.id.schnell_bildschirm_text, R.id.schnell_bildschirm_zusatz, "Bildschirm aus"),
			Taste(SchnellAktion.NACHRICHT, R.id.schnell_nachricht, R.id.schnell_nachricht_symbol, R.id.schnell_nachricht_text, R.id.schnell_nachricht_zusatz, "Nachricht", if (stand.gruppe) "" else "nicht eingerichtet", SeitenFarben.BLAU),
			Taste(SchnellAktion.LICHT, R.id.schnell_licht, R.id.schnell_licht_symbol, R.id.schnell_licht_text, R.id.schnell_licht_zusatz, "Rücklicht", licht(stand.licht), lichtfarbe),
			Taste(SchnellAktion.SPERRE, R.id.schnell_sperre, R.id.schnell_sperre_symbol, R.id.schnell_sperre_text, R.id.schnell_sperre_zusatz, "Regensperre", if (stand.sperrbar) "" else "nicht erlaubt"),
		)
	}

	private fun text(views: RemoteViews, id: Int, text: String, groesse: Float, farbe: Farbe) {
		views.setTextViewText(id, text)
		views.setTextColor(id, farbe.schrift)
		views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}
}
