/*
 * Datei: ProfilAnsicht.kt
 * Version: 1.7.0
 * Geändert: 29.12.2026 20:59
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
	private const val WIND_HOEHE = 42f
	private const val MAX_PIXEL = 180_000f
	private const val STEIL_AB = 5.0
	private val TEILUNGEN = listOf(24, 20, 15, 12, 10, 8, 6, 5, 4, 3, 2, 1)
	private val SCHRITTE = listOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0)

	fun bauen(context: Context, breite: Int, hoehe: Int, werte: ProfilWerte?, nacht: Boolean, klick: PendingIntent? = null): RemoteViews {
		return RemoteViews(context.packageName, R.layout.field_karte).apply {
			setImageViewBitmap(R.id.karte, zeichnen(context, breite.coerceAtLeast(1), hoehe.coerceAtLeast(1), werte, nacht))
			if (klick != null) setOnClickPendingIntent(R.id.karte, klick)
		}
	}

	private fun zeichnen(context: Context, breite: Int, hoehe: Int, werte: ProfilWerte?, nacht: Boolean): Bitmap {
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

		val zusatz = if (h / s >= ZUSATZ_AB) 88f * s else 0f
		// In niedrigen Feldern ist auch die Titelzeile niedriger
		val titel = (if (h / s >= 190f) 50f else 38f) * s
		kopf(Maler(context, nacht, 1f), canvas, werte, b / s, titel / s, s)
		// Bleibt zu wenig Platz für den Graphen, fällt der Windstreifen weg
		val wind = if (werte.wind.isNotEmpty() && h - zusatz - titel - WIND_HOEHE * s >= 96f * s) WIND_HOEHE * s else 0f
		graph(Maler(context, nacht, 1f), canvas, werte, farbe, b.toFloat(), titel, h - zusatz - wind, s)
		if (wind > 0) windstreifen(canvas, werte.wind, b.toFloat(), h - zusatz - wind, s)
		if (zusatz > 0) zeile(Maler(context, nacht, 1f), canvas, werte.felder, b / s, (h - zusatz) / s, h / s, s)
		return bitmap
	}

	// Links die Reichweite als Taste, daneben die Höhenmeter bis dahin
	private fun kopf(maler: Maler, canvas: Canvas, werte: ProfilWerte, breite: Float, hoehe: Float, s: Float) {
		canvas.save()
		canvas.scale(s, s)
		val taste = maler.breite(werte.titel, 29f) + 30f
		maler.kasten(canvas, 6f, 5f, taste, hoehe - 8f, if (maler.nacht) Farbstil.taste(true) else Farbstil.dunkel(false), 10f)
		val grundlinie = hoehe / 2 + 10f
		maler.wort(canvas, werte.titel, 6f + taste / 2, grundlinie + 1f, 29f, Color.WHITE)
		maler.symbol(canvas, R.drawable.ic_trending_up, taste + 32f, hoehe / 2 + 1f, 32f, Farbstil.neben(maler.nacht))
		val meter = werte.hoehenmeter.toString()
		maler.wort(canvas, meter, taste + 54f, grundlinie + 2f, 34f, Farbstil.schrift(maler.nacht), maxBreite = breite - taste - 100f, lage = Paint.Align.LEFT)
		maler.wort(canvas, "Hm", taste + 60f + maler.breite(meter, 34f), grundlinie + 2f, 23f, Farbstil.schrift(maler.nacht), lage = Paint.Align.LEFT)
		canvas.restore()
	}

	private fun graph(maler: Maler, canvas: Canvas, werte: ProfilWerte, farbe: Farbe, breite: Float, oben: Float, unten: Float, s: Float) {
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
		var steilste: Triple<Int, Double, Int>? = null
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
			if (steigung >= STEIL_AB && steigung > (steilste?.second ?: 0.0)) steilste = Triple((von + bis) / 2, steigung, flaeche.color)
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

		steilste?.let { (index, steigung, ton) -> schild(canvas, farbe, "${steigung.roundToInt()} %", ton, x(index), y(werte.hoehen[index]), boden, breite, s) }

		// Die eigene Stelle ist immer ganz links
		maler.paint.style = Paint.Style.FILL
		maler.paint.color = farbe.hintergrund
		canvas.drawCircle(11f * s, y(werte.hoehen[0]), 11f * s, maler.paint)
		maler.paint.color = farbe.schrift
		canvas.drawCircle(11f * s, y(werte.hoehen[0]), 8f * s, maler.paint)

		// Höchster Punkt
		val gipfel = werte.hoehen.indices.maxByOrNull { werte.hoehen[it] } ?: 0
		val schrift = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 24f * s }
		val text = "${werte.hoehen[gipfel].roundToInt()} m"
		val halb = schrift.measureText(text) / 2f
		Zahlenschrift.fuer(schrift, text)
		canvas.drawText(text, x(gipfel).coerceIn(halb + 4f * s, breite - halb - 4f * s) - halb, y(werte.hoehen[gipfel]) - 9f * s, schrift)

		// Kilometer unter dem Graphen
		val achse = Windkopf.schrift(farbe, Typeface.NORMAL).apply { textSize = 21f * s }
		val schritt = SCHRITTE.firstOrNull { werte.km / it <= 5.01 } ?: SCHRITTE.last()
		val ende = (werte.km / schritt + 0.01).toInt()
		for (nummer in 1..ende) {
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
			canvas.drawRect(links, oben, rechts, oben + 38f * s, Paint().apply { color = farbe.hintergrund })
			Windkopf.pfeil(canvas, farbe, (links + rechts) / 2f, oben + 19f * s, 36f * s, stueck.grad.toFloat())
		}
	}

	// Die größte Steigung steht direkt am steilsten Stück
	private fun schild(canvas: Canvas, farbe: Farbe, text: String, ton: Int, x: Float, kurve: Float, boden: Float, breite: Float, s: Float) {
		val hoch = 30f * s
		if (boden - kurve < hoch + 12f * s) return
		val schrift = Windkopf.schrift(Farbe(0, if (ton == SeitenFarben.ROT.hintergrund && farbe.schrift == Color.BLACK) ton else farbe.schrift), Typeface.BOLD).apply { textSize = 23f * s }
		val halb = schrift.measureText(text) / 2 + 8f * s
		val mitte = x.coerceIn(halb + 4f * s, breite - halb - 4f * s)
		val oben = ((kurve + boden) / 2 - hoch / 2).coerceIn(kurve + 8f * s, boden - hoch - 4f * s)
		canvas.drawRoundRect(mitte - halb, oben, mitte + halb, oben + hoch, 8f * s, 8f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = farbe.hintergrund })
		Zahlenschrift.fuer(schrift, text)
		canvas.drawText(text, mitte - halb + 8f * s, oben + 23f * s, schrift)
	}

	private fun zeile(maler: Maler, canvas: Canvas, felder: List<ProfilFeld>, breite: Float, oben: Float, unten: Float, s: Float) {
		val nacht = maler.nacht
		val zelle = breite / felder.size
		canvas.save()
		canvas.scale(s, s)
		felder.forEachIndexed { index, feld ->
			val x = index * zelle
			val farbe = SeitenFarben.steigung(feld.steigung)
			farbe?.let { maler.kasten(canvas, x, oben, zelle, unten - oben, it.hintergrund) }
			maler.symbol(canvas, feld.symbol, x + 21f, oben + 18f, 27f, farbe?.schrift ?: Farbstil.neben(nacht))
			maler.wort(canvas, feld.titel, x + zelle / 2 + 14f, oben + 26f, 23f, farbe?.schrift ?: Farbstil.neben(nacht), maxBreite = zelle - 50f)
			maler.zahl(canvas, feld.text, x + zelle / 2, oben + 79f, 58f, farbe?.schrift ?: Farbstil.schrift(nacht), zelle - 14f)
			if (index > 0) maler.kasten(canvas, x - 1f, oben, 2f, unten - oben, Farbstil.linie(nacht))
		}
		maler.kasten(canvas, 0f, oben - 1f, breite, 2f, Farbstil.linie(nacht))
		canvas.restore()
	}
}
