/*
 * Datei: GeraeteAnsicht.kt
 * Version: 1.4.0
 * Geändert: 20.12.2026 08:51
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Seite mit allen gekoppelten Geräten: oben, worum man sich kümmern muss, darunter der Rest als kleine Kacheln
object GeraeteAnsicht {
	private const val BASIS_BREITE = 480f
	private const val TITEL_HOEHE = 48f
	private const val KARTE_HOEHE = 80f
	private const val LICHT_HOEHE = 96f
	private const val REIHE_MIN = 92f
	private const val REIHE_MAX = 118f
	private const val SPALTEN = 3

	fun bauen(context: Context, breite: Int, hoehe: Int, karoo: Double?, geraete: List<GeraeteZeile>, nacht: Boolean, licht: Lichtstand? = null, lichtKlick: PendingIntent? = null): RemoteViews {
		val faktor = min(breite / BASIS_BREITE, 1.2f)
		val frei = hoehe / faktor - if (licht == null) 0f else LICHT_HOEHE
		val prozent = karoo?.takeIf { it.isFinite() }?.roundToInt()
		val eigen = GeraeteZeile(Bereich.WEITERE, prozent?.let { "Karoo $it %" } ?: "Karoo", R.drawable.ic_device_mobile, prozent?.let(::stufe), prozent != null, prozent?.let { stufe(it).text }.orEmpty())
		val zeilen = kuerzen(listOf(eigen) + geraete, frei)
		val (warnungen, gute) = zeilen.partition(::dringend)

		val views = RemoteViews(context.packageName, R.layout.field_geraete)
		views.setInt(R.id.geraete, "setBackgroundColor", Farbstil.grund(nacht))
		views.removeAllViews(R.id.geraete)
		if (warnungen.isNotEmpty()) {
			views.addView(R.id.geraete, titel(context, if (warnungen.any { it.getrennt }) "Bitte prüfen" else "Bald laden", nacht, faktor))
			for (geraet in warnungen.sortedByDescending { if (it.getrennt) Int.MAX_VALUE else it.stufe?.ordinal ?: 0 }) views.addView(R.id.geraete, warnung(context, geraet, faktor))
		}
		if (gute.isNotEmpty()) {
			views.addView(R.id.geraete, titel(context, if (warnungen.isEmpty()) "Alles gut" else "Die anderen", nacht, faktor))
			val reihen = gute.chunked(SPALTEN)
			for (reihe in reihen) views.addView(R.id.geraete, reihe(context, reihe, nacht, faktor))
			// Bei wenigen Geräten bleibt der Rest frei, statt die Kacheln zu strecken
			val platz = frei - kopfHoehe(zeilen)
			repeat(((platz / REIHE_MAX).toInt() - reihen.size).coerceAtLeast(0)) { views.addView(R.id.geraete, RemoteViews(context.packageName, R.layout.row_leer)) }
		} else {
			views.addView(R.id.geraete, RemoteViews(context.packageName, R.layout.row_leer))
		}
		if (licht != null) views.addView(R.id.geraete, licht(context, licht, nacht, faktor, lichtKlick))
		return views
	}

	private fun dringend(geraet: GeraeteZeile): Boolean = geraet.getrennt || (geraet.aktuell && (geraet.stufe == Akkustufe.TIEF || geraet.stufe == Akkustufe.LEER))

	private fun kopfHoehe(zeilen: List<GeraeteZeile>): Float {
		val warnungen = zeilen.count(::dringend)
		return (if (warnungen > 0) TITEL_HOEHE + warnungen * KARTE_HOEHE else 0f) + if (warnungen < zeilen.size) TITEL_HOEHE else 0f
	}

	// Wird es zu eng, fallen zuerst die grauen Kacheln weg, danach die vollsten Akkus
	private fun kuerzen(geraete: List<GeraeteZeile>, hoehe: Float): List<GeraeteZeile> {
		var zeilen = geraete
		while (zeilen.size > 1) {
			val reihen = (zeilen.count { !dringend(it) } + SPALTEN - 1) / SPALTEN
			if (kopfHoehe(zeilen) + reihen * REIHE_MIN <= hoehe) break
			val weg = zeilen.lastOrNull { !it.aktuell && !it.getrennt } ?: zeilen.filterNot(::dringend).minByOrNull { it.stufe?.ordinal ?: 0 } ?: zeilen.last()
			zeilen = zeilen.filterNot { it === weg }
		}
		return zeilen
	}

	private fun RemoteViews.text(id: Int, text: String, groesse: Float, farbe: Int) {
		setTextViewText(id, text)
		setTextColor(id, farbe)
		setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}

	private fun RemoteViews.symbol(id: Int, symbol: Int, farbe: Int) {
		setImageViewResource(id, symbol)
		setInt(id, "setColorFilter", farbe)
	}

	private fun titel(context: Context, text: String, nacht: Boolean, faktor: Float): RemoteViews {
		return RemoteViews(context.packageName, R.layout.row_bereich).apply { text(R.id.bereich, text, 27f * faktor, Farbstil.schrift(nacht)) }
	}

	private fun warnung(context: Context, geraet: GeraeteZeile, faktor: Float): RemoteViews {
		val farbe = if (geraet.stufe == Akkustufe.TIEF && !geraet.getrennt) Farbstil.ORANGE else Farbstil.ROT
		val schrift = Farbstil.auf(farbe)
		return RemoteViews(context.packageName, R.layout.karte_geraet).apply {
			setInt(R.id.karte_farbe, "setColorFilter", farbe)
			symbol(R.id.karte_symbol, geraet.symbol, schrift)
			text(R.id.karte_name, geraet.name, 32f * faktor, schrift)
			text(R.id.karte_stand, geraet.text, 25f * faktor, schrift)
			symbol(R.id.karte_akku, if (geraet.getrennt) R.drawable.ic_access_point_off else geraet.stufe?.symbol ?: R.drawable.ic_akku_0, schrift)
		}
	}

	private fun licht(context: Context, licht: Lichtstand, nacht: Boolean, faktor: Float, klick: PendingIntent?): RemoteViews {
		val farbe = if (licht.an) Farbstil.ORANGE else if (nacht) Farbstil.taste(true) else Farbstil.dunkel(false)
		val schrift = Farbstil.auf(farbe)
		return RemoteViews(context.packageName, R.layout.karte_licht).apply {
			setInt(R.id.karte_farbe, "setColorFilter", farbe)
			symbol(R.id.karte_symbol, if (licht.an) R.drawable.ic_bulb else R.drawable.ic_bulb_off, schrift)
			text(R.id.karte_name, "Rücklicht", 32f * faktor, schrift)
			text(R.id.karte_stand, SchnellAnsicht.licht(licht), 25f * faktor, schrift)
			setViewVisibility(R.id.karte_akku, View.GONE)
			klick?.let { setOnClickPendingIntent(R.id.karte_flaeche, it) }
		}
	}

	private fun reihe(context: Context, geraete: List<GeraeteZeile>, nacht: Boolean, faktor: Float): RemoteViews {
		return RemoteViews(context.packageName, R.layout.tastenreihe).apply {
			removeAllViews(R.id.reihe)
			for (geraet in geraete) addView(R.id.reihe, kachel(context, geraet, nacht, faktor))
			repeat(SPALTEN - geraete.size) { addView(R.id.reihe, RemoteViews(context.packageName, R.layout.kachel_leer)) }
		}
	}

	private fun kachel(context: Context, geraet: GeraeteZeile, nacht: Boolean, faktor: Float): RemoteViews {
		val grau = SeitenFarben.grau(nacht)
		val schrift = if (geraet.aktuell) Farbstil.schrift(nacht) else grau
		return RemoteViews(context.packageName, R.layout.kachel_geraet).apply {
			setInt(R.id.kachel_farbe, "setColorFilter", Farbstil.kachel(nacht))
			symbol(R.id.kachel_symbol, geraet.symbol, schrift)
			symbol(R.id.kachel_akku, geraet.stufe?.symbol ?: R.drawable.ic_akku_0, if (geraet.aktuell && geraet.stufe != null) SeitenFarben.akkuSymbol(geraet.stufe, nacht) else grau)
			text(R.id.kachel_name, geraet.name, SeitenAnsicht.passendeGroesse(geraet.name, 22f * faktor, 136f * faktor, Typeface.BOLD).coerceAtLeast(17f * faktor), schrift)
		}
	}

	private fun stufe(prozent: Int): Akkustufe = when {
		prozent > 95 -> Akkustufe.VOLL
		prozent > 70 -> Akkustufe.GUT
		prozent > 30 -> Akkustufe.OK
		prozent > 15 -> Akkustufe.TIEF
		else -> Akkustufe.LEER
	}
}
