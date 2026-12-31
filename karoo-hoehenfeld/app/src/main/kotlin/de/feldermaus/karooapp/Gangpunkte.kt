/*
 * Datei: Gangpunkte.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.min
import kotlin.math.roundToInt

// Ein Punkt pro Gang, der gewählte Gang als höhere Pille
object Gangpunkte {
	private const val BREITE = 112f
	private const val HOEHE = 20f
	private const val ABSTAND_MAX = 9f

	fun zeichnen(gang: Double?, anzahl: Double?, nacht: Boolean, faktor: Float): Bitmap? {
		val gewaehlt = gang?.takeIf { it.isFinite() }?.roundToInt() ?: return null
		val gaenge = anzahl?.takeIf { it.isFinite() }?.roundToInt()?.takeIf { it in 2..20 } ?: return null
		if (gewaehlt !in 1..gaenge) return null

		val bitmap = Bitmap.createBitmap((BREITE * faktor).roundToInt().coerceAtLeast(1), (HOEHE * faktor).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		canvas.scale(bitmap.width / BREITE, bitmap.height / HOEHE)
		val abstand = min(ABSTAND_MAX, (BREITE - 8f) / (gaenge - 1))
		val start = (BREITE - abstand * (gaenge - 1)) / 2f
		val paint = Paint(Paint.ANTI_ALIAS_FLAG)
		for (nummer in 1..gaenge) {
			val x = start + (nummer - 1) * abstand
			val aktiv = nummer == gewaehlt
			val radius = abstand * if (aktiv) 0.36f else 0.31f
			val halb = if (aktiv) 9f else radius
			paint.color = if (aktiv) SeitenFarben.akkuSymbol(Akkustufe.VOLL, nacht) else SeitenFarben.gangpunkt(nacht)
			canvas.drawRoundRect(x - radius, HOEHE / 2 - halb, x + radius, HOEHE / 2 + halb, radius, radius, paint)
		}
		return bitmap
	}
}
