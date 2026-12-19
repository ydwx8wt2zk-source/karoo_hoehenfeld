/*
 * Datei: KartenAnsicht.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 08:59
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

data class KartenWerte(val seite: SeitenWerte, val ankunft: String)

// Flaches Feld für die Kartenseite: links Tempo und Wind, rechts Ankunft und Strecke
object KartenAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 120f
	private const val MAX_PIXEL = 100_000f

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: KartenWerte, nacht: Boolean): RemoteViews {
		return RemoteViews(context.packageName, R.layout.field_karte).apply {
			setImageViewBitmap(R.id.karte, zeichnen(context, breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), werte, nacht))
		}
	}

	private fun zeichnen(context: Context, breite: Int, hoehe: Int, werte: KartenWerte, nacht: Boolean): Bitmap {
		// Große Felder kleiner zeichnen, damit die Übertragung zum Karoo klein bleibt
		val verkleinern = min(1f, kotlin.math.sqrt(MAX_PIXEL / (breite.toFloat() * hoehe)))
		val b = (breite * verkleinern).roundToInt().coerceAtLeast(1)
		val h = (hoehe * verkleinern).roundToInt().coerceAtLeast(1)
		val bitmap = Bitmap.createBitmap(b, h, Bitmap.Config.RGB_565)
		val canvas = Canvas(bitmap)
		val normal = SeitenFarben.normal(nacht)
		val wind = SeitenFarben.wind(werte.seite.gegenwind?.roundToInt()) ?: normal
		val s = min(b / BASIS_BREITE, h / BASIS_HOEHE)
		val oben = (h - BASIS_HOEHE * s) / 2f
		val mitte = b / 2f

		canvas.drawColor(normal.hintergrund)
		val flaeche = Paint().apply { color = wind.hintergrund }
		canvas.drawRect(0f, 0f, mitte, h.toFloat(), flaeche)
		flaeche.color = SeitenFarben.linie(nacht)
		canvas.drawRect(mitte - s, 0f, mitte + s, h.toFloat(), flaeche)

		links(canvas, werte.seite, wind, mitte, oben, s)
		rechts(context, canvas, werte, normal, mitte, b.toFloat(), oben, s)
		return bitmap
	}

	private fun links(canvas: Canvas, werte: SeitenWerte, farbe: Farbe, mitte: Float, oben: Float, s: Float) {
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
		if (werte.wind != null) {
			val text = "Wind ${werte.wind.roundToInt()}" + (werte.boeen?.let { "–${it.roundToInt()}" } ?: "")
			schmal.textSize = 24f * s
			Windkopf.einpassen(schmal, text, mitte - 3 * rand - fett.measureText(anteil))
			canvas.drawText(text, mitte - rand - schmal.measureText(text), oben + 107f * s, schmal)
		}
	}

	private fun rechts(context: Context, canvas: Canvas, werte: KartenWerte, farbe: Farbe, mitte: Float, breite: Float, oben: Float, s: Float) {
		val rand = 12f * s
		val fett = Windkopf.schrift(farbe, Typeface.BOLD)
		val schmal = Windkopf.schrift(farbe, Typeface.NORMAL)

		// Ankunft mit Pausen
		Windkopf.symbol(context, canvas, R.drawable.ic_clock_pin, farbe, mitte + rand + 15f * s, oben + 29f * s, 30f * s)
		schmal.textSize = 17f * s
		canvas.drawText("Ankunft", mitte + rand, oben + 66f * s, schmal)
		fett.textSize = 62f * s
		Windkopf.einpassen(fett, werte.ankunft, breite - mitte - 3 * rand - schmal.measureText("Ankunft"))
		canvas.drawText(werte.ankunft, breite - rand - fett.measureText(werte.ankunft), oben + 64f * s, fett)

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
