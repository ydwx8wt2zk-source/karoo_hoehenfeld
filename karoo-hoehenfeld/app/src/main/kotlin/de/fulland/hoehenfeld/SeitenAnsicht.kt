/*
 * Datei: SeitenAnsicht.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 08:01
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Baut aus den Werten die komplette Seite
object SeitenAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 726f
	private const val KOPF_HOEHE = 200f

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

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: SeitenWerte, nacht: Boolean): RemoteViews {
		val faktor = min(breite / BASIS_BREITE, hoehe / BASIS_HOEHE)
		val dichte = context.resources.displayMetrics.density
		val normal = SeitenFarben.normal(nacht)
		val views = RemoteViews(context.packageName, R.layout.field_komplettseite)

		views.setInt(R.id.seite, "setBackgroundColor", SeitenFarben.linie(nacht))

		val kopfHoehe = (hoehe * KOPF_HOEHE / BASIS_HOEHE).roundToInt().coerceAtLeast(1)
		val kopfFarbe = SeitenFarben.wind(werte.gegenwind?.roundToInt()) ?: normal
		views.setImageViewBitmap(R.id.windkopf, Windkopf.zeichnen(werte, kopfFarbe, breite.coerceAtLeast(1), kopfHoehe))

		// Titel und Symbol wechseln zwischen Trinken und Essen
		val pause = Verpflegung.naechste(werte.fahrzeit, werte.trinkMinuten, werte.essMinuten)
		views.setTextViewText(R.id.titel_pause, pause?.titel ?: "Trinken")
		views.setImageViewResource(R.id.icon_pause, if (pause?.essen == true) R.drawable.ic_apple else R.drawable.ic_bottle)

		val akku = Akkustufe.ausStatus(werte.schaltwerkAkku)
		views.setImageViewResource(R.id.icon_schaltwerk, akku?.symbol ?: R.drawable.ic_akku_aus)

		for (zelle in zellen(context, werte, pause, akku)) {
			val farbe = zelle.farbe ?: normal
			views.setInt(zelle.flaeche, "setBackgroundColor", farbe.hintergrund)
			val symbolFarbe = if (zelle.icon == R.id.icon_schaltwerk) SeitenFarben.akkuSymbol(akku, nacht) else farbe.schrift
			views.setInt(zelle.icon, "setColorFilter", symbolFarbe)
			views.setTextColor(zelle.titel, farbe.schrift)
			val symbolBreite = if (zelle.icon == R.id.icon_schaltwerk) 0f else (if (zelle.titelGroesse < 20f) 11f else 14f) * dichte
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

	private fun zellen(context: Context, w: SeitenWerte, pause: Verpflegung?, akku: Akkustufe?): List<Zelle> {
		val temperatur = w.temperatur?.takeIf { it.isFinite() }?.roundToInt()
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
			Zelle(R.id.zelle_temperatur, R.id.icon_temperatur, R.id.titel_temperatur, R.id.wert_temperatur, null, context.getString(R.string.titel_temperatur), Format.ganz(w.temperatur), null, SeitenFarben.temperatur(temperatur), 108f, 17f, 46f),
			Zelle(R.id.zelle_gang, R.id.icon_gang, R.id.titel_gang, R.id.wert_gang, null, context.getString(R.string.titel_gang), Format.ganz(w.gang?.takeIf { it > 0 }), null, null, 108f, 17f, 46f),
			Zelle(R.id.zelle_schaltwerk, R.id.icon_schaltwerk, R.id.titel_schaltwerk, R.id.wert_schaltwerk, null, context.getString(R.string.titel_schaltwerk), akku?.text ?: Format.LEER, null, null, 108f, 17f, 18f),
		)
	}

	private fun passendeGroesse(text: String, groesse: Float, maxBreite: Float, stil: Int): Float {
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Typeface.create(Typeface.DEFAULT, stil)
			textSize = groesse
		}
		val gemessen = paint.measureText(text)
		return if (gemessen > maxBreite) groesse * maxBreite / gemessen else groesse
	}
}
