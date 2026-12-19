/*
 * Datei: AbbiegeAnsicht.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 10:41
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.min

// Gelber Streifen mit Pfeil, Entfernung und den Werten nach der Kurve
object AbbiegeAnsicht {
	private const val BASIS_BREITE = 480f

	fun bild(context: Context, breite: Int, hoehe: Int, hinweis: Abbiegehinweis): Bitmap {
		val bitmap = Bitmap.createBitmap(breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), Bitmap.Config.RGB_565)
		malen(context, Canvas(bitmap), 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), hinweis)
		return bitmap
	}

	fun malen(context: Context, canvas: Canvas, oben: Float, breite: Float, unten: Float, hinweis: Abbiegehinweis) {
		val farbe = SeitenFarben.GELB
		canvas.drawRect(0f, oben, breite, unten, Paint().apply { color = farbe.hintergrund })
		val hoehe = unten - oben
		if (hoehe / breite < 0.24f) {
			klein(context, canvas, (oben + unten) / 2f, breite, min(breite / BASIS_BREITE, hoehe / 78f), farbe, hinweis)
		} else {
			gross(context, canvas, oben + hoehe / 2f, breite, min(breite / BASIS_BREITE, hoehe / 148f), farbe, hinweis)
		}
		val balken = hoehe * 0.06f
		val paint = Paint().apply { color = Color.argb(0x28, 0, 0, 0) }
		canvas.drawRect(0f, unten - balken, breite, unten, paint)
		paint.color = farbe.schrift
		canvas.drawRect(0f, unten - balken, breite * hinweis.anteil.coerceIn(0, 100) / 100f, unten, paint)
	}

	// Für niedrige Felder: nur Pfeil und Entfernung in der rechten Hälfte
	fun halb(context: Context, canvas: Canvas, links: Float, breite: Float, hoehe: Float, hinweis: Abbiegehinweis) {
		val farbe = SeitenFarben.GELB
		val s = min((breite - links) / 240f, hoehe / 120f)
		canvas.drawRect(links, 0f, breite, hoehe, Paint().apply { color = farbe.hintergrund })
		val mitte = hoehe / 2f
		Windkopf.symbol(context, canvas, hinweis.symbol, farbe, links + 46f * s, mitte, 78f * s)
		val fett = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 48f * s }
		Windkopf.einpassen(fett, hinweis.entfernung, 138f * s)
		canvas.drawText(hinweis.entfernung, links + 92f * s, mitte + 10f * s, fett)
		val normal = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 22f * s }
		Windkopf.einpassen(normal, hinweis.zusatz, 138f * s)
		canvas.drawText(hinweis.zusatz, links + 92f * s, mitte + 40f * s, normal)
	}

	private fun gross(context: Context, canvas: Canvas, mitte: Float, breite: Float, s: Float, farbe: Farbe, h: Abbiegehinweis) {
		val y = mitte - 5f * s
		Windkopf.symbol(context, canvas, h.symbol, farbe, 60f * s, y, 112f * s)
		val fett = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 56f * s }
		val normal = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 23f * s }
		val hatZusatz = h.zusatz.isNotEmpty()
		Windkopf.einpassen(fett, h.entfernung, 168f * s)
		canvas.drawText(h.entfernung, 122f * s, y + (if (hatZusatz) 12f else 20f) * s, fett)
		Windkopf.einpassen(normal, h.zusatz, 168f * s)
		if (hatZusatz) canvas.drawText(h.zusatz, 122f * s, y + 47f * s, normal)

		if (h.ziel) return
		val x = 302f * s
		val klein = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 18f * s }
		canvas.drawText("danach", x, y - 34f * s, klein)
		wert(context, canvas, R.drawable.ic_wind, h.windText, h.windart, x, y + 8f * s, breite, s, farbe)
		wert(context, canvas, R.drawable.ic_percentage, Format.dezimal(h.steigung), "Steigung", x, y + 49f * s, breite, s, farbe)
	}

	private fun wert(context: Context, canvas: Canvas, symbol: Int, text: String, art: String, x: Float, y: Float, breite: Float, s: Float, farbe: Farbe) {
		Windkopf.symbol(context, canvas, symbol, farbe, x + 16f * s, y - 11f * s, 32f * s)
		val fett = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 31f * s }
		canvas.drawText(text, x + 40f * s, y, fett)
		val start = x + 46f * s + fett.measureText(text)
		val klein = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 18f * s }
		// Passt die Beschriftung nicht daneben, reicht das Symbol
		if (klein.measureText(art) <= breite - start - 4f * s) canvas.drawText(art, start, y, klein)
	}

	private fun klein(context: Context, canvas: Canvas, mitte: Float, breite: Float, s: Float, farbe: Farbe, h: Abbiegehinweis) {
		val y = mitte - 3f * s
		Windkopf.symbol(context, canvas, h.symbol, farbe, 46f * s, y, 64f * s)
		val fett = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 48f * s }
		Windkopf.einpassen(fett, h.entfernung, 142f * s)
		canvas.drawText(h.entfernung, 92f * s, y + 17f * s, fett)
		if (h.ziel) return
		val werte = listOf(R.drawable.ic_wind to h.windText, R.drawable.ic_percentage to Format.dezimal(h.steigung))
		werte.forEachIndexed { index, (symbol, text) ->
			val x = breite - (2 - index) * 116f * s
			Windkopf.symbol(context, canvas, symbol, farbe, x + 14f * s, y, 28f * s)
			val wert = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 34f * s }
			Windkopf.einpassen(wert, text, 78f * s)
			canvas.drawText(text, x + 34f * s, y + 12f * s, wert)
		}
	}
}
