/*
 * Datei: GeraeteAnsicht.kt
 * Version: 1.5.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Seite mit allen gekoppelten Geräten: oben, worum man sich kümmern muss, darunter der Rest in zwei Spalten, bei vielen in drei
object GeraeteAnsicht {
	private const val BASIS_BREITE = 480f
	private const val KARTE_HOEHE = 90f
	private const val LICHT_HOEHE = 90f
	private const val REIHE_MIN = 92f
	private const val REIHE_MAX = 118f
	private const val ZWEISPALTIG_BIS = 8
	private val NUMMER = Regex(" \\d{3,}$")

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
		for (geraet in warnungen.sortedByDescending { if (it.getrennt) Int.MAX_VALUE else it.stufe?.ordinal ?: 0 }) views.addView(R.id.geraete, warnung(context, geraet, kurz(geraet, zeilen), faktor))
		val spalten = spalten(gute.size, frei - kopfHoehe(zeilen))
		val reihen = gute.chunked(spalten)
		for (reihe in reihen) views.addView(R.id.geraete, reihe(context, reihe, spalten, zeilen, nacht, faktor))
		// Bei wenigen Geräten bleibt der Rest frei, statt die Kacheln zu strecken
		val platz = frei - kopfHoehe(zeilen)
		val leer = ((platz / REIHE_MAX).toInt() - reihen.size).coerceAtLeast(if (reihen.isEmpty()) 1 else 0)
		repeat(leer) { index -> views.addView(R.id.geraete, if (index == 0 && reihen.isNotEmpty()) abschluss(context, nacht) else RemoteViews(context.packageName, R.layout.row_leer)) }
		if (licht != null) views.addView(R.id.geraete, licht(context, licht, nacht, faktor, lichtKlick))
		return views
	}

	private fun dringend(geraet: GeraeteZeile): Boolean = geraet.getrennt || (geraet.aktuell && (geraet.stufe == Akkustufe.TIEF || geraet.stufe == Akkustufe.LEER))

	private fun kopfHoehe(zeilen: List<GeraeteZeile>): Float = zeilen.count(::dringend) * KARTE_HOEHE

	private fun reihen(anzahl: Int, spalten: Int): Int = (anzahl + spalten - 1) / spalten

	private fun spalten(anzahl: Int, platz: Float): Int = if (anzahl <= ZWEISPALTIG_BIS && reihen(anzahl, 2) * REIHE_MIN <= platz) 2 else 3

	// Die Nummer hinter dem Namen zählt nur, wenn es mehrere davon gibt
	private fun kurz(geraet: GeraeteZeile, alle: List<GeraeteZeile>): String {
		val name = geraet.name.replace(NUMMER, "")
		return if (alle.count { it.name.replace(NUMMER, "") == name } > 1) geraet.name else name
	}

	// Wird es zu eng, fallen zuerst die grauen Kacheln weg, danach die vollsten Akkus
	private fun kuerzen(geraete: List<GeraeteZeile>, hoehe: Float): List<GeraeteZeile> {
		var zeilen = geraete
		while (zeilen.size > 1) {
			if (kopfHoehe(zeilen) + reihen(zeilen.count { !dringend(it) }, 3) * REIHE_MIN <= hoehe) break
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

	private fun warnung(context: Context, geraet: GeraeteZeile, name: String, faktor: Float): RemoteViews {
		val farbe = if (geraet.stufe == Akkustufe.TIEF && !geraet.getrennt) Farbstil.ORANGE else Farbstil.ROT
		val schrift = Farbstil.auf(farbe)
		return RemoteViews(context.packageName, R.layout.karte_geraet).apply {
			setInt(R.id.karte_farbe, "setColorFilter", farbe)
			symbol(R.id.karte_symbol, voll(geraet.symbol), schrift)
			text(R.id.karte_name, name, 38f * faktor, schrift)
			text(R.id.karte_stand, geraet.text, 31f * faktor, schrift)
			symbol(R.id.karte_akku, if (geraet.getrennt) R.drawable.ic_access_point_off else geraet.stufe?.symbol ?: R.drawable.ic_akku_0, schrift)
		}
	}

	private fun licht(context: Context, licht: Lichtstand, nacht: Boolean, faktor: Float, klick: PendingIntent?): RemoteViews {
		val farbe = if (licht.an) Farbstil.ORANGE else if (nacht) Farbstil.taste(true) else Farbstil.dunkel(false)
		val schrift = Farbstil.auf(farbe)
		return RemoteViews(context.packageName, R.layout.karte_licht).apply {
			setInt(R.id.karte_farbe, "setColorFilter", farbe)
			symbol(R.id.karte_symbol, if (licht.an) R.drawable.ic_bulb else R.drawable.ic_bulb_off, schrift)
			text(R.id.karte_name, "Rücklicht", 38f * faktor, schrift)
			text(R.id.karte_stand, SchnellAnsicht.licht(licht), 31f * faktor, schrift)
			setViewVisibility(R.id.karte_akku, View.GONE)
			klick?.let { setOnClickPendingIntent(R.id.karte_flaeche, it) }
		}
	}

	private fun voll(symbol: Int): Int = when (symbol) {
		R.drawable.ic_heart -> R.drawable.ic_heart_filled
		R.drawable.ic_bolt -> R.drawable.ic_bolt_filled
		else -> symbol
	}

	private fun reihe(context: Context, geraete: List<GeraeteZeile>, spalten: Int, alle: List<GeraeteZeile>, nacht: Boolean, faktor: Float): RemoteViews {
		return RemoteViews(context.packageName, R.layout.tastenreihe).apply {
			setInt(R.id.reihe, "setBackgroundColor", Farbstil.linie(nacht))
			removeAllViews(R.id.reihe)
			geraete.forEachIndexed { index, geraet -> addView(R.id.reihe, kachel(context, geraet, kurz(geraet, alle), spalten, nacht, faktor).apply { if (index == spalten - 1) ohneRand() }) }
			for (index in geraete.size until spalten) addView(R.id.reihe, leer(context, nacht).apply { if (index == spalten - 1) ohneRand() })
		}
	}

	// Leere Zelle ohne Symbole, nur mit den Linien
	private fun leer(context: Context, nacht: Boolean): RemoteViews = RemoteViews(context.packageName, R.layout.kachel_geraet).apply { setInt(R.id.kachel_flaeche, "setBackgroundColor", Farbstil.grund(nacht)) }

	// Freie Fläche mit der Linie unter der letzten Reihe
	private fun abschluss(context: Context, nacht: Boolean): RemoteViews = RemoteViews(context.packageName, R.layout.tastenreihe).apply {
		setInt(R.id.reihe, "setBackgroundColor", Farbstil.linie(nacht))
		removeAllViews(R.id.reihe)
		addView(R.id.reihe, leer(context, nacht).apply { ohneRand() })
	}

	// Am rechten Rand braucht es keine Linie
	private fun RemoteViews.ohneRand() = setViewPadding(R.id.kachel, 0, 2, 0, 0)

	private fun kachel(context: Context, geraet: GeraeteZeile, name: String, spalten: Int, nacht: Boolean, faktor: Float): RemoteViews {
		val grau = SeitenFarben.grau(nacht)
		val schrift = if (geraet.aktuell) Farbstil.schrift(nacht) else grau
		val (groesse, breite) = if (spalten == 2) 32f to 206f else 25f to 126f
		return RemoteViews(context.packageName, R.layout.kachel_geraet).apply {
			setInt(R.id.kachel_flaeche, "setBackgroundColor", Farbstil.grund(nacht))
			symbol(R.id.kachel_symbol, geraet.symbol, if (geraet.aktuell) Farbstil.neben(nacht) else grau)
			symbol(R.id.kachel_akku, geraet.stufe?.symbol ?: R.drawable.ic_akku_0, if (geraet.aktuell && geraet.stufe != null) SeitenFarben.akkuSymbol(geraet.stufe, nacht) else grau)
			text(R.id.kachel_name, name, SeitenAnsicht.passendeGroesse(name, groesse * faktor, breite * faktor, Typeface.BOLD).coerceAtLeast(20f * faktor), schrift)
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
