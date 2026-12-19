/*
 * Datei: KartenAnsicht.kt
 * Version: 1.4.0
 * Geändert: 19.12.2026 13:25
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class KartenWerte(val seite: SeitenWerte, val ankunft: String, val sonnenuntergang: String, val ankunftImDunkeln: Boolean)

// Feld für die Kartenseite: links Tempo und Wind, rechts Ankunft, Sonnenuntergang und Strecke.
// Ist genug Höhe da, kommt darunter eine Zeile mit Puls, Watt, Steigung und restlichen Höhenmetern dazu.
object KartenAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 120f
	private const val KOPF_HOEHE = 126f
	private const val ZUSATZ_HOEHE = 212f
	private const val ZUSATZ_AB = 0.36f
	private const val MAX_PIXEL = 110_000f

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: KartenWerte, nacht: Boolean, abbiegen: Abbiegehinweis? = null): RemoteViews {
		return RemoteViews(context.packageName, R.layout.field_karte).apply {
			setImageViewBitmap(R.id.karte, zeichnen(context, breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), werte, nacht, abbiegen))
		}
	}

	private fun zeichnen(context: Context, breite: Int, hoehe: Int, werte: KartenWerte, nacht: Boolean, abbiegen: Abbiegehinweis?): Bitmap {
		// Große Felder kleiner zeichnen, damit die Übertragung zum Karoo klein bleibt
		val verkleinern = min(1f, sqrt(MAX_PIXEL / (breite.toFloat() * hoehe)))
		val b = (breite * verkleinern).roundToInt().coerceAtLeast(1)
		val h = (hoehe * verkleinern).roundToInt().coerceAtLeast(1)
		val bitmap = Bitmap.createBitmap(b, h, Bitmap.Config.RGB_565)
		val canvas = Canvas(bitmap)
		val normal = SeitenFarben.normal(nacht)
		val wind = SeitenFarben.wind(werte.seite.gegenwind?.roundToInt()) ?: normal
		val zusatz = hoehe.toFloat() / breite >= ZUSATZ_AB
		val s = min(b / BASIS_BREITE, h / if (zusatz) ZUSATZ_HOEHE else BASIS_HOEHE)
		val kopf = if (zusatz) h * KOPF_HOEHE / ZUSATZ_HOEHE else h.toFloat()
		val oben = (kopf - BASIS_HOEHE * s) / 2f
		val mitte = b / 2f

		canvas.drawColor(normal.hintergrund)
		val flaeche = Paint().apply { color = wind.hintergrund }
		canvas.drawRect(0f, 0f, mitte, kopf, flaeche)
		flaeche.color = SeitenFarben.linie(nacht)
		canvas.drawRect(mitte - s, 0f, mitte + s, kopf, flaeche)

		links(context, canvas, werte.seite, wind, mitte, oben, s)
		rechts(context, canvas, werte, normal, nacht, mitte, b.toFloat(), oben, s)
		if (abbiegen != null) {
			if (zusatz) {
				AbbiegeAnsicht.malen(context, canvas, kopf, b.toFloat(), h.toFloat(), abbiegen)
			} else {
				AbbiegeAnsicht.halb(context, canvas, mitte, b.toFloat(), h.toFloat(), abbiegen)
			}
			return bitmap
		}
		if (zusatz) zusatzzeile(context, canvas, werte.seite, normal, nacht, kopf, b.toFloat(), h.toFloat(), s)
		return bitmap
	}

	// Ohne Text kommen keine Daten, abgerissen färbt das Symbol rot
	private class Feld(val icon: Int, val titel: String, val text: String?, val farbe: Farbe?, val abgerissen: Boolean = false)

	private fun zusatzzeile(context: Context, canvas: Canvas, w: SeitenWerte, normal: Farbe, nacht: Boolean, oben: Float, breite: Float, hoehe: Float, s: Float) {
		val felder = listOf(
			if (Bereich.PULS in w.getrennt || Bereich.PULS in w.aus) Feld(R.drawable.ic_heart, "Puls", null, null, Bereich.PULS in w.getrennt) else Feld(R.drawable.ic_heart, "Puls", Format.ganz(w.puls), SeitenFarben.zone(w.puls?.roundToInt(), w.pulsZonen)),
			if (Bereich.LEISTUNG in w.getrennt || Bereich.LEISTUNG in w.aus) Feld(R.drawable.ic_bolt, "Watt", null, null, Bereich.LEISTUNG in w.getrennt) else Feld(R.drawable.ic_bolt, "Watt", Format.ganz(w.watt), SeitenFarben.zone(w.watt?.roundToInt(), w.wattZonen)),
			Feld(R.drawable.ic_percentage, "Steigung", Format.dezimal(w.steigung), SeitenFarben.steigung(w.steigung)),
			Feld(R.drawable.ic_flag, "Rest Hm", Format.ganz(w.restAnstieg), null),
		)
		val linie = Paint().apply { color = SeitenFarben.linie(nacht) }
		canvas.drawRect(0f, oben, breite, hoehe, linie)

		val start = oben + 2f * s
		val mitteY = (start + hoehe) / 2f
		val zellBreite = breite / felder.size
		felder.forEachIndexed { index, feld ->
			val farbe = feld.farbe ?: normal
			val links = index * zellBreite + if (index == 0) 0f else s
			val rechts = (index + 1) * zellBreite - if (index == felder.lastIndex) 0f else s
			canvas.drawRect(links, start, rechts, hoehe, Paint().apply { color = farbe.hintergrund })

			val mitteX = (links + rechts) / 2f
			val titel = Windkopf.schrift(farbe, Typeface.NORMAL)
			titel.textSize = 17f * s
			Windkopf.einpassen(titel, feld.titel, rechts - links - 30f * s)
			val titelStart = mitteX - (titel.measureText(feld.titel) + 21f * s) / 2f
			Windkopf.symbol(context, canvas, feld.icon, farbe, titelStart + 9f * s, mitteY - 25f * s, 18f * s)
			canvas.drawText(feld.titel, titelStart + 21f * s, mitteY - 19f * s, titel)

			if (feld.text == null) {
				val symbolFarbe = Farbe(farbe.hintergrund, if (feld.abgerissen) SeitenFarben.getrennt(nacht) else SeitenFarben.grau(nacht))
				Windkopf.symbol(context, canvas, R.drawable.ic_access_point_off, symbolFarbe, mitteX, mitteY + 10f * s, 42f * s)
				return@forEachIndexed
			}
			val wert = Windkopf.schrift(farbe, Typeface.BOLD)
			wert.textSize = 46f * s
			Windkopf.einpassen(wert, feld.text, rechts - links - 12f * s)
			canvas.drawText(feld.text, mitteX - wert.measureText(feld.text) / 2f, mitteY + 25f * s, wert)
		}
	}

	private fun links(context: Context, canvas: Canvas, werte: SeitenWerte, farbe: Farbe, mitte: Float, oben: Float, s: Float) {
		val rand = 12f * s
		val fett = Windkopf.schrift(farbe, Typeface.BOLD)
		val schmal = Windkopf.schrift(farbe, Typeface.NORMAL)

		val tempo = Format.dezimal(werte.geschwindigkeit?.times(3.6))
		fett.textSize = 82f * s
		Windkopf.einpassen(fett, tempo, mitte - 84f * s)
		canvas.drawText(tempo, rand, oben + 70f * s, fett)
		if (werte.windrichtung != null) {
			Windkopf.pfeil(canvas, farbe, mitte - 36f * s, oben + 41f * s, 66f * s, werte.windrichtung.toFloat())
		}

		val gegenwind = werte.gegenwind?.roundToInt()
		val anteil = when {
			gegenwind == null -> Format.LEER
			gegenwind > 0 -> "−$gegenwind"
			gegenwind < 0 -> "+${abs(gegenwind)}"
			else -> "0"
		}
		fett.textSize = 32f * s
		canvas.drawText(anteil, rand, oben + 108f * s, fett)
		val temperatur = werte.temperatur?.let { "${Format.ganz(it)}°" } ?: Format.LEER
		val start = mitte - rand - fett.measureText(temperatur)
		canvas.drawText(temperatur, start, oben + 108f * s, fett)
		Windkopf.symbol(context, canvas, R.drawable.ic_temperature, farbe, start - 14f * s, oben + 97f * s, 28f * s)
	}

	private fun rechts(context: Context, canvas: Canvas, werte: KartenWerte, farbe: Farbe, nacht: Boolean, mitte: Float, breite: Float, oben: Float, s: Float) {
		val rand = 12f * s
		val fett = Windkopf.schrift(farbe, Typeface.BOLD)
		val schmal = Windkopf.schrift(farbe, Typeface.NORMAL)

		// Sonnenuntergang, farbig bei Ankunft im Dunkeln
		val sonne = if (werte.ankunftImDunkeln) farbe.copy(schrift = SeitenFarben.warnung(nacht)) else farbe
		val sonneSchrift = Windkopf.schrift(sonne, Typeface.BOLD)
		sonneSchrift.textSize = 25f * s
		val sonneBreite = maxOf(sonneSchrift.measureText(werte.sonnenuntergang), 36f * s)
		val sonneMitte = breite - rand - sonneBreite / 2f
		Windkopf.symbol(context, canvas, R.drawable.ic_sunset_2, sonne, sonneMitte, oben + 24f * s, 36f * s)
		canvas.drawText(werte.sonnenuntergang, sonneMitte - sonneSchrift.measureText(werte.sonnenuntergang) / 2f, oben + 68f * s, sonneSchrift)

		// Ankunft als Uhrzeit, Pausen eingerechnet
		Windkopf.symbol(context, canvas, R.drawable.ic_clock_pin, farbe, mitte + rand + 9f * s, oben + 16f * s, 18f * s)
		schmal.textSize = 17f * s
		canvas.drawText("Ankunft", mitte + rand + 21f * s, oben + 22f * s, schmal)
		fett.textSize = 52f * s
		Windkopf.einpassen(fett, werte.ankunft, breite - mitte - 3 * rand - sonneBreite)
		canvas.drawText(werte.ankunft, mitte + rand, oben + 68f * s, fett)

		// Strecke und Rest in Kilometern
		val halb = (breite - mitte) / 2f
		strecke(context, canvas, R.drawable.ic_route, Format.kilometer(werte.seite.strecke), farbe, mitte + rand, halb - rand, oben, s)
		strecke(context, canvas, R.drawable.ic_flag, Format.kilometer(werte.seite.restStrecke), farbe, mitte + halb + rand / 2f, halb - rand, oben, s)
	}

	private fun strecke(context: Context, canvas: Canvas, icon: Int, text: String, farbe: Farbe, x: Float, breite: Float, oben: Float, s: Float) {
		val fett = Windkopf.schrift(farbe, Typeface.BOLD)
		fett.textSize = 32f * s
		Windkopf.einpassen(fett, text, breite - 30f * s)
		Windkopf.symbol(context, canvas, icon, farbe, x + 12f * s, oben + 97f * s, 24f * s)
		canvas.drawText(text, x + 28f * s, oben + 108f * s, fett)
	}
}
