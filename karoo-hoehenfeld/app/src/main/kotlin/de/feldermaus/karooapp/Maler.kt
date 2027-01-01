/*
 * Datei: Maler.kt
 * Version: 1.8.0
 * Geändert: 01.01.2027 17:10
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import kotlin.math.roundToInt

// Farben der neuen Darstellung: grün ist gut, orange heißt aufpassen, rot handeln. Dunkle Flächen lassen sich antippen.
object Farbstil {
	val GRUEN = Color.rgb(0x1B, 0x9A, 0x4A)
	val ORANGE = Color.rgb(0xF5, 0xA3, 0x07)
	val ROT = Color.rgb(0xD6, 0x28, 0x39)
	val BLAU = Color.rgb(0x2F, 0x6F, 0xD6)
	// Signalfarben für Verkehr von hinten, nachts genauso hell
	// Radarfarben wie in der Seitenleiste des Karoo
	val RADAR_GELB = Color.rgb(0xF9, 0xED, 0x4E)
	val RADAR_ROT = Color.rgb(0xE8, 0x31, 0x21)
	val RADAR_GRUEN = Color.rgb(0x75, 0xF8, 0x4D)
	val MUSIK_HELL = Color.rgb(0x4A, 0xDE, 0x80)
	val ZONEN = listOf(Color.rgb(0x9A, 0x9A, 0x9A), BLAU, GRUEN, ORANGE, Color.rgb(0xF0, 0x64, 0x2A), ROT, Color.rgb(0x8A, 0x3F, 0xC4))

	// Bei fünf Zonen entfällt das helle Rot, damit die höchste wirklich rot ist
	fun zone(zone: Int, anzahl: Int): Int = ZONEN[if (anzahl <= 5 && zone >= 4) 5 else zone.coerceAtMost(ZONEN.lastIndex)]

	// Trennlinien zwischen den Feldern
	fun linie(nacht: Boolean): Int = if (nacht) Color.rgb(0x58, 0x58, 0x58) else Color.rgb(0xB4, 0xB4, 0xB4)

	// Nachts dunkelgrau statt schwarz, der Wert lässt sich im kleinen Bildformat exakt darstellen
	fun grund(nacht: Boolean): Int = if (nacht) Color.rgb(0x21, 0x20, 0x21) else Color.WHITE

	fun schrift(nacht: Boolean): Int = if (nacht) Color.WHITE else Color.BLACK

	fun neben(nacht: Boolean): Int = if (nacht) Color.rgb(0xC4, 0xC4, 0xC4) else Color.rgb(0x44, 0x44, 0x44)

	fun leer(nacht: Boolean): Int = if (nacht) Color.rgb(0x38, 0x38, 0x38) else Color.rgb(0xDF, 0xDF, 0xDF)

	fun band(nacht: Boolean): Int = if (nacht) Color.rgb(0x29, 0x28, 0x29) else Color.rgb(0xEF, 0xEF, 0xEF)

	// Hintergrund und Tasten der antippbaren Seiten
	// Nachts etwas weniger Farbe, damit kräftige Töne nicht blenden
	fun gedaempft(farbe: Int, nacht: Boolean): Int {
		if (!nacht) return farbe
		val hsv = FloatArray(3)
		Color.colorToHSV(farbe, hsv)
		hsv[1] *= 0.75f
		return Color.HSVToColor(Color.alpha(farbe), hsv)
	}

	fun dunkel(nacht: Boolean): Int = if (nacht) Color.rgb(0x14, 0x14, 0x14) else Color.rgb(0x1F, 0x29, 0x33)

	fun taste(nacht: Boolean): Int = if (nacht) Color.rgb(0x33, 0x33, 0x33) else Color.rgb(0x3A, 0x46, 0x52)

	fun musikGrund(nacht: Boolean): Int = if (nacht) Color.rgb(0x06, 0x21, 0x0F) else Color.rgb(0x0C, 0x3B, 0x1E)

	fun gut(nacht: Boolean): Int = if (nacht) Color.rgb(0x35, 0xC4, 0x6A) else Color.rgb(0x15, 0x80, 0x3D)

	fun blau(nacht: Boolean): Int = if (nacht) Color.rgb(0x4C, 0x8D, 0xFF) else Color.rgb(0x1D, 0x5F, 0xBF)

	// Abgerundete Flächen auf normalem Hintergrund
	fun kachel(nacht: Boolean): Int = if (nacht) Color.rgb(0x26, 0x26, 0x26) else Color.rgb(0xED, 0xEF, 0xF1)

	// Auf der dunklen Musikseite
	val MUSIK_TASTE = Color.rgb(0x14, 0x66, 0x3A)
	val MUSIK_RUHIG = Color.rgb(0x14, 0x53, 0x2D)

	fun dunkler(farbe: Int, anteil: Float): Int = Color.rgb((Color.red(farbe) * anteil).roundToInt(), (Color.green(farbe) * anteil).roundToInt(), (Color.blue(farbe) * anteil).roundToInt())

	// Schwarz auf Orange, sonst Weiß
	fun auf(farbe: Int): Int = if (farbe == ORANGE || farbe == MUSIK_HELL || farbe == RADAR_GELB || farbe == RADAR_GRUEN) Color.BLACK else Color.WHITE

	// Kopf nach Wind, die Schrift ist immer weiß. Nachts gedämpft.
	fun wind(gegenwind: Int?, nacht: Boolean): Int = when (SeitenFarben.wind(gegenwind)) {
		SeitenFarben.GRUEN -> if (nacht) Color.rgb(0x14, 0x63, 0x2F) else GRUEN
		SeitenFarben.ORANGE -> if (nacht) Color.rgb(0x75, 0x40, 0x00) else Color.rgb(0xC2, 0x62, 0x0A)
		SeitenFarben.ROT -> if (nacht) Color.rgb(0x6E, 0x18, 0x26) else ROT
		else -> if (nacht) Color.rgb(0x2B, 0x33, 0x3A) else Color.rgb(0x50, 0x60, 0x6E)
	}

	// Zarter Farbton einer Fläche. Gerundet auf Werte, die auch im kleinen Bildformat exakt gleich aussehen.
	fun zart(farbe: Int, nacht: Boolean, kraft: Float = 1f): Int {
		val anteil = (if (nacht) 0.2f else 0.14f) * kraft
		val grund = grund(nacht)
		fun misch(a: Int, b: Int) = (a * anteil + b * (1 - anteil)).roundToInt()
		return genau(Color.rgb(misch(Color.red(farbe), Color.red(grund)), misch(Color.green(farbe), Color.green(grund)), misch(Color.blue(farbe), Color.blue(grund))))
	}

	fun genau(farbe: Int): Int {
		val rot = Color.red(farbe) shr 3
		val gruen = Color.green(farbe) shr 2
		val blau = Color.blue(farbe) shr 3
		return Color.rgb((rot shl 3) or (rot shr 2), (gruen shl 2) or (gruen shr 4), (blau shl 3) or (blau shr 2))
	}
}

// Schmale, fette Schrift für alle Zahlen der App (Roboto Condensed, OFL, Lizenz in assets), einmal geladen
object Zahlenschrift {
	@Volatile
	private var schrift: Typeface? = null

	fun holen(context: Context): Typeface = schrift ?: (try {
		if (Build.VERSION.SDK_INT >= 26) context.resources.getFont(R.font.zahlen_schmal) else Typeface.create("sans-serif-condensed", Typeface.BOLD)
	} catch (e: Exception) {
		Typeface.create("sans-serif-condensed", Typeface.BOLD)
	}).also { schrift = it }

	// Zahlen wie 11:01, 104 m oder NP 195 bekommen die schmale Schrift, Wörter nicht
	fun istZahl(text: String): Boolean {
		val ziffern = text.count { it.isDigit() }
		return ziffern > 0 && ziffern >= text.count { it.isLetter() }
	}

	// Setzt die schmale Schrift, wenn der Text eine Zahl ist und die Schrift schon geladen wurde
	fun fuer(stift: Paint, text: String) {
		if (istZahl(text)) schrift?.let { stift.typeface = it }
	}
}

// Zeichenhilfen mit den Maßen der 480 Punkte breiten Vorlage
class Maler(val context: Context, val nacht: Boolean, private val faktor: Float) {
	val paint = Paint(Paint.ANTI_ALIAS_FLAG)

	fun bild(breite: Float, hoehe: Float, grund: Int, art: Bitmap.Config = Bitmap.Config.RGB_565, malen: Canvas.() -> Unit): Bitmap {
		val bitmap = Bitmap.createBitmap((breite * faktor).roundToInt().coerceAtLeast(1), (hoehe * faktor).roundToInt().coerceAtLeast(1), art)
		Canvas(bitmap).apply {
			if (grund != Color.TRANSPARENT) drawColor(grund)
			scale(bitmap.width / breite, bitmap.height / hoehe)
			malen()
		}
		return bitmap
	}

	// Farbverlauf nach rechts unten, wirkt ruhiger als eine einfarbige Fläche
	fun verlauf(canvas: Canvas, x: Float, y: Float, breite: Float, hoehe: Float, farbe: Int) {
		val dunkel = Farbstil.dunkler(farbe, 0.62f)
		val flaeche = Paint(Paint.DITHER_FLAG).apply { shader = LinearGradient(x, y, x + breite, y + hoehe, farbe, dunkel, Shader.TileMode.CLAMP) }
		canvas.drawRect(x, y, x + breite, y + hoehe, flaeche)
	}

	// Enthält nur die Deckkraft und ist halb so groß, die Farbe kommt erst beim Anzeigen dazu
	fun maske(breite: Float, hoehe: Float, malen: Canvas.() -> Unit): Bitmap = bild(breite, hoehe, Color.TRANSPARENT, Bitmap.Config.ALPHA_8, malen)

	fun kasten(canvas: Canvas, x: Float, y: Float, breite: Float, hoehe: Float, farbe: Int, rund: Float = 0f) {
		paint.style = Paint.Style.FILL
		paint.color = farbe
		canvas.drawRoundRect(x, y, x + breite, y + hoehe, rund, rund, paint)
	}

	fun symbol(canvas: Canvas, id: Int, x: Float, y: Float, groesse: Float, farbe: Int) = Windkopf.symbol(context, canvas, id, Farbe(0, farbe), x, y, groesse)

	private fun stift(farbe: Int, groesse: Float, fett: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = farbe
		textSize = groesse
		typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
		// Alle Ziffern gleich breit, damit Zahlen beim Wechsel nicht springen
		fontFeatureSettings = "tnum"
		if (!fett) halbfett(this)
	}

	// Etwas leichter als fett, ältere Geräte kennen nur fett
	private fun halbfett(stift: Paint) {
		if (Build.VERSION.SDK_INT >= 28) stift.typeface = Typeface.create(Typeface.DEFAULT, 600, false)
	}

	fun breite(text: String, groesse: Float): Float = stift(Color.BLACK, groesse, true).measureText(text)

	// Breite einer Zahl, wie zahl() sie zeichnet
	fun zahlBreite(text: String, groesse: Float, klein: Float): Float {
		val ganz = text.substringBefore('.')
		val stift = stift(Color.BLACK, groesse, true).apply { typeface = Zahlenschrift.holen(context) }
		val rest = text.removePrefix(ganz)
		return stift.measureText(ganz) + stift.apply { textSize = groesse * klein }.measureText(rest)
	}

	fun wort(canvas: Canvas, text: String, x: Float, y: Float, groesse: Float, farbe: Int, fett: Boolean = true, maxBreite: Float = 999f, lage: Paint.Align = Paint.Align.CENTER) {
		val stift = stift(farbe, groesse, fett)
		if (Zahlenschrift.istZahl(text)) stift.typeface = Zahlenschrift.holen(context)
		stift.textAlign = lage
		Windkopf.einpassen(stift, text, maxBreite)
		canvas.drawText(text, x, y, stift)
	}

	// Große Zahl in schmaler Schrift mit kleiner Nachkommastelle, zurück kommt die Breite
	fun zahl(canvas: Canvas, text: String, x: Float, y: Float, groesse: Float, farbe: Int, maxBreite: Float = 999f, lage: Paint.Align = Paint.Align.CENTER, klein: Float = 0.55f): Float {
		val ganz = text.substringBefore('.')
		val rest = text.removePrefix(ganz)
		val gross = stift(farbe, groesse, true)
		val nach = stift(farbe, groesse * klein, true)
		gross.typeface = Zahlenschrift.holen(context)
		nach.typeface = gross.typeface
		val breite = gross.measureText(ganz) + nach.measureText(rest)
		val passend = if (breite > maxBreite) maxBreite / breite else 1f
		gross.textSize *= passend
		nach.textSize *= passend
		val links = when (lage) {
			Paint.Align.LEFT -> x
			Paint.Align.RIGHT -> x - breite * passend
			else -> x - breite * passend / 2
		}
		canvas.drawText(ganz, links, y, gross)
		canvas.drawText(rest, links + gross.measureText(ganz), y, nach)
		return breite * passend
	}
}

// Text als Maske in der schmalen Zahlenschrift: eine eigene Schrift kommt über RemoteViews nicht beim Karoo an
object Zahlenbild {
	fun bild(context: Context, text: String, groesse: Float, maxBreite: Float, klein: Boolean = false): Bitmap {
		val stift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Zahlenschrift.holen(context)
			color = Color.BLACK
		}
		val punkt = if (klein) text.indexOf('.') else -1
		val vorn = if (punkt < 0) text else text.substring(0, punkt)
		val hinten = if (punkt < 0) "" else text.substring(punkt)
		fun breite(g: Float): Float {
			stift.textSize = g
			val a = stift.measureText(vorn)
			stift.textSize = g * 0.6f
			return a + stift.measureText(hinten)
		}
		val passend = if (breite(groesse) > maxBreite) groesse * maxBreite / breite(groesse) else groesse
		val gesamt = breite(passend)
		stift.textSize = passend
		// Nur so hoch wie die Zeichen selbst, das spart Speicher im Datenfeld
		val rahmen = android.graphics.Rect()
		stift.getTextBounds(vorn.ifBlank { "0" }, 0, vorn.ifBlank { "0" }.length, rahmen)
		val oben = -rahmen.top + 1f
		val bild = Bitmap.createBitmap((gesamt + 2).toInt().coerceAtLeast(1), (rahmen.height() + 2).coerceAtLeast(1), Bitmap.Config.ALPHA_8)
		val canvas = Canvas(bild)
		canvas.drawText(vorn, 1f, oben, stift)
		if (hinten.isNotEmpty()) {
			val x = 1f + stift.measureText(vorn)
			stift.textSize = passend * 0.6f
			canvas.drawText(hinten, x, oben, stift)
		}
		return bild
	}
}
