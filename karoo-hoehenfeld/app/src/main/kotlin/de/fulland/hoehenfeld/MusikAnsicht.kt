/*
 * Datei: MusikAnsicht.kt
 * Version: 1.6.0
 * Geändert: 20.12.2026 08:51
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

class MusikKlicks(val aktion: (MusikAktion) -> PendingIntent, val app: PendingIntent)

// Musikseite mit Player, Playlists oder einem Hinweis
object MusikAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 734f

	private val HELL = Color.rgb(0xD1, 0xFA, 0xE5)
	private val MATT = Color.rgb(0xA7, 0xD7, 0xB8)
	private val GRUEN = Farbe(Farbstil.GRUEN, Color.WHITE)
	private val TASTE = Farbe(Farbstil.MUSIK_TASTE, Color.WHITE)
	private val RUHIG = Farbe(Farbstil.MUSIK_RUHIG, Color.WHITE)
	private val AKTIV = Farbe(Farbstil.MUSIK_HELL, Color.BLACK)

	private class Eintrag(val flaeche: Int, val titel: Int, val text: Int, val symbol: Int)

	private val EINTRAEGE = listOf(
		Eintrag(R.id.eintrag_1_flaeche, R.id.eintrag_1_titel, R.id.eintrag_1_text, R.id.eintrag_1_symbol),
		Eintrag(R.id.eintrag_2_flaeche, R.id.eintrag_2_titel, R.id.eintrag_2_text, R.id.eintrag_2_symbol),
		Eintrag(R.id.eintrag_3_flaeche, R.id.eintrag_3_titel, R.id.eintrag_3_text, R.id.eintrag_3_symbol),
		Eintrag(R.id.eintrag_4_flaeche, R.id.eintrag_4_titel, R.id.eintrag_4_text, R.id.eintrag_4_symbol),
		Eintrag(R.id.eintrag_5_flaeche, R.id.eintrag_5_titel, R.id.eintrag_5_text, R.id.eintrag_5_symbol),
	)

	fun bauen(context: Context, breite: Int, hoehe: Int, stand: MusikStand, jetzt: Long, nacht: Boolean, klicks: MusikKlicks? = null, abbiegen: Abbiegehinweis? = null): RemoteViews {
		val views = RemoteViews(context.packageName, R.layout.field_musik)
		// In niedrigen Feldern bleiben nur Titel und die drei großen Tasten
		val niedrig = hoehe < breite
		val liste = stand.angemeldet && stand.listeOffen
		val faktor = min(breite / BASIS_BREITE, hoehe / (if (niedrig && !liste) 400f else BASIS_HOEHE))
		val hinweis = if (liste) null else stand.hinweis
		val player = !liste && hinweis == null

		views.setInt(R.id.musik, "setBackgroundColor", Farbstil.musikGrund(nacht))
		zeigen(views, R.id.musik_player, player)
		zeigen(views, R.id.musik_hinweis, hinweis != null)
		zeigen(views, R.id.musik_liste, liste)
		zeigen(views, R.id.musik_schalter, !niedrig)
		zeigen(views, R.id.musik_zeiten, !niedrig)
		zeigen(views, R.id.musik_quelle, !niedrig)

		// Der Abbiegehinweis ersetzt nur Flächen ohne Tasten, die man gerade trifft
		zeigen(views, R.id.musik_info, abbiegen == null)
		zeigen(views, R.id.musik_abbiegen, abbiegen != null)
		zeigen(views, R.id.hinweis_abbiegen, abbiegen != null && hinweis != null)
		zeigen(views, R.id.liste_fuss, abbiegen == null)
		zeigen(views, R.id.liste_abbiegen, abbiegen != null)
		if (abbiegen != null) {
			val (ziel, anteil) = when {
				liste -> R.id.liste_abbiegen to 104f / 734f
				hinweis != null -> R.id.hinweis_abbiegen to 148f / 704f
				else -> R.id.musik_abbiegen to 250f / (576f + if (niedrig) 0f else 132f)
			}
			views.setImageViewBitmap(ziel, AbbiegeAnsicht.bild(context, breite, (hoehe * anteil).roundToInt(), abbiegen))
		}

		stand.wiedergabe?.let { player(views, stand, it, jetzt, faktor) }
		hinweis?.let { hinweis(views, it, faktor) }
		liste(views, stand, faktor)
		if (klicks != null) klicks(views, klicks, hinweis)
		return views
	}

	private fun player(views: RemoteViews, stand: MusikStand, w: Wiedergabe, jetzt: Long, faktor: Float) {
		views.setInt(R.id.musik_note_flaeche, "setColorFilter", Farbstil.MUSIK_RUHIG)
		views.setInt(R.id.musik_note, "setColorFilter", Farbstil.MUSIK_HELL)
		text(views, R.id.musik_titel, w.titel, 36f * faktor, Color.WHITE)
		text(views, R.id.musik_interpret, w.interpret, 28f * faktor, HELL)
		text(views, R.id.musik_quelle, listOfNotNull(stand.quellenName, w.geraet.takeIf { it.isNotEmpty() }).joinToString(" · "), 22f * faktor, MATT)

		val position = w.positionUm(jetzt)
		text(views, R.id.musik_position, zeit(position), 23f * faktor, Color.WHITE)
		text(views, R.id.musik_dauer, zeit(w.dauer), 23f * faktor, Color.WHITE)
		views.setProgressBar(R.id.musik_balken, 1000, if (w.dauer > 0) (position * 1000 / w.dauer).toInt() else 0, false)

		knopf(views, R.id.musik_zurueck_flaeche, R.id.musik_zurueck_symbol, TASTE)
		knopf(views, R.id.musik_start_flaeche, R.id.musik_start_symbol, if (w.laeuft) GRUEN else AKTIV)
		views.setImageViewResource(R.id.musik_start_symbol, if (w.laeuft) R.drawable.ic_player_pause else R.drawable.ic_player_play)
		knopf(views, R.id.musik_weiter_flaeche, R.id.musik_weiter_symbol, TASTE)

		val zufall = if (w.zufall) AKTIV else RUHIG
		knopf(views, R.id.musik_zufall_flaeche, R.id.musik_zufall_symbol, zufall)
		text(views, R.id.musik_zufall_text, "Zufall", 22f * faktor, zufall.schrift)
		val wiederholen = if (w.wiederholung == Wiederholung.AUS) RUHIG else AKTIV
		knopf(views, R.id.musik_wiederholen_flaeche, R.id.musik_wiederholen_symbol, wiederholen)
		views.setImageViewResource(R.id.musik_wiederholen_symbol, if (w.wiederholung == Wiederholung.TITEL) R.drawable.ic_repeat_once else R.drawable.ic_repeat)
		text(views, R.id.musik_wiederholen_text, if (w.wiederholung == Wiederholung.TITEL) "Ein Titel" else "Wiederholen", 22f * faktor, wiederholen.schrift)
		knopf(views, R.id.musik_playlists_flaeche, R.id.musik_playlists_symbol, RUHIG)
		text(views, R.id.musik_playlists_text, "Playlists", 22f * faktor, RUHIG.schrift)
	}

	private fun hinweis(views: RemoteViews, hinweis: Hinweis, faktor: Float) {
		val farbe = when (hinweis) {
			Hinweis.NICHTS, Hinweis.NICHTS_OHNE -> GRUEN
			Hinweis.EMPFANG, Hinweis.GERAET -> Farbe(Farbstil.ORANGE, Color.BLACK)
			else -> RUHIG
		}
		knopf(views, R.id.musik_hinweis_flaeche, R.id.hinweis_symbol, farbe)
		views.setImageViewResource(R.id.hinweis_symbol, hinweis.symbol)
		text(views, R.id.hinweis_titel, hinweis.titel, 36f * faktor, farbe.schrift)
		text(views, R.id.hinweis_text, hinweis.text, 24f * faktor, farbe.schrift)
	}

	private fun liste(views: RemoteViews, stand: MusikStand, faktor: Float) {
		val grau = Farbe(Farbstil.MUSIK_RUHIG, Farbstil.GRUEN)
		knopf(views, R.id.liste_zu_flaeche, R.id.liste_zu_symbol, TASTE)
		views.setInt(R.id.liste_kopf_symbol, "setColorFilter", Farbstil.MUSIK_HELL)
		text(views, R.id.liste_kopf_text, "Playlists", 32f * faktor, Color.WHITE)
		for ((index, eintrag) in EINTRAEGE.withIndex()) {
			val playlist = stand.sichtbare.getOrNull(index)
			val aktiv = playlist != null && playlist.adresse == stand.wiedergabe?.quelle
			val farbe = if (aktiv) GRUEN else RUHIG
			knopf(views, eintrag.flaeche, eintrag.symbol, farbe)
			views.setViewVisibility(eintrag.symbol, if (playlist == null) View.INVISIBLE else View.VISIBLE)
			views.setImageViewResource(eintrag.symbol, if (aktiv) R.drawable.ic_volume else R.drawable.ic_player_play)
			val leer = if (index > 0 || stand.playlists.isNotEmpty()) "" else if (stand.listeLaedt) "Wird geladen" else "Keine Playlists"
			val unten = listOfNotNull(playlist?.titel?.let { "$it Titel" }, "läuft".takeIf { aktiv && stand.wiedergabe?.laeuft == true })
			text(views, eintrag.titel, playlist?.name ?: leer, 34f * faktor, farbe.schrift)
			text(views, eintrag.text, unten.joinToString(" · "), 20f * faktor, farbe.schrift)
		}
		knopf(views, R.id.liste_hoch_flaeche, R.id.liste_hoch_symbol, if (stand.seite > 0) TASTE else grau)
		text(views, R.id.liste_seite, "${stand.seite + 1} von ${stand.seiten}", 26f * faktor, Color.WHITE)
		knopf(views, R.id.liste_runter_flaeche, R.id.liste_runter_symbol, if (stand.seite < stand.seiten - 1) TASTE else grau)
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
	}

	private fun zeigen(views: RemoteViews, id: Int, sichtbar: Boolean) {
		views.setViewVisibility(id, if (sichtbar) View.VISIBLE else View.GONE)
	}

	private fun knopf(views: RemoteViews, flaeche: Int, symbol: Int, farbe: Farbe) {
		views.setInt(flaeche, "setColorFilter", farbe.hintergrund)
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
