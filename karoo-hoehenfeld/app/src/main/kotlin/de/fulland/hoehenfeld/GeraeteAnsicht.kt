/*
 * Datei: GeraeteAnsicht.kt
 * Version: 1.3.0
 * Geändert: 19.12.2026 16:07
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Seite mit allen gekoppelten Geräten, nach Sensortyp gegliedert
object GeraeteAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 742f
	private const val TITEL_HOEHE = 32f
	private const val LICHT_HOEHE = 54f
	private const val ZEILE_MIN = 40f
	private const val ZEILE_MAX = 72f

	fun bauen(context: Context, breite: Int, hoehe: Int, karoo: Double?, geraete: List<GeraeteZeile>, nacht: Boolean, lichtAn: Boolean? = null): RemoteViews {
		val faktor = min(breite / BASIS_BREITE, 1.2f * hoehe / BASIS_HOEHE)
		val frei = hoehe / faktor - if (lichtAn == null) 0f else LICHT_HOEHE
		val zeilen = kuerzen(geraete, frei)
		val normal = SeitenFarben.normal(nacht)
		val views = RemoteViews(context.packageName, R.layout.field_geraete)
		views.setInt(R.id.geraete, "setBackgroundColor", normal.hintergrund)
		views.removeAllViews(R.id.geraete)

		val prozent = karoo?.takeIf { it.isFinite() }?.roundToInt()
		val eigen = GeraeteZeile(Bereich.WEITERE, "Karoo", R.drawable.ic_device_mobile, prozent?.let(::stufe), prozent != null, prozent?.let { "$it %" } ?: "kein Stand")
		views.addView(R.id.geraete, zeile(context, eigen, nacht, faktor, linie = false))

		for ((bereich, inhalt) in zeilen.groupBy { it.bereich }) {
			views.addView(R.id.geraete, titel(context, bereich.titel, nacht, faktor))
			inhalt.forEachIndexed { index, geraet -> views.addView(R.id.geraete, zeile(context, geraet, nacht, faktor, linie = index > 0)) }
		}

		if (zeilen.isEmpty()) {
			val leer = GeraeteZeile(Bereich.WEITERE, "Kein Sensor verbunden", R.drawable.ic_access_point, null, false, "")
			views.addView(R.id.geraete, zeile(context, leer, nacht, faktor, linie = true))
		}

		// Bei wenigen Geräten bleibt der Rest frei, statt die Zeilen zu strecken
		val platz = frei - titelHoehe(zeilen)
		val belegt = zeilen.size.coerceAtLeast(1) + 1
		repeat(((platz / ZEILE_MAX).toInt() - belegt).coerceAtLeast(0)) {
			views.addView(R.id.geraete, RemoteViews(context.packageName, R.layout.row_leer))
		}
		if (lichtAn != null) views.addView(R.id.geraete, licht(context, lichtAn, nacht, faktor))
		return views
	}

	// Schmaler Streifen am unteren Rand, gelb bei eingeschaltetem Rücklicht
	private fun licht(context: Context, an: Boolean, nacht: Boolean, faktor: Float): RemoteViews {
		val farbe = if (an) SeitenFarben.GELB else Farbe(SeitenFarben.bereich(nacht), SeitenFarben.normal(nacht).schrift)
		return RemoteViews(context.packageName, R.layout.row_licht).apply {
			setInt(R.id.lichtstreifen, "setBackgroundColor", farbe.hintergrund)
			setImageViewResource(R.id.lichtstreifen_symbol, if (an) R.drawable.ic_bulb else R.drawable.ic_bulb_off)
			setInt(R.id.lichtstreifen_symbol, "setColorFilter", farbe.schrift)
			setTextViewText(R.id.lichtstreifen_text, if (an) "Rücklicht an" else "Rücklicht aus")
			setTextColor(R.id.lichtstreifen_text, farbe.schrift)
			setTextViewTextSize(R.id.lichtstreifen_text, TypedValue.COMPLEX_UNIT_PX, 24f * faktor)
		}
	}

	// Wird es zu eng, fallen zuerst die grauen Zeilen weg, danach die vollsten Akkus
	private fun kuerzen(geraete: List<GeraeteZeile>, hoehe: Float): List<GeraeteZeile> {
		var zeilen = geraete
		while (zeilen.isNotEmpty() && titelHoehe(zeilen) + (zeilen.size + 1) * ZEILE_MIN > hoehe) {
			val weg = zeilen.lastOrNull { it.stufe == null && !it.getrennt } ?: zeilen.lastOrNull { !it.aktuell && !it.getrennt } ?: zeilen.minByOrNull { it.stufe?.ordinal ?: 0 }
			zeilen = zeilen.filterNot { it === weg }
		}
		return zeilen
	}

	private fun titelHoehe(zeilen: List<GeraeteZeile>): Float = zeilen.map { it.bereich }.distinct().size * TITEL_HOEHE

	private fun titel(context: Context, text: String, nacht: Boolean, faktor: Float): RemoteViews {
		return RemoteViews(context.packageName, R.layout.row_bereich).apply {
			setTextViewText(R.id.bereich, text)
			setTextColor(R.id.bereich, SeitenFarben.normal(nacht).schrift)
			setTextViewTextSize(R.id.bereich, TypedValue.COMPLEX_UNIT_PX, 19f * faktor)
			setInt(R.id.bereich, "setBackgroundColor", SeitenFarben.bereich(nacht))
		}
	}

	private fun zeile(context: Context, geraet: GeraeteZeile, nacht: Boolean, faktor: Float, linie: Boolean): RemoteViews {
		val schrift = if (geraet.aktuell) SeitenFarben.normal(nacht).schrift else SeitenFarben.grau(nacht)
		return RemoteViews(context.packageName, R.layout.row_geraet).apply {
			setInt(R.id.geraet_linie, "setBackgroundColor", SeitenFarben.linie(nacht))
			setViewVisibility(R.id.geraet_linie, if (linie) View.VISIBLE else View.INVISIBLE)
			setImageViewResource(R.id.geraet_symbol, geraet.symbol)
			setInt(R.id.geraet_symbol, "setColorFilter", schrift)
			setViewVisibility(R.id.geraet_akku, if (geraet.text.isEmpty()) View.GONE else View.VISIBLE)
			setImageViewResource(R.id.geraet_akku, if (geraet.getrennt) R.drawable.ic_access_point_off else geraet.stufe?.symbol ?: R.drawable.ic_akku_0)
			setInt(R.id.geraet_akku, "setColorFilter", if (geraet.getrennt) SeitenFarben.getrennt(nacht) else if (geraet.aktuell) SeitenFarben.akkuSymbol(geraet.stufe, nacht) else schrift)
			setTextViewText(R.id.geraet_name, geraet.name)
			setTextColor(R.id.geraet_name, schrift)
			setTextViewTextSize(R.id.geraet_name, TypedValue.COMPLEX_UNIT_PX, 28f * faktor)
			setTextViewText(R.id.geraet_stand, geraet.text)
			setTextColor(R.id.geraet_stand, if (geraet.getrennt) SeitenFarben.getrennt(nacht) else schrift)
			setTextViewTextSize(R.id.geraet_stand, TypedValue.COMPLEX_UNIT_PX, 23f * faktor)
		}
	}

	// Gleiche Grenzen wie BatteryStatus im Karoo-SDK
	private fun stufe(prozent: Int): Akkustufe = when {
		prozent > 95 -> Akkustufe.VOLL
		prozent > 80 -> Akkustufe.GUT
		prozent > 45 -> Akkustufe.OK
		prozent > 15 -> Akkustufe.TIEF
		else -> Akkustufe.LEER
	}
}
