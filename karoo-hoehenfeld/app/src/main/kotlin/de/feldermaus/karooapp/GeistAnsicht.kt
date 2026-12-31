/*
 * Datei: GeistAnsicht.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Kopf mit dem Abstand, darunter das Höhenprofil, auf dem du und der Geist fahrt
object GeistAnsicht {
	private const val MAX_PIXEL = 180_000f
	private const val KOPF = 98f
	private const val ACHSE = 32f
	private const val ZURUECK = 1_000.0
	private const val VORAUS = 3_000.0

	fun bauen(context: Context, breite: Int, hoehe: Int, stand: Geiststand?, hoehen: List<HoehenPunkt>, nacht: Boolean, klick: PendingIntent? = null): RemoteViews {
		return RemoteViews(context.packageName, R.layout.field_karte).apply {
			setImageViewBitmap(R.id.karte, zeichnen(context, breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), stand, hoehen, nacht))
			if (klick != null) setOnClickPendingIntent(R.id.karte, klick)
		}
	}

	fun farbe(lage: Int, nacht: Boolean): Int = Farbstil.wind(if (lage > 0) -20 else if (lage < 0) 20 else null, nacht)

	fun zeichnen(context: Context, breite: Int, hoehe: Int, stand: Geiststand?, hoehen: List<HoehenPunkt>, nacht: Boolean): Bitmap {
		val verkleinern = min(1f, sqrt(MAX_PIXEL / (breite.toFloat() * hoehe)))
		val s = breite * verkleinern / 480f
		val maler = Maler(context, nacht, 1f)
		val b = 480f
		val h = hoehe * verkleinern / s
		return maler.bild(breite * verkleinern, hoehe * verkleinern, Farbstil.grund(nacht)) {
			scale(s, s)
			val kopf = if (h < 160f) h else KOPF
			kopf(maler, this, stand, kopf)
			val eigene = stand?.eigene
			if (h - kopf >= 110f && eigene != null && hoehen.size >= 2) profil(maler, this, stand, eigene, hoehen, kopf, h)
		}
	}

	private fun kopf(maler: Maler, canvas: Canvas, stand: Geiststand?, hoehe: Float) {
		val farbe = farbe(stand?.lage ?: 0, maler.nacht)
		maler.kasten(canvas, 0f, 0f, 480f, hoehe, farbe)
		val mitte = hoehe / 2
		maler.symbol(canvas, R.drawable.ic_ghost_2, 30f, mitte - 19f, 34f, Color.WHITE)
		val titel = stand?.titel ?: "Geist"
		val unten = stand?.untertitel ?: "Startet mit der Fahrt"
		val zeit = stand?.zeit ?: ""
		val rechts = if (zeit.isEmpty()) 0f else min(maler.breite(zeit, 70f), 250f) + 24f
		maler.wort(canvas, titel, 56f, mitte - 9f, 27f, Color.WHITE, maxBreite = 424f - rechts, lage = Paint.Align.LEFT)
		maler.wort(canvas, unten, 56f, mitte + 25f, 22f, Color.WHITE, false, 424f - rechts, Paint.Align.LEFT)
		if (zeit.isNotEmpty()) maler.zahl(canvas, zeit, 468f, mitte + 26f, 70f, Color.WHITE, 250f, Paint.Align.RIGHT, 1f)
	}

	private fun profil(maler: Maler, canvas: Canvas, stand: Geiststand, eigene: Double, hoehen: List<HoehenPunkt>, oben: Float, h: Float) {
		val nacht = maler.nacht
		val laenge = stand.laenge ?: hoehen.last().meter
		val gegner = stand.gegner
		var von = eigene - ZURUECK
		var bis = eigene + VORAUS
		if (gegner != null) {
			von = min(von, gegner - 300)
			bis = max(bis, gegner + 300)
		}
		if (von < 0) {
			bis -= von
			von = 0.0
		}
		bis = min(bis, max(laenge, von + 500))
		val spanne = bis - von
		fun x(meter: Double): Float = ((meter - von) / spanne * 480).toFloat()
		val decke = oben + 50f
		val boden = h - ACHSE
		val schritte = 120
		val werte = (0..schritte).map { Profil.hoehe(hoehen, von + spanne * it / schritte) }
		val tief = werte.min()
		val hoch = max(werte.max(), tief + 40)
		fun y(hoehe: Double): Float = (boden - (hoehe - tief) / (hoch - tief) * (boden - decke - 8f)).toFloat()
		val blass = min(eigene, gegner ?: eigene)
		val pinsel = Paint(Paint.ANTI_ALIAS_FLAG)
		for (i in 0 until schritte) {
			val a = von + spanne * i / schritte
			val e = von + spanne * (i + 1) / schritte
			val steigung = (werte[i + 1] - werte[i]) / (e - a) * 100
			pinsel.color = SeitenFarben.steigung(steigung)?.hintergrund ?: Farbstil.leer(nacht)
			pinsel.alpha = if (e <= blass) 90 else 255
			val pfad = Path().apply {
				moveTo(x(a), y(werte[i]))
				lineTo(x(e) + 0.6f, y(werte[i + 1]))
				lineTo(x(e) + 0.6f, boden)
				lineTo(x(a), boden)
				close()
			}
			canvas.drawPath(pfad, pinsel)
		}
		val linie = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			style = Paint.Style.STROKE
			strokeWidth = 4f
			color = Farbstil.schrift(nacht)
		}
		canvas.drawPath(Path().apply { werte.forEachIndexed { i, wert -> if (i == 0) moveTo(x(von), y(wert)) else lineTo(x(von + spanne * i / schritte), y(wert)) } }, linie)

		val farbe = farbe(stand.lage, nacht)
		val ex = x(eigene)
		val ey = y(Profil.hoehe(hoehen, eigene))
		if (gegner != null) {
			val gx = x(gegner)
			val gy = y(Profil.hoehe(hoehen, gegner))
			val klammer = oben + 40f
			val strich = Paint(Paint.ANTI_ALIAS_FLAG).apply {
				style = Paint.Style.STROKE
				strokeWidth = 2f
				color = farbe
				pathEffect = DashPathEffect(floatArrayOf(5f, 5f), 0f)
			}
			canvas.drawLine(ex, klammer, ex, ey, strich)
			canvas.drawLine(gx, klammer, gx, gy, strich)
			maler.kasten(canvas, min(ex, gx), klammer - 3f, max(abs(ex - gx), 4f), 6f, farbe)
			val text = stand.abstand
			val mitteX = ((ex + gx) / 2).coerceIn(70f, 410f)
			val weite = maler.breite(text, 25f) + 12f
			maler.kasten(canvas, mitteX - weite / 2, oben + 6f, weite, 28f, Farbstil.grund(nacht))
			maler.wort(canvas, text, mitteX, oben + 29f, 25f, farbe)
			punkt(canvas, gx, gy, 17f, Farbstil.grund(nacht), Farbstil.schrift(nacht))
			maler.symbol(canvas, R.drawable.ic_ghost_2, gx, gy, 22f, Farbstil.schrift(nacht))
		}
		punkt(canvas, ex, ey, 14f, Farbstil.schrift(nacht), Farbstil.grund(nacht))

		maler.kasten(canvas, 0f, boden, 480f, h - boden, Farbstil.grund(nacht))
		maler.kasten(canvas, 0f, boden, 480f, 2f, Farbstil.linie(nacht))
		maler.kasten(canvas, 0f, oben - 1f, 480f, 2f, Farbstil.linie(nacht))
		// Die Skala zählt ab deiner Stelle
		val km = listOf(1, 2, 5, 10, 20).first { spanne / 1000 / it <= 5 }
		val erster = ((von - eigene) / 1000 / km).toInt() - 1
		for (k in erster..erster + 8) {
			val tx = x(eigene + k * km * 1000.0)
			if (tx < 14f || tx > 430f) continue
			maler.wort(canvas, if (k == 0) "0" else (if (k > 0) "+" else "−") + abs(k * km), tx, h - 6f, 20f, Farbstil.neben(nacht))
		}
		maler.wort(canvas, "km", 470f, h - 6f, 20f, Farbstil.neben(nacht), lage = Paint.Align.RIGHT)
	}

	private fun punkt(canvas: Canvas, x: Float, y: Float, radius: Float, fuellung: Int, rand: Int) {
		val pinsel = Paint(Paint.ANTI_ALIAS_FLAG)
		pinsel.color = rand
		canvas.drawCircle(x, y, radius, pinsel)
		pinsel.color = fuellung
		canvas.drawCircle(x, y, radius - 3.5f, pinsel)
	}
}
