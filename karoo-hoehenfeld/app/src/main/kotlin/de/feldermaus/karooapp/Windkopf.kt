/*
 * Datei: Windkopf.kt
 * Version: 1.5.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

// Zeichnet den oberen Bereich mit Geschwindigkeit, Windpfeil und Windwerten
object Windkopf {
	private const val SCHNITT_TOLERANZ = 0.1 / 3.6

	fun zeichnen(context: Context, werte: SeitenWerte, farbe: Farbe, breite: Int, hoehe: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(breite, hoehe, Bitmap.Config.RGB_565)
		val canvas = Canvas(bitmap)
		canvas.drawColor(farbe.hintergrund)

		val s = min(breite / 480f, hoehe / 200f)
		val rand = 20f * s
		val fett = schrift(farbe, Typeface.BOLD)
		val normal = schrift(farbe, Typeface.NORMAL)

		// Geschwindigkeit
		val tempo = Format.dezimal(werte.geschwindigkeit?.times(3.6))
		fett.textSize = 140f * s
		einpassen(fett, tempo, breite - 190f * s)
		Zahlenschrift.fuer(fett, tempo)
		canvas.drawText(tempo, rand, 122f * s, fett)

		// Windpfeil, oben bedeutet Rückenwind
		val mitte = breite - 87f * s
		if (werte.windrichtung != null) {
			pfeil(canvas, farbe, mitte, 60f * s, 92f * s, werte.windrichtung.toFloat())
		}

		// Temperatur rechts unter dem Windpfeil
		fett.textSize = 26f * s
		val temperatur = werte.temperatur?.let { "${Format.ganz(it)}°" } ?: Format.LEER
		val temperaturStart = breite - rand - fett.measureText(temperatur)
		canvas.drawText(temperatur, temperaturStart, 137f * s, Paint(fett).also { Zahlenschrift.fuer(it, temperatur) })
		symbol(context, canvas, R.drawable.ic_temperature, farbe, temperaturStart - 14f * s, 127f * s, 26f * s)

		// Vergleich mit dem Schnitt
		val tempoWert = werte.geschwindigkeit
		val schnittWert = werte.schnitt
		if (tempoWert != null && schnittWert != null) {
			val differenz = tempoWert - schnittWert
			val vergleichX = temperaturStart - 85f * s
			if (abs(differenz) <= SCHNITT_TOLERANZ) {
				canvas.drawText("=", vergleichX - fett.measureText("=") / 2f, 137f * s, fett)
			} else {
				pfeil(canvas, farbe, vergleichX, 127f * s, 28f * s, if (differenz > 0) 0f else 180f)
			}
			symbol(context, canvas, R.drawable.ic_math_avg, farbe, vergleichX + 29f * s, 127f * s, 28f * s)
		}

		// Windwerte
		val links = windText(werte)
		fett.textSize = 32f * s
		canvas.drawText(links, rand, 184f * s, fett)
		if (werte.wind != null) {
			val rechts = "Wind ${werte.wind.roundToInt()}" + (werte.boeen?.let { " · Böen ${it.roundToInt()}" } ?: "")
			normal.textSize = 22f * s
			einpassen(normal, rechts, breite - 2 * rand - fett.measureText(links) - 12f * s)
			canvas.drawText(rechts, breite - rand - normal.measureText(rechts), 184f * s, normal)
		}
		return bitmap
	}

	fun windText(werte: SeitenWerte): String {
		val gegenwind = werte.gegenwind ?: return "Wind ${Format.LEER}"
		val gerundet = gegenwind.roundToInt()
		val vorzeichen = if (gerundet > 0) "−" else if (gerundet < 0) "+" else ""
		val art = when {
			werte.wind != null && abs(gegenwind) < werte.wind / 2 -> "Seitenwind"
			gerundet > 0 -> "Gegenwind"
			gerundet < 0 -> "Rückenwind"
			else -> "Wind"
		}
		return "$vorzeichen${abs(gerundet)} $art"
	}

	fun schrift(farbe: Farbe, stil: Int): Paint {
		return Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = farbe.schrift
			typeface = Typeface.create(Typeface.DEFAULT, stil)
		}
	}

	fun einpassen(paint: Paint, text: String, maxBreite: Float) {
		val gemessen = paint.measureText(text)
		if (gemessen > maxBreite && maxBreite > 0) paint.textSize *= maxBreite / gemessen
	}

	fun symbol(context: Context, canvas: Canvas, id: Int, farbe: Farbe, x: Float, y: Float, groesse: Float) {
		val bild = context.getDrawable(id)?.mutate() ?: return
		val halb = groesse / 2f
		bild.setTint(farbe.schrift)
		bild.setBounds((x - halb).roundToInt(), (y - halb).roundToInt(), (x + halb).roundToInt(), (y + halb).roundToInt())
		bild.draw(canvas)
	}

	// Form entspricht dem Tabler-Icon arrow-up
	fun pfeil(canvas: Canvas, farbe: Farbe, x: Float, y: Float, groesse: Float, grad: Float) {
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = farbe.schrift
			style = Paint.Style.STROKE
			strokeWidth = 2.5f
			strokeCap = Paint.Cap.ROUND
			strokeJoin = Paint.Join.ROUND
		}
		val pfad = Path().apply {
			moveTo(12f, 19f)
			lineTo(12f, 5f)
			moveTo(6f, 11f)
			lineTo(12f, 5f)
			lineTo(18f, 11f)
		}
		canvas.save()
		canvas.translate(x, y)
		canvas.rotate(grad)
		canvas.scale(groesse / 24f, groesse / 24f)
		canvas.translate(-12f, -12f)
		canvas.drawPath(pfad, paint)
		canvas.restore()
	}
}
