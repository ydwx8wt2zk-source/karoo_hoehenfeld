/*
 * Datei: AbbiegeAnsicht.kt
 * Version: 1.4.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.min

// Gelber Streifen mit Pfeil, Entfernung und Richtung
object AbbiegeAnsicht {
	private const val BASIS_BREITE = 480f
	private const val SCHRIFT = Color.BLACK
	private val GELB = Color.rgb(0xFF, 0xD2, 0x1F)
	private val DUNKELGELB = Color.rgb(0xE3, 0xA4, 0x00)

	fun bild(context: Context, breite: Int, hoehe: Int, hinweis: Abbiegehinweis): Bitmap {
		val bitmap = Bitmap.createBitmap(breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), Bitmap.Config.RGB_565)
		malen(context, Canvas(bitmap), 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), hinweis)
		return bitmap
	}

	fun malen(context: Context, canvas: Canvas, oben: Float, breite: Float, unten: Float, hinweis: Abbiegehinweis) {
		val hoehe = unten - oben
		val riesig = hoehe / breite >= 0.36f
		val hoch = hoehe / breite >= 0.24f
		val s = min(breite / BASIS_BREITE, hoehe / if (riesig) 190f else if (hoch) 148f else 84f)
		rahmen(context, canvas, 0f, oben, breite, unten, s) { maler, b, h ->
			flaeche(maler, this, b, h, hinweis)
			when {
				riesig -> riesig(maler, this, b, h, hinweis)
				hoch -> gross(maler, this, b, h, hinweis)
				else -> klein(maler, this, b, h, hinweis)
			}
		}
	}

	// Für niedrige Felder: nur Pfeil und Entfernung in der rechten Hälfte
	fun halb(context: Context, canvas: Canvas, links: Float, breite: Float, hoehe: Float, hinweis: Abbiegehinweis) {
		val s = min((breite - links) / 240f, hoehe / 120f)
		rahmen(context, canvas, links, 0f, breite, hoehe, s) { maler, b, h ->
			flaeche(maler, this, b, h, hinweis)
			maler.symbol(this, hinweis.symbol, 48f, h / 2, 76f, SCHRIFT)
			entfernung(maler, this, hinweis, 94f, h / 2 + 10f, 54f, b - 104f)
			maler.wort(this, listOf(hinweis.richtung, hinweis.dauer).filter { it.isNotEmpty() }.joinToString(" · "), 94f, h / 2 + 40f, 23f, SCHRIFT, maxBreite = b - 104f, lage = Paint.Align.LEFT)
		}
	}

	private fun rahmen(context: Context, canvas: Canvas, links: Float, oben: Float, rechts: Float, unten: Float, s: Float, malen: Canvas.(Maler, Float, Float) -> Unit) {
		canvas.save()
		canvas.translate(links, oben)
		canvas.scale(s, s)
		canvas.malen(Maler(context, false, 1f), (rechts - links) / s, (unten - oben) / s)
		canvas.restore()
	}

	// Der dunklere Ton läuft von links nach rechts und ist an der Kurve am Ende
	private fun flaeche(maler: Maler, canvas: Canvas, breite: Float, hoehe: Float, h: Abbiegehinweis) {
		maler.kasten(canvas, 0f, 0f, breite, hoehe, GELB)
		maler.kasten(canvas, 0f, 0f, breite * (100 - h.anteil.coerceIn(0, 100)) / 100f, hoehe, DUNKELGELB)
	}

	// Die Einheit ist kleiner als die Zahl
	private fun entfernung(maler: Maler, canvas: Canvas, h: Abbiegehinweis, x: Float, y: Float, groesse: Float, maxBreite: Float) {
		if (' ' !in h.entfernung) return maler.wort(canvas, h.entfernung, x, y, groesse, SCHRIFT, maxBreite = maxBreite, lage = Paint.Align.LEFT)
		val breite = maler.zahl(canvas, h.entfernung.substringBefore(' '), x, y, groesse, SCHRIFT, maxBreite - groesse * 0.6f, Paint.Align.LEFT)
		maler.wort(canvas, h.entfernung.substringAfter(' '), x + breite + 4f, y, groesse * 0.5f, SCHRIFT, lage = Paint.Align.LEFT)
	}

	private fun klein(maler: Maler, canvas: Canvas, breite: Float, hoehe: Float, h: Abbiegehinweis) {
		val mitte = hoehe / 2
		maler.symbol(canvas, h.symbol, 54f, mitte, 80f, SCHRIFT)
		entfernung(maler, canvas, h, 108f, mitte + 25f, 70f, 190f)
		val einzeln = h.dauer.isEmpty()
		maler.wort(canvas, h.richtung, breite - 16f, mitte + if (einzeln) 12f else -5f, 33f, SCHRIFT, maxBreite = 156f, lage = Paint.Align.RIGHT)
		if (!einzeln) maler.wort(canvas, h.dauer, breite - 16f, mitte + 28f, 30f, SCHRIFT, true, 156f, Paint.Align.RIGHT)
	}

	// Statt Tempo und Wind: Pfeil und Entfernung so groß wie das Tempo, darunter Richtung und was nach der Kurve kommt
	private fun riesig(maler: Maler, canvas: Canvas, breite: Float, hoehe: Float, h: Abbiegehinweis) {
		val unten = hoehe - 18f
		maler.symbol(canvas, h.symbol, 80f, 72f, 140f, SCHRIFT)
		entfernung(maler, canvas, h, 166f, 128f, 124f, breite - 180f)
		val rechts = if (h.ziel) 0f else 200f
		maler.wort(canvas, listOf(h.richtung, h.dauer).filter { it.isNotEmpty() }.joinToString(" · "), 16f, unten, 30f, SCHRIFT, maxBreite = breite - 40f - rechts, lage = Paint.Align.LEFT)
		if (h.ziel) return
		val werte = listOf(R.drawable.ic_wind to h.windText, R.drawable.ic_percentage to Format.dezimal(h.steigung))
		werte.forEachIndexed { index, (symbol, text) ->
			val x = breite - 16f - (1 - index) * 104f
			maler.zahl(canvas, text, x, unten, 32f, SCHRIFT, 64f, Paint.Align.RIGHT)
			maler.symbol(canvas, symbol, x - 82f, unten - 11f, 26f, SCHRIFT)
		}
	}

	// Mit mehr Höhe stehen auch Wind und Steigung nach der Kurve dabei
	private fun gross(maler: Maler, canvas: Canvas, breite: Float, hoehe: Float, h: Abbiegehinweis) {
		val mitte = hoehe / 2
		maler.symbol(canvas, h.symbol, 62f, mitte, 108f, SCHRIFT)
		entfernung(maler, canvas, h, 124f, mitte + 8f, 70f, 190f)
		maler.wort(canvas, listOf(h.richtung, h.dauer).filter { it.isNotEmpty() }.joinToString(" · "), 124f, mitte + 44f, 25f, SCHRIFT, maxBreite = 206f, lage = Paint.Align.LEFT)
		if (h.ziel) return
		maler.wort(canvas, "danach", breite - 16f, mitte - 34f, 20f, SCHRIFT, false, lage = Paint.Align.RIGHT)
		val werte = listOf(R.drawable.ic_wind to h.windText, R.drawable.ic_percentage to Format.dezimal(h.steigung))
		werte.forEachIndexed { index, (symbol, text) ->
			val y = mitte + 8f + index * 40f
			maler.symbol(canvas, symbol, breite - 112f, y - 11f, 30f, SCHRIFT)
			maler.zahl(canvas, text, breite - 16f, y, 35f, SCHRIFT, 78f, Paint.Align.RIGHT)
		}
	}
}
