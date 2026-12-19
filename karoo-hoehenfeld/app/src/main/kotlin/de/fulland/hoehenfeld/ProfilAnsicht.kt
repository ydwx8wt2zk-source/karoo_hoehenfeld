/*
 * Datei: ProfilAnsicht.kt
 * Version: 1.3.0
 * Geändert: 19.12.2026 11:36
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.widget.RemoteViews
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Höhenprofil der nächsten Kilometer, bei genug Höhe mit einer Zeile zum nächsten Anstieg
object ProfilAnsicht {
	private const val BASIS_BREITE = 480f
	private const val ZUSATZ_AB = 300f
	private const val WIND_HOEHE = 38f
	private const val MAX_PIXEL = 180_000f
	private val TEILUNGEN = listOf(24, 20, 15, 12, 10, 8, 6, 5, 4, 3, 2, 1)
	private val SCHRITTE = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0)

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: ProfilWerte?, nacht: Boolean, klick: PendingIntent? = null, abbiegen: Abbiegehinweis? = null): RemoteViews {
		return RemoteViews(context.packageName, R.layout.field_karte).apply {
			setImageViewBitmap(R.id.karte, zeichnen(context, breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), werte, nacht, abbiegen))
			if (klick != null) setOnClickPendingIntent(R.id.karte, klick)
		}
	}

	private fun zeichnen(context: Context, breite: Int, hoehe: Int, werte: ProfilWerte?, nacht: Boolean, abbiegen: Abbiegehinweis?): Bitmap {
		// Große Felder kleiner zeichnen, damit die Übertragung zum Karoo klein bleibt
		val verkleinern = min(1f, sqrt(MAX_PIXEL / (breite.toFloat() * hoehe)))
		val b = (breite * verkleinern).roundToInt().coerceAtLeast(1)
		val h = (hoehe * verkleinern).roundToInt().coerceAtLeast(1)
		val bitmap = Bitmap.createBitmap(b, h, Bitmap.Config.RGB_565)
		val canvas = Canvas(bitmap)
		val farbe = SeitenFarben.normal(nacht)
		val s = min(b / BASIS_BREITE, h / 130f)
		canvas.drawColor(farbe.hintergrund)

		if (werte == null) {
			val text = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 34f * s }
			val start = (b - text.measureText("Keine Route")) / 2f
			canvas.drawText("Keine Route", start, h / 2f + 12f * s, text)
			return bitmap
		}

		val zusatz = if (h / s >= ZUSATZ_AB) 86f * s else if (abbiegen != null) 74f * s else 0f
		kopf(context, canvas, werte, farbe, b.toFloat(), s)
		// Bleibt zu wenig Platz für den Graphen, fällt der Windstreifen weg
		val wind = if (werte.wind.isNotEmpty() && h - zusatz - 34f * s - WIND_HOEHE * s >= 96f * s) WIND_HOEHE * s else 0f
		graph(canvas, werte, farbe, nacht, b.toFloat(), 34f * s, h - zusatz - wind, s)
		if (wind > 0) windstreifen(canvas, werte.wind, b.toFloat(), h - zusatz - wind, s)
		if (abbiegen != null) {
			AbbiegeAnsicht.malen(context, canvas, h - zusatz, b.toFloat(), h.toFloat(), abbiegen)
			return bitmap
		}
		if (zusatz > 0) zeile(context, canvas, werte.felder, farbe, nacht, b.toFloat(), h - zusatz, h.toFloat(), s)
		return bitmap
	}

	private fun kopf(context: Context, canvas: Canvas, werte: ProfilWerte, farbe: Farbe, breite: Float, s: Float) {
		val schrift = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 22f * s }
		canvas.drawText(werte.titel, 12f * s, 25f * s, schrift)
		val rechts = "${werte.hoehenmeter} Hm"
		val start = breite - 12f * s - schrift.measureText(rechts)
		canvas.drawText(rechts, start, 25f * s, schrift)
		Windkopf.symbol(context, canvas, R.drawable.ic_trending_up, farbe, start - 15f * s, 17f * s, 22f * s)
	}

	private fun graph(canvas: Canvas, werte: ProfilWerte, farbe: Farbe, nacht: Boolean, breite: Float, oben: Float, unten: Float, s: Float) {
		val boden = unten - 28f * s
		val decke = oben + 30f * s
		val tief = werte.hoehen.min()
		// Flache Strecken nicht künstlich zu Bergen aufblasen
		val spanne = max(werte.hoehen.max() - tief, 40.0)
		val sockel = (boden - decke) * 0.12f
		fun x(index: Int): Float = breite * index / Profil.ABSCHNITTE
		fun y(hoehe: Double): Float = boden - sockel - ((hoehe - tief) / spanne).toFloat() * (boden - decke - sockel)

		val teile = TEILUNGEN.first { it == 1 || werte.km * 1000 / it >= 100 }
		val proTeil = Profil.ABSCHNITTE / teile
		// Ohne Kantenglättung bleiben zwischen den Flächen keine hellen Streifen
		val flaeche = Paint().apply { isAntiAlias = false }
		for (teil in 0 until teile) {
			val von = teil * proTeil
			val bis = von + proTeil
			val steigung = (werte.hoehen[bis] - werte.hoehen[von]) / (werte.km * 1000 / teile) * 100
			val pfad = Path().apply {
				moveTo(x(von), boden)
				for (index in von..bis) lineTo(x(index), y(werte.hoehen[index]))
				lineTo(x(bis), boden)
				close()
			}
			flaeche.color = SeitenFarben.steigung(steigung)?.hintergrund ?: SeitenFarben.flach()
			canvas.drawPath(pfad, flaeche)
		}

		val linie = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = farbe.schrift
			style = Paint.Style.STROKE
			strokeWidth = 4f * s
			strokeJoin = Paint.Join.ROUND
		}
		canvas.drawPath(
			Path().apply {
				moveTo(x(0), y(werte.hoehen[0]))
				for (index in 1..Profil.ABSCHNITTE) lineTo(x(index), y(werte.hoehen[index]))
			},
			linie,
		)

		// Höchster Punkt
		val gipfel = werte.hoehen.indices.maxByOrNull { werte.hoehen[it] } ?: 0
		val schrift = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 22f * s }
		val text = "${werte.hoehen[gipfel].roundToInt()} m"
		val halb = schrift.measureText(text) / 2f
		canvas.drawText(text, x(gipfel).coerceIn(halb + 4f * s, breite - halb - 4f * s) - halb, y(werte.hoehen[gipfel]) - 9f * s, schrift)

		// Kilometer unter dem Graphen
		val achse = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 19f * s }
		val schritt = SCHRITTE.firstOrNull { werte.km / it <= 5.01 } ?: SCHRITTE.last()
		val ende = (werte.km / schritt + 0.01).toInt()
		for (nummer in 0..ende) {
			val km = nummer * schritt
			val zahl = if (schritt < 1) Format.dezimal(km) else km.roundToInt().toString()
			val beschriftung = if (nummer == ende) "$zahl km" else zahl
			val weite = achse.measureText(beschriftung)
			val mitte = (breite * km / werte.km).toFloat()
			canvas.drawText(beschriftung, (mitte - weite / 2f).coerceIn(4f * s, breite - weite - 4f * s), unten - 7f * s, achse)
		}
	}

	private fun windstreifen(canvas: Canvas, stuecke: List<Windstueck>, breite: Float, oben: Float, s: Float) {
		val zelle = breite / stuecke.size
		stuecke.forEachIndexed { index, stueck ->
			val farbe = SeitenFarben.windart(stueck.art)
			val links = index * zelle + if (index == 0) 0f else s
			val rechts = (index + 1) * zelle - if (index == stuecke.lastIndex) 0f else s
			canvas.drawRect(links, oben, rechts, oben + 34f * s, Paint().apply { color = farbe.hintergrund })
			Windkopf.pfeil(canvas, farbe, (links + rechts) / 2f, oben + 17f * s, 30f * s, stueck.grad.toFloat())
		}
	}

	private fun zeile(context: Context, canvas: Canvas, felder: List<ProfilFeld>, normal: Farbe, nacht: Boolean, breite: Float, oben: Float, unten: Float, s: Float) {
		canvas.drawRect(0f, oben, breite, unten, Paint().apply { color = SeitenFarben.linie(nacht) })
		val zelle = breite / felder.size
		felder.forEachIndexed { index, feld ->
			val farbe = SeitenFarben.steigung(feld.steigung) ?: normal
			val links = index * zelle + if (index == 0) 0f else s
			val rechts = (index + 1) * zelle - if (index == felder.lastIndex) 0f else s
			canvas.drawRect(links, oben + 2f * s, rechts, unten, Paint().apply { color = farbe.hintergrund })

			val mitte = (links + rechts) / 2f
			val titel = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 17f * s }
			val start = mitte - (titel.measureText(feld.titel) + 21f * s) / 2f
			Windkopf.symbol(context, canvas, feld.symbol, farbe, start + 9f * s, oben + 19f * s, 18f * s)
			canvas.drawText(feld.titel, start + 21f * s, oben + 25f * s, titel)
			val wert = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 42f * s }
			Windkopf.einpassen(wert, feld.text, rechts - links - 12f * s)
			canvas.drawText(feld.text, mitte - wert.measureText(feld.text) / 2f, oben + 70f * s, wert)
		}
	}
}
