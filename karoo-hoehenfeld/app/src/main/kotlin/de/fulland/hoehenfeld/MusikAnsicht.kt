/*
 * Datei: MusikAnsicht.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 10:07
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

class MusikKlicks(val aktion: (MusikAktion) -> PendingIntent, val app: PendingIntent, val pause: PendingIntent)

// Musikseite mit Player, Playlists oder einem Hinweis
object MusikAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 734f

	private class Eintrag(val flaeche: Int, val titel: Int, val text: Int, val symbol: Int)

	private val EINTRAEGE = listOf(
		Eintrag(R.id.eintrag_1, R.id.eintrag_1_titel, R.id.eintrag_1_text, R.id.eintrag_1_symbol),
		Eintrag(R.id.eintrag_2, R.id.eintrag_2_titel, R.id.eintrag_2_text, R.id.eintrag_2_symbol),
		Eintrag(R.id.eintrag_3, R.id.eintrag_3_titel, R.id.eintrag_3_text, R.id.eintrag_3_symbol),
		Eintrag(R.id.eintrag_4, R.id.eintrag_4_titel, R.id.eintrag_4_text, R.id.eintrag_4_symbol),
		Eintrag(R.id.eintrag_5, R.id.eintrag_5_titel, R.id.eintrag_5_text, R.id.eintrag_5_symbol),
	)

	fun bauen(context: Context, breite: Int, hoehe: Int, stand: MusikStand, jetzt: Long, werte: SeitenWerte, nacht: Boolean, klicks: MusikKlicks? = null): RemoteViews {
		val views = RemoteViews(context.packageName, R.layout.field_musik)
		// In niedrigen Feldern bleiben nur Titel und die drei großen Tasten
		val niedrig = hoehe < breite
		val faktor = min(breite / BASIS_BREITE, hoehe / (if (niedrig) 430f else BASIS_HOEHE))
		val liste = stand.angemeldet && stand.listeOffen
		val hinweis = if (liste) null else stand.hinweis
		val player = !liste && hinweis == null

		views.setInt(R.id.musik, "setBackgroundColor", SeitenFarben.linie(nacht))
		zeigen(views, R.id.musik_player, player)
		zeigen(views, R.id.musik_hinweis, hinweis != null)
		zeigen(views, R.id.musik_liste, liste)
		zeigen(views, R.id.musik_werte, !liste && !niedrig)
		zeigen(views, R.id.musik_schalter, !niedrig)

		stand.wiedergabe?.let { player(views, stand, it, jetzt, nacht, faktor) }
		hinweis?.let { hinweis(views, it, nacht, faktor) }
		liste(views, stand, nacht, faktor)
		werte(views, werte, nacht, faktor)
		if (klicks != null) klicks(views, klicks, hinweis)
		return views
	}

	private fun player(views: RemoteViews, stand: MusikStand, w: Wiedergabe, jetzt: Long, nacht: Boolean, faktor: Float) {
		val normal = SeitenFarben.normal(nacht)
		views.setInt(R.id.musik_info, "setBackgroundColor", normal.hintergrund)
		views.setInt(R.id.musik_note_flaeche, "setBackgroundColor", SeitenFarben.bereich(nacht))
		views.setInt(R.id.musik_note, "setColorFilter", normal.schrift)
		text(views, R.id.musik_titel, w.titel, 36f * faktor, normal.schrift)
		text(views, R.id.musik_interpret, w.interpret, 26f * faktor, normal.schrift)
		text(views, R.id.musik_quelle, listOfNotNull(stand.quellenName, w.geraet.takeIf { it.isNotEmpty() }).joinToString(" · "), 18f * faktor, normal.schrift)

		val position = w.positionUm(jetzt)
		text(views, R.id.musik_position, zeit(position), 20f * faktor, normal.schrift)
		text(views, R.id.musik_dauer, zeit(w.dauer), 20f * faktor, normal.schrift)
		views.setProgressBar(R.id.musik_balken, 1000, if (w.dauer > 0) (position * 1000 / w.dauer).toInt() else 0, false)

		knopf(views, R.id.musik_zurueck, R.id.musik_zurueck_symbol, normal)
		knopf(views, R.id.musik_start, R.id.musik_start_symbol, if (w.laeuft) SeitenFarben.GRUEN else SeitenFarben.ORANGE)
		views.setImageViewResource(R.id.musik_start_symbol, if (w.laeuft) R.drawable.ic_player_pause else R.drawable.ic_player_play)
		knopf(views, R.id.musik_weiter, R.id.musik_weiter_symbol, normal)

		val zufall = if (w.zufall) SeitenFarben.BLAU else normal
		knopf(views, R.id.musik_zufall, R.id.musik_zufall_symbol, zufall)
		text(views, R.id.musik_zufall_text, "Zufall", 18f * faktor, zufall.schrift)
		val wiederholen = if (w.wiederholung == Wiederholung.AUS) normal else SeitenFarben.BLAU
		knopf(views, R.id.musik_wiederholen, R.id.musik_wiederholen_symbol, wiederholen)
		views.setImageViewResource(R.id.musik_wiederholen_symbol, if (w.wiederholung == Wiederholung.TITEL) R.drawable.ic_repeat_once else R.drawable.ic_repeat)
		text(views, R.id.musik_wiederholen_text, if (w.wiederholung == Wiederholung.TITEL) "Ein Titel" else "Wiederholen", 18f * faktor, wiederholen.schrift)
		knopf(views, R.id.musik_playlists, R.id.musik_playlists_symbol, normal)
		text(views, R.id.musik_playlists_text, "Playlists", 18f * faktor, normal.schrift)
	}

	private fun hinweis(views: RemoteViews, hinweis: Hinweis, nacht: Boolean, faktor: Float) {
		val farbe = when (hinweis) {
			Hinweis.NICHTS, Hinweis.NICHTS_OHNE -> SeitenFarben.GRUEN
			Hinweis.EMPFANG, Hinweis.GERAET -> SeitenFarben.ORANGE
			else -> SeitenFarben.normal(nacht)
		}
		knopf(views, R.id.musik_hinweis, R.id.hinweis_symbol, farbe)
		views.setImageViewResource(R.id.hinweis_symbol, hinweis.symbol)
		text(views, R.id.hinweis_titel, hinweis.titel, 36f * faktor, farbe.schrift)
		text(views, R.id.hinweis_text, hinweis.text, 24f * faktor, farbe.schrift)
	}

	private fun liste(views: RemoteViews, stand: MusikStand, nacht: Boolean, faktor: Float) {
		val normal = SeitenFarben.normal(nacht)
		val grau = Farbe(normal.hintergrund, SeitenFarben.linie(nacht))
		knopf(views, R.id.liste_zu, R.id.liste_zu_symbol, normal)
		knopf(views, R.id.liste_kopf, R.id.liste_kopf_symbol, normal)
		text(views, R.id.liste_kopf_text, "Playlists", 32f * faktor, normal.schrift)
		for ((index, eintrag) in EINTRAEGE.withIndex()) {
			val playlist = stand.sichtbare.getOrNull(index)
			val aktiv = playlist != null && playlist.adresse == stand.wiedergabe?.quelle
			val farbe = if (aktiv) SeitenFarben.GRUEN else normal
			knopf(views, eintrag.flaeche, eintrag.symbol, farbe)
			views.setViewVisibility(eintrag.symbol, if (playlist == null) View.INVISIBLE else View.VISIBLE)
			views.setImageViewResource(eintrag.symbol, if (aktiv) R.drawable.ic_volume else R.drawable.ic_player_play)
			val leer = if (index > 0 || stand.playlists.isNotEmpty()) "" else if (stand.listeLaedt) "Wird geladen" else "Keine Playlists"
			val unten = listOfNotNull(playlist?.titel?.let { "$it Titel" }, "läuft".takeIf { aktiv && stand.wiedergabe?.laeuft == true })
			text(views, eintrag.titel, playlist?.name ?: leer, 34f * faktor, farbe.schrift)
			text(views, eintrag.text, unten.joinToString(" · "), 20f * faktor, farbe.schrift)
		}
		knopf(views, R.id.liste_hoch, R.id.liste_hoch_symbol, if (stand.seite > 0) normal else grau)
		views.setInt(R.id.liste_seite, "setBackgroundColor", normal.hintergrund)
		text(views, R.id.liste_seite, "${stand.seite + 1} von ${stand.seiten}", 26f * faktor, normal.schrift)
		knopf(views, R.id.liste_runter, R.id.liste_runter_symbol, if (stand.seite < stand.seiten - 1) normal else grau)
	}

	private fun werte(views: RemoteViews, w: SeitenWerte, nacht: Boolean, faktor: Float) {
		val normal = SeitenFarben.normal(nacht)
		fun zelle(flaeche: Int, symbol: Int, titel: Int, wert: Int, name: String, inhalt: String, farbe: Farbe?) {
			val f = farbe ?: normal
			knopf(views, flaeche, symbol, f)
			text(views, titel, name, 18f * faktor, f.schrift)
			text(views, wert, inhalt, SeitenAnsicht.passendeGroesse(inhalt, 48f * faktor, 108f * faktor, Typeface.BOLD), f.schrift)
		}
		zelle(R.id.m_tempo, R.id.m_tempo_symbol, R.id.m_tempo_titel, R.id.m_tempo_wert, "km/h", Format.dezimal(w.geschwindigkeit?.times(3.6)), null)
		zelle(R.id.m_puls, R.id.m_puls_symbol, R.id.m_puls_titel, R.id.m_puls_wert, "Puls", Format.ganz(w.puls), SeitenFarben.zone(w.puls?.roundToInt(), w.pulsZonen))
		zelle(R.id.m_watt, R.id.m_watt_symbol, R.id.m_watt_titel, R.id.m_watt_wert, "Watt", Format.ganz(w.watt), SeitenFarben.zone(w.watt?.roundToInt(), w.wattZonen))
		views.setImageViewResource(R.id.m_pause_symbol, if (w.pause?.essen == true) R.drawable.ic_apple else R.drawable.ic_bottle)
		zelle(R.id.m_pause, R.id.m_pause_symbol, R.id.m_pause_titel, R.id.m_pause_wert, w.pause?.titel ?: "Trinken", w.pause?.text ?: Format.LEER, SeitenFarben.pause(w.pause))
	}

	private fun klicks(views: RemoteViews, klicks: MusikKlicks, hinweis: Hinweis?) {
		val tasten = mapOf(
			R.id.musik_zurueck to MusikAktion.ZURUECK,
			R.id.musik_start to MusikAktion.START,
			R.id.musik_weiter to MusikAktion.WEITER,
			R.id.musik_zufall to MusikAktion.ZUFALL,
			R.id.musik_wiederholen to MusikAktion.WIEDERHOLEN,
			R.id.musik_playlists to MusikAktion.LISTE_AUF,
			R.id.liste_zu to MusikAktion.LISTE_ZU,
			R.id.liste_hoch to MusikAktion.SEITE_HOCH,
			R.id.liste_runter to MusikAktion.SEITE_RUNTER,
			R.id.eintrag_1 to MusikAktion.EINTRAG_1,
			R.id.eintrag_2 to MusikAktion.EINTRAG_2,
			R.id.eintrag_3 to MusikAktion.EINTRAG_3,
			R.id.eintrag_4 to MusikAktion.EINTRAG_4,
			R.id.eintrag_5 to MusikAktion.EINTRAG_5,
		)
		for ((id, aktion) in tasten) views.setOnClickPendingIntent(id, klicks.aktion(aktion))
		views.setOnClickPendingIntent(R.id.musik_hinweis, if (hinweis == Hinweis.ANMELDEN) klicks.app else klicks.aktion(MusikAktion.HINWEIS))
		views.setOnClickPendingIntent(R.id.m_pause, klicks.pause)
	}

	private fun zeigen(views: RemoteViews, id: Int, sichtbar: Boolean) {
		views.setViewVisibility(id, if (sichtbar) View.VISIBLE else View.GONE)
	}

	private fun knopf(views: RemoteViews, flaeche: Int, symbol: Int, farbe: Farbe) {
		views.setInt(flaeche, "setBackgroundColor", farbe.hintergrund)
		views.setInt(symbol, "setColorFilter", farbe.schrift)
	}

	private fun text(views: RemoteViews, id: Int, text: String, groesse: Float, farbe: Int) {
		views.setTextViewText(id, text)
		views.setTextColor(id, farbe)
		views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}

	private fun zeit(ms: Long): String {
		val sekunden = ms / 1000
		return if (sekunden >= 3600) {
			String.format(Locale.ROOT, "%d:%02d:%02d", sekunden / 3600, sekunden / 60 % 60, sekunden % 60)
		} else {
			String.format(Locale.ROOT, "%d:%02d", sekunden / 60, sekunden % 60)
		}
	}
}
