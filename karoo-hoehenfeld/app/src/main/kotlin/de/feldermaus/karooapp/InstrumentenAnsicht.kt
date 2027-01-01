/*
 * Datei: InstrumentenAnsicht.kt
 * Version: 1.8.0
 * Geändert: 01.01.2027 16:00
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// verlauf sind die letzten zehn Minuten, regen ist die Stärke von 0 bis 3 für je fünf Minuten
data class Instrumente(val zonenzeit: List<Int> = emptyList(), val hoehenbild: Hoehenbild? = null, val verlauf: List<Verlaufspunkt> = emptyList(), val regen: List<Int>? = null, val farbig: Boolean = false, val licht: Lichtstufe? = null, val menue: Boolean = false, val verkehr: Verkehr = Verkehr(), val neben: Map<Messfeld, Nebenwert> = emptyMap(), val wechsel: Wechsel? = null, val neu: Boolean = false, val landschaft: Landschaft? = null) {
	companion object {
		val VORSCHAU = Instrumente(listOf(12, 44, 36, 9, 3), Hoehenbild(listOf(120, 124, 131, 128, 135, 146, 142, 148, 155, 168, 160, 152, 157, 149, 140), 0.5f, 120.0), verlauf(), listOf(0, 0, 0, 0, 0, 0, 1, 2, 3, 2, 1, 0), wechsel = Wechsel.Berg(3_400.0, 5.2, false))
		private fun verlauf() = listOf(24, 23, 22, 21, 23, 25, 26, 25, 25, 24, 23, 22, 24, 25, 27, 28, 27, 26, 27, 28, 30, 29, 29, 28, 27, 29, 30, 29, 30, 31, 32, 31, 31, 30, 29, 28, 30, 31, 29, 28).mapIndexed { index, kmh -> Verlaufspunkt(kmh, (135 + 14 * sin(index / 5.0) + index * 0.4).roundToInt()) }
	}
}

// Hauptseite mit Rundinstrumenten für Leistung und Puls. Nur die Grafiken sind Bilder, damit die Übertragung zum Karoo klein bleibt.
object InstrumentenAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 726f
	private const val START = 150f
	private const val BOGEN = 240f
	private const val KADENZ_VON = 80f
	private const val KADENZ_BIS = 95f
	private val ZONENFARBEN = listOf(Color.rgb(0x9A, 0x9A, 0x9A), SeitenFarben.BLAU.hintergrund, SeitenFarben.GRUEN.hintergrund, SeitenFarben.ORANGE.hintergrund, SeitenFarben.ROT.hintergrund, Color.rgb(0x8E, 0x1B, 0x4E), Color.rgb(0x6A, 0x1B, 0x9A))

	private val REGEN = listOf(Color.rgb(0x9C, 0xC9, 0xFF), Color.rgb(0x3D, 0x8B, 0xFF), Color.rgb(0x12, 0x38, 0xB0))

	// Auf Schwarz wäre das dunkelste Blau kaum zu sehen
	private val REGEN_DUNKEL = listOf(Color.rgb(0xC4, 0xE0, 0xFF), Color.rgb(0x6A, 0xAB, 0xFF), Color.rgb(0x1F, 0x62, 0xFF))

	// Alles, was beim Zeichnen immer gebraucht wird
	private class Stil(val context: Context, val nacht: Boolean, val faktor: Float) {
		val normal = SeitenFarben.normal(nacht)
		val grau = SeitenFarben.grau(nacht)
		val leer = if (nacht) Color.rgb(0x3A, 0x3A, 0x3A) else Color.rgb(0xDC, 0xDC, 0xDC)
		val gruen = SeitenFarben.akkuSymbol(Akkustufe.VOLL, nacht)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG)

		fun bild(breite: Float, hoehe: Float, hintergrund: Int = normal.hintergrund, art: Bitmap.Config = Bitmap.Config.RGB_565, malen: Canvas.() -> Unit): Bitmap {
			val bitmap = Bitmap.createBitmap((breite * faktor).roundToInt().coerceAtLeast(1), (hoehe * faktor).roundToInt().coerceAtLeast(1), art)
			Canvas(bitmap).apply {
				drawColor(hintergrund)
				scale(bitmap.width / breite, bitmap.height / hoehe)
				malen()
			}
			return bitmap
		}

		fun Canvas.kasten(x: Float, y: Float, breite: Float, hoehe: Float, farbe: Int, rund: Float = 0f) {
			paint.style = Paint.Style.FILL
			paint.color = farbe
			drawRoundRect(x, y, x + breite, y + hoehe, rund, rund, paint)
		}

		fun Canvas.wort(text: String, x: Float, y: Float, groesse: Float, farbe: Int = normal.schrift, fett: Boolean = false, maxBreite: Float = 999f, lage: Paint.Align = Paint.Align.CENTER) {
			val schrift = Windkopf.schrift(Farbe(0, farbe), if (fett) Typeface.BOLD else Typeface.NORMAL).apply {
				textSize = groesse
				textAlign = lage
			}
			Windkopf.einpassen(schrift, text, maxBreite)
			drawText(text, x, y, schrift.also { Zahlenschrift.fuer(it, text) })
		}

		fun Canvas.balken(x: Float, y: Float, breite: Float, hoehe: Float, anteil: Float, farbe: Int) {
			kasten(x, y, breite, hoehe, leer, hoehe / 2)
			if (anteil > 0) kasten(x, y, maxOf(breite * anteil.coerceIn(0f, 1f), hoehe), hoehe, farbe, hoehe / 2)
		}

		// Kein Signal: rot mit Wort nach einem Abriss, sonst grau
		fun Canvas.weg(getrennt: Boolean, x: Float, y: Float, groesse: Float, wortGroesse: Float) {
			val farbe = if (getrennt) SeitenFarben.getrennt(nacht) else grau
			Windkopf.symbol(context, this, R.drawable.ic_access_point_off, Farbe(0, farbe), x, y, groesse)
			if (getrennt) wort(SeitenAnsicht.GETRENNT, x, y + groesse / 2 + wortGroesse, wortGroesse, farbe)
		}
	}

	fun bauen(context: Context, breite: Int, hoehe: Int, w: SeitenWerte, instrumente: Instrumente, nacht: Boolean, abbiegen: Abbiegehinweis?, anstieg: Anstiegslage?, pauseKlick: PendingIntent?, anstiegKlick: PendingIntent?, schnellKlick: PendingIntent?): RemoteViews {
		val stil = Stil(context, nacht, min(breite / BASIS_BREITE, hoehe / BASIS_HOEHE))
		return RemoteViews(context.packageName, R.layout.field_rund).apply {
			setInt(R.id.rund_seite, "setBackgroundColor", SeitenFarben.linie(nacht))
			for (flaeche in FLAECHEN) setInt(flaeche, "setBackgroundColor", stil.normal.hintergrund)
			kopf(stil, w, instrumente)

			// Der Abbiegehinweis liegt groß über dem Kopf, der Anstieg ersetzt die Streckenzeile
			setViewVisibility(R.id.r_abbiegen, if (abbiegen == null) View.GONE else View.VISIBLE)
			setViewVisibility(R.id.r_kopf, if (abbiegen == null) View.VISIBLE else View.GONE)
			if (abbiegen != null) setImageViewBitmap(R.id.r_abbiegen, AbbiegeAnsicht.bild(context, breite, (hoehe * 178f / BASIS_HOEHE).roundToInt(), abbiegen))
			val zeile = (hoehe * 122f / BASIS_HOEHE).roundToInt()
			val ersatz = anstieg?.let { AnstiegAnsicht.bild(context, breite, zeile, it, nacht) }
			setViewVisibility(R.id.r_hinweis, if (ersatz == null) View.GONE else View.VISIBLE)
			setViewVisibility(R.id.r_reihe_strecke, if (ersatz == null) View.VISIBLE else View.GONE)
			if (ersatz != null) setImageViewBitmap(R.id.r_hinweis, ersatz) else strecke(stil, w)

			leistung(stil, w)
			setImageViewBitmap(R.id.r_zonen, zonenstreifen(stil, instrumente.zonenzeit))
			gelaende(stil, w, instrumente.hoehenbild)
			versorgung(stil, w)

			schnellKlick?.let {
				setOnClickPendingIntent(R.id.r_kopf, it)
				setOnClickPendingIntent(R.id.r_abbiegen, it)
			}
			pauseKlick?.let { setOnClickPendingIntent(R.id.r_pause, it) }
			anstiegKlick?.let {
				setOnClickPendingIntent(R.id.r_hinweis, it)
				setOnClickPendingIntent(R.id.r_reihe_strecke, it)
			}
		}
	}

	private val FLAECHEN = listOf(R.id.r_strecke, R.id.r_schnitt, R.id.r_watt, R.id.r_kadenz, R.id.r_puls, R.id.r_anstieg, R.id.r_hoehe, R.id.r_steigung, R.id.r_climb, R.id.r_pause, R.id.r_gang, R.id.r_axs, R.id.r_radar)

	private fun RemoteViews.schrift(id: Int, text: String, groesse: Float, farbe: Int, stil: Stil, breite: Float = 999f, fett: Boolean = true) {
		setTextViewText(id, text)
		setTextColor(id, farbe)
		setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, SeitenAnsicht.passendeGroesse(text, groesse * stil.faktor, breite * stil.faktor, if (fett) Typeface.BOLD else Typeface.NORMAL))
	}

	private fun RemoteViews.titel(icon: Int, id: Int, text: String, groesse: Float, stil: Stil, farbe: Int = stil.normal.schrift) {
		setInt(icon, "setColorFilter", farbe)
		schrift(id, text, groesse, farbe, stil, fett = false)
	}

	private fun RemoteViews.kopf(stil: Stil, w: SeitenWerte, instrumente: Instrumente) {
		val farbe = SeitenFarben.wind(w.gegenwind?.roundToInt()) ?: stil.normal
		setInt(R.id.r_kopf, "setBackgroundColor", farbe.hintergrund)
		schrift(R.id.r_tempo, Format.dezimal(w.geschwindigkeit?.times(3.6)), 126f, farbe.schrift, stil, 318f)
		setImageViewBitmap(R.id.r_verlauf, hintergrund(stil, w, instrumente))
		setInt(R.id.r_verlauf, "setColorFilter", farbe.schrift)
		setViewVisibility(R.id.r_regen, if (instrumente.regen == null) View.GONE else View.VISIBLE)
		instrumente.regen?.let { setImageViewBitmap(R.id.r_regen, regenstreifen(stil, it, farbe)) }
		schrift(R.id.r_wind, Windkopf.windText(w), 30f, farbe.schrift, stil, 260f)
		val staerke = w.wind?.let { "${it.roundToInt()}" + (w.boeen?.let { boeen -> "/${boeen.roundToInt()}" } ?: "") }
		wetter(R.id.r_staerke_icon, R.id.r_staerke, staerke, farbe, stil)
		wetter(R.id.r_grad_icon, R.id.r_grad, w.temperatur?.let { "${Format.ganz(it)}°" }, farbe, stil)
	}

	private fun RemoteViews.wetter(icon: Int, id: Int, text: String?, farbe: Farbe, stil: Stil) {
		val sichtbar = if (text == null) View.GONE else View.VISIBLE
		setViewVisibility(icon, sichtbar)
		setViewVisibility(id, sichtbar)
		setInt(icon, "setColorFilter", farbe.schrift)
		schrift(id, text.orEmpty(), 23f, farbe.schrift, stil, 80f, fett = false)
	}

	// Tempofläche, Höhenlinie und Windring liegen hinter der Zahl. Das Bild enthält nur die Deckkraft, die Farbe kommt erst beim Anzeigen dazu, so bleibt es klein.
	private fun hintergrund(stil: Stil, w: SeitenWerte, instrumente: Instrumente): Bitmap = stil.bild(480f, 130f, Color.TRANSPARENT, Bitmap.Config.ALPHA_8) {
		val boden = if (instrumente.regen == null) 130f else 114f
		val paint = stil.paint
		paint.color = Color.BLACK
		verlauf(instrumente.verlauf, boden, paint)

		// Kompassring, oben bedeutet Rückenwind
		save()
		translate(402f, boden / 2)
		paint.style = Paint.Style.STROKE
		paint.alpha = 0x73
		paint.strokeWidth = 4f
		drawCircle(0f, 0f, 51f, paint)
		paint.alpha = 0xFF
		for (grad in 0 until 360 step 45) {
			save()
			rotate(grad.toFloat())
			paint.strokeWidth = if (grad % 90 == 0) 5f else 3f
			drawLine(0f, -56f, 0f, -44f, paint)
			restore()
		}
		w.windrichtung?.let { Windkopf.pfeil(this, Farbe(0, Color.BLACK), 0f, 0f, 86f, it.toFloat()) }
		restore()
	}

	// Rechts ist jetzt. Fläche ist das Tempo, Linie die gefahrene Höhe.
	private fun Canvas.verlauf(punkte: List<Verlaufspunkt>, boden: Float, paint: Paint) {
		if (punkte.size < 2) return
		val schritt = 480f / (Tempoverlauf.PUNKTE - 1)
		val links = 480f - (punkte.size - 1) * schritt
		val tempo = punkte.map { it.kmh }
		val langsam = tempo.min()
		val spanne = maxOf(tempo.max() - langsam, 8)
		val flaeche = Path().apply {
			moveTo(links, boden)
			tempo.forEachIndexed { index, wert -> lineTo(links + index * schritt, boden - 25f - 45f * (wert - langsam) / spanne) }
			lineTo(480f, boden)
			close()
		}
		paint.style = Paint.Style.FILL
		paint.alpha = 0x2E
		drawPath(flaeche, paint)

		val hoehen = punkte.mapNotNull { it.hoehe }
		if (hoehen.size < 2) return
		val tief = hoehen.min()
		// Flache Strecken bleiben eine ruhige Linie
		val unterschied = maxOf(hoehen.max() - tief, 20)
		val linie = Path()
		punkte.forEachIndexed { index, punkt ->
			val hoehe = punkt.hoehe ?: return@forEachIndexed
			val x = links + index * schritt
			val y = boden - 12f - 88f * (hoehe - tief) / unterschied
			if (linie.isEmpty) linie.moveTo(x, y) else linie.lineTo(x, y)
		}
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = 2.5f
		paint.strokeJoin = Paint.Join.ROUND
		paint.alpha = 0xB0
		// Im Windring hat der Pfeil Vorrang
		save()
		clipPath(Path().apply { addCircle(402f, boden / 2, 51f, Path.Direction.CW) }, Region.Op.DIFFERENCE)
		drawPath(linie, paint)
		restore()
	}

	// Zwölf Kästchen für je fünf Minuten, je kräftiger das Blau, desto stärker der Regen
	private fun regenstreifen(stil: Stil, regen: List<Int>, farbe: Farbe): Bitmap = with(stil) {
		bild(444f, 20f, farbe.hintergrund) {
			Windkopf.symbol(context, this, R.drawable.ic_cloud_rain, Farbe(0, farbe.schrift), 10f, 10f, 20f)
			val blau = if (farbe.hintergrund == Color.BLACK) REGEN_DUNKEL else REGEN
			val leer = Color.argb(0x38, Color.red(farbe.schrift), Color.green(farbe.schrift), Color.blue(farbe.schrift))
			val breite = 414f / regen.size
			regen.forEachIndexed { index, stufe -> kasten(30f + index * breite, 3f, breite - 3f, 14f, if (stufe == 0) leer else blau[stufe - 1], 3f) }
		}
	}

	private fun RemoteViews.strecke(stil: Stil, w: SeitenWerte) {
		val farbe = stil.normal.schrift
		titel(R.id.r_strecke_icon, R.id.r_strecke_titel, "Strecke km", 19f, stil)
		titel(R.id.r_schnitt_icon, R.id.r_schnitt_titel, "Ø km/h", 19f, stil)
		schrift(R.id.r_strecke_wert, Format.kilometer(w.strecke), 58f, farbe, stil, 224f)
		schrift(R.id.r_schnitt_wert, Format.dezimal(w.schnitt?.times(3.6)), 58f, farbe, stil, 224f)
		with(stil) {
			val rest = w.restStrecke
			setImageViewBitmap(
				R.id.r_strecke_bild,
				bild(239f, 34f) {
					if (rest == null) {
						wort("keine Route", 119f, 22f, 19f, grau)
					} else {
						val gesamt = (w.strecke ?: 0.0) + rest
						balken(16f, 9f, 148f, 12f, if (gesamt > 0) ((w.strecke ?: 0.0) / gesamt).toFloat() else 0f, SeitenFarben.BLAU.hintergrund)
						wort(Format.kilometer(rest), 226f, 22f, 20f, maxBreite = 54f, lage = Paint.Align.RIGHT)
					}
				},
			)
			// Mitte ist der Schnitt, der Ausschlag das aktuelle Tempo bis 10 km/h Unterschied
			val unterschied = w.geschwindigkeit?.let { tempo -> w.schnitt?.let { (tempo - it) * 3.6 } }?.toFloat()
			setImageViewBitmap(
				R.id.r_schnitt_bild,
				bild(239f, 34f) {
					kasten(16f, 9f, 148f, 12f, leer, 6f)
					if (unterschied != null) {
						val weite = (abs(unterschied) / 10f).coerceAtMost(1f) * 74f
						kasten(if (unterschied > 0) 90f else 90f - weite, 9f, weite, 12f, if (unterschied > 0) gruen else SeitenFarben.ORANGE.hintergrund)
						val text = Format.dezimal(abs(unterschied).toDouble())
						wort((if (text == "0.0") "" else if (unterschied > 0) "+" else "−") + text, 226f, 22f, 20f, maxBreite = 54f, lage = Paint.Align.RIGHT)
					}
					kasten(88f, 4f, 4f, 22f, farbe)
				},
			)
		}
	}

	private fun RemoteViews.leistung(stil: Stil, w: SeitenWerte) {
		titel(R.id.r_watt_icon, R.id.r_watt_titel, "Watt / ${w.wattSekunden} Sek.", 18f, stil)
		titel(R.id.r_kadenz_icon, R.id.r_kadenz_titel, "Kadenz", 18f, stil)
		titel(R.id.r_puls_icon, R.id.r_puls_titel, "Puls", 18f, stil)
		val puls = w.puls.takeIf { it != null && it > 0 }
		setImageViewBitmap(R.id.r_watt_bild, rundinstrument(stil, w, Bereich.LEISTUNG, w.watt, w.wattZonen, 0.0, "NP ${Format.ganz(w.np)}"))
		setImageViewBitmap(R.id.r_puls_bild, rundinstrument(stil, w, Bereich.PULS, puls, w.pulsZonen, (w.pulsZonen.firstOrNull() ?: 0) * 0.6, "Ø ${Format.ganz(w.schnittPuls)}"))
		with(stil) {
			setImageViewBitmap(
				R.id.r_kadenz_bild,
				bild(120f, 128f) {
					// Die Kadenz kann auch von einem eigenen Sensor kommen
					if (w.kadenz == null && (Bereich.LEISTUNG in w.getrennt || Bereich.LEISTUNG in w.aus)) {
						weg(Bereich.LEISTUNG in w.getrennt, 60f, 48f, 54f, 19f)
						return@bild
					}
					wort(Format.ganz(w.kadenz), 60f, 56f, 54f, fett = true, maxBreite = 108f)
					fun x(wert: Float): Float = 12f + ((wert - 50f) / 70f).coerceIn(0f, 1f) * 96f
					kasten(12f, 84f, 96f, 13f, leer, 6f)
					kasten(x(KADENZ_VON), 84f, x(KADENZ_BIS) - x(KADENZ_VON), 13f, gruen, 6f)
					w.kadenz?.takeIf { it > 0 }?.let { dreieck(this, x(it.toFloat()), 82f, normal.schrift) }
					wort("Ø ${Format.ganz(w.schnittKadenz)}", 60f, 120f, 19f)
				},
			)
		}
	}

	private fun Stil.dreieck(canvas: Canvas, x: Float, spitze: Float, farbe: Int) {
		paint.style = Paint.Style.FILL
		paint.color = farbe
		canvas.drawPath(
			Path().apply {
				moveTo(x - 8f, spitze - 11f)
				lineTo(x + 8f, spitze - 11f)
				lineTo(x, spitze)
				close()
			},
			paint,
		)
	}

	private fun rundinstrument(stil: Stil, w: SeitenWerte, bereich: Bereich, wert: Double?, zonen: List<Int>, unten: Double, zusatz: String): Bitmap = with(stil) {
		bild(178f, 128f) {
			if (bereich in w.getrennt || bereich in w.aus) {
				weg(bereich in w.getrennt, 89f, 54f, 62f, 20f)
				return@bild
			}
			val lage = Zonen.lage(wert, zonen, unten)
			val anzahl = zonen.size.takeIf { it > 0 } ?: 5
			val mitteX = 89f
			val mitteY = 70f
			val radius = 59f
			val stueck = BOGEN / anzahl
			val kreis = RectF(mitteX - radius, mitteY - radius, mitteX + radius, mitteY + radius)
			paint.style = Paint.Style.STROKE
			for (zone in 0 until anzahl) {
				val aktiv = zone == lage?.zone
				paint.strokeWidth = if (aktiv) 17f else 9f
				paint.color = ZONENFARBEN[zone.coerceAtMost(ZONENFARBEN.lastIndex)]
				paint.alpha = if (aktiv) 0xFF else if (nacht) 0x8C else 0x73
				drawArc(kreis, START + zone * stueck + 2f, stueck - 4f, false, paint)
			}
			paint.alpha = 0xFF
			if (lage != null) {
				val winkel = Math.toRadians((START + (lage.zone + lage.stelle) * stueck).toDouble())
				val x = mitteX + radius * cos(winkel).toFloat()
				val y = mitteY + radius * sin(winkel).toFloat()
				paint.style = Paint.Style.FILL
				paint.color = normal.hintergrund
				drawCircle(x, y, 11f, paint)
				paint.color = normal.schrift
				drawCircle(x, y, 8f, paint)
			}
			wort(Format.ganz(wert), mitteX, 86f, 48f, fett = true, maxBreite = 92f)
			wort(zusatz, mitteX, 121f, 19f, maxBreite = 92f)
		}
	}

	// Minuten je Leistungszone in dieser Fahrt
	private fun zonenstreifen(stil: Stil, minuten: List<Int>): Bitmap = with(stil) {
		bild(480f, 38f) {
			Windkopf.symbol(context, this, R.drawable.ic_clock, normal, 20f, 19f, 20f)
			val summe = minuten.sum()
			if (summe == 0) {
				wort("Zeit in Wattzonen", 40f, 26f, 19f, grau, lage = Paint.Align.LEFT)
				return@bild
			}
			val sichtbar = minuten.withIndex().filter { it.value > 0 }
			// Jede Zone bekommt mindestens so viel Platz, dass ihre Zahl lesbar bleibt
			val frei = 434f - sichtbar.size * 30f - (sichtbar.size - 1) * 2f
			var x = 38f
			for ((zone, wert) in sichtbar) {
				val breite = 30f + frei * wert / summe
				kasten(x, 6f, breite, 26f, ZONENFARBEN[zone], 3f)
				wort(wert.toString(), x + breite / 2, 26f, 19f, if (zone == 0 || zone == 3) Color.BLACK else Color.WHITE, fett = true, maxBreite = breite - 4f)
				x += breite + 2f
			}
		}
	}

	private fun RemoteViews.gelaende(stil: Stil, w: SeitenWerte, hoehenbild: Hoehenbild?) {
		val farbe = stil.normal.schrift
		titel(R.id.r_anstieg_icon, R.id.r_anstieg_titel, "Anstieg", 17f, stil)
		titel(R.id.r_hoehe_icon, R.id.r_hoehe_titel, "Höhe", 17f, stil)
		titel(R.id.r_steigung_icon, R.id.r_steigung_titel, "Steigung", 17f, stil)
		titel(R.id.r_climb_icon, R.id.r_climb_titel, "Climb-Ix", 17f, stil)
		val steigung = w.steigung?.takeIf { it.isFinite() }
		schrift(R.id.r_anstieg_wert, Format.ganz(w.anstieg), 42f, farbe, stil, 108f)
		schrift(R.id.r_hoehe_wert, Format.ganz(w.hoehe), 42f, farbe, stil, 108f)
		schrift(R.id.r_steigung_wert, Format.dezimal(steigung), 42f, farbe, stil, 108f)
		schrift(R.id.r_climb_wert, Format.dezimal(w.climbIndex), 42f, farbe, stil, 108f)
		with(stil) {
			setImageViewBitmap(
				R.id.r_anstieg_bild,
				bild(119f, 34f) {
					val rest = w.restAnstieg ?: return@bild
					val gesamt = (w.anstieg ?: 0.0) + rest
					balken(12f, 10f, 95f, 11f, if (gesamt > 0) ((w.anstieg ?: 0.0) / gesamt).toFloat() else 0f, gruen)
				},
			)
			setImageViewBitmap(R.id.r_hoehe_bild, bild(119f, 34f) { hoehenbild?.let { hoehen(this, it) } })
			setImageViewBitmap(
				R.id.r_steigung_bild,
				bild(119f, 34f) {
					val prozent = steigung?.toFloat() ?: return@bild
					val hoch = (abs(prozent) / 12f).coerceIn(0.08f, 1f) * 26f
					paint.style = Paint.Style.FILL
					paint.color = SeitenFarben.steigung(steigung)?.hintergrund ?: ZONENFARBEN[0]
					drawPath(
						Path().apply {
							moveTo(12f, 30f)
							lineTo(107f, 30f)
							if (prozent >= 0) lineTo(107f, 30f - hoch) else lineTo(12f, 30f - hoch)
							close()
						},
						paint,
					)
				},
			)
			setImageViewBitmap(
				R.id.r_climb_bild,
				bild(117f, 34f) {
					val index = w.climbIndex ?: return@bild
					val farben = listOf(ZONENFARBEN[0], SeitenFarben.GRUEN.hintergrund, SeitenFarben.GELB.hintergrund, SeitenFarben.ORANGE.hintergrund, SeitenFarben.ROT.hintergrund)
					val stufe = (index / 5).toInt().coerceIn(0, 4)
					farben.forEachIndexed { nummer, ton -> kasten(14f + nummer * 18f, 22f - nummer * 4f, 15f, 8f + nummer * 4f, if (nummer <= stufe) ton else leer, 2f) }
				},
			)
		}
	}

	private fun Stil.hoehen(canvas: Canvas, bild: Hoehenbild) {
		val tief = bild.hoehen.min()
		// Flaches Land soll nicht wie Gebirge aussehen
		val spanne = maxOf(bild.hoehen.max() - tief, 30)
		fun x(index: Float): Float = 10f + 99f * index / bild.hoehen.lastIndex
		fun y(hoehe: Float): Float = 24f - (hoehe - tief) / spanne * 18f
		paint.style = Paint.Style.FILL
		paint.color = if (nacht) Color.rgb(0x6A, 0x6A, 0x6A) else Color.rgb(0xA8, 0xA8, 0xA8)
		canvas.drawPath(
			Path().apply {
				moveTo(x(0f), 30f)
				bild.hoehen.forEachIndexed { index, hoehe -> lineTo(x(index.toFloat()), y(hoehe.toFloat())) }
				lineTo(x(bild.hoehen.lastIndex.toFloat()), 30f)
				close()
			},
			paint,
		)
		val stelle = bild.stelle.coerceIn(0f, 1f) * bild.hoehen.lastIndex
		val links = stelle.toInt().coerceAtMost(bild.hoehen.lastIndex - 1)
		val hier = bild.hoehen[links] + (bild.hoehen[links + 1] - bild.hoehen[links]) * (stelle - links)
		paint.color = normal.hintergrund
		canvas.drawCircle(x(stelle), y(hier), 7f, paint)
		paint.color = SeitenFarben.BLAU.hintergrund
		canvas.drawCircle(x(stelle), y(hier), 5.5f, paint)
	}

	private fun RemoteViews.versorgung(stil: Stil, w: SeitenWerte) {
		val pause = w.pause
		val farbe = SeitenFarben.pause(pause) ?: stil.normal
		setInt(R.id.r_pause, "setBackgroundColor", farbe.hintergrund)
		setImageViewResource(R.id.r_pause_icon, if (pause?.essen != true) R.drawable.ic_bottle else if (pause.energie) R.drawable.ic_flame else R.drawable.ic_apple)
		titel(R.id.r_pause_icon, R.id.r_pause_titel, pause?.titel ?: "Trinken", 17f, stil, farbe.schrift)
		schrift(R.id.r_pause_wert, pause?.text ?: Format.LEER, 38f, farbe.schrift, stil, 110f)
		titel(R.id.r_gang_icon, R.id.r_gang_titel, "Gang", 17f, stil)
		titel(R.id.r_axs_icon, R.id.r_axs_titel, "AXS", 17f, stil)
		titel(R.id.r_radar_icon, R.id.r_radar_titel, "Radar", 17f, stil)
		with(stil) {
			setImageViewBitmap(
				R.id.r_pause_bild,
				bild(119f, 44f, farbe.hintergrund) {
					// Läuft bis zur nächsten Pause leer
					val minuten = if (pause?.trinken == true) Einstellungen.trinkMinuten(context) else Einstellungen.essMinuten(context)
					if (pause != null && !pause.faellig && !pause.quittiert) balken(12f, 4f, 95f, 11f, pause.sekunden / (minuten.coerceAtLeast(1) * 60f), SeitenFarben.BLAU.hintergrund)
					wort("${w.kalorien ?: Format.LEER} kcal", 59f, 36f, 17f, farbe.schrift, maxBreite = 110f)
				},
			)
			setImageViewBitmap(R.id.r_gang_bild, bild(119f, 84f) { gang(this, w) })
		}
		akku(stil, w, Bereich.SCHALTUNG, R.id.r_axs_akku, R.id.r_axs_text, w.axsSchwaechstes?.stufe, SeitenAnsicht.axsText(w.axsSchwaechstes))
		akku(stil, w, Bereich.RADAR_LICHT, R.id.r_radar_akku, R.id.r_radar_text, w.radarAkku, w.radarAkku?.text ?: Format.LEER)
		val licht = w.lichtAn.takeIf { Bereich.RADAR_LICHT !in w.getrennt && Bereich.RADAR_LICHT !in w.aus }
		setViewVisibility(R.id.r_radar_text, if (licht == null) View.VISIBLE else View.GONE)
		setViewVisibility(R.id.r_radar_licht, if (licht == null) View.GONE else View.VISIBLE)
		if (licht != null) {
			setImageViewBitmap(R.id.r_radar_licht, with(stil) { bild(30f, 30f) { Windkopf.symbol(context, this, if (licht) R.drawable.ic_bulb else R.drawable.ic_bulb_off, Farbe(0, SeitenFarben.licht(licht, nacht)), 15f, 15f, 28f) } })
		}
	}

	private fun RemoteViews.akku(stil: Stil, w: SeitenWerte, bereich: Bereich, symbol: Int, id: Int, stufe: Akkustufe?, text: String) {
		val getrennt = bereich in w.getrennt
		val weg = getrennt || bereich in w.aus
		val farbe = if (getrennt) SeitenFarben.getrennt(stil.nacht) else stil.grau
		setImageViewResource(symbol, if (weg) R.drawable.ic_access_point_off else stufe?.symbol ?: R.drawable.ic_akku_0)
		setInt(symbol, "setColorFilter", if (weg) farbe else SeitenFarben.akkuSymbol(stufe, stil.nacht))
		schrift(id, if (getrennt) SeitenAnsicht.GETRENNT else if (weg) "" else text, 17f, if (weg) farbe else stil.normal.schrift, stil, 108f, fett = false)
	}

	// Zahl und darunter die Kassette, links das größte Ritzel
	private fun Stil.gang(canvas: Canvas, w: SeitenWerte) {
		if (Bereich.SCHALTUNG in w.getrennt || Bereich.SCHALTUNG in w.aus) {
			canvas.weg(Bereich.SCHALTUNG in w.getrennt, 59f, 24f, 42f, 17f)
			return
		}
		val gang = w.gang?.roundToInt()?.takeIf { it > 0 }
		canvas.wort(gang?.toString() ?: Format.LEER, 59f, 37f, 42f, fett = true, maxBreite = 108f)
		val anzahl = w.gangMax?.roundToInt()?.takeIf { it in 2..20 } ?: return
		val abstand = 99f / anzahl
		for (nummer in 1..anzahl) {
			val hoch = 9f + 19f * (anzahl - nummer) / (anzahl - 1)
			canvas.kasten(10f + (nummer - 1) * abstand, 76f - hoch, abstand * 0.66f, hoch, if (nummer == gang) gruen else SeitenFarben.gangpunkt(nacht), 1.5f)
		}
	}
}
