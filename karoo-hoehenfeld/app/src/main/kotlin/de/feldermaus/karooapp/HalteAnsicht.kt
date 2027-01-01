/*
 * Datei: HalteAnsicht.kt
 * Version: 1.9.0
 * Geändert: 01.01.2027 17:01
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
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar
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
	private const val METER_PRO_MINUTE = 333.0
	const val SCHAETZUNG = "schaetzung"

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

	fun bauen(context: Context, breite: Int, hoehe: Int, stand: Haltestand, sorten: Set<Haltesorte>, nacht: Boolean, filterKlicks: Map<Haltesorte, PendingIntent> = emptyMap(), route: Routenbild? = null, info: String? = null, infoKlick: ((String?) -> PendingIntent?)? = null, haltKlick: (Haltort) -> PendingIntent? = { null }): RemoteViews {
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
			setViewVisibility(R.id.h_route_bild, View.VISIBLE)
			// Offenes Infofeld ersetzt Liste und Route, bis es geschlossen wird
			info?.let { schluessel -> infodaten(context, schluessel, stand, route, nacht, haltKlick) }?.let { daten ->
				setViewVisibility(R.id.h_meldung, View.GONE)
				setViewVisibility(R.id.h_liste, View.GONE)
				setViewVisibility(R.id.h_route, View.VISIBLE)
				setViewVisibility(R.id.h_route_bild, View.GONE)
				setInt(R.id.halte, "setBackgroundColor", Farbstil.grund(nacht))
				addView(R.id.h_route_eintraege, infofeld(context, daten, breite / BASIS_BREITE, nacht, infoKlick?.invoke(null)))
				return@apply
			}
			if (route != null) {
				setViewVisibility(R.id.h_meldung, View.GONE)
				setViewVisibility(R.id.h_liste, View.GONE)
				setViewVisibility(R.id.h_route, View.VISIBLE)
				setInt(R.id.halte, "setBackgroundColor", Farbstil.grund(nacht))
				route(context, breite, hoehe, route, nacht, infoKlick, haltKlick)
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
					is Halt -> addView(R.id.h_liste, zeile(context, eintrag, nacht, faktor, normal.hintergrund, infoKlick?.invoke("halt:${eintrag.ort.id}") ?: haltKlick(eintrag.ort)))
					is MoeglicherAnstieg -> addView(R.id.h_liste, anstiegZeile(context, eintrag, nacht, faktor, normal.hintergrund).apply { infoKlick?.invoke(SCHAETZUNG)?.let { setOnClickPendingIntent(R.id.halt, it) } })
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
		val schrift = Color.WHITE
		return RemoteViews(context.packageName, R.layout.row_halt).apply {
			val farbe = kachelFarbe(halt, nacht)
			setImageViewResource(R.id.halt_flaeche, R.drawable.kachel_eckig)
			setInt(R.id.halt_flaeche, "setColorFilter", farbe)
			setInt(R.id.halt_kachel, "setColorFilter", farbe)
			setImageViewResource(R.id.halt_symbol, halt.ort.sorte.symbol)
			setInt(R.id.halt_symbol, "setColorFilter", schrift)
			text(R.id.halt_name, halt.ort.name, 33f * faktor, schrift)
			bildText(context, R.id.halt_zeit, halt.zeit.text, 25f * faktor, schrift, 300f * faktor)
			val km = Format.kilometer(halt.meter)
			bildText(context, R.id.halt_km, km, 54f * faktor, schrift, 120f * faktor, klein = true)
			// Beim Pfeil ist klar, dass es die Luftlinie ist
			bildText(context, R.id.halt_lage, if (halt.richtung == null) halt.lage else "", 25f * faktor, schrift, 120f * faktor)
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
		val blass = mischen(farbe.hintergrund, if (nacht) 0.25f else 0.18f, grund)
		setImageViewBitmap(R.id.halt_flaeche, profilFlaeche(anstieg.verlauf, blass, mischen(kraeftig, if (nacht) 0.45f else 0.4f, grund)))
		setViewVisibility(R.id.halt_rahmen, View.VISIBLE)
		setInt(R.id.halt_rahmen, "setColorFilter", dunkel)
		setInt(R.id.halt_kachel, "setColorFilter", blass)
		setImageViewBitmap(R.id.halt_symbol, bergFrage(context, dunkel))
		text(R.id.halt_name, "Möglicher Anstieg", 33f * faktor, schrift)
		bildText(context, R.id.halt_zeit, "ca. ${anstieg.hoehenmeter} hm · Ø ${Format.dezimal(anstieg.steigung)} %", 25f * faktor, dunkel, 300f * faktor)
		val km = Format.kilometer(anstieg.meter)
		bildText(context, R.id.halt_km, km, 54f * faktor, schrift, 120f * faktor, klein = true)
		bildText(context, R.id.halt_lage, "", 25f * faktor, schrift, 120f * faktor)
		setViewVisibility(R.id.halt_pfeil, View.GONE)
	}

	// Fläche einer Anstiegskachel mit dem Profil des Anstiegs als dunklerem Hintergrund
	private fun profilFlaeche(verlauf: List<Int>, flaeche: Int, profil: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(200, 40, Bitmap.Config.RGB_565)
		val canvas = Canvas(bitmap)
		canvas.drawColor(flaeche)
		if (verlauf.size < 2) return bitmap
		val tief = verlauf.min()
		val spanne = max(verlauf.max() - tief, 1).toFloat()
		canvas.drawPath(Path().apply {
			moveTo(0f, 40f)
			verlauf.forEachIndexed { i, h -> lineTo(200f * i / verlauf.lastIndex, 39f - (h - tief) / spanne * 30f) }
			lineTo(200f, 40f)
			close()
		}, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = profil })
		return bitmap
	}

	// Volle Farbe je Sorte, geschlossene Halte grau
	private fun kachelFarbe(halt: Halt, nacht: Boolean): Int = Farbstil.gedaempft(if (halt.zeit.offen == false) SeitenFarben.flach() else farbe(halt.ort.sorte), nacht)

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

	// Höhenprofil senkrecht von der eigenen Stelle unten bis zum Ende des Stücks oben, daneben die Kacheln
	private fun RemoteViews.route(context: Context, breite: Int, hoehe: Int, route: Routenbild, nacht: Boolean, infoKlick: ((String?) -> PendingIntent?)?, haltKlick: (Haltort) -> PendingIntent?) {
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
			HalteInfo.schluessel(eintrag)?.let { infoKlick?.invoke(it) }?.let { zeile.setOnClickPendingIntent(R.id.hr_kachel, it) }
			zeile.setViewPadding(R.id.hr, (BILD_BREITE * f).roundToInt(), (lagen[index] - kachel / 2).roundToInt(), rand, 0)
			addView(R.id.h_route_eintraege, zeile)
		}
	}

	private fun eintragZeile(context: Context, eintrag: Routeneintrag, f: Float, nacht: Boolean, haltKlick: (Haltort) -> PendingIntent?): RemoteViews = RemoteViews(context.packageName, R.layout.row_halt_route).apply {
		val grund = Farbstil.grund(nacht)
		when (eintrag) {
			is Routeneintrag.Stopp -> {
				val halt = eintrag.halt
				kasten(kachelFarbe(halt, nacht), Color.WHITE, halt.ort.sorte.symbol)
				text(R.id.hr_titel, halt.ort.name, 26f * f, Color.WHITE)
				bildText(context, R.id.hr_zeile, "in ${Format.kilometer(halt.meter)} km · ${halt.lage} · ${halt.zeit.text}", 19f * f, Color.WHITE, 270f * f)
				haltKlick(halt.ort)?.let { setOnClickPendingIntent(R.id.hr_kachel, it) }
			}
			is Routeneintrag.Berg -> {
				val farbe = SeitenFarben.steigung(eintrag.steigung)?.takeIf { eintrag.steigung >= 2 } ?: SeitenFarben.GRUEN
				val flaeche = Farbstil.gedaempft(farbe.hintergrund, nacht)
				kasten(flaeche, farbe.schrift, R.drawable.ic_mountain)
				setImageViewBitmap(R.id.hr_flaeche, profilFlaeche(eintrag.verlauf, flaeche, mischen(flaeche, 0.86f, Color.BLACK)))
				// Ein durchsichtiger Filter lässt das Bild unverändert
				setInt(R.id.hr_flaeche, "setColorFilter", Color.TRANSPARENT)
				text(R.id.hr_titel, "Anstieg ${eintrag.nummer}/${eintrag.anzahl}", 26f * f, farbe.schrift)
				bildText(context, R.id.hr_zeile, "in ${Format.kilometer(eintrag.meter)} km · ${eintrag.hoehenmeter} hm · Ø ${Format.dezimal(eintrag.steigung)} %", 19f * f, farbe.schrift, 270f * f)
			}
			is Routeneintrag.Ziel -> {
				// Nachts wäre ein schwarzes Ziel auf dunklem Grund kaum zu sehen
				val flaeche = if (nacht) Color.WHITE else Color.BLACK
				val schrift = if (nacht) Color.BLACK else Color.WHITE
				kasten(flaeche, schrift, R.drawable.ic_flag)
				text(R.id.hr_titel, "Ziel", 26f * f, schrift)
				bildText(context, R.id.hr_zeile, "${Format.kilometer(eintrag.meter)} km", 19f * f, schrift, 270f * f)
			}
		}
	}

	// Inhalt des großen Infofelds
	private class Infodaten(val titel: String, val unter: String, val flaeche: Int, val schrift: Int, val symbol: Int, val zeilen: List<Pair<String, String>>, val woche: String?, val verlauf: List<Int>, val hin: PendingIntent?, val stueck: Double = 0.0)

	private fun infodaten(context: Context, schluessel: String, stand: Haltestand, route: Routenbild?, nacht: Boolean, haltKlick: (Haltort) -> PendingIntent?): Infodaten? {
		if (schluessel.startsWith("halt:")) {
			val halt = route?.eintraege?.filterIsInstance<Routeneintrag.Stopp>()?.map { it.halt }?.firstOrNull { "halt:${it.ort.id}" == schluessel }
				?: stand.halte.firstOrNull { "halt:${it.ort.id}" == schluessel } ?: return null
			val minuten = (halt.meter / METER_PRO_MINUTE).roundToInt()
			val ankunft = Calendar.getInstance().apply { add(Calendar.MINUTE, minuten) }
			val lage = when {
				halt.richtung != null -> "Luftlinie"
				halt.lage == "am Weg" -> "am Weg"
				else -> "${halt.lage.removePrefix("+")} neben der Route"
			}
			val zeilen = listOf(
				"in" to "${Format.kilometer(halt.meter)} km",
				"Abstand" to lage,
				"Ankunft" to "%d:%02d (%d min)".format(ankunft.get(Calendar.HOUR_OF_DAY), ankunft.get(Calendar.MINUTE), minuten),
				"Heute" to (Oeffnungszeiten.heute(halt.ort.zeiten, Calendar.getInstance()) ?: "unbekannt"),
				"Jetzt" to halt.zeit.text,
			)
			return Infodaten(halt.ort.name, halt.ort.sorte.titel, kachelFarbe(halt, nacht), Color.WHITE, halt.ort.sorte.symbol, zeilen, woche(halt.ort.zeiten), emptyList(), haltKlick(halt.ort))
		}
		if (schluessel.startsWith("berg:")) {
			val berg = route?.eintraege?.filterIsInstance<Routeneintrag.Berg>()?.firstOrNull { "berg:${it.nummer}" == schluessel } ?: return null
			return bergDaten("Anstieg ${berg.nummer}/${berg.anzahl}", "beginnt in ${Format.kilometer(berg.meter)} km", berg.steigung, berg.hoehenmeter, berg.verlauf, berg.laenge, nacht)
		}
		if (schluessel == SCHAETZUNG) {
			val berg = stand.anstieg ?: return null
			return bergDaten("Möglicher Anstieg", "geschätzt · beginnt in ${Format.kilometer(berg.meter)} km", berg.steigung, berg.hoehenmeter, berg.verlauf, (berg.verlauf.size - 1) * Wegschaetzung.SCHRITT, nacht)
		}
		return null
	}

	private fun bergDaten(titel: String, unter: String, steigung: Double, hoehenmeter: Int, verlauf: List<Int>, laenge: Double, nacht: Boolean): Infodaten {
		val farbe = SeitenFarben.steigung(steigung)?.takeIf { steigung >= 2 } ?: SeitenFarben.GRUEN
		val zeilen = mutableListOf(
			"Länge" to if (laenge >= 1_000) "${Format.kilometer(laenge)} km" else "${laenge.roundToInt()} m",
			"Höhe" to "$hoehenmeter hm · Ø ${Format.dezimal(steigung)} %",
		)
		if (verlauf.size >= 2 && laenge > 0) {
			val stueck = laenge / (verlauf.size - 1)
			val fenster = (100 / stueck).roundToInt().coerceIn(1, verlauf.size - 1)
			val spitze = (0..verlauf.size - 1 - fenster).maxOf { (verlauf[it + fenster] - verlauf[it]) / (fenster * stueck) * 100 }
			zeilen += "Steilstes" to "${spitze.roundToInt()} % auf ${(fenster * stueck).roundToInt()} m"
		}
		return Infodaten(titel, unter, Farbstil.gedaempft(farbe.hintergrund, nacht), farbe.schrift, R.drawable.ic_mountain, zeilen, null, verlauf, null, if (verlauf.size >= 2) laenge / (verlauf.size - 1) else 0.0)
	}

	// Öffnungszeiten aus OpenStreetMap mit deutschen Tagen
	private fun woche(zeiten: String): String? {
		if (zeiten.isBlank()) return null
		val tage = mapOf("Mo" to "Mo", "Tu" to "Di", "We" to "Mi", "Th" to "Do", "Fr" to "Fr", "Sa" to "Sa", "Su" to "So", "PH" to "Feiertag", "off" to "zu", "closed" to "zu")
		return Regex("[A-Za-z]+").replace(zeiten.trim().trimEnd(';')) { tage[it.value] ?: it.value }.replace(";", " · ").replace("-", "–")
	}

	private fun infofeld(context: Context, daten: Infodaten, f: Float, nacht: Boolean, zu: PendingIntent?): RemoteViews = RemoteViews(context.packageName, R.layout.row_halt_info).apply {
		val grund = Farbstil.grund(nacht)
		val schrift = Farbstil.schrift(nacht)
		setInt(R.id.hi_kopf, "setColorFilter", daten.flaeche)
		setImageViewResource(R.id.hi_symbol, daten.symbol)
		setInt(R.id.hi_symbol, "setColorFilter", daten.schrift)
		text(R.id.hi_titel, daten.titel, 36f * f, daten.schrift)
		text(R.id.hi_unter, daten.unter, 23f * f, daten.schrift)
		setInt(R.id.hi_inhalt, "setBackgroundColor", if (nacht) Color.rgb(0x2A, 0x29, 0x2A) else Color.WHITE)
		if (daten.verlauf.size >= 2) {
			setViewVisibility(R.id.hi_profil, View.VISIBLE)
			setViewVisibility(R.id.hi_luft, View.GONE)
			setImageViewBitmap(R.id.hi_profil, grossesProfil(daten.verlauf, daten.stueck, if (nacht) Color.rgb(0x2A, 0x29, 0x2A) else Color.WHITE))
		}
		for ((name, wert) in daten.zeilen) {
			addView(R.id.hi_zeilen, RemoteViews(context.packageName, R.layout.row_halt_info_zeile).apply {
				text(R.id.hiz_name, name, 22f * f, SeitenFarben.grau(nacht))
				bildText(context, R.id.hiz_wert, wert, 32f * f, schrift, 330f * f)
			})
		}
		setViewVisibility(R.id.hi_woche, if (daten.woche == null) View.GONE else View.VISIBLE)
		daten.woche?.let { text(R.id.hi_woche, it, 20f * f, Farbstil.neben(nacht)) }
		// Tasten mit Symbol und runden Ecken
		setViewVisibility(R.id.hi_hin, if (daten.hin == null) View.GONE else View.VISIBLE)
		daten.hin?.let { setOnClickPendingIntent(R.id.hi_hin, it) }
		setInt(R.id.hi_hin_flaeche, "setColorFilter", Color.rgb(0x19, 0x82, 0xC4))
		setInt(R.id.hi_hin_symbol, "setColorFilter", Color.WHITE)
		text(R.id.hi_hin_text, "Hinführen", 28f * f, Color.WHITE)
		setInt(R.id.hi_zu_flaeche, "setColorFilter", if (nacht) Color.rgb(0x3A, 0x3A, 0x3A) else Color.rgb(0xEB, 0xEB, 0xEB))
		setInt(R.id.hi_zu_symbol, "setColorFilter", schrift)
		text(R.id.hi_zu_text, "Schließen", 28f * f, schrift)
		zu?.let { setOnClickPendingIntent(R.id.hi_zu, it) }
		setInt(R.id.hi, "setBackgroundColor", grund)
	}

	// Profil des Anstiegs, jedes Stück in der Farbe seiner Steigung
	private fun grossesProfil(verlauf: List<Int>, stueck: Double, grund: Int): Bitmap {
		val breite = 400f
		val hoehe = 140f
		val bitmap = Bitmap.createBitmap(breite.toInt(), hoehe.toInt(), Bitmap.Config.RGB_565)
		val canvas = Canvas(bitmap)
		canvas.drawColor(grund)
		val tief = verlauf.min()
		val spanne = max(verlauf.max() - tief, 5).toFloat()
		val stift = Paint()
		fun x(i: Int) = breite * i / verlauf.lastIndex
		fun y(h: Int) = hoehe - 4f - (h - tief) / spanne * (hoehe - 12f)
		// Höhen sind ganze Meter: die Farbe gilt je etwa 100 m, sonst flackert sie zwischen den Stufen
		val gruppe = if (stueck > 0) (100 / stueck).roundToInt().coerceIn(1, verlauf.lastIndex) else 1
		for (i in 0 until verlauf.lastIndex) {
			val von = (i / gruppe) * gruppe
			val bis = (von + gruppe).coerceAtMost(verlauf.lastIndex)
			val prozent = if (stueck > 0 && bis > von) (verlauf[bis] - verlauf[von]) / (stueck * (bis - von)) * 100 else 0.0
			val farbe = SeitenFarben.steigung(prozent)?.takeIf { prozent >= 2 }?.hintergrund ?: SeitenFarben.GRUEN.hintergrund
			stift.color = mischen(farbe, 0.7f, grund)
			canvas.drawPath(Path().apply {
				moveTo(x(i), hoehe)
				lineTo(x(i), y(verlauf[i]))
				lineTo(x(i + 1), y(verlauf[i + 1]))
				lineTo(x(i + 1), hoehe)
				close()
			}, stift)
		}
		return bitmap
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

	private fun mischen(farbe: Int, anteil: Float, grund: Int): Int = Color.rgb(
		(Color.red(farbe) * anteil + Color.red(grund) * (1 - anteil)).roundToInt(),
		(Color.green(farbe) * anteil + Color.green(grund) * (1 - anteil)).roundToInt(),
		(Color.blue(farbe) * anteil + Color.blue(grund) * (1 - anteil)).roundToInt(),
	)

	// Zahlen als Bild in der schmalen Schrift: über RemoteViews kommt eine eigene Schrift nicht beim Karoo an
	private fun RemoteViews.bildText(context: Context, id: Int, text: String, groesse: Float, farbe: Int, maxBreite: Float, klein: Boolean = false) {
		setImageViewBitmap(id, textBild(context, text, groesse, maxBreite, klein))
		setInt(id, "setColorFilter", farbe)
	}

	private fun textBild(context: Context, text: String, groesse: Float, maxBreite: Float, klein: Boolean): Bitmap {
		val stift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Zahlenschrift.holen(context)
			textSize = groesse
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
		stift.textSize = passend
		val oben = -stift.fontMetrics.ascent
		val hoehe = (oben + stift.fontMetrics.descent).toInt().coerceAtLeast(1)
		val bild = Bitmap.createBitmap((breite(passend) + 2).toInt().coerceAtLeast(1), hoehe, Bitmap.Config.ALPHA_8)
		val canvas = Canvas(bild)
		stift.textSize = passend
		canvas.drawText(vorn, 1f, oben, stift)
		if (hinten.isNotEmpty()) {
			val x = 1f + stift.measureText(vorn)
			stift.textSize = passend * 0.6f
			canvas.drawText(hinten, x, oben, stift)
		}
		return bild
	}

	private fun pfeil(richtung: Int, farbe: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888)
		Windkopf.pfeil(Canvas(bitmap), Farbe(0, farbe), 15f, 15f, 30f, richtung.toFloat())
		return bitmap
	}

	fun farbe(sorte: Haltesorte): Int = when (sorte) {
		Haltesorte.CAFE -> Color.rgb(0x6B, 0x42, 0x26)
		Haltesorte.BAECKER -> Color.rgb(0xC2, 0x18, 0x5B)
		Haltesorte.WASSER -> Color.rgb(0x08, 0x91, 0xB2)
		Haltesorte.WC -> Color.rgb(0x5B, 0x4B, 0xB5)
		Haltesorte.MARKT -> Color.rgb(0x33, 0x41, 0x55)
	}
}
