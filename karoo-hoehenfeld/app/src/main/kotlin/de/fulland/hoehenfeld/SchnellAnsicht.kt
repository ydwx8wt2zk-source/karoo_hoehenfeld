/*
 * Datei: SchnellAnsicht.kt
 * Version: 1.9.0
 * Geändert: 20.12.2026 08:44
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

// Schnellzugriff und Nachrichten, liegen für kurze Zeit über der Hauptseite
object SchnellAnsicht {
	fun bauen(context: Context, stand: SchnellStand, nacht: Boolean, faktor: Float, klicks: Map<SchnellAktion, PendingIntent>?): RemoteViews {
		val tasten = Tasten(context, nacht, faktor)
		return RemoteViews(context.packageName, R.layout.field_zugriff).apply {
			setInt(R.id.zugriff, "setBackgroundColor", Farbstil.dunkel(nacht))
			setInt(R.id.zugriff_zu_flaeche, "setColorFilter", Farbstil.taste(nacht))
			setInt(R.id.zugriff_zu_symbol, "setColorFilter", Color.WHITE)
			klicks?.get(SchnellAktion.SCHLIESSEN)?.let { setOnClickPendingIntent(R.id.zugriff_zu, it) }
			removeAllViews(R.id.zugriff_reihen)
			setViewVisibility(R.id.zugriff_musik, if (stand.nachrichten) View.GONE else View.VISIBLE)
			if (stand.nachrichten) {
				// Hat sich jemand gemeldet, führt die Titelzeile zu ihm
				text(R.id.zugriff_titel, stand.ziel?.let { "Zu $it" } ?: "Nachricht", 33f * faktor)
				setInt(R.id.zugriff_titel, "setBackgroundColor", if (stand.ziel == null) Color.TRANSPARENT else Farbstil.BLAU)
				klicks?.get(if (stand.ziel == null) SchnellAktion.NACHRICHT else SchnellAktion.ZIEL)?.let { setOnClickPendingIntent(R.id.zugriff_titel, it) }
				for (reihe in nachrichten(stand, klicks).chunked(2)) addView(R.id.zugriff_reihen, tasten.reihe(reihe, Tastenart.GROSS, 30f))
			} else {
				text(R.id.zugriff_titel, "Schnellzugriff", 33f * faktor)
				setInt(R.id.zugriff_titel, "setBackgroundColor", Color.TRANSPARENT)
				val alle = zugriff(stand, klicks)
				for (reihe in listOf(alle.take(3), alle.drop(3).take(3), alle.drop(6))) addView(R.id.zugriff_reihen, tasten.reihe(reihe, Tastenart.NORMAL, 25f))
				musik(context, this, stand, nacht, faktor, klicks)
			}
		}
	}

	private fun RemoteViews.text(id: Int, text: String, groesse: Float, farbe: Int = Color.WHITE) {
		setTextViewText(id, text)
		setTextColor(id, farbe)
		setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}

	private fun zugriff(stand: SchnellStand, klicks: Map<SchnellAktion, PendingIntent>?): List<Taste> {
		val wlan = stand.wlan == Wlanlage.AN
		return listOf(
			Taste(R.drawable.ic_adjustments_horizontal, "Control", klick = klicks?.get(SchnellAktion.CENTER)),
			Taste(if (stand.wlan == Wlanlage.AUS) R.drawable.ic_wifi_off else R.drawable.ic_wifi, "WLAN", stand.wlan.text, Farbstil.BLAU.takeIf { wlan }, klick = klicks?.get(SchnellAktion.WLAN)),
			Taste(R.drawable.ic_map, "Karte", klick = klicks?.get(SchnellAktion.KARTE)),
			Taste(R.drawable.ic_home, "Zuhause", if (stand.zuhause) "" else "nicht gesetzt", klick = klicks?.get(SchnellAktion.HAUSE)),
			Taste(R.drawable.ic_device_mobile_off, "Display aus", klick = klicks?.get(SchnellAktion.BILDSCHIRM)),
			Taste(R.drawable.ic_lock, "Sperre", if (stand.sperrbar) "" else "nicht erlaubt", klick = klicks?.get(SchnellAktion.SPERRE)),
			Taste(R.drawable.ic_message_circle, "Nachricht", if (stand.gruppe) "" else "nicht eingerichtet", Farbstil.BLAU, klick = klicks?.get(SchnellAktion.NACHRICHT)),
			Taste(if (stand.licht.an) R.drawable.ic_bulb else R.drawable.ic_bulb_off, "Rücklicht", licht(stand.licht), Farbstil.ORANGE.takeIf { stand.licht.an }, stand.licht.lage != Lichtlage.DA, klicks?.get(SchnellAktion.LICHT)),
		)
	}

	// Der Notfall und die Entwarnung liegen unten nebeneinander
	private fun nachrichten(stand: SchnellStand, klicks: Map<SchnellAktion, PendingIntent>?): List<Taste> = listOf(
		Taste(R.drawable.ic_map_pin_question, "Hab dich\nverloren", klick = klicks?.get(SchnellAktion.VERLOREN)),
		Taste(R.drawable.ic_toilet_paper, "Ich muss\naufs Klo", klick = klicks?.get(SchnellAktion.KLO)),
		Taste(R.drawable.ic_arrow_big_down_lines, "Mach mal\nlangsamer", klick = klicks?.get(SchnellAktion.LANGSAMER)),
		Taste(R.drawable.ic_apple, "Ich hab\nHunger", klick = klicks?.get(SchnellAktion.HUNGER)),
		Taste(R.drawable.ic_alert_triangle, if (stand.bestaetigen) "Noch mal\ntippen" else "Bin gestürzt", farbe = if (stand.bestaetigen) Farbstil.ORANGE else Farbstil.ROT, klick = klicks?.get(SchnellAktion.STURZ)),
		Taste(R.drawable.ic_thumb_up, "Alles gut", farbe = Farbstil.GRUEN, klick = klicks?.get(SchnellAktion.GUT)),
	)

	private fun musik(context: Context, views: RemoteViews, stand: SchnellStand, nacht: Boolean, faktor: Float, klicks: Map<SchnellAktion, PendingIntent>?) = with(views) {
		val ruhig = Color.rgb(0x14, 0x66, 0x3A)
		setInt(R.id.zugriff_musik, "setBackgroundColor", Farbstil.musikGrund(nacht))
		setInt(R.id.zugriff_musik_linie, "setColorFilter", Farbstil.GRUEN)
		setInt(R.id.zugriff_musik_symbol, "setColorFilter", Farbstil.MUSIK_HELL)
		text(R.id.zugriff_musik_name, "Spotify", 29f * faktor)
		text(R.id.zugriff_musik_titel, stand.musikTitel.orEmpty(), 22f * faktor, Color.rgb(0xD1, 0xFA, 0xE5))
		val name = when (stand.musikHinweis) {
			Hinweis.ANMELDEN -> "Anmelden"
			Hinweis.EMPFANG -> "Kein Netz"
			Hinweis.GERAET -> "Schläft"
			Hinweis.LADEN -> "Lädt …"
			else -> if (stand.musikLaeuft) "Pause" else "Abspielen"
		}
		val startbar = stand.musikHinweis == null || stand.musikHinweis == Hinweis.NICHTS
		val tasten = Tasten(context, nacht, faktor, ruhig)
		removeAllViews(R.id.zugriff_musik_tasten)
		addView(R.id.zugriff_musik_tasten, tasten.bauen(Taste(if (stand.musikLaeuft) R.drawable.ic_player_pause else R.drawable.ic_player_play, name, farbe = Farbstil.GRUEN.takeIf { startbar }, klick = klicks?.get(SchnellAktion.MUSIK)), Tastenart.QUER, 28f))
		addView(R.id.zugriff_musik_tasten, tasten.bauen(Taste(R.drawable.ic_player_skip_forward, "Weiter", farbe = Farbstil.GRUEN.takeIf { stand.musikHinweis == null }, klick = klicks?.get(SchnellAktion.TITEL)), Tastenart.QUER, 28f))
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
}
