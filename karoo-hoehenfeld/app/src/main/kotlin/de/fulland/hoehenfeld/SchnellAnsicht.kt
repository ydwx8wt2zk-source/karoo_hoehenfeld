/*
 * Datei: SchnellAnsicht.kt
 * Version: 1.2.0
 * Geändert: 19.12.2026 13:48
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
		views.setImageViewResource(R.id.schnell_pause_symbol, if (stand.pausiert) R.drawable.ic_player_play else R.drawable.ic_player_pause)

		for (taste in tasten(stand)) {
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

	private fun tasten(stand: SchnellStand): List<Taste> {
		return listOf(
			Taste(SchnellAktion.RUNDE, R.id.schnell_runde, R.id.schnell_runde_symbol, R.id.schnell_runde_text, R.id.schnell_runde_zusatz, "Runde"),
			Taste(SchnellAktion.PAUSE, R.id.schnell_pause, R.id.schnell_pause_symbol, R.id.schnell_pause_text, R.id.schnell_pause_zusatz, if (stand.pausiert) "Weiter" else "Pause", farbe = if (stand.pausiert) SeitenFarben.GRUEN else SeitenFarben.ORANGE),
			Taste(SchnellAktion.KARTE, R.id.schnell_karte, R.id.schnell_karte_symbol, R.id.schnell_karte_text, R.id.schnell_karte_zusatz, "Karte"),
			Taste(SchnellAktion.HAUSE, R.id.schnell_hause, R.id.schnell_hause_symbol, R.id.schnell_hause_text, R.id.schnell_hause_zusatz, "Nach Hause", if (stand.zuhause) "" else "nicht gesetzt"),
			Taste(SchnellAktion.BILDSCHIRM, R.id.schnell_bildschirm, R.id.schnell_bildschirm_symbol, R.id.schnell_bildschirm_text, R.id.schnell_bildschirm_zusatz, "Bildschirm aus"),
			Taste(SchnellAktion.NACHRICHT, R.id.schnell_nachricht, R.id.schnell_nachricht_symbol, R.id.schnell_nachricht_text, R.id.schnell_nachricht_zusatz, "Nachricht an die Gruppe", if (stand.gruppe) "" else "nicht eingerichtet", SeitenFarben.BLAU),
			Taste(SchnellAktion.CENTER, R.id.schnell_center, R.id.schnell_center_symbol, R.id.schnell_center_text, R.id.schnell_center_zusatz, "Control Center"),
		)
	}

	private fun text(views: RemoteViews, id: Int, text: String, groesse: Float, farbe: Farbe) {
		views.setTextViewText(id, text)
		views.setTextColor(id, farbe.schrift)
		views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}
}
