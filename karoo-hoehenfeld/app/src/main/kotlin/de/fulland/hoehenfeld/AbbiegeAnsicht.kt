/*
 * Datei: AbbiegeAnsicht.kt
 * Version: 1.1.0
 * Geändert: 20.12.2026 08:55
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.min

// Blauer Streifen mit Pfeil, Entfernung und Richtung. Der Balken läuft bis zur Kurve voll.
object AbbiegeAnsicht {
	private const val BASIS_BREITE = 480f

	fun bild(context: Context, breite: Int, hoehe: Int, hinweis: Abbiegehinweis): Bitmap {
		val bitmap = Bitmap.createBitmap(breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), Bitmap.Config.RGB_565)
		malen(context, Canvas(bitmap), 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), hinweis)
		return bitmap
	}

	fun malen(context: Context, canvas: Canvas, oben: Float, breite: Float, unten: Float, hinweis: Abbiegehinweis) {
		val hoehe = unten - oben
		val hoch = hoehe / breite >= 0.24f
		val s = min(breite / BASIS_BREITE, hoehe / if (hoch) 148f else 84f)
		rahmen(context, canvas, 0f, oben, breite, unten, s) { maler, b, h ->
			maler.verlauf(this, 0f, 0f, b, h, Farbstil.BLAU)
			if (hoch) gross(maler, this, b, h, hinweis) else klein(maler, this, b, h, hinweis)
			balken(maler, this, b, h, hinweis)
		}
	}

	// Für niedrige Felder: nur Pfeil und Entfernung in der rechten Hälfte
	fun halb(context: Context, canvas: Canvas, links: Float, breite: Float, hoehe: Float, hinweis: Abbiegehinweis) {
		val s = min((breite - links) / 240f, hoehe / 120f)
		rahmen(context, canvas, links, 0f, breite, hoehe, s) { maler, b, h ->
			maler.verlauf(this, 0f, 0f, b, h, Farbstil.BLAU)
			maler.symbol(this, hinweis.symbol, 48f, h / 2, 76f, Color.WHITE)
			entfernung(maler, this, hinweis, 94f, h / 2 + 10f, 54f, b - 104f)
			maler.wort(this, listOf(hinweis.richtung, hinweis.dauer).filter { it.isNotEmpty() }.joinToString(" · "), 94f, h / 2 + 40f, 23f, Color.WHITE, maxBreite = b - 104f, lage = Paint.Align.LEFT)
			balken(maler, this, b, h, hinweis)
		}
	}

	private fun rahmen(context: Context, canvas: Canvas, links: Float, oben: Float, rechts: Float, unten: Float, s: Float, malen: Canvas.(Maler, Float, Float) -> Unit) {
		canvas.save()
		canvas.translate(links, oben)
		canvas.scale(s, s)
		canvas.malen(Maler(context, false, 1f), (rechts - links) / s, (unten - oben) / s)
		canvas.restore()
	}

	private fun balken(maler: Maler, canvas: Canvas, breite: Float, hoehe: Float, h: Abbiegehinweis) {
		maler.kasten(canvas, 0f, hoehe - 8f, breite, 8f, Color.argb(0x40, 0xFF, 0xFF, 0xFF))
		maler.kasten(canvas, 0f, hoehe - 8f, breite * (100 - h.anteil.coerceIn(0, 100)) / 100f, 8f, Color.WHITE)
	}

	// Die Einheit ist kleiner als die Zahl
	private fun entfernung(maler: Maler, canvas: Canvas, h: Abbiegehinweis, x: Float, y: Float, groesse: Float, maxBreite: Float) {
		if (' ' !in h.entfernung) return maler.wort(canvas, h.entfernung, x, y, groesse, Color.WHITE, maxBreite = maxBreite, lage = Paint.Align.LEFT)
		val breite = maler.zahl(canvas, h.entfernung.substringBefore(' '), x, y, groesse, Color.WHITE, maxBreite - groesse * 0.6f, Paint.Align.LEFT)
		maler.wort(canvas, h.entfernung.substringAfter(' '), x + breite + 4f, y, groesse * 0.5f, Color.WHITE, lage = Paint.Align.LEFT)
	}

	private fun klein(maler: Maler, canvas: Canvas, breite: Float, hoehe: Float, h: Abbiegehinweis) {
		val mitte = (hoehe - 8f) / 2
		maler.symbol(canvas, h.symbol, 52f, mitte, 76f, Color.WHITE)
		entfernung(maler, canvas, h, 104f, mitte + 23f, 64f, 166f)
		val einzeln = h.dauer.isEmpty()
		maler.wort(canvas, h.richtung, breite - 16f, mitte + if (einzeln) 9f else -6f, 25f, Color.WHITE, maxBreite = 190f, lage = Paint.Align.RIGHT)
		if (!einzeln) maler.wort(canvas, h.dauer, breite - 16f, mitte + 26f, 25f, Color.WHITE, false, 190f, Paint.Align.RIGHT)
	}

	// Mit mehr Höhe stehen auch Wind und Steigung nach der Kurve dabei
	private fun gross(maler: Maler, canvas: Canvas, breite: Float, hoehe: Float, h: Abbiegehinweis) {
		val mitte = (hoehe - 8f) / 2
		maler.symbol(canvas, h.symbol, 62f, mitte, 108f, Color.WHITE)
		entfernung(maler, canvas, h, 124f, mitte + 8f, 70f, 190f)
		maler.wort(canvas, listOf(h.richtung, h.dauer).filter { it.isNotEmpty() }.joinToString(" · "), 124f, mitte + 44f, 25f, Color.WHITE, maxBreite = 206f, lage = Paint.Align.LEFT)
		if (h.ziel) return
		maler.wort(canvas, "danach", breite - 16f, mitte - 34f, 20f, Color.WHITE, false, lage = Paint.Align.RIGHT)
		val werte = listOf(R.drawable.ic_wind to h.windText, R.drawable.ic_percentage to Format.dezimal(h.steigung))
		werte.forEachIndexed { index, (symbol, text) ->
			val y = mitte + 8f + index * 40f
			maler.symbol(canvas, symbol, breite - 112f, y - 11f, 30f, Color.WHITE)
			maler.zahl(canvas, text, breite - 16f, y, 35f, Color.WHITE, 78f, Paint.Align.RIGHT)
		}
	}
}
