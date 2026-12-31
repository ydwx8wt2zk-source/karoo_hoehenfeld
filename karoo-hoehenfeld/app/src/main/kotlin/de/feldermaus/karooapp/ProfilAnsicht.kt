/*
 * Datei: ProfilAnsicht.kt
 * Version: 1.8.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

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
		val schritt = SCHRITTE.firstOrNull { werte.km / it <= 5.01 } ?: SCHRITTE.last()
		val ende = (werte.km / schritt + 0.01).toInt()

		// Feine Kilometerlinien hinter dem Profil
		val raster = Paint().apply {
			color = if (maler.nacht) Color.rgb(0x3A, 0x3A, 0x3A) else Color.rgb(0xE6, 0xE6, 0xE6)
			strokeWidth = max(1f, s)
		}
		for (nummer in 1..ende) {
			val mitte = (breite * nummer * schritt / werte.km).toFloat().coerceAtMost(breite - s)
			canvas.drawLine(mitte, decke - 24f * s, mitte, boden, raster)
		}

		// Blasse Flächen in der Farbe der Steigung, flach zart grün; ohne Kantenglättung bleiben keine hellen Streifen
		val teile = TEILUNGEN.first { it == 1 || werte.km * 1000 / it >= 100 }
		val proTeil = Profil.ABSCHNITTE / teile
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
			flaeche.color = blass(steigung, farbe.hintergrund, maler.nacht)
			canvas.drawPath(pfad, flaeche)
		}
		canvas.drawLine(0f, boden, breite, boden, raster.apply { color = if (maler.nacht) Color.rgb(0x4A, 0x4A, 0x4A) else Color.rgb(0xCD, 0xCD, 0xCD) })

		// Höchster Punkt
		val gipfel = werte.hoehen.indices.maxByOrNull { werte.hoehen[it] } ?: 0
		val schrift = Windkopf.schrift(farbe, Typeface.BOLD).apply { textSize = 24f * s }
		val text = "${werte.hoehen[gipfel].roundToInt()} m"
		val halb = schrift.measureText(text) / 2f
		Zahlenschrift.fuer(schrift, text)
		canvas.drawText(text, x(gipfel).coerceIn(halb + 4f * s, breite - halb - 4f * s) - halb, y(werte.hoehen[gipfel]) - 9f * s, schrift)

		werte.anstieg?.let { anstieg(maler, canvas, it, werte, breite, decke, boden, s, ::x, ::y) }

		// Die eigene Stelle ist immer ganz links, mit Schatten und Ring
		val hier = y(werte.hoehen[0])
		maler.paint.style = Paint.Style.FILL
		maler.paint.color = if (maler.nacht) Color.BLACK else Color.rgb(0xAA, 0xAA, 0xAA)
		canvas.drawCircle(12f * s, hier + 2f * s, 12f * s, maler.paint)
		maler.paint.color = if (maler.nacht) Color.rgb(0x21, 0x20, 0x21) else Color.WHITE
		canvas.drawCircle(11f * s, hier, 11f * s, maler.paint)
		maler.paint.color = farbe.schrift
		canvas.drawCircle(11f * s, hier, 7f * s, maler.paint)

		// Kilometer unter dem Graphen, klein und grau
		val achse = Windkopf.schrift(Farbe(0, SeitenFarben.grau(maler.nacht)), Typeface.BOLD).apply {
			textSize = 18f * s
			typeface = Zahlenschrift.holen(maler.context)
		}
		for (nummer in 1..ende) {
			val km = nummer * schritt
			val zahl = if (schritt < 1) Format.dezimal(km) else km.roundToInt().toString()
			val beschriftung = if (nummer == ende) "+$zahl km" else "+$zahl"
			val weite = achse.measureText(beschriftung)
			val mitte = (breite * km / werte.km).toFloat()
			canvas.drawText(beschriftung, (mitte - weite / 2f).coerceIn(4f * s, breite - weite - 4f * s), unten - 7f * s, achse)
		}
	}

	private fun blass(steigung: Double, grund: Int, nacht: Boolean): Int {
		val farbe = SeitenFarben.steigung(steigung)
		return when {
			farbe == null -> mischen(SeitenFarben.GRUEN.hintergrund, if (nacht) 0.5f else 0.35f, grund)
			steigung < 0 -> mischen(farbe.hintergrund, if (nacht) 0.6f else 0.4f, grund)
			else -> mischen(farbe.hintergrund, if (nacht) 0.75f else 0.55f, grund)
		}
	}

	private fun mischen(farbe: Int, anteil: Float, grund: Int): Int = Color.rgb(
		(Color.red(farbe) * anteil + Color.red(grund) * (1 - anteil)).roundToInt(),
		(Color.green(farbe) * anteil + Color.green(grund) * (1 - anteil)).roundToInt(),
		(Color.blue(farbe) * anteil + Color.blue(grund) * (1 - anteil)).roundToInt(),
	)

	// Nächster Anstieg als volles Rechteck in der Farbe seiner Steigung, mit Linie zu seinem Beginn
	private fun anstieg(maler: Maler, canvas: Canvas, anstieg: Profilanstieg, werte: ProfilWerte, breite: Float, decke: Float, boden: Float, s: Float, x: (Int) -> Float, y: (Double) -> Float) {
		if (boden - decke < 90f * s) return
		val index = (anstieg.von / (werte.km * 1000) * Profil.ABSCHNITTE).roundToInt().coerceIn(0, Profil.ABSCHNITTE)
		val mx = x(index)
		val my = y(werte.hoehen[index])
		val farbe = SeitenFarben.steigung(anstieg.steigung)?.takeIf { anstieg.steigung >= 2 } ?: SeitenFarben.GRUEN
		val titel = "Anstieg ${anstieg.nummer}/${anstieg.anzahl}"
		val zeile = "in ${Format.kilometer(anstieg.von)} km · Ø ${Format.dezimal(anstieg.steigung)} %"
		val weite = (max(maler.breite(titel, 19f), maler.breite(zeile, 16f)) + 58f) * s
		val hoch = 46f * s
		// Bevorzugt links vom Beginn über dem flacheren Stück davor
		val links = (mx - weite * 0.75f).coerceIn(4f * s, max(4f * s, breite - weite - 4f * s))
		var oben = decke - 6f * s
		// Unter der Kachel muss das Profil frei bleiben
		val frei = (0..Profil.ABSCHNITTE).filter { x(it) in links..(links + weite) }.minOfOrNull { y(werte.hoehen[it]) } ?: boden
		if (oben + hoch > frei - 4f * s) oben = frei - hoch - 6f * s
		if (oben < decke - 30f * s) return
		val ueber = mx in links..(links + weite)
		val anker = if (links + weite <= mx) links + weite else links
		val linie = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			style = Paint.Style.STROKE
			strokeWidth = 2f * s
			color = if (maler.nacht) Color.rgb(0x96, 0x96, 0x96) else Color.rgb(0x78, 0x78, 0x78)
		}
		canvas.drawPath(Path().apply {
			if (ueber) {
				moveTo(mx, oben + hoch)
			} else {
				moveTo(anker, oben + hoch / 2)
				lineTo(mx, oben + hoch / 2)
			}
			lineTo(mx, my)
		}, linie)
		val flaeche = Farbstil.gedaempft(farbe.hintergrund, maler.nacht)
		canvas.drawRect(links, oben, links + weite, oben + hoch, Paint().apply { color = flaeche })
		maler.paint.style = Paint.Style.FILL
		maler.paint.color = Farbstil.grund(maler.nacht)
		canvas.drawCircle(mx, my, 6f * s, maler.paint)
		canvas.drawCircle(mx, my, 6f * s, Paint(Paint.ANTI_ALIAS_FLAG).apply {
			style = Paint.Style.STROKE
			strokeWidth = 3f * s
			color = Farbstil.schrift(maler.nacht)
		})
		canvas.save()
		canvas.scale(s, s)
		val l = links / s
		val o = oben / s
		maler.symbol(canvas, R.drawable.ic_mountain, l + 24f, o + 23f, 30f, farbe.schrift)
		maler.wort(canvas, titel, l + 46f, o + 21f, 19f, farbe.schrift, lage = Paint.Align.LEFT)
		maler.wort(canvas, zeile, l + 46f, o + 40f, 16f, farbe.schrift, lage = Paint.Align.LEFT)
		canvas.restore()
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
