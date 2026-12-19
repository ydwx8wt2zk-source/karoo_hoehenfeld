/*
 * Datei: SeitenAnsicht.kt
 * Version: 1.10.0
 * Geändert: 19.12.2026 13:08
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Baut aus den Werten die komplette Seite
object SeitenAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 726f
	private const val KOPF_HOEHE = 200f
	const val GETRENNT = "getrennt"

	// Symbole, die bei einer getrennten Verbindung wechseln
	private val SYMBOLE = mapOf(
		R.id.icon_watt to R.drawable.ic_bolt,
		R.id.icon_kadenz to R.drawable.ic_rotate_clockwise,
		R.id.icon_puls to R.drawable.ic_heart,
		R.id.icon_gang to R.drawable.ic_settings,
	)

	private class Zelle(
		val flaeche: Int,
		val icon: Int,
		val titel: Int,
		val wert: Int,
		val extra: Int?,
		val titelText: String,
		val text: String,
		val extraText: String?,
		val farbe: Farbe?,
		val breite: Float,
		val titelGroesse: Float,
		val wertGroesse: Float,
	)

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: SeitenWerte, nacht: Boolean, pauseKlick: PendingIntent? = null, abbiegen: Abbiegehinweis? = null, anstieg: Anstiegslage? = null, anstiegKlick: PendingIntent? = null, schnell: SchnellStand? = null, schnellKlicks: Map<SchnellAktion, PendingIntent>? = null): RemoteViews {
		val faktor = min(breite / BASIS_BREITE, hoehe / BASIS_HOEHE)
		val dichte = context.resources.displayMetrics.density
		val normal = SeitenFarben.normal(nacht)
		val views = RemoteViews(context.packageName, R.layout.field_komplettseite)

		views.setInt(R.id.seite, "setBackgroundColor", SeitenFarben.linie(nacht))
		SchnellAnsicht.fuellen(views, schnell, nacht, faktor, schnellKlicks)

		val kopfHoehe = (hoehe * KOPF_HOEHE / BASIS_HOEHE).roundToInt().coerceAtLeast(1)
		val kopfFarbe = SeitenFarben.wind(werte.gegenwind?.roundToInt()) ?: normal
		views.setImageViewBitmap(R.id.windkopf, Windkopf.zeichnen(context, werte, kopfFarbe, breite.coerceAtLeast(1), kopfHoehe))

		// Im Anstieg und vor einer Kurve wird die Zeile mit Strecke und Schnitt ersetzt
		val zeilenHoehe = (hoehe * 148f / BASIS_HOEHE).roundToInt()
		val ersatz = when {
			abbiegen != null -> AbbiegeAnsicht.bild(context, breite, zeilenHoehe, abbiegen)
			anstieg != null -> AnstiegAnsicht.bild(context, breite, zeilenHoehe, anstieg, nacht)
			else -> null
		}
		views.setViewVisibility(R.id.abbiegen, if (ersatz == null) View.GONE else View.VISIBLE)
		views.setViewVisibility(R.id.reihe_strecke, if (ersatz == null) View.VISIBLE else View.GONE)
		if (ersatz != null) views.setImageViewBitmap(R.id.abbiegen, ersatz)
		if (anstiegKlick != null) {
			views.setOnClickPendingIntent(R.id.abbiegen, anstiegKlick)
			views.setOnClickPendingIntent(R.id.reihe_strecke, anstiegKlick)
		}

		// Titel und Symbol wechseln zwischen Trinken und Essen
		val pause = werte.pause
		views.setTextViewText(R.id.titel_pause, pause?.titel ?: "Trinken")
		views.setImageViewResource(R.id.icon_pause, if (pause?.essen != true) R.drawable.ic_bottle else if (pause.energie) R.drawable.ic_flame else R.drawable.ic_apple)

		if (pauseKlick != null) views.setOnClickPendingIntent(R.id.zelle_pause, pauseKlick)

		val akkus = mapOf(
			R.id.icon_schaltwerk to werte.axsSchwaechstes?.stufe,
			R.id.icon_radar to werte.radarAkku,
		)
		for ((icon, stufe) in akkus) {
			views.setImageViewResource(icon, stufe?.symbol ?: R.drawable.ic_akku_0)
		}
		for (symbol in listOf(R.id.symbol_schaltwerk, R.id.symbol_radar)) {
			views.setInt(symbol, "setColorFilter", normal.schrift)
		}

		val punkte = Gangpunkte.zeichnen(werte.gang, werte.gangMax, nacht, faktor)
		views.setViewVisibility(R.id.punkte_gang, if (punkte == null) View.GONE else View.VISIBLE)
		if (punkte != null) views.setImageViewBitmap(R.id.punkte_gang, punkte)

		val alleZellen = zellen(context, werte, pause, akkus)
		val getrennt = getrennteZellen(werte)
		for ((icon, bild) in SYMBOLE) {
			val weg = getrennt.any { id -> alleZellen.any { it.flaeche == id && it.icon == icon } }
			views.setImageViewResource(icon, if (weg) R.drawable.ic_access_point_off else bild)
		}
		if (R.id.zelle_radar in getrennt) views.setImageViewResource(R.id.icon_radar, R.drawable.ic_access_point_off)

		for (vorlage in alleZellen) {
			val zelle = if (vorlage.flaeche in getrennt) getrennt(vorlage, normal, nacht) else vorlage
			val farbe = zelle.farbe ?: normal
			views.setInt(zelle.flaeche, "setBackgroundColor", farbe.hintergrund)
			val symbolFarbe = if (zelle.icon in akkus && zelle.flaeche !in getrennt) SeitenFarben.akkuSymbol(akkus[zelle.icon], nacht) else farbe.schrift
			views.setInt(zelle.icon, "setColorFilter", symbolFarbe)
			views.setTextColor(zelle.titel, farbe.schrift)
			val symbolBreite = (if (zelle.titelGroesse < 20f) 11f else 14f) * dichte
			val titelBreite = (zelle.breite + 6f) * breite / BASIS_BREITE - symbolBreite
			views.setTextViewTextSize(
				zelle.titel,
				TypedValue.COMPLEX_UNIT_PX,
				passendeGroesse(zelle.titelText, zelle.titelGroesse * faktor, titelBreite, Typeface.NORMAL),
			)
			views.setTextViewText(zelle.wert, zelle.text)
			views.setTextColor(zelle.wert, farbe.schrift)
			views.setTextViewTextSize(
				zelle.wert,
				TypedValue.COMPLEX_UNIT_PX,
				passendeGroesse(zelle.text, zelle.wertGroesse * faktor, zelle.breite * breite / BASIS_BREITE, Typeface.BOLD),
			)
			if (zelle.extra != null) {
				views.setTextViewText(zelle.extra, zelle.extraText)
				views.setTextColor(zelle.extra, farbe.schrift)
				views.setTextViewTextSize(zelle.extra, TypedValue.COMPLEX_UNIT_PX, 24f * faktor)
			}
		}
		return views
	}

	private fun getrennteZellen(w: SeitenWerte): Set<Int> = mutableSetOf<Int>().apply {
		if (Bereich.LEISTUNG in w.getrennt) {
			add(R.id.zelle_watt)
			// Die Kadenz kann auch von einem eigenen Sensor kommen
			if (w.kadenz == null) add(R.id.zelle_kadenz)
		}
		if (Bereich.PULS in w.getrennt) add(R.id.zelle_puls)
		if (Bereich.SCHALTUNG in w.getrennt) add(R.id.zelle_gang)
		if (Bereich.RADAR_LICHT in w.getrennt) add(R.id.zelle_radar)
	}

	// Große Felder behalten den Strich, kleine zeigen nur das Wort
	private fun getrennt(z: Zelle, normal: Farbe, nacht: Boolean): Zelle {
		val farbe = Farbe(normal.hintergrund, SeitenFarben.getrennt(nacht))
		val klein = z.extra == null
		return Zelle(z.flaeche, z.icon, z.titel, z.wert, z.extra, z.titelText, if (klein) GETRENNT else Format.LEER, GETRENNT, farbe, z.breite, z.titelGroesse, if (klein) min(z.wertGroesse, 25f) else z.wertGroesse)
	}

	private fun zellen(context: Context, w: SeitenWerte, pause: Verpflegung?, akkus: Map<Int, Akkustufe?>): List<Zelle> {
		val steigung = w.steigung?.takeIf { it.isFinite() }
		return listOf(
			Zelle(R.id.zelle_strecke, R.id.icon_strecke, R.id.titel_strecke, R.id.wert_strecke, R.id.extra_strecke, context.getString(R.string.titel_strecke), Format.kilometer(w.strecke), "Rest ${Format.kilometer(w.restStrecke)}", null, 224f, 20f, 62f),
			Zelle(R.id.zelle_schnitt, R.id.icon_schnitt, R.id.titel_schnitt, R.id.wert_schnitt, R.id.extra_schnitt, context.getString(R.string.titel_schnitt), Format.dezimal(w.schnitt?.times(3.6)), "Max ${Format.dezimal(w.maximum?.times(3.6))}", null, 224f, 20f, 62f),
			Zelle(R.id.zelle_watt, R.id.icon_watt, R.id.titel_watt, R.id.wert_watt, R.id.extra_watt, context.getString(R.string.titel_watt), Format.ganz(w.watt), "NP ${Format.ganz(w.np)}", SeitenFarben.zone(w.watt?.roundToInt(), w.wattZonen), 144f, 20f, 62f),
			Zelle(R.id.zelle_kadenz, R.id.icon_kadenz, R.id.titel_kadenz, R.id.wert_kadenz, R.id.extra_kadenz, context.getString(R.string.titel_kadenz), Format.ganz(w.kadenz), "Ø ${Format.ganz(w.schnittKadenz)}", null, 144f, 20f, 62f),
			Zelle(R.id.zelle_puls, R.id.icon_puls, R.id.titel_puls, R.id.wert_puls, R.id.extra_puls, context.getString(R.string.titel_puls), Format.ganz(w.puls), "Ø ${Format.ganz(w.schnittPuls)}", SeitenFarben.zone(w.puls?.roundToInt(), w.pulsZonen), 144f, 20f, 62f),
			Zelle(R.id.zelle_anstieg, R.id.icon_anstieg, R.id.titel_anstieg, R.id.wert_anstieg, null, context.getString(R.string.titel_anstieg), Format.ganz(w.anstieg), null, null, 108f, 17f, 46f),
			Zelle(R.id.zelle_hoehe, R.id.icon_hoehe, R.id.titel_hoehe, R.id.wert_hoehe, null, context.getString(R.string.titel_hoehe), Format.ganz(w.hoehe), null, null, 108f, 17f, 46f),
			Zelle(R.id.zelle_steigung, R.id.icon_steigung, R.id.titel_steigung, R.id.wert_steigung, null, context.getString(R.string.titel_steigung), Format.dezimal(steigung), null, SeitenFarben.steigung(steigung), 108f, 17f, 46f),
			Zelle(R.id.zelle_climb, R.id.icon_climb, R.id.titel_climb, R.id.wert_climb, null, context.getString(R.string.titel_climb), Format.dezimal(w.climbIndex), null, SeitenFarben.climbIndex(w.climbIndex), 108f, 17f, 46f),
			Zelle(R.id.zelle_pause, R.id.icon_pause, R.id.titel_pause, R.id.wert_pause, null, pause?.titel ?: "Trinken", pause?.text ?: Format.LEER, null, SeitenFarben.pause(pause), 108f, 17f, 46f),
			Zelle(R.id.zelle_gang, R.id.icon_gang, R.id.titel_gang, R.id.wert_gang, null, context.getString(R.string.titel_gang), Format.ganz(w.gang?.takeIf { it > 0 }), null, null, 108f, 17f, 46f),
			Zelle(R.id.zelle_schaltwerk, R.id.icon_schaltwerk, R.id.titel_schaltwerk, R.id.wert_schaltwerk, null, context.getString(R.string.titel_schaltwerk), axsText(w.axsSchwaechstes), null, null, 108f, 17f, 18f),
			Zelle(R.id.zelle_radar, R.id.icon_radar, R.id.titel_radar, R.id.wert_radar, null, context.getString(R.string.titel_radar), akkus[R.id.icon_radar]?.text ?: Format.LEER, null, null, 108f, 17f, 18f),
		)
	}

	private fun axsText(teil: AkkuTeil?): String = when {
		teil == null -> Format.LEER
		teil.stufe <= Akkustufe.OK -> "Alle gut"
		else -> teil.kurzname ?: teil.stufe.text
	}

	fun passendeGroesse(text: String, groesse: Float, maxBreite: Float, stil: Int): Float {
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Typeface.create(Typeface.DEFAULT, stil)
			textSize = groesse
		}
		val gemessen = paint.measureText(text)
		return if (gemessen > maxBreite) groesse * maxBreite / gemessen else groesse
	}
}
