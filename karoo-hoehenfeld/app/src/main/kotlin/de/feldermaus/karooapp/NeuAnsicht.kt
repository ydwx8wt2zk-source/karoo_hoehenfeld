/*
 * Datei: NeuAnsicht.kt
 * Version: 1.0.0
 * Geändert: 01.01.2027 16:18
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Neue Komplettseite: kompakter Kopf mit Wind, Wattring mit Puls darunter, Strecke groß, unten das Gelände als Landschaft
object NeuAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 682f
	private const val LAND_ANTEIL = 226f / 682f
	private const val START = 150f
	private const val BOGEN = 240f
	private const val SPUR_MS = 30_000L
	private const val BILD = 0.6f
	private val LAND_TAG = Color.rgb(0xEE, 0xF3, 0xF7)
	private val LAND_NACHT = Color.rgb(0x15, 0x17, 0x1A)
	private val LILA = Color.rgb(0x5A, 0x37, 0xC4)
	private val REGEN = Color.rgb(0x25, 0x63, 0xEB)

	// Wo der Wattzeiger in den letzten 30 Sekunden stand
	private val spur = ArrayDeque<Pair<Long, Float>>()

	fun bauen(context: Context, breite: Int, hoehe: Int, w: SeitenWerte, instrumente: Instrumente, nacht: Boolean): RemoteViews {
		val f = min(breite / BASIS_BREITE, hoehe / BASIS_HOEHE)
		val karte = Farbstil.grund(nacht)
		val schrift = Farbstil.schrift(nacht)
		val grau = SeitenFarben.grau(nacht)
		return RemoteViews(context.packageName, R.layout.field_neu).apply {
			setInt(R.id.n_seite, "setBackgroundColor", karte)
			kopf(context, w, nacht, f, schrift, grau)
			mitte(context, w, instrumente, nacht, f, schrift, grau)
			val land = instrumente.landschaft
			landschaft(context, breite, (hoehe * LAND_ANTEIL).roundToInt(), w, land, nacht, f, schrift, grau)
			unten(w, land, f, schrift)
		}
	}

	private fun RemoteViews.text(id: Int, text: CharSequence, groesse: Float, farbe: Int) {
		setTextViewText(id, text)
		setTextColor(id, farbe)
		setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}

	// Nachkommastelle kleiner, mit Punkt
	private fun klein(zahl: String, anteil: Float = 0.58f): CharSequence {
		val punkt = zahl.indexOf('.')
		if (punkt < 0) return zahl
		return SpannableString(zahl).apply { setSpan(RelativeSizeSpan(anteil), punkt, zahl.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
	}

	private fun mischen(farbe: Int, anteil: Float, grund: Int): Int = Color.rgb(
		(Color.red(farbe) * anteil + Color.red(grund) * (1 - anteil)).roundToInt(),
		(Color.green(farbe) * anteil + Color.green(grund) * (1 - anteil)).roundToInt(),
		(Color.blue(farbe) * anteil + Color.blue(grund) * (1 - anteil)).roundToInt(),
	)

	private fun RemoteViews.kopf(context: Context, w: SeitenWerte, nacht: Boolean, f: Float, schrift: Int, grau: Int) {
		val gegen = w.gegenwind?.roundToInt()
		val windfarbe = SeitenFarben.wind(gegen)
		val grund = Farbstil.grund(nacht)
		// Kleines Bild, gestreckt: Verlauf in der Windfarbe mit schrägen Streifen
		setImageViewBitmap(R.id.n_kopf_grund, Bitmap.createBitmap(96, 28, Bitmap.Config.RGB_565).also { bild ->
			val canvas = Canvas(bild)
			canvas.drawColor(grund)
			val farbe = windfarbe?.let { Farbstil.gedaempft(it.hintergrund, nacht) } ?: return@also
			val stift = Paint(Paint.ANTI_ALIAS_FLAG)
			for (x in 0 until 96) {
				val anteil = (1f - x / 96f) * (if (nacht) 0.55f else 0.42f)
				stift.color = mischen(farbe, anteil, grund)
				canvas.drawRect(x.toFloat(), 0f, x + 1f, 28f, stift)
			}
			stift.color = mischen(farbe, if (nacht) 0.6f else 0.3f, grund)
			stift.strokeWidth = 0.9f
			for (i in 0 until 9) canvas.drawLine(-12f + i * 13f, 2f + (i % 3) * 6f, 4f + i * 13f, 12f + (i % 3) * 6f, stift)
		})
		val tempo = w.geschwindigkeit?.let { Format.dezimal(it * 3.6) } ?: Format.LEER
		text(R.id.n_tempo, klein(tempo, 0.54f), 100f * f, schrift)
		text(R.id.n_einheit, "km/h", 20f * f, schrift)
		val schnitt = w.schnitt?.let { s -> "Ø ${Format.dezimal(s * 3.6)}" + (w.geschwindigkeit?.let { g -> val d = (g - s) * 3.6; " · ${if (d >= 0) "+" else ""}${Format.dezimal(d)}" } ?: "") } ?: ""
		text(R.id.n_schnitt, schnitt, 17f * f, grau)
		val wind = when {
			gegen == null -> "Wind —"
			gegen > 0 -> "−$gegen Gegenwind"
			gegen < 0 -> "+${-gegen} Rückenwind"
			else -> "Seitenwind"
		}
		text(R.id.n_wind, wind, 19f * f, windfarbe?.let { Farbstil.gedaempft(it.hintergrund, nacht) }?.takeIf { gegen != 0 } ?: schrift)
		val boeen = listOfNotNull(
			if (w.wind != null || w.boeen != null) "Böen ${w.wind?.roundToInt() ?: "–"}/${w.boeen?.roundToInt() ?: "–"}" else null,
			w.temperatur?.let { "${it.roundToInt()}°" },
		).joinToString(" · ")
		text(R.id.n_boeen, boeen, 18f * f, schrift)
		// Kompass: Pfeil zeigt, wohin der Wind weht, oben ist die Fahrtrichtung
		setImageViewBitmap(R.id.n_kompass, Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).also { bild ->
			val canvas = Canvas(bild)
			val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
				style = Paint.Style.STROKE
				strokeWidth = 2.2f
				color = grau
			}
			canvas.drawCircle(50f, 52f, 40f, ring)
			for (k in 0 until 12) {
				val a = Math.toRadians(k * 30.0)
				canvas.drawLine(50f + 40f * sin(a).toFloat(), 52f - 40f * cos(a).toFloat(), 50f + 34f * sin(a).toFloat(), 52f - 34f * cos(a).toFloat(), ring)
			}
			w.windrichtung?.let { Windkopf.pfeil(canvas, Farbe(0, schrift), 50f, 52f, 58f, ((it + 180) % 360).toFloat()) }
		})
	}

	private fun RemoteViews.mitte(context: Context, w: SeitenWerte, instrumente: Instrumente, nacht: Boolean, f: Float, schrift: Int, grau: Int) {
		val karte = Farbstil.grund(nacht)
		val leer = Farbstil.leer(nacht)
		setInt(R.id.n_trenner, "setBackgroundColor", leer)
		val wattWeg = Bereich.LEISTUNG in w.getrennt || Bereich.LEISTUNG in w.aus
		val lage = if (wattWeg) null else Zonen.lage(w.watt, w.wattZonen, 0.0)
		val anzahl = w.wattZonen.size.takeIf { it > 0 } ?: 5
		setImageViewBitmap(R.id.n_ring, ring(lage, anzahl, nacht, karte, schrift))
		text(R.id.n_watt_titel, "WATT" + (lage?.let { " · Z${it.zone + 1}" } ?: ""), 17f * f, grau)
		text(R.id.n_watt, if (wattWeg) "getrennt" else w.watt?.roundToInt()?.toString() ?: Format.LEER, (if (wattWeg) 34f else 74f) * f, if (wattWeg) grau else schrift)
		text(R.id.n_np, w.np?.let { "NP ${it.roundToInt()}" } ?: "", 20f * f, grau)

		val pulsWeg = Bereich.PULS in w.getrennt || Bereich.PULS in w.aus
		setInt(R.id.n_herz, "setColorFilter", if (pulsWeg) grau else Color.rgb(0xEF, 0x44, 0x44))
		text(R.id.n_puls, if (pulsWeg) "getrennt" else w.puls?.roundToInt()?.toString() ?: Format.LEER, (if (pulsWeg) 26f else 46f) * f, if (pulsWeg) grau else schrift)
		text(R.id.n_puls_schnitt, w.schnittPuls?.let { "Ø ${it.roundToInt()}" } ?: "", 21f * f, grau)
		val pulsLage = if (pulsWeg) null else Zonen.lage(w.puls, w.pulsZonen, (w.pulsZonen.firstOrNull() ?: 0) * 0.6)
		setImageViewBitmap(R.id.n_puls_zonen, zonenleiste(pulsLage, w.pulsZonen.size.takeIf { it > 0 } ?: 5, nacht, karte, schrift))

		text(R.id.n_strecke_titel, "STRECKE km", 16f * f, grau)
		val strecke = w.strecke?.let { Format.kilometer(it) } ?: Format.LEER
		// Dreistellige Kilometer müssen neben den Rest passen
		val ganz = strecke.substringBefore('.') + "0"
		text(R.id.n_strecke, klein(strecke), SeitenAnsicht.passendeGroesse(ganz, 76f * f, 118f * f, android.graphics.Typeface.BOLD), schrift)
		val rest = w.restStrecke
		if (rest != null) {
			text(R.id.n_rest_titel, "BIS ZIEL", 16f * f, grau)
			text(R.id.n_rest, klein(Format.kilometer(rest), 0.66f), 28f * f, schrift)
		} else {
			text(R.id.n_rest_titel, "HÖHENMETER", 16f * f, grau)
			text(R.id.n_rest, w.anstieg?.roundToInt()?.toString() ?: Format.LEER, 28f * f, schrift)
		}
		val anteil = w.strecke?.let { s -> rest?.let { r -> (s / (s + r)).toFloat() } }
		setViewVisibility(R.id.n_fortschritt, if (anteil != null) View.VISIBLE else View.INVISIBLE)
		anteil?.let { setImageViewBitmap(R.id.n_fortschritt, balken(it, leer, Color.rgb(0x3B, 0x82, 0xF6))) }

		text(R.id.n_tritt_titel, "TRITT", 16f * f, grau)
		text(R.id.n_tritt, w.kadenz?.roundToInt()?.toString() ?: Format.LEER, 32f * f, schrift)
		text(R.id.n_gang_titel, "GANG" + (w.gang?.let { " ${it.roundToInt()}" } ?: ""), 16f * f, grau)
		setImageViewBitmap(R.id.n_gang, gangleiste(w.gang?.roundToInt(), w.gangMax?.roundToInt() ?: 12, nacht, karte))
		text(R.id.n_trinken, w.pause?.let { "${it.titel} ${it.text}" } ?: "", 19f * f, if (w.pause?.faellig == true) Color.rgb(0x25, 0x63, 0xEB) else schrift)
		text(R.id.n_kcal, w.kalorien?.let { "$it kcal" } ?: "", 17f * f, grau)
		setImageViewBitmap(R.id.n_radar, radar(instrumente.verkehr, nacht))
	}

	// Wattring mit Zonen, der aktuellen hervorgehoben, und dem Nachleuchten der letzten 30 Sekunden
	private fun ring(lage: Zonenlage?, anzahl: Int, nacht: Boolean, grund: Int, schrift: Int): Bitmap {
		val b = 232f * BILD * 1.4f
		val h = 190f * BILD * 1.4f
		val bild = Bitmap.createBitmap(b.roundToInt(), h.roundToInt(), Bitmap.Config.RGB_565)
		val canvas = Canvas(bild)
		canvas.drawColor(grund)
		val s = b / 232f
		canvas.scale(s, s)
		val oval = RectF(116f - 90f, 100f - 90f, 116f + 90f, 100f + 90f)
		val stift = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
		val stueck = BOGEN / anzahl
		for (zone in 0 until anzahl) {
			val farbe = Farbstil.gedaempft(Farbstil.zone(zone, anzahl), nacht)
			val aktuell = lage?.zone == zone
			stift.color = if (aktuell) farbe else mischen(farbe, if (nacht) 0.45f else 0.3f, grund)
			stift.strokeWidth = if (aktuell) 15f else 9f
			canvas.drawArc(oval, START + zone * stueck + 1.2f, stueck - 2.4f, false, stift)
		}
		val jetzt = System.currentTimeMillis()
		synchronized(spur) {
			while (spur.isNotEmpty() && jetzt - spur.first().first > SPUR_MS) spur.removeFirst()
			lage?.let { spur.addLast(jetzt to it.zone + it.stelle) }
			for ((zeit, stelle) in spur) {
				val alter = (jetzt - zeit).toFloat() / SPUR_MS
				val zone = stelle.toInt().coerceIn(0, anzahl - 1)
				stift.color = mischen(Farbstil.gedaempft(Farbstil.zone(zone, anzahl), nacht), 0.9f - alter * 0.7f, grund)
				stift.strokeWidth = 15f
				canvas.drawArc(oval, START + stelle * stueck - 0.7f, 1.4f, false, stift)
			}
		}
		lage?.let {
			val winkel = Math.toRadians((START + (it.zone + it.stelle) * stueck).toDouble())
			stift.color = schrift
			stift.strokeWidth = 4f
			canvas.drawLine(116f + 79f * cos(winkel).toFloat(), 100f + 79f * sin(winkel).toFloat(), 116f + 101f * cos(winkel).toFloat(), 100f + 101f * sin(winkel).toFloat(), stift)
		}
		return bild
	}

	private fun zonenleiste(lage: Zonenlage?, anzahl: Int, nacht: Boolean, grund: Int, schrift: Int): Bitmap {
		val bild = Bitmap.createBitmap(200, 16, Bitmap.Config.RGB_565)
		val canvas = Canvas(bild)
		canvas.drawColor(grund)
		val stift = Paint(Paint.ANTI_ALIAS_FLAG)
		val breite = 200f / anzahl
		for (zone in 0 until anzahl) {
			val farbe = Farbstil.gedaempft(Farbstil.zone(zone, anzahl), nacht)
			val aktuell = lage?.zone == zone
			stift.color = if (aktuell) farbe else mischen(farbe, if (nacht) 0.45f else 0.3f, grund)
			canvas.drawRect(zone * breite + 2f, if (aktuell) 5f else 8f, (zone + 1) * breite - 2f, 16f, stift)
		}
		lage?.let {
			stift.color = schrift
			val x = (it.zone + it.stelle) * breite
			canvas.drawPath(Path().apply {
				moveTo(x - 5f, 0f)
				lineTo(x + 5f, 0f)
				lineTo(x, 6f)
				close()
			}, stift)
		}
		return bild
	}

	private fun balken(anteil: Float, leer: Int, voll: Int): Bitmap {
		val bild = Bitmap.createBitmap(100, 2, Bitmap.Config.RGB_565)
		val canvas = Canvas(bild)
		canvas.drawColor(leer)
		canvas.drawRect(0f, 0f, 100f * anteil.coerceIn(0f, 1f), 2f, Paint().apply { color = voll })
		return bild
	}

	private fun gangleiste(gang: Int?, anzahl: Int, nacht: Boolean, grund: Int): Bitmap {
		val zahl = anzahl.coerceIn(1, 14)
		val bild = Bitmap.createBitmap(zahl * 12, 28, Bitmap.Config.RGB_565)
		val canvas = Canvas(bild)
		canvas.drawColor(grund)
		val stift = Paint()
		for (i in 0 until zahl) {
			val aktuell = gang == i + 1
			stift.color = if (aktuell) Color.rgb(0x22, 0xC5, 0x5E) else if (nacht) Color.rgb(0x44, 0x44, 0x44) else Color.rgb(0xD6, 0xD6, 0xD6)
			val hoch = 14f + i * 14f / zahl
			canvas.drawRect(i * 12f, 28f - hoch, i * 12f + 9f, 28f, stift)
		}
		return bild
	}

	// Schmale Kante rechts: gelb, sobald ein Auto kommt, das nächste als roter Block
	private fun radar(verkehr: Verkehr, nacht: Boolean): Bitmap {
		val bild = Bitmap.createBitmap(4, 100, Bitmap.Config.RGB_565)
		val canvas = Canvas(bild)
		canvas.drawColor(if (nacht) Color.rgb(0x22, 0x22, 0x22) else Color.rgb(0xE6, 0xE4, 0xDD))
		if (verkehr.autos.isEmpty()) return bild
		canvas.drawRect(0f, 30f, 4f, 100f, Paint().apply { color = Color.rgb(0xF9, 0xED, 0x4E) })
		val stift = Paint().apply { color = Color.rgb(0xE8, 0x31, 0x21) }
		for (auto in verkehr.autos.take(4)) {
			val y = 100f - (auto.meter.coerceIn(0, 140) / 140f) * 100f
			canvas.drawRect(0f, y - 5f, 4f, y + 5f, stift)
		}
		return bild
	}

	private fun RemoteViews.landschaft(context: Context, breite: Int, hoehe: Int, w: SeitenWerte, land: Landschaft?, nacht: Boolean, f: Float, schrift: Int, grau: Int) {
		val hinten = if (nacht) LAND_NACHT else LAND_TAG
		removeAllViews(R.id.n_marken)
		val bw = (breite * BILD).roundToInt().coerceAtLeast(1)
		val bh = (hoehe * BILD).roundToInt().coerceAtLeast(1)
		val bild = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565)
		val canvas = Canvas(bild)
		canvas.drawColor(hinten)
		canvas.scale(BILD, BILD)
		val W = breite.toFloat()
		val oben = hoehe * 0.34f
		val boden = hoehe - 26f * f
		fun marke(x: Float, y: Float, titel: String, farbe: Int, groesse: Float, flaeche: Int? = null, zeile: String? = null, symbol: Int? = null, pfeil: Int? = null) {
			addView(R.id.n_marken, RemoteViews(context.packageName, R.layout.row_marke).apply {
				setViewPadding(R.id.nm, x.roundToInt().coerceAtLeast(0), y.roundToInt().coerceAtLeast(0), 0, 0)
				setInt(R.id.nm_kachel, "setBackgroundColor", flaeche ?: Color.TRANSPARENT)
				text(R.id.nm_titel, titel, groesse, farbe)
				zeile?.let {
					setViewVisibility(R.id.nm_zeile, View.VISIBLE)
					text(R.id.nm_zeile, it, groesse * 1.12f, farbe)
				}
				symbol?.let {
					setViewVisibility(R.id.nm_symbol, View.VISIBLE)
					setImageViewResource(R.id.nm_symbol, it)
					setInt(R.id.nm_symbol, "setColorFilter", farbe)
				}
				pfeil?.let {
					setViewVisibility(R.id.nm_pfeil, View.VISIBLE)
					setImageViewBitmap(R.id.nm_pfeil, Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).also { b -> Windkopf.pfeil(Canvas(b), Farbe(0, farbe), 12f, 12f, 22f, it.toFloat()) })
				}
			})
		}
		setImageViewBitmap(R.id.n_land_bild, bild)
		if (land == null) {
			marke(12f * f, hoehe / 2f - 12f * f, "Noch kein Profil", grau, 20f * f)
			return
		}
		val linie = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			style = Paint.Style.STROKE
			strokeWidth = 2f
			color = schrift
		}
		val flaeche = Paint(Paint.ANTI_ALIAS_FLAG)
		val textTief = if (nacht) Color.WHITE else Color.BLACK
		if (land.route) {
			val alle = land.hoehen
			val tief = alle.min()
			val spanne = max(alle.max() - tief, 40).toFloat()
			fun x(i: Int) = W * i / alle.lastIndex
			fun y(h: Int) = boden - (h - tief) / spanne * (boden - oben)
			val stueck = land.bisMeter / alle.lastIndex
			for (i in 0 until alle.lastIndex) {
				val prozent = (alle[i + 1] - alle[i]) / stueck * 100
				val farbe = SeitenFarben.steigung(prozent)?.takeIf { prozent >= 2 }?.hintergrund ?: SeitenFarben.GRUEN.hintergrund
				flaeche.color = mischen(farbe, if (nacht) 0.85f else 0.72f, hinten)
				canvas.drawPath(Path().apply {
					moveTo(x(i), hoehe.toFloat())
					lineTo(x(i), y(alle[i]))
					lineTo(x(i + 1) + 1f, y(alle[i + 1]))
					lineTo(x(i + 1) + 1f, hoehe.toFloat())
					close()
				}, flaeche)
			}
			land.dunkel?.let { d ->
				flaeche.color = mischen(LILA, 0.16f, hinten)
				val dx = W * d
				linie.color = LILA
				linie.pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
				canvas.drawLine(dx, 4f, dx, hoehe.toFloat(), linie)
				linie.pathEffect = null
				marke(dx - 96f * f, 4f * f, "dunkel ${land.dunkelUhr}", LILA, 16f * f)
			}
			land.berg?.let { berg ->
				val von = (berg.von * alle.lastIndex).roundToInt()
				val bis = (berg.bis * alle.lastIndex).roundToInt().coerceAtLeast(von)
				val spitze = (von..bis).minOf { y(alle[it]) }
				val klammer = spitze - 20f * f
				linie.color = schrift
				canvas.drawPath(Path().apply {
					moveTo(x(von), y(alle[von]) - 6f)
					lineTo(x(von), klammer)
					lineTo(x(bis), klammer)
					lineTo(x(bis), y(alle[bis]) - 6f)
				}, linie)
				val farbe = SeitenFarben.steigung(berg.steigung)?.takeIf { berg.steigung >= 2 } ?: SeitenFarben.GRUEN
				val hoch = 44f * f
				marke((x(von) - 8f * f).coerceIn(4f * f, W - 220f * f), (klammer - hoch - 4f * f).coerceAtLeast(2f), berg.titel, farbe.schrift, 17f * f, Farbstil.gedaempft(farbe.hintergrund, nacht), berg.zeile)
			}
			land.halte.forEach { halt ->
				val hx = W * (halt.stelle ?: return@forEach)
				val hy = y(alle[((halt.stelle) * alle.lastIndex).roundToInt().coerceIn(0, alle.lastIndex)])
				linie.color = grau
				linie.pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
				canvas.drawLine(hx, hy, hx, hy - 30f * f, linie)
				linie.pathEffect = null
				marke(hx - 14f * f, hy - 56f * f, "", Color.WHITE, 14f * f, HalteAnsicht.farbe(halt.sorte), symbol = halt.sorte.symbol)
			}
			punkt(canvas, 11f * f, y(alle[0]), f, nacht)
			marke(30f * f, boden - 14f * f, listOfNotNull(w.hoehe?.let { "${it.roundToInt()} m" }, w.steigung?.let { "${Format.dezimal(it)} %" }).joinToString(" · "), textTief, 18f * f)
			marke(W / 2 - 10f * f, hoehe - 28f * f, "+${Format.kilometer(land.bisMeter / 2)}", textTief, 14f * f)
			marke(W - 62f * f, hoehe - 28f * f, "+${Format.kilometer(land.bisMeter)} km", textTief, 14f * f)
		} else {
			val mitte = W * 0.69f
			val alle = land.hoehen + land.voraus
			val tief = alle.min()
			val spanne = max(alle.max() - tief, 40).toFloat()
			fun y(h: Int) = boden - (h - tief) / spanne * (boden - oben) * 0.8f
			fun xz(i: Int) = if (land.hoehen.size < 2) mitte else mitte * i / land.hoehen.lastIndex
			flaeche.color = mischen(grau, 0.3f, hinten)
			val vergangen = Path().apply {
				moveTo(0f, hoehe.toFloat())
				land.hoehen.forEachIndexed { i, h -> lineTo(xz(i), y(h)) }
				lineTo(mitte, hoehe.toFloat())
				close()
			}
			canvas.drawPath(vergangen, flaeche)
			linie.color = grau
			canvas.drawPath(Path().apply { land.hoehen.forEachIndexed { i, h -> if (i == 0) moveTo(xz(i), y(h)) else lineTo(xz(i), y(h)) } }, linie)
			if (land.voraus.size >= 2) {
				fun xv(i: Int) = mitte + (W - mitte) * i / land.voraus.lastIndex
				val voraus = Path().apply {
					moveTo(mitte, hoehe.toFloat())
					land.voraus.forEachIndexed { i, h -> lineTo(xv(i), y(h)) }
					lineTo(W, hoehe.toFloat())
					close()
				}
				flaeche.color = mischen(Color.rgb(0xFA, 0xCC, 0x15), 0.25f, hinten)
				canvas.drawPath(voraus, flaeche)
				canvas.save()
				canvas.clipPath(voraus)
				val streifen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
					color = mischen(Color.rgb(0xFA, 0xCC, 0x15), 0.5f, hinten)
					strokeWidth = 4f
				}
				var sx = mitte - hoehe
				while (sx < W) {
					canvas.drawLine(sx, hoehe.toFloat(), sx + hoehe, 0f, streifen)
					sx += 12f
				}
				canvas.restore()
				linie.color = Color.rgb(0xB0, 0x8A, 0x00)
				linie.pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f)
				linie.strokeWidth = 2.5f
				canvas.drawPath(Path().apply { land.voraus.forEachIndexed { i, h -> if (i == 0) moveTo(xv(i), y(h)) else lineTo(xv(i), y(h)) } }, linie)
				land.berg?.let { berg ->
					val von = (berg.von * land.voraus.lastIndex).roundToInt()
					val bis = (berg.bis * land.voraus.lastIndex).roundToInt().coerceAtLeast(von)
					val spitze = (von..bis).minOf { y(land.voraus[it]) }
					val klammer = spitze - 18f * f
					linie.color = schrift
					linie.strokeWidth = 2f
					canvas.drawPath(Path().apply {
						moveTo(xv(von), y(land.voraus[von]) - 6f)
						lineTo(xv(von), klammer)
						lineTo(xv(bis), klammer)
						lineTo(xv(bis), y(land.voraus[bis]) - 6f)
					}, linie)
					marke((xv(bis) - 216f * f).coerceAtLeast(4f * f), (klammer - 48f * f).coerceAtLeast(44f * f), berg.titel, Color.rgb(0x6B, 0x54, 0x00), 17f * f, Color.rgb(0xFF, 0xF3, 0xC4), berg.zeile)
				}
				linie.pathEffect = null
			}
			punkt(canvas, mitte, y(land.hoehen.lastOrNull() ?: tief), f, nacht)
			land.halte.take(3).forEachIndexed { i, halt ->
				marke(8f * f + i * 100f * f, 6f * f, Format.kilometer(halt.meter), Color.WHITE, 21f * f, HalteAnsicht.farbe(halt.sorte), symbol = halt.sorte.symbol, pfeil = halt.richtung)
			}
			val hoechster = land.hoehen.maxOrNull()
			hoechster?.let { marke(12f * f, y(it) - 24f * f, "höchster Punkt $it m", grau, 15f * f) }
			marke(mitte - 150f * f, boden - 26f * f, listOfNotNull(w.hoehe?.let { "${it.roundToInt()} m" }, w.steigung?.let { "${Format.dezimal(it)} %" }).joinToString(" · "), schrift, 18f * f)
			marke(8f * f, hoehe - 28f * f, "−${Format.kilometer(land.zurueckMeter)} km", grau, 14f * f)
			marke(mitte - 14f * f, hoehe - 28f * f, "jetzt", schrift, 14f * f)
			if (land.voraus.size >= 2) marke(W - 54f * f, hoehe - 28f * f, "+${Format.kilometer(land.bisMeter)} km", schrift, 14f * f)
		}
		land.regenMin?.let { marke((if (land.route) W - 150f * f else W / 2 - 40f * f), (if (land.route) 26f else 48f) * f, if (it <= 0) "Regen jetzt" else "Regen in $it min", REGEN, 17f * f) }
		setImageViewBitmap(R.id.n_land_bild, bild)
	}

	// Eigene Stelle mit Schatten und Ring
	private fun punkt(canvas: Canvas, x: Float, y: Float, f: Float, nacht: Boolean) {
		val stift = Paint(Paint.ANTI_ALIAS_FLAG)
		stift.color = if (nacht) Color.BLACK else Color.rgb(0xAA, 0xAA, 0xAA)
		canvas.drawCircle(x + 1f * f, y + 2f * f, 12f * f, stift)
		stift.color = if (nacht) Color.rgb(0x21, 0x20, 0x21) else Color.WHITE
		canvas.drawCircle(x, y, 11f * f, stift)
		stift.color = if (nacht) Color.WHITE else Color.BLACK
		canvas.drawCircle(x, y, 7f * f, stift)
	}

	private fun RemoteViews.unten(w: SeitenWerte, land: Landschaft?, f: Float, schrift: Int) {
		val links = w.restStrecke?.let { rest ->
			w.schnitt?.takeIf { it > 1 }?.let { tempo -> Calendar.getInstance().apply { add(Calendar.SECOND, (rest / tempo).roundToInt()) } }?.let { "Ankunft %d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }
		} ?: land?.dunkelUhr?.let { "Sonne bis $it" } ?: ""
		text(R.id.n_unten_links, links, 28f * f, schrift)
		val rechts = if (w.restStrecke != null) land?.dunkelUhr?.let { "Sonne bis $it" } ?: "" else ""
		text(R.id.n_unten_rechts, rechts, 24f * f, SeitenFarben.grau(false))
	}
}
