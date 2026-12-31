/*
 * Datei: KartenAnsicht.kt
 * Version: 1.6.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class KartenWerte(val seite: SeitenWerte, val ankunft: String, val sonnenuntergang: String, val ankunftImDunkeln: Boolean)

// Feld für die Kartenseite: links Tempo und Wind, rechts Ankunft und Rest. Der Sonnenuntergang erscheint nur, wenn es vor dem Ziel dunkel wird.
// Ist genug Höhe da, kommt darunter eine Zeile mit Puls, Watt, Steigung und restlichen Höhenmetern dazu.
object KartenAnsicht {
	private const val BASIS_BREITE = 480f
	private const val KOPF_HOEHE = 120f
	private const val BASIS_HOEHE = 206f
	private const val ZUSATZ_AB = 0.36f
	private val ABEND = Color.rgb(0x4B, 0x2E, 0x9E)
	private const val MAX_PIXEL = 110_000f

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: KartenWerte, nacht: Boolean, abbiegen: Abbiegehinweis? = null): RemoteViews {
		return RemoteViews(context.packageName, R.layout.field_karte).apply {
			setImageViewBitmap(R.id.karte, zeichnen(context, breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), werte, nacht, abbiegen))
		}
	}

	private fun zeichnen(context: Context, breite: Int, hoehe: Int, werte: KartenWerte, nacht: Boolean, abbiegen: Abbiegehinweis?): Bitmap {
		// Große Felder kleiner zeichnen, damit die Übertragung zum Karoo klein bleibt
		val verkleinern = min(1f, sqrt(MAX_PIXEL / (breite.toFloat() * hoehe)))
		val zusatz = hoehe.toFloat() / breite >= ZUSATZ_AB
		val faktor = min(breite / BASIS_BREITE, hoehe / if (zusatz) BASIS_HOEHE else KOPF_HOEHE)
		val b = breite / faktor
		val h = hoehe / faktor
		val kopf = if (zusatz) h * 122f / BASIS_HOEHE else h
		val maler = Maler(context, nacht, faktor * verkleinern)
		return maler.bild(b, h, Farbstil.grund(nacht)) {
			maler.verlauf(this, 0f, 0f, b / 2, kopf, Farbstil.wind(werte.seite.gegenwind?.roundToInt(), nacht))
			val oben = (kopf - KOPF_HOEHE) / 2
			links(maler, this, werte.seite, b / 2, oben)
			if (abbiegen != null && !zusatz) {
				AbbiegeAnsicht.halb(context, this, b / 2, b, h, abbiegen)
				return@bild
			}
			rechts(maler, this, werte, b / 2, b, oben)
			if (abbiegen != null) {
				AbbiegeAnsicht.malen(context, this, kopf, b, h, abbiegen)
			} else if (zusatz) {
				zusatzzeile(maler, this, werte.seite, kopf, b, h)
			}
		}
	}

	// Ohne Text kommen keine Daten, abgerissen färbt das Symbol rot
	private class Feld(val symbol: Int, val einheit: String, val text: String?, val flaeche: Int? = null, val ton: Int? = null, val abgerissen: Boolean = false)

	// Farbig wird es erst ab der Schwelle und bei Steigung
	private fun zusatzzeile(maler: Maler, canvas: Canvas, w: SeitenWerte, oben: Float, breite: Float, unten: Float) {
		val nacht = maler.nacht
		fun messwert(bereich: Bereich, symbol: Int, einheit: String, wert: Double?, zonen: List<Int>): Feld {
			if (bereich in w.getrennt || bereich in w.aus) return Feld(symbol, einheit, null, abgerissen = bereich in w.getrennt)
			val farbe = Zonen.lage(wert, zonen, 0.0)?.zone?.takeIf { it >= FarbAnsicht.SCHWELLENZONE }?.let { Farbstil.zone(it, zonen.size) }
			return Feld(symbol, einheit, Format.ganz(wert), farbe?.let { Farbstil.zart(it, nacht, 2f) }, farbe)
		}
		val steigung = SeitenFarben.steigung(w.steigung)
		val felder = listOf(
			messwert(Bereich.PULS, R.drawable.ic_heart_filled, "BPM", w.puls, w.pulsZonen),
			messwert(Bereich.LEISTUNG, R.drawable.ic_bolt_filled, "W", w.watt, w.wattZonen),
			Feld(R.drawable.ic_percentage, "", Format.dezimal(w.steigung), steigung?.hintergrund),
			Feld(R.drawable.ic_mountain, "Hm", Format.ganz(w.restAnstieg)),
		)
		val zelle = breite / felder.size
		felder.forEachIndexed { index, feld ->
			val x = index * zelle
			val schrift = if (index == 2 && steigung != null) steigung.schrift else Farbstil.schrift(nacht)
			val neben = if (index == 2 && steigung != null) steigung.schrift else Farbstil.neben(nacht)
			feld.flaeche?.let { maler.kasten(canvas, x, oben, zelle, unten - oben, it) }
			val grundlinie = unten - 10f - (unten - oben - 84f).coerceAtLeast(0f) / 4
			maler.symbol(canvas, feld.symbol, x + 19f, oben + 18f, 25f, feld.ton ?: if (index < 2) SeitenFarben.grau(nacht) else neben)
			maler.wort(canvas, feld.einheit, x + zelle / 2 + 8f, oben + 26f, 21f, neben)
			if (feld.text == null) {
				maler.symbol(canvas, R.drawable.ic_access_point_off, x + zelle / 2, grundlinie - 20f, 42f, if (feld.abgerissen) SeitenFarben.getrennt(nacht) else SeitenFarben.grau(nacht))
			} else {
				maler.zahl(canvas, feld.text, x + zelle / 2, grundlinie, 56f, schrift, zelle - 12f)
			}
			if (index > 0) maler.kasten(canvas, x - 1f, oben, 2f, unten - oben, Farbstil.linie(nacht))
		}
		maler.kasten(canvas, 0f, oben - 1f, breite, 2f, Farbstil.linie(nacht))
	}

	private fun links(maler: Maler, canvas: Canvas, werte: SeitenWerte, mitte: Float, oben: Float) {
		maler.zahl(canvas, Format.dezimal(werte.geschwindigkeit?.times(3.6)), 12f, oben + 72f, 82f, Color.WHITE, mitte - 84f, Paint.Align.LEFT, 0.5f)
		werte.windrichtung?.let { Windkopf.pfeil(canvas, Farbe(0, Color.WHITE), mitte - 38f, oben + 43f, 66f, it.toFloat()) }
		val gegenwind = werte.gegenwind?.roundToInt()
		val anteil = when {
			gegenwind == null -> Format.LEER
			gegenwind > 0 -> "−$gegenwind"
			gegenwind < 0 -> "+${abs(gegenwind)}"
			else -> "0"
		}
		maler.symbol(canvas, R.drawable.ic_wind, 25f, oben + 99f, 27f, Color.WHITE)
		maler.wort(canvas, anteil, 44f, oben + 110f, 31f, Color.WHITE, lage = Paint.Align.LEFT)
		val breite = maler.zahl(canvas, werte.temperatur?.let { "${Format.ganz(it)}°" } ?: Format.LEER, mitte - 12f, oben + 110f, 31f, Color.WHITE, lage = Paint.Align.RIGHT)
		maler.symbol(canvas, R.drawable.ic_temperature, mitte - 27f - breite, oben + 99f, 27f, Color.WHITE)
	}

	private fun rechts(maler: Maler, canvas: Canvas, werte: KartenWerte, mitte: Float, breite: Float, oben: Float) {
		val dunkel = werte.ankunftImDunkeln
		val schrift = if (dunkel) Color.WHITE else Farbstil.schrift(maler.nacht)
		val neben = if (dunkel) Color.WHITE else Farbstil.neben(maler.nacht)
		if (dunkel) maler.kasten(canvas, mitte, 0f, breite - mitte, KOPF_HOEHE + 2 * oben, ABEND)
		// Ankunft als Uhrzeit, Pausen eingerechnet
		maler.symbol(canvas, R.drawable.ic_clock_pin, mitte + 25f, oben + 30f, 32f, neben)
		maler.wort(canvas, werte.ankunft, breite - 12f, oben + 66f, 64f, schrift, maxBreite = breite - mitte - 60f, lage = Paint.Align.RIGHT)
		// Ohne Route stehen hier die gefahrenen Kilometer
		val rest = werte.seite.restStrecke
		val symbol = if (rest == null) R.drawable.ic_route else R.drawable.ic_flag
		val kilometer = Format.kilometer(rest ?: werte.seite.strecke)
		if (dunkel) {
			maler.symbol(canvas, R.drawable.ic_sunset_2, mitte + 25f, oben + 98f, 30f, neben)
			maler.wort(canvas, werte.sonnenuntergang, mitte + 45f, oben + 109f, 30f, schrift, maxBreite = 80f, lage = Paint.Align.LEFT)
			val weite = maler.zahl(canvas, kilometer, breite - 12f, oben + 109f, 32f, schrift, 74f, Paint.Align.RIGHT)
			maler.symbol(canvas, symbol, breite - 28f - weite, oben + 98f, 26f, neben)
			return
		}
		maler.kasten(canvas, mitte, oben + 77f, breite - mitte, 2f, Farbstil.linie(maler.nacht))
		maler.symbol(canvas, symbol, mitte + 25f, oben + 99f, 30f, neben)
		maler.wort(canvas, "km", breite - 12f, oben + 112f, 24f, schrift, lage = Paint.Align.RIGHT)
		maler.zahl(canvas, kilometer, breite - 20f - maler.breite("km", 24f), oben + 112f, 40f, schrift, 130f, Paint.Align.RIGHT)
	}
}
