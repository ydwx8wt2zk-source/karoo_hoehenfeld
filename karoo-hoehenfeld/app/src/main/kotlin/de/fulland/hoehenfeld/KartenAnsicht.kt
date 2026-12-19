/*
 * Datei: KartenAnsicht.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 09:16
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

// Flaches Feld für die Kartenseite: links Tempo und Wind, rechts Ankunft, Sonnenuntergang und Strecke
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
		val verkleinern = min(1f, sqrt(MAX_PIXEL / (breite.toFloat() * hoehe)))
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

		links(context, canvas, werte.seite, wind, mitte, oben, s)
		rechts(context, canvas, werte, normal, nacht, mitte, b.toFloat(), oben, s)
		return bitmap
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
