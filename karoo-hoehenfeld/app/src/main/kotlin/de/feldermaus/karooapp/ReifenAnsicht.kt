/*
 * Datei: ReifenAnsicht.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.widget.RemoteViews
import kotlin.math.min
import kotlin.math.roundToInt

// Viel Platz: ein Fahrrad, dessen Reifen den Druck anzeigen. Wenig Platz: Balken oder nur die Zahlen.
object ReifenAnsicht {
	private const val RAD_BREITE = 480f
	private const val RAD_HOEHE = 290f
	private const val SCHMAL = 300f

	fun bauen(context: Context, breite: Int, hoehe: Int, staende: Map<Reifen, Reifenstand>, nacht: Boolean): RemoteViews {
		return RemoteViews(context.packageName, R.layout.field_reifen).apply {
			setInt(R.id.reifen, "setBackgroundColor", SeitenFarben.normal(nacht).hintergrund)
			setImageViewBitmap(R.id.reifen_bild, bild(context, breite, hoehe, staende, nacht))
		}
	}

	private fun bild(context: Context, breite: Int, hoehe: Int, staende: Map<Reifen, Reifenstand>, nacht: Boolean): Bitmap {
		val stift = Stift(context, nacht)
		val rad = breite >= SCHMAL && hoehe >= breite * 0.5f
		// Mehr Höhe als nötig bleibt frei, das hält die Übertragung klein
		val bildhoehe = if (rad) min(hoehe.toFloat(), breite * RAD_HOEHE / RAD_BREITE) else min(hoehe.toFloat(), breite * if (breite < SCHMAL) 1f else 0.5f)
		val bitmap = Bitmap.createBitmap(breite.coerceAtLeast(1), bildhoehe.roundToInt().coerceAtLeast(1), Bitmap.Config.RGB_565)
		Canvas(bitmap).apply {
			drawColor(stift.normal.hintergrund)
			if (rad) {
				val faktor = min(breite / RAD_BREITE, bildhoehe / RAD_HOEHE)
				translate((breite - RAD_BREITE * faktor) / 2, 0f)
				scale(faktor, faktor)
				stift.fahrrad(this, staende)
			} else {
				stift.zeilen(this, breite.toFloat(), bildhoehe, staende)
			}
		}
		return bitmap
	}

	private class Stift(val context: Context, val nacht: Boolean) {
		val maler = Maler(context, nacht, 1f)
		val normal = SeitenFarben.normal(nacht)
		val grau = Farbstil.neben(nacht)
		val leer = if (nacht) Color.rgb(0x3A, 0x3A, 0x3A) else Color.rgb(0xDC, 0xDC, 0xDC)
		val rahmen = if (nacht) Color.rgb(0x9A, 0x9A, 0x9A) else Color.rgb(0x4A, 0x4A, 0x4A)
		val gruen = Farbstil.GRUEN
		val rot = SeitenFarben.getrennt(nacht)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			strokeCap = Paint.Cap.ROUND
			strokeJoin = Paint.Join.ROUND
		}

		fun farbe(lage: Drucklage): Int = when (lage) {
			Drucklage.KEIN_SIGNAL -> SeitenFarben.grau(nacht)
			Drucklage.OHNE_ZIEL -> Farbstil.BLAU
			Drucklage.GUT -> gruen
			Drucklage.DANEBEN -> Farbstil.ORANGE
			Drucklage.KRITISCH -> Farbstil.ROT
		}

		// Orange ist als Schrift auf Weiß zu hell
		fun textfarbe(lage: Drucklage): Int = when (lage) {
			Drucklage.DANEBEN -> if (nacht) Farbstil.ORANGE else Color.rgb(0xB4, 0x53, 0x09)
			Drucklage.KRITISCH -> rot
			else -> grau
		}

		fun Canvas.linie(farbe: Int, staerke: Float, malen: Path.() -> Unit) {
			paint.style = Paint.Style.STROKE
			paint.color = farbe
			paint.strokeWidth = staerke
			drawPath(Path().apply(malen), paint)
		}

		fun Canvas.kreis(x: Float, y: Float, radius: Float, farbe: Int, staerke: Float? = null) {
			paint.style = if (staerke == null) Paint.Style.FILL else Paint.Style.STROKE
			paint.color = farbe
			paint.strokeWidth = staerke ?: 0f
			drawCircle(x, y, radius, paint)
		}

		fun Canvas.wort(text: String, x: Float, y: Float, groesse: Float, farbe: Int, fett: Boolean = false, maxBreite: Float = 999f, lage: Paint.Align = Paint.Align.CENTER) = maler.wort(this, text, x, y, groesse, farbe, fett, maxBreite, lage)

		// Welcher Reifen gemeint ist, zeigt schon seine Stelle
		private fun kurz(stand: Reifenstand, reifen: Reifen): String = stand.text.removePrefix("${reifen.titel} ").replace(reifen.titel, "kein Ziel")

		fun fahrrad(canvas: Canvas, staende: Map<Reifen, Reifenstand>) = with(canvas) {
			// Rahmen, Sattelstütze und Gabel, die Räder decken ihre Enden ab
			linie(rahmen, 6f) {
				moveTo(HINTEN_X, MITTE_Y)
				lineTo(206f, 70f)
				moveTo(HINTEN_X, MITTE_Y)
				lineTo(228f, 160f)
			}
			linie(rahmen, 10f) {
				moveTo(228f, 160f)
				lineTo(198f, 40f)
				moveTo(204f, 64f)
				lineTo(318f, 56f)
				moveTo(228f, 160f)
				lineTo(324f, 80f)
			}
			linie(rahmen, 12f) {
				moveTo(314f, 42f)
				lineTo(326f, 86f)
			}
			linie(rahmen, 8f) {
				moveTo(326f, 86f)
				cubicTo(332f, 110f, 350f, 122f, VORN_X, MITTE_Y)
			}
			linie(normal.schrift, 11f) {
				moveTo(178f, 36f)
				lineTo(218f, 36f)
			}
			linie(normal.schrift, 8f) {
				moveTo(314f, 42f)
				lineTo(311f, 30f)
				lineTo(338f, 26f)
				cubicTo(360f, 24f, 362f, 50f, 342f, 52f)
			}
			kreis(228f, 160f, 17f, normal.hintergrund)
			kreis(228f, 160f, 17f, rahmen, 6f)
			linie(rahmen, 6f) {
				moveTo(228f, 160f)
				lineTo(244f, 190f)
				moveTo(236f, 191f)
				lineTo(254f, 191f)
			}
			laufrad(this, HINTEN_X, staende[Reifen.HINTEN])
			laufrad(this, VORN_X, staende[Reifen.VORN])
			linie(leer, 3f) {
				moveTo(0f, MITTE_Y + RADIUS + 10f)
				lineTo(RAD_BREITE, MITTE_Y + RADIUS + 10f)
			}
			wort("bar", RAD_BREITE / 2, MITTE_Y + RADIUS + 43f, 26f, grau, fett = true)
		}

		private fun laufrad(canvas: Canvas, x: Float, stand: Reifenstand?) = with(canvas) {
			if (stand == null) return@with
			val farbe = farbe(stand.lage)
			kreis(x, MITTE_Y, RADIUS + 12f, normal.hintergrund)
			// Das Innere trägt die Farbe des Reifens ganz zart
			kreis(x, MITTE_Y, RADIUS, if (stand.lage == Drucklage.KEIN_SIGNAL) Farbstil.band(nacht) else Farbstil.zart(farbe, nacht))
			when (stand.lage) {
				// Platter Reifen
				Drucklage.KRITISCH -> linie(farbe, REIFEN) {
					arcTo(x - RADIUS, MITTE_Y - RADIUS, x + RADIUS, MITTE_Y + RADIUS, 135f, 270f, true)
					cubicTo(x + 58f, MITTE_Y + 74f, x + 56f, MITTE_Y + RADIUS, x + 40f, MITTE_Y + RADIUS)
					lineTo(x - 40f, MITTE_Y + RADIUS)
					cubicTo(x - 56f, MITTE_Y + RADIUS, x - 58f, MITTE_Y + 74f, x - RADIUS * 0.7071f, MITTE_Y + RADIUS * 0.7071f)
				}
				Drucklage.KEIN_SIGNAL -> {
					paint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
					paint.strokeCap = Paint.Cap.BUTT
					kreis(x, MITTE_Y, RADIUS, farbe, REIFEN)
					paint.pathEffect = null
					paint.strokeCap = Paint.Cap.ROUND
				}
				else -> kreis(x, MITTE_Y, RADIUS, farbe, REIFEN)
			}
			if (stand.druck == null) {
				Windkopf.symbol(context, this, R.drawable.ic_access_point_off, Farbe(0, farbe), x, MITTE_Y, 54f)
			} else {
				maler.zahl(this, Format.dezimal(stand.druck), x, MITTE_Y + 17f, 80f, normal.schrift, 134f)
				wort("Ziel ${Format.dezimal(stand.ziel)}", x, MITTE_Y + 52f, 27f, normal.schrift, fett = true, maxBreite = 100f)
			}
			wort(kurz(stand, if (x == VORN_X) Reifen.VORN else Reifen.HINTEN), x, MITTE_Y + RADIUS + 45f, 34f, if (stand.lage == Drucklage.GUT) normal.schrift else textfarbe(stand.lage), fett = true, maxBreite = 198f)
		}

		// Je Reifen eine Zeile, der Balken nur bei genug Breite
		fun zeilen(canvas: Canvas, breite: Float, hoehe: Float, staende: Map<Reifen, Reifenstand>) = with(canvas) {
			val schmal = breite < SCHMAL
			val grund = if (schmal) 240f else RAD_BREITE
			val faktor = min(breite / grund, hoehe / 2 / ZEILE)
			val rand = breite / faktor
			val zeile = hoehe / 2 / faktor
			scale(faktor, faktor)
			Reifen.entries.forEachIndexed { index, reifen ->
				val stand = staende[reifen] ?: return@forEachIndexed
				val oben = index * zeile + (zeile - ZEILE) / 2
				val farbe = farbe(stand.lage)
				if (index > 0) {
					paint.style = Paint.Style.FILL
					paint.color = SeitenFarben.linie(nacht)
					drawRect(0f, zeile, rand, zeile + 2f, paint)
				}
				wort(reifen.titel, 14f, oben + 37f, 29f, normal.schrift, fett = true, lage = Paint.Align.LEFT)
				// In der schmalen Fassung steht der Zustand als Farbpunkt neben dem Namen
				if (schmal) kreis(26f, oben + 64f, 11f, farbe) else wort(kurz(stand, reifen), 14f, oben + 77f, 27f, textfarbe(stand.lage), fett = true, maxBreite = 172f, lage = Paint.Align.LEFT)
				val zahlRechts = if (schmal) rand - 12f else 296f
				if (stand.druck == null) {
					Windkopf.symbol(context, this, R.drawable.ic_access_point_off, Farbe(0, grau), zahlRechts - 42f, oben + 50f, 48f)
				} else {
					maler.zahl(this, Format.dezimal(stand.druck), zahlRechts, oben + 72f, 64f, normal.schrift, 112f, Paint.Align.RIGHT)
				}
				if (schmal) return@forEachIndexed
				if (stand.druck != null) wort("bar", 302f, oben + 72f, 22f, grau, fett = true, lage = Paint.Align.LEFT)
				val ziel = stand.ziel ?: return@forEachIndexed
				wort("Ziel ${Format.dezimal(ziel)}", 408f, oben + 38f, 26f, normal.schrift, fett = true)
				paint.style = Paint.Style.FILL
				paint.color = leer
				drawRoundRect(350f, oben + 52f, 466f, oben + 64f, 6f, 6f, paint)
				paint.color = gruen
				paint.alpha = 0x80
				val halb = (stand.toleranz.toFloat() * SPANNE).coerceAtMost(58f)
				drawRect(408f - halb, oben + 52f, 408f + halb, oben + 64f, paint)
				paint.alpha = 0xFF
				stand.druck?.let {
					val x = 408f + ((it - ziel).toFloat() * SPANNE).coerceIn(-52f, 52f)
					kreis(x, oben + 58f, 14f, normal.hintergrund)
					kreis(x, oben + 58f, 11f, farbe)
				}
			}
		}

		private companion object {
			const val HINTEN_X = 102f
			const val VORN_X = 378f
			const val MITTE_Y = 150f
			const val RADIUS = 84f
			const val REIFEN = 19f
			const val ZEILE = 100f

			// Ein bar Abweichung in Punkten
			const val SPANNE = 58f
		}
	}
}
