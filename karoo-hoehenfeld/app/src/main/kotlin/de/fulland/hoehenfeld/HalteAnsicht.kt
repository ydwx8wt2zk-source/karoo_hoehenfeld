/*
 * Datei: HalteAnsicht.kt
 * Version: 1.5.0
 * Geändert: 31.12.2026 14:48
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
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Liste der nächsten Halte, oben lassen sich die Sorten an- und abwählen; mit Route stehen sie neben dem Höhenprofil
object HalteAnsicht {
	private const val BASIS_BREITE = 480f
	private const val FILTER_HOEHE = 78f
	private const val ZEILE_MIN = 122f
	private const val ZEILEN_MAX = 5
	private const val ROUTE_MAX = 8

	// Maße der Route in Grundeinheiten, gerechnet auf 480 Pixel Breite
	private const val BILD_BREITE = 146f
	private const val KNICK = 132f
	private const val PROFIL_LINKS = 56f
	private const val PROFIL_START = 60f
	private const val PROFIL_BREITE = 52f
	private const val HOEHE_MIN = 20

	private class Filter(val sorte: Haltesorte, val flaeche: Int, val kachel: Int, val symbol: Int)

	private val FILTER = listOf(
		Filter(Haltesorte.CAFE, R.id.h_cafe, R.id.h_cafe_kachel, R.id.h_cafe_symbol),
		Filter(Haltesorte.BAECKER, R.id.h_baecker, R.id.h_baecker_kachel, R.id.h_baecker_symbol),
		Filter(Haltesorte.WASSER, R.id.h_wasser, R.id.h_wasser_kachel, R.id.h_wasser_symbol),
		Filter(Haltesorte.WC, R.id.h_wc, R.id.h_wc_kachel, R.id.h_wc_symbol),
		Filter(Haltesorte.MARKT, R.id.h_markt, R.id.h_markt_kachel, R.id.h_markt_symbol),
	)

	fun zeilen(breite: Int, hoehe: Int): Int = ((hoehe / (breite / BASIS_BREITE) - filterHoehe(breite, hoehe)) / ZEILE_MIN).toInt().coerceIn(1, ZEILEN_MAX)

	// Wie viele Kacheln neben dem Höhenprofil Platz haben
	fun routenZeilen(context: Context, breite: Int, hoehe: Int): Int {
		val f = breite / BASIS_BREITE
		val kachel = kachelHoehe(context, f)
		return ((flaeche(breite, hoehe) - kachel - 4f) / (kachel + 14f * f)).toInt().plus(1).coerceIn(1, ROUTE_MAX)
	}

	// In kleinen Feldern ist die Liste wichtiger als die Auswahl
	private fun filterHoehe(breite: Int, hoehe: Int): Float = if (hoehe / (breite / BASIS_BREITE) < 300) 0f else FILTER_HOEHE

	private fun flaeche(breite: Int, hoehe: Int): Float = hoehe - filterHoehe(breite, hoehe) * breite / BASIS_BREITE

	private fun kachelHoehe(context: Context, f: Float): Float = max(30f * context.resources.displayMetrics.density, 68f * f)

	fun bauen(context: Context, breite: Int, hoehe: Int, stand: Haltestand, sorten: Set<Haltesorte>, nacht: Boolean, filterKlicks: Map<Haltesorte, PendingIntent> = emptyMap(), route: Routenbild? = null, haltKlick: (Haltort) -> PendingIntent? = { null }): RemoteViews {
		val anzahl = zeilen(breite, hoehe)
		val faktor = min(breite / BASIS_BREITE, (hoehe - filterHoehe(breite, hoehe) * breite / BASIS_BREITE) / (anzahl * ZEILE_MIN))
		val normal = SeitenFarben.normal(nacht)
		return RemoteViews(context.packageName, R.layout.field_halte).apply {
			setInt(R.id.halte, "setBackgroundColor", normal.hintergrund)
			setViewVisibility(R.id.h_filter, if (filterHoehe(breite, hoehe) > 0) View.VISIBLE else View.GONE)
			for (filter in FILTER) {
				val an = filter.sorte in sorten
				setImageViewResource(filter.symbol, filter.sorte.symbol)
				setInt(filter.kachel, "setColorFilter", if (!an) Farbstil.kachel(nacht) else if (nacht) Color.rgb(0x5A, 0x5A, 0x5A) else Farbstil.dunkel(false))
				setInt(filter.symbol, "setColorFilter", if (an) Color.WHITE else SeitenFarben.grau(nacht))
				setContentDescription(filter.flaeche, filter.sorte.titel)
				filterKlicks[filter.sorte]?.let { setOnClickPendingIntent(filter.flaeche, it) }
			}
			removeAllViews(R.id.h_liste)
			removeAllViews(R.id.h_route_eintraege)
			if (route != null) {
				setViewVisibility(R.id.h_meldung, View.GONE)
				setViewVisibility(R.id.h_liste, View.GONE)
				setViewVisibility(R.id.h_route, View.VISIBLE)
				setInt(R.id.halte, "setBackgroundColor", Farbstil.grund(nacht))
				route(context, breite, hoehe, route, nacht, haltKlick)
				return@apply
			}
			setViewVisibility(R.id.h_route, View.GONE)
			// Ein geschätzter Anstieg zeigt die Liste auch dann, wenn noch kein Halt gefunden ist
			val liste = stand.lage == null || stand.anstieg != null
			setViewVisibility(R.id.h_meldung, if (!liste) View.VISIBLE else View.GONE)
			setViewVisibility(R.id.h_liste, if (liste) View.VISIBLE else View.GONE)
			stand.lage?.let { text(R.id.h_meldung, it.text + stand.fehler?.let { fehler -> "\n(Fehler $fehler)" }.orEmpty(), 34f * faktor, SeitenFarben.grau(nacht)) }
			val zeilen = (stand.halte.map { it.meter to it } + listOfNotNull(stand.anstieg?.let { it.meter to it })).sortedBy { it.first }.take(anzahl)
			zeilen.forEach { (_, eintrag) ->
				when (eintrag) {
					is Halt -> addView(R.id.h_liste, zeile(context, eintrag, nacht, faktor, normal.hintergrund, haltKlick(eintrag.ort)))
					is MoeglicherAnstieg -> addView(R.id.h_liste, anstiegZeile(context, eintrag, nacht, faktor, normal.hintergrund))
				}
			}
			repeat((anzahl - zeilen.size).coerceAtLeast(0)) { addView(R.id.h_liste, RemoteViews(context.packageName, R.layout.row_leer)) }
		}
	}

	private fun RemoteViews.text(id: Int, text: CharSequence, groesse: Float, farbe: Int) {
		setTextViewText(id, text)
		setTextColor(id, farbe)
		setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse)
	}

	private fun zeile(context: Context, halt: Halt, nacht: Boolean, faktor: Float, grund: Int, klick: PendingIntent?): RemoteViews {
		val zu = halt.zeit.offen == false
		val grau = SeitenFarben.grau(nacht)
		val schrift = if (zu) grau else SeitenFarben.normal(nacht).schrift
		return RemoteViews(context.packageName, R.layout.row_halt).apply {
			val farbe = if (zu) SeitenFarben.flach() else farbe(halt.ort.sorte)
			setInt(R.id.halt_flaeche, "setColorFilter", zart(farbe, nacht, grund))
			setInt(R.id.halt_kachel, "setColorFilter", farbe)
			setImageViewResource(R.id.halt_symbol, halt.ort.sorte.symbol)
			setInt(R.id.halt_symbol, "setColorFilter", Color.WHITE)
			text(R.id.halt_name, halt.ort.name, 33f * faktor, schrift)
			text(R.id.halt_zeit, halt.zeit.text, 25f * faktor, if (zu) grau else ton(halt.zeit.ton, nacht))
			val km = Format.kilometer(halt.meter)
			text(R.id.halt_km, klein(km), SeitenAnsicht.passendeGroesse(km, 54f * faktor, 120f * faktor, Typeface.BOLD), schrift)
			// Beim Pfeil ist klar, dass es die Luftlinie ist
			text(R.id.halt_lage, if (halt.richtung == null) halt.lage else "", 25f * faktor, if (zu) grau else Farbstil.neben(nacht))
			setViewVisibility(R.id.halt_pfeil, if (halt.richtung == null) View.GONE else View.VISIBLE)
			halt.richtung?.let { setImageViewBitmap(R.id.halt_pfeil, pfeil(it, schrift)) }
			klick?.let { setOnClickPendingIntent(R.id.halt, it) }
		}
	}

	// Geschätzter Anstieg ohne Route: gestrichelter Rahmen, blasse Fläche in der Farbe seiner Steigung
	private fun anstiegZeile(context: Context, anstieg: MoeglicherAnstieg, nacht: Boolean, faktor: Float, grund: Int): RemoteViews = RemoteViews(context.packageName, R.layout.row_halt).apply {
		val farbe = SeitenFarben.steigung(anstieg.steigung)?.takeIf { anstieg.steigung >= 2 } ?: SeitenFarben.GRUEN
		val kraeftig = Farbstil.gedaempft(farbe.hintergrund, nacht)
		val dunkel = if (nacht) kraeftig else mischen(farbe.hintergrund, 0.65f, Color.BLACK)
		val schrift = Farbstil.schrift(nacht)
		setImageViewResource(R.id.halt_flaeche, R.drawable.kachel_eckig)
		setInt(R.id.halt_flaeche, "setColorFilter", mischen(farbe.hintergrund, if (nacht) 0.25f else 0.18f, grund))
		setViewVisibility(R.id.halt_rahmen, View.VISIBLE)
		setInt(R.id.halt_rahmen, "setColorFilter", dunkel)
		setImageViewResource(R.id.halt_kachel, R.drawable.kachel_eckig)
		setInt(R.id.halt_kachel, "setColorFilter", kraeftig)
		setImageViewBitmap(R.id.halt_symbol, bergFrage(context, farbe.schrift))
		text(R.id.halt_name, "Möglicher Anstieg", 33f * faktor, schrift)
		text(R.id.halt_zeit, "ca. ${anstieg.hoehenmeter} hm · Ø ${Format.dezimal(anstieg.steigung)} % · geschätzt", 25f * faktor, dunkel)
		val km = Format.kilometer(anstieg.meter)
		text(R.id.halt_km, klein(km), SeitenAnsicht.passendeGroesse(km, 54f * faktor, 120f * faktor, Typeface.BOLD), schrift)
		text(R.id.halt_lage, "", 25f * faktor, schrift)
		setViewVisibility(R.id.halt_pfeil, View.VISIBLE)
		setImageViewBitmap(R.id.halt_pfeil, miniProfil(anstieg.verlauf, dunkel))
	}

	// Bergsymbol mit Fragezeichen, weil der Anstieg nur geschätzt ist
	private fun bergFrage(context: Context, farbe: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(52, 52, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		context.getDrawable(R.drawable.ic_mountain)?.mutate()?.apply {
			setBounds(0, 6, 46, 52)
			setTint(farbe)
			draw(canvas)
		}
		canvas.drawText("?", 44f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = farbe
			textSize = 22f
			typeface = Typeface.DEFAULT_BOLD
			textAlign = Paint.Align.CENTER
		})
		return bitmap
	}

	private fun miniProfil(verlauf: List<Int>, farbe: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(42, 42, Bitmap.Config.ARGB_8888)
		if (verlauf.size < 2) return bitmap
		val tief = verlauf.min()
		val spanne = max(verlauf.max() - tief, 1).toFloat()
		val pfad = Path()
		verlauf.forEachIndexed { i, h ->
			val x = 3f + 36f * i / verlauf.lastIndex
			val y = 36f - (h - tief) / spanne * 24f
			if (i == 0) pfad.moveTo(x, y) else pfad.lineTo(x, y)
		}
		Canvas(bitmap).drawPath(pfad, Paint(Paint.ANTI_ALIAS_FLAG).apply {
			style = Paint.Style.STROKE
			strokeWidth = 4f
			strokeCap = Paint.Cap.ROUND
			strokeJoin = Paint.Join.ROUND
			color = farbe
		})
		return bitmap
	}

	// Höhenprofil senkrecht von der eigenen Stelle unten bis zum Ende des Stücks oben, daneben die Kacheln
	private fun RemoteViews.route(context: Context, breite: Int, hoehe: Int, route: Routenbild, nacht: Boolean, haltKlick: (Haltort) -> PendingIntent?) {
		val f = breite / BASIS_BREITE
		val flaeche = flaeche(breite, hoehe)
		val kachel = kachelHoehe(context, f)
		val oben = 30f * f
		val unten = flaeche - 36f * f
		val ziele = route.eintraege.map { unten - (unten - oben) * (it.meter / route.bis).toFloat().coerceIn(0f, 1f) }
		val lagen = HalteRoute.lagen(ziele, kachel / 2 + 2f, flaeche - kachel / 2 - 2f, kachel + 14f * f)
		setImageViewBitmap(R.id.h_route_bild, routenBild(context, route, f, flaeche, oben, unten, ziele, lagen, nacht))
		val rand = (4 * context.resources.displayMetrics.density).roundToInt()
		route.eintraege.forEachIndexed { index, eintrag ->
			val zeile = eintragZeile(context, eintrag, f, nacht, haltKlick)
			zeile.setViewPadding(R.id.hr, (BILD_BREITE * f).roundToInt(), (lagen[index] - kachel / 2).roundToInt(), rand, 0)
			addView(R.id.h_route_eintraege, zeile)
		}
	}

	private fun eintragZeile(context: Context, eintrag: Routeneintrag, f: Float, nacht: Boolean, haltKlick: (Haltort) -> PendingIntent?): RemoteViews = RemoteViews(context.packageName, R.layout.row_halt_route).apply {
		val grund = Farbstil.grund(nacht)
		when (eintrag) {
			is Routeneintrag.Stopp -> {
				val halt = eintrag.halt
				val zu = halt.zeit.offen == false
				val farbe = if (zu) SeitenFarben.flach() else farbe(halt.ort.sorte)
				setImageViewResource(R.id.hr_flaeche, R.drawable.kachel_rund)
				setInt(R.id.hr_flaeche, "setColorFilter", zart(farbe, nacht, grund))
				setInt(R.id.hr_symbol_flaeche, "setColorFilter", farbe)
				setImageViewResource(R.id.hr_symbol, halt.ort.sorte.symbol)
				setInt(R.id.hr_symbol, "setColorFilter", Color.WHITE)
				text(R.id.hr_titel, halt.ort.name, 26f * f, if (zu) SeitenFarben.grau(nacht) else Farbstil.schrift(nacht))
				text(R.id.hr_zeile, "in ${Format.kilometer(halt.meter)} km · ${halt.lage} · ${halt.zeit.text}", 19f * f, if (zu) SeitenFarben.grau(nacht) else ton(halt.zeit.ton, nacht))
				haltKlick(halt.ort)?.let { setOnClickPendingIntent(R.id.hr_kachel, it) }
			}
			is Routeneintrag.Berg -> {
				val farbe = SeitenFarben.steigung(eintrag.steigung)?.takeIf { eintrag.steigung >= 2 } ?: SeitenFarben.GRUEN
				val flaeche = Farbstil.gedaempft(farbe.hintergrund, nacht)
				kasten(flaeche, farbe.schrift, R.drawable.ic_mountain)
				text(R.id.hr_titel, "Anstieg ${eintrag.nummer}/${eintrag.anzahl}", 26f * f, farbe.schrift)
				text(R.id.hr_zeile, "in ${Format.kilometer(eintrag.meter)} km · ${eintrag.hoehenmeter} hm · Ø ${Format.dezimal(eintrag.steigung)} %", 19f * f, farbe.schrift)
			}
			is Routeneintrag.Ziel -> {
				// Nachts wäre ein schwarzes Ziel auf dunklem Grund kaum zu sehen
				val flaeche = if (nacht) Color.WHITE else Color.BLACK
				val schrift = if (nacht) Color.BLACK else Color.WHITE
				kasten(flaeche, schrift, R.drawable.ic_flag)
				text(R.id.hr_titel, "Ziel", 26f * f, schrift)
				text(R.id.hr_zeile, "${Format.kilometer(eintrag.meter)} km", 19f * f, schrift)
			}
		}
	}

	private fun RemoteViews.kasten(flaeche: Int, schrift: Int, symbol: Int) {
		setImageViewResource(R.id.hr_flaeche, R.drawable.kachel_eckig)
		setInt(R.id.hr_flaeche, "setColorFilter", flaeche)
		setInt(R.id.hr_symbol_flaeche, "setColorFilter", flaeche)
		setImageViewResource(R.id.hr_symbol, symbol)
		setInt(R.id.hr_symbol, "setColorFilter", schrift)
	}

	private fun routenBild(context: Context, route: Routenbild, f: Float, flaeche: Float, oben: Float, unten: Float, ziele: List<Float>, lagen: List<Float>, nacht: Boolean): Bitmap {
		val breite = (BILD_BREITE * f).roundToInt().coerceAtLeast(1)
		val bitmap = Bitmap.createBitmap(breite, flaeche.roundToInt().coerceAtLeast(1), Bitmap.Config.RGB_565)
		val grund = Farbstil.grund(nacht)
		val canvas = Canvas(bitmap)
		canvas.drawColor(grund)
		val stift = Paint(Paint.ANTI_ALIAS_FLAG)
		val schrift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Zahlenschrift.holen(context)
			textSize = 15f * f
			color = SeitenFarben.grau(nacht)
			textAlign = Paint.Align.RIGHT
		}
		fun y(meter: Double): Float = unten - (unten - oben) * (meter / route.bis).toFloat().coerceIn(0f, 1f)

		// Kilometermarken
		stift.color = Farbstil.leer(nacht)
		stift.strokeWidth = f
		for (teil in 1..4) {
			val meter = route.bis * teil / 4
			val hoch = y(meter)
			canvas.drawLine(46f * f, hoch, 118f * f, hoch, stift)
			canvas.drawText("+${Format.kilometer(meter)}", 40f * f, hoch + 5f * f, schrift)
		}
		canvas.drawText("km", 40f * f, flaeche - 12f * f, schrift)

		// Profil, jedes Stück in der Farbe seiner Steigung, flaches zart grün
		val tief = route.hoehen.min()
		val spanne = max(route.hoehen.max() - tief, HOEHE_MIN).toFloat()
		fun x(hoehe: Int): Float = (PROFIL_START + (hoehe - tief) / spanne * PROFIL_BREITE) * f
		val stueck = route.bis / HalteRoute.PUNKTE
		stift.style = Paint.Style.FILL
		for (i in 0 until route.hoehen.size - 1) {
			val prozent = (route.hoehen[i + 1] - route.hoehen[i]) / stueck * 100
			val farbe = SeitenFarben.steigung(prozent)?.takeIf { prozent >= 2 }
			stift.color = if (farbe != null) mischen(farbe.hintergrund, 0.55f, grund) else mischen(SeitenFarben.GRUEN.hintergrund, 0.35f, grund)
			val y1 = y(stueck * i)
			val y2 = y(stueck * (i + 1))
			canvas.drawPath(Path().apply {
				moveTo(PROFIL_LINKS * f, y1 + 0.5f)
				lineTo(x(route.hoehen[i]), y1 + 0.5f)
				lineTo(x(route.hoehen[i + 1]), y2 - 0.5f)
				lineTo(PROFIL_LINKS * f, y2 - 0.5f)
				close()
			}, stift)
		}

		// Linien von der Stelle im Profil zur Kachel
		val linie = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			style = Paint.Style.STROKE
			strokeWidth = 2f * f
			color = if (nacht) Color.rgb(0x96, 0x96, 0x96) else Color.rgb(0x78, 0x78, 0x78)
		}
		val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			style = Paint.Style.STROKE
			strokeWidth = 3f * f
			color = Farbstil.schrift(nacht)
		}
		route.eintraege.forEachIndexed { index, eintrag ->
			val stelle = (eintrag.meter / stueck).roundToInt().coerceIn(0, route.hoehen.lastIndex)
			val mx = x(route.hoehen[stelle])
			val my = ziele[index]
			canvas.drawPath(Path().apply {
				moveTo(mx, my)
				lineTo(KNICK * f, lagen[index])
				lineTo(breite.toFloat(), lagen[index])
			}, linie)
		}
		route.eintraege.forEachIndexed { index, eintrag ->
			val stelle = (eintrag.meter / stueck).roundToInt().coerceIn(0, route.hoehen.lastIndex)
			stift.color = grund
			canvas.drawCircle(x(route.hoehen[stelle]), ziele[index], 6f * f, stift)
			canvas.drawCircle(x(route.hoehen[stelle]), ziele[index], 6f * f, ring)
		}

		// Eigene Stelle mit Schatten und Ring
		val hier = x(route.hoehen.first())
		stift.color = if (nacht) Color.BLACK else Color.rgb(0xAA, 0xAA, 0xAA)
		canvas.drawCircle(hier + 1f * f, unten + 2f * f, 12f * f, stift)
		stift.color = if (nacht) Color.rgb(0x21, 0x20, 0x21) else Color.WHITE
		canvas.drawCircle(hier, unten, 11f * f, stift)
		stift.color = Farbstil.schrift(nacht)
		canvas.drawCircle(hier, unten, 7f * f, stift)
		return bitmap
	}

	// Zarte Fläche der Kachel in der Farbe der Sorte
	private fun zart(farbe: Int, nacht: Boolean, grund: Int): Int = mischen(farbe, if (nacht) 0.3f else 0.14f, grund)

	private fun mischen(farbe: Int, anteil: Float, grund: Int): Int = Color.rgb(
		(Color.red(farbe) * anteil + Color.red(grund) * (1 - anteil)).roundToInt(),
		(Color.green(farbe) * anteil + Color.green(grund) * (1 - anteil)).roundToInt(),
		(Color.blue(farbe) * anteil + Color.blue(grund) * (1 - anteil)).roundToInt(),
	)

	// Die Nachkommastelle ist kleiner als die Zahl davor
	private fun klein(zahl: String): CharSequence {
		val punkt = zahl.indexOf('.')
		if (punkt < 0) return zahl
		return SpannableString(zahl).apply { setSpan(RelativeSizeSpan(0.6f), punkt, zahl.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
	}

	private fun pfeil(richtung: Int, farbe: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888)
		Windkopf.pfeil(Canvas(bitmap), Farbe(0, farbe), 15f, 15f, 30f, richtung.toFloat())
		return bitmap
	}

	private fun farbe(sorte: Haltesorte): Int = when (sorte) {
		Haltesorte.CAFE -> Color.rgb(0x8A, 0x4B, 0x14)
		Haltesorte.BAECKER -> Color.rgb(0xB4, 0x53, 0x09)
		Haltesorte.WASSER -> Farbstil.BLAU
		Haltesorte.WC -> Color.rgb(0x5B, 0x4B, 0xB5)
		Haltesorte.MARKT -> Farbstil.GRUEN
	}

	private fun ton(ton: Zeitton, nacht: Boolean): Int = when (ton) {
		Zeitton.GRAU -> Farbstil.neben(nacht)
		Zeitton.GRUEN -> SeitenFarben.akkuSymbol(Akkustufe.VOLL, nacht)
		Zeitton.ORANGE -> if (nacht) SeitenFarben.ORANGE.hintergrund else Color.rgb(0xB4, 0x53, 0x09)
		Zeitton.ROT -> SeitenFarben.getrennt(nacht)
	}
}
