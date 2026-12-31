/*
 * Datei: AnstiegAnsicht.kt
 * Version: 1.3.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

// Zeile für den laufenden Anstieg: fünf Werte und darunter die Form mit der eigenen Stelle
object AnstiegAnsicht {
	private const val STUECKE = 12

	fun bild(context: Context, breite: Int, hoehe: Int, lage: Anstiegslage, nacht: Boolean): Bitmap {
		val b = breite.coerceAtLeast(1)
		val h = hoehe.coerceAtLeast(1)
		val bitmap = Bitmap.createBitmap(b, h, Bitmap.Config.RGB_565)
		val canvas = Canvas(bitmap)
		val farbe = SeitenFarben.normal(nacht)
		val s = min(b / 480f, h / 148f)
		canvas.drawColor(farbe.hintergrund)

		val stunden = (lage.sekunden ?: 0) >= 3600
		val felder = listOf(
			Triple(R.drawable.ic_mountain, "bis oben", Format.kilometer(lage.rest.toDouble())),
			Triple(R.drawable.ic_trending_up, "Hm", lage.hoehenmeter.toString()),
			Triple(R.drawable.ic_percentage, "Ø Rest", Format.dezimal(lage.steigung)),
			Triple(R.drawable.ic_activity, "VAM", lage.vam?.toString() ?: Format.LEER),
			Triple(R.drawable.ic_clock, if (stunden) "Stunden" else "Minuten", zeit(lage.sekunden)),
		)
		val zelle = b / felder.size.toFloat()
		felder.forEachIndexed { index, (symbol, titel, wert) ->
			val mitte = (index + 0.5f) * zelle
			val klein = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 17f * s }
			val start = mitte - (klein.measureText(titel) + 21f * s) / 2f
			Windkopf.symbol(context, canvas, symbol, farbe, start + 9f * s, 15f * s, 18f * s)
			canvas.drawText(titel, start + 21f * s, 21f * s, klein)
			val fett = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 38f * s }
			Windkopf.einpassen(fett, wert, zelle - 18f * s)
			Zahlenschrift.fuer(fett, wert)
			canvas.drawText(wert, mitte - fett.measureText(wert) / 2f, 62f * s, fett)
		}
		form(canvas, lage, farbe, b.toFloat(), 84f * s, h.toFloat(), s)
		return bitmap
	}

	// Farbige Stücke je nach Steigung und die eigene Stelle darin
	fun form(canvas: Canvas, lage: Anstiegslage, farbe: Farbe, breite: Float, oben: Float, unten: Float, s: Float) {
		val tief = lage.hoehen.min()
		val spanne = max(lage.hoehen.max() - tief, 10.0)
		fun x(index: Int): Float = breite * index / Anstiegslage.PUNKTE
		fun y(index: Int): Float = unten - 7f * s - ((lage.hoehen[index] - tief) / spanne).toFloat() * (unten - oben - 7f * s)

		val paint = Paint().apply { isAntiAlias = false }
		val proStueck = Anstiegslage.PUNKTE / STUECKE
		for (stueck in 0 until STUECKE) {
			val von = stueck * proStueck
			val bis = von + proStueck
			val steigung = (lage.hoehen[bis] - lage.hoehen[von]) / (lage.laenge / STUECKE) * 100
			paint.color = SeitenFarben.steigung(steigung)?.hintergrund ?: SeitenFarben.flach()
			canvas.drawPath(
				Path().apply {
					moveTo(x(von), unten)
					for (index in von..bis) lineTo(x(index), y(index))
					lineTo(x(bis), unten)
					close()
				},
				paint,
			)
		}
		val linie = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = farbe.schrift
			style = Paint.Style.STROKE
			strokeWidth = 4f * s
			strokeJoin = Paint.Join.ROUND
		}
		canvas.drawPath(
			Path().apply {
				moveTo(x(0), y(0))
				for (index in 1..Anstiegslage.PUNKTE) lineTo(x(index), y(index))
			},
			linie,
		)

		// Der gefahrene Teil wird blass
		val punkt = x(lage.stelle)
		canvas.drawRect(0f, oben - 4f * s, punkt, unten, Paint().apply { color = farbe.hintergrund and 0x00FFFFFF or (0x99 shl 24) })
		val kreis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = farbe.hintergrund }
		val mitteX = punkt.coerceIn(12f * s, breite - 12f * s)
		canvas.drawCircle(mitteX, y(lage.stelle), 11f * s, kreis)
		kreis.color = farbe.schrift
		canvas.drawCircle(mitteX, y(lage.stelle), 8f * s, kreis)
	}

	fun zeit(sekunden: Int?): String = when {
		sekunden == null -> Format.LEER
		sekunden >= 3600 -> String.format(Locale.ROOT, "%d:%02d", sekunden / 3600, sekunden / 60 % 60)
		else -> String.format(Locale.ROOT, "%d:%02d", sekunden / 60, sekunden % 60)
	}
}
