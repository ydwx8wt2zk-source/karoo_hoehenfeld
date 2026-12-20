/*
 * Datei: HalteAnsicht.kt
 * Version: 1.2.0
 * Geändert: 20.12.2026 08:55
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Liste der nächsten Halte, oben lassen sich die Sorten an- und abwählen
object HalteAnsicht {
	private const val BASIS_BREITE = 480f
	private const val FILTER_HOEHE = 78f
	private const val ZEILE_MIN = 122f
	private const val ZEILEN_MAX = 5

	private class Filter(val sorte: Haltesorte, val flaeche: Int, val kachel: Int, val symbol: Int)

	private val FILTER = listOf(
		Filter(Haltesorte.CAFE, R.id.h_cafe, R.id.h_cafe_kachel, R.id.h_cafe_symbol),
		Filter(Haltesorte.BAECKER, R.id.h_baecker, R.id.h_baecker_kachel, R.id.h_baecker_symbol),
		Filter(Haltesorte.WASSER, R.id.h_wasser, R.id.h_wasser_kachel, R.id.h_wasser_symbol),
		Filter(Haltesorte.WC, R.id.h_wc, R.id.h_wc_kachel, R.id.h_wc_symbol),
		Filter(Haltesorte.MARKT, R.id.h_markt, R.id.h_markt_kachel, R.id.h_markt_symbol),
	)

	fun zeilen(breite: Int, hoehe: Int): Int = ((hoehe / (breite / BASIS_BREITE) - filterHoehe(breite, hoehe)) / ZEILE_MIN).toInt().coerceIn(1, ZEILEN_MAX)

	// In kleinen Feldern ist die Liste wichtiger als die Auswahl
	private fun filterHoehe(breite: Int, hoehe: Int): Float = if (hoehe / (breite / BASIS_BREITE) < 300) 0f else FILTER_HOEHE

	fun bauen(context: Context, breite: Int, hoehe: Int, stand: Haltestand, sorten: Set<Haltesorte>, nacht: Boolean, filterKlicks: Map<Haltesorte, PendingIntent> = emptyMap(), haltKlick: (Haltort) -> PendingIntent? = { null }): RemoteViews {
		val anzahl = zeilen(breite, hoehe)
		val faktor = min(breite / BASIS_BREITE, (hoehe - filterHoehe(breite, hoehe) * breite / BASIS_BREITE) / (anzahl * ZEILE_MIN))
		val normal = SeitenFarben.normal(nacht)
		return RemoteViews(context.packageName, R.layout.field_halte).apply {
			setInt(R.id.halte, "setBackgroundColor", normal.hintergrund)
			setViewVisibility(R.id.h_filter, if (filterHoehe(breite, hoehe) > 0) View.VISIBLE else View.GONE)
			for (filter in FILTER) {
				val an = filter.sorte in sorten
				setImageViewResource(filter.symbol, filter.sorte.symbol)
				setInt(filter.kachel, "setColorFilter", if (!an) Farbstil.kachel(nacht) else if (nacht) Color.rgb(0x5A, 0x5A, 0x5A) else Farbstil.dunkel(false))
				setInt(filter.symbol, "setColorFilter", if (an) Color.WHITE else SeitenFarben.grau(nacht))
				setContentDescription(filter.flaeche, filter.sorte.titel)
				filterKlicks[filter.sorte]?.let { setOnClickPendingIntent(filter.flaeche, it) }
			}
			setViewVisibility(R.id.h_meldung, if (stand.lage != null) View.VISIBLE else View.GONE)
			setViewVisibility(R.id.h_liste, if (stand.lage == null) View.VISIBLE else View.GONE)
			stand.lage?.let { text(R.id.h_meldung, it.text + stand.fehler?.let { fehler -> "\n(Fehler $fehler)" }.orEmpty(), 34f * faktor, SeitenFarben.grau(nacht)) }
			removeAllViews(R.id.h_liste)
			stand.halte.forEachIndexed { index, halt -> addView(R.id.h_liste, zeile(context, halt, nacht, faktor, if (index % 2 == 0) Farbstil.band(nacht) else normal.hintergrund, haltKlick(halt.ort))) }
			repeat((anzahl - stand.halte.size).coerceAtLeast(0)) { addView(R.id.h_liste, RemoteViews(context.packageName, R.layout.row_leer)) }
		}
	}

	private fun RemoteViews.text(id: Int, text: CharSequence, groesse: Float, farbe: Int) {
		setTextViewText(id, text)
		setTextColor(id, farbe)
		setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}

	private fun zeile(context: Context, halt: Halt, nacht: Boolean, faktor: Float, grund: Int, klick: PendingIntent?): RemoteViews {
		val zu = halt.zeit.offen == false
		val grau = SeitenFarben.grau(nacht)
		val schrift = if (zu) grau else SeitenFarben.normal(nacht).schrift
		return RemoteViews(context.packageName, R.layout.row_halt).apply {
			val farbe = if (zu) SeitenFarben.flach() else farbe(halt.ort.sorte)
			setInt(R.id.halt, "setBackgroundColor", grund)
			setInt(R.id.halt_streifen, "setBackgroundColor", farbe)
			setInt(R.id.halt_kachel, "setColorFilter", farbe)
			setImageViewResource(R.id.halt_symbol, halt.ort.sorte.symbol)
			setInt(R.id.halt_symbol, "setColorFilter", Color.WHITE)
			text(R.id.halt_name, halt.ort.name, 29f * faktor, schrift)
			text(R.id.halt_lage, halt.lage, 23f * faktor, Farbstil.neben(nacht))
			text(R.id.halt_zeit, halt.zeit.text, 23f * faktor, ton(halt.zeit.ton, nacht))
			val km = Format.kilometer(halt.meter)
			text(R.id.halt_km, klein(km), SeitenAnsicht.passendeGroesse(km, 48f * faktor, 102f * faktor, Typeface.BOLD), schrift)
			text(R.id.halt_einheit, context.getString(R.string.halt_km), 20f * faktor, grau)
			setViewVisibility(R.id.halt_pfeil, if (halt.richtung == null) View.GONE else View.VISIBLE)
			halt.richtung?.let { setImageViewBitmap(R.id.halt_pfeil, pfeil(it, schrift)) }
			klick?.let { setOnClickPendingIntent(R.id.halt, it) }
		}
	}

	// Die Nachkommastelle ist kleiner als die Zahl davor
	private fun klein(zahl: String): CharSequence {
		val punkt = zahl.indexOf('.')
		if (punkt < 0) return zahl
		return SpannableString(zahl).apply { setSpan(RelativeSizeSpan(0.6f), punkt, zahl.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
	}

	private fun pfeil(richtung: Int, farbe: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888)
		Windkopf.pfeil(Canvas(bitmap), Farbe(0, farbe), 15f, 15f, 30f, richtung.toFloat())
		return bitmap
	}

	private fun farbe(sorte: Haltesorte): Int = when (sorte) {
		Haltesorte.CAFE -> Color.rgb(0x8A, 0x4B, 0x14)
		Haltesorte.BAECKER -> Color.rgb(0xB4, 0x53, 0x09)
		Haltesorte.WASSER -> Farbstil.BLAU
		Haltesorte.WC -> Color.rgb(0x5B, 0x4B, 0xB5)
		Haltesorte.MARKT -> Farbstil.GRUEN
	}

	private fun ton(ton: Zeitton, nacht: Boolean): Int = when (ton) {
		Zeitton.GRAU -> SeitenFarben.grau(nacht)
		Zeitton.GRUEN -> SeitenFarben.akkuSymbol(Akkustufe.VOLL, nacht)
		Zeitton.ORANGE -> if (nacht) SeitenFarben.ORANGE.hintergrund else Color.rgb(0xB4, 0x53, 0x09)
		Zeitton.ROT -> SeitenFarben.getrennt(nacht)
	}
}
