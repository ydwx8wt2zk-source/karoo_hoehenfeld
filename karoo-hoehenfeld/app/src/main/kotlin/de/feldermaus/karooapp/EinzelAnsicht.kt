/*
 * Datei: EinzelAnsicht.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.max
import kotlin.math.roundToInt

// Alles, was ein einzelnes Feld zum Zeichnen braucht. Gleicher Stand heißt: nicht neu zeichnen.
data class EinzelStand(
	val werte: SeitenWerte,
	val nacht: Boolean,
	val neben: Map<Messfeld, Nebenwert> = emptyMap(),
	val licht: Lichtstufe? = null,
	val abbiegen: Abbiegehinweis? = null,
	val anstieg: Anstiegslage? = null,
	val hoehenbild: Hoehenbild? = null,
) {
	companion object {
		val VORSCHAU = EinzelStand(
			werte = SeitenWerte.VORSCHAU,
			nacht = false,
			licht = Lichtstufe.AUTO,
			hoehenbild = Hoehenbild(listOf(120, 135, 150, 148, 170, 210, 240, 225, 200, 190, 215, 260, 300, 280, 240, 210), 0.45f),
		)
	}
}

// Zeichnet ein Feld in jeder Größe. Gerechnet wird mit 160 Punkten Höhe, die Breite folgt dem Feld.
object EinzelAnsicht {
	private const val HOEHE = 160f

	fun bild(context: Context, feld: Einzelfeld, breitePx: Int, hoehePx: Int, stand: EinzelStand): Bitmap {
		val breite = breitePx.coerceAtLeast(1)
		val hoehe = hoehePx.coerceAtLeast(1)
		if (feld == Einzelfeld.TEMPO && stand.abbiegen != null) return AbbiegeAnsicht.bild(context, breite, hoehe, stand.abbiegen)
		val faktor = hoehe / HOEHE
		val b = breite / faktor
		val maler = Maler(context, stand.nacht, faktor)
		val k = Kachel(maler, b, stand.nacht)
		val w = stand.werte
		val nacht = stand.nacht
		return when (feld) {
			Einzelfeld.TEMPO -> tempo(maler, b, w, nacht)
			Einzelfeld.WATT -> zonen(maler, b, nacht, R.drawable.ic_bolt_filled, "Watt / ${w.wattSekunden} Sek.", w.watt, w.wattZonen, 0.0, Bereich.LEISTUNG, w, nebentext(stand, Messfeld.WATT, "NP", w.np, w.maxWatt))
			Einzelfeld.PULS -> zonen(maler, b, nacht, R.drawable.ic_heart_filled, "Puls", w.puls?.takeIf { it > 0 }, w.pulsZonen, (w.pulsZonen.firstOrNull() ?: 0) * 0.6, Bereich.PULS, w, nebentext(stand, Messfeld.PULS, "Ø", w.schnittPuls, w.maxPuls))
			Einzelfeld.KADENZ -> k.zeichnen(R.drawable.ic_rotate_clockwise, "Kadenz", Format.ganz(w.kadenz), nebentext(stand, Messfeld.KADENZ, "Ø", w.schnittKadenz, w.maxKadenz))
			Einzelfeld.STRECKE -> k.zeichnen(R.drawable.ic_route, "Strecke km", Format.kilometer(w.strecke), w.restStrecke?.let { "Rest ${Format.kilometer(it)}" } ?: "") {
				val rest = w.restStrecke ?: return@zeichnen
				val gesamt = (w.strecke ?: 0.0) + rest
				kasten(it, 0f, HOEHE - 8f, b, 8f, Farbstil.leer(nacht))
				if (gesamt > 0) kasten(it, 0f, HOEHE - 8f, b * ((w.strecke ?: 0.0) / gesamt).toFloat(), 8f, Farbstil.blau(nacht))
			}
			Einzelfeld.SCHNITT -> k.zeichnen(R.drawable.ic_gauge, "Ø km/h", Format.dezimal(w.schnitt?.times(3.6)), w.maximum?.let { "Max ${Format.dezimal(it * 3.6)}" } ?: "")
			Einzelfeld.ANSTIEG -> k.zeichnen(R.drawable.ic_trending_up, "Anstieg m", Format.ganz(w.anstieg), "")
			Einzelfeld.HOEHE -> k.zeichnen(R.drawable.ic_mountain, "Höhe m", Format.ganz(w.hoehe), "")
			Einzelfeld.STEIGUNG -> k.zeichnen(R.drawable.ic_percentage, "Steigung %", Format.dezimal(w.steigung?.takeIf { it.isFinite() }), "", SeitenFarben.steigung(w.steigung))
			Einzelfeld.CLIMB -> k.zeichnen(R.drawable.ic_stairs_up, "Climb-Index", Format.dezimal(w.climbIndex), "", SeitenFarben.climbIndex(w.climbIndex))
			Einzelfeld.VERPFLEGUNG -> verpflegung(k, w)
			Einzelfeld.GANG -> gang(k, maler, b, w, nacht)
			Einzelfeld.AXS -> akku(k, w, Bereich.SCHALTUNG, R.drawable.ic_settings, "AXS", w.axsSchwaechstes?.stufe, w.axsSchwaechstes?.let { if (it.stufe.ordinal >= Akkustufe.TIEF.ordinal) it.kurzname ?: it.name else "Alle gut" })
			Einzelfeld.RADAR -> radar(k, w, stand.licht)
			Einzelfeld.GIPFEL -> gipfel(k, w, stand.anstieg)
			Einzelfeld.PROFIL -> profil(maler, b, stand, nacht)
		}
	}

	private fun nebentext(stand: EinzelStand, feld: Messfeld, name: String, schnitt: Double?, maximum: Double?): String = when (stand.neben[feld]) {
		Nebenwert.AUS -> ""
		Nebenwert.MAXIMUM -> "Max ${Format.ganz(maximum)}"
		else -> "$name ${Format.ganz(schnitt)}"
	}

	// Kopf mit Symbol und Titel, große Zahl, darunter der kleine Wert
	private class Kachel(val maler: Maler, val b: Float, val nacht: Boolean) {
		fun zeichnen(symbol: Int, titel: String, wert: String, neben: String, farbe: Farbe? = null, extra: (Maler.(Canvas) -> Unit)? = null): Bitmap = with(maler) {
			val grund = farbe?.hintergrund ?: Farbstil.grund(nacht)
			val schrift = farbe?.schrift ?: Farbstil.schrift(nacht)
			val nebenfarbe = if (farbe == null) Farbstil.neben(nacht) else schrift
			bild(b, HOEHE, grund) {
				kopf(this, symbol, titel, nebenfarbe)
				val allein = neben.isEmpty()
				zahl(this, wert, b / 2, if (allein) 130f else 112f, if (allein) 92f else 76f, schrift, b - 16f, klein = 0.6f)
				if (!allein) wort(this, neben, b / 2, 148f, 30f, schrift, maxBreite = b - 16f)
				extra?.invoke(maler, this)
			}
		}

		fun kopf(canvas: Canvas, symbol: Int, titel: String, farbe: Int) = with(maler) {
			symbol(canvas, symbol, 22f, 22f, 26f, farbe)
			wort(canvas, titel, 42f, 31f, 23f, farbe, maxBreite = b - 50f, lage = Paint.Align.LEFT)
		}
	}

	// Tempo groß auf der Windfarbe, darunter Gegen- oder Rückenwind, rechts oben Wind und Temperatur
	private fun tempo(maler: Maler, b: Float, w: SeitenWerte, nacht: Boolean): Bitmap = with(maler) {
		bild(b, HOEHE, Farbstil.wind(w.gegenwind?.roundToInt(), nacht)) {
			val breit = b >= 260f
			val zahlBreite = if (breit) b - 130f else b - 20f
			val tempo = Format.dezimal(w.geschwindigkeit?.times(3.6))
			zahl(this, tempo, 12f, 112f, 110f, Color.WHITE, zahlBreite, Paint.Align.LEFT, 0.5f)
			if (breit) {
				val mitte = 60f
				paint.style = Paint.Style.STROKE
				paint.color = Color.argb(0x8C, 0, 0, 0)
				paint.strokeWidth = 3f
				drawCircle(b - 62f, mitte, 46f, paint)
				w.windrichtung?.let { Windkopf.pfeil(this, Farbe(0, Color.WHITE), b - 62f, mitte, 78f, it.toFloat()) }
			}
			val rechts = buildList {
				w.wind?.let { add("Wind ${it.roundToInt()}" + (w.boeen?.let { boeen -> "/${boeen.roundToInt()}" } ?: "")) }
				w.temperatur?.let { add("${Format.ganz(it)}°") }
			}.joinToString(" · ")
			val links = Windkopf.windText(w)
			if (breit && rechts.isNotEmpty()) {
				val platz = breite(rechts, 24f).coerceAtMost(b * 0.45f)
				wort(this, rechts, b - 12f, 150f, 24f, Color.WHITE, fett = false, maxBreite = platz, lage = Paint.Align.RIGHT)
				wort(this, links, 12f, 150f, 28f, Color.WHITE, maxBreite = b - platz - 36f, lage = Paint.Align.LEFT)
			} else {
				wort(this, links, 12f, 150f, 28f, Color.WHITE, maxBreite = b - 24f, lage = Paint.Align.LEFT)
			}
		}
	}

	// Watt und Puls: Fläche in Zonenfarbe, unten die Zonen als Leiste
	private fun zonen(maler: Maler, b: Float, nacht: Boolean, symbol: Int, titel: String, wert: Double?, zonen: List<Int>, unten: Double, bereich: Bereich, w: SeitenWerte, neben: String): Bitmap = with(maler) {
		val getrennt = bereich in w.getrennt
		val weg = getrennt || bereich in w.aus
		val lage = if (weg) null else Zonen.lage(wert, zonen, unten)
		val anzahl = zonen.size.takeIf { it > 0 } ?: 5
		val farbe = lage?.let { Farbstil.zone(it.zone, anzahl) }
		val grund = farbe ?: Farbstil.grund(nacht)
		val schrift = farbe?.let(Farbstil::auf) ?: Farbstil.schrift(nacht)
		val k = Kachel(maler, b, nacht)
		bild(b, HOEHE, grund) {
			k.kopf(this, symbol, titel, if (farbe == null) Farbstil.neben(nacht) else schrift)
			if (weg) {
				symbol(this, R.drawable.ic_access_point_off, b / 2, 90f, 56f, if (getrennt) SeitenFarben.getrennt(nacht) else SeitenFarben.grau(nacht))
				if (getrennt) wort(this, SeitenAnsicht.GETRENNT, b / 2, 146f, 24f, SeitenFarben.getrennt(nacht), maxBreite = b - 16f)
				return@bild
			}
			val allein = neben.isEmpty()
			wort(this, Format.ganz(wert), b / 2, if (allein) 122f else 106f, if (allein) 84f else 72f, schrift, maxBreite = b - 16f)
			if (!allein) wort(this, neben, b / 2, 138f, 26f, schrift, maxBreite = b - 16f)
			// Zonenleiste, die aktuelle Zone ist hell hervorgehoben
			val stueck = (b - 16f) / anzahl
			for (zone in 0 until anzahl) {
				val aktiv = zone == lage?.zone
				val ton = if (farbe == null) Farbstil.zone(zone, anzahl) else if (aktiv) schrift else Color.argb(0x55, Color.red(schrift), Color.green(schrift), Color.blue(schrift))
				kasten(this, 8f + zone * stueck + 1.5f, if (aktiv) 146f else 149f, stueck - 3f, if (aktiv) 10f else 6f, ton, 3f)
			}
		}
	}

	private fun verpflegung(k: Kachel, w: SeitenWerte): Bitmap {
		val pause = w.pause
		val farbe = SeitenFarben.pause(pause)
		val symbol = if (pause?.essen != true) R.drawable.ic_bottle else if (pause.energie) R.drawable.ic_flame else R.drawable.ic_apple
		val neben = w.kalorien?.let { "$it kcal" } ?: ""
		val titel = pause?.titel ?: "Trinken"
		return k.zeichnen(symbol, titel, pause?.text ?: Format.LEER, neben, farbe)
	}

	private fun gang(k: Kachel, maler: Maler, b: Float, w: SeitenWerte, nacht: Boolean): Bitmap {
		val ohne = Bereich.SCHALTUNG in w.getrennt || Bereich.SCHALTUNG in w.aus
		val gang = w.gang?.roundToInt()?.takeIf { it > 0 && !ohne }
		val anzahl = w.gangMax?.roundToInt()?.takeIf { it in 2..20 && !ohne }
		return k.zeichnen(R.drawable.ic_settings, "Gang", gang?.toString() ?: Format.LEER, if (anzahl == null) "" else " ") {
			if (anzahl == null) return@zeichnen
			// Die Kassette, links das größte Ritzel
			val breite = (b - 24f).coerceAtMost(260f)
			val links = (b - breite) / 2
			val abstand = breite / anzahl
			for (nummer in 1..anzahl) {
				val hoch = 8f + 18f * (anzahl - nummer) / (anzahl - 1)
				kasten(it, links + (nummer - 1) * abstand, 154f - hoch, abstand * 0.72f, hoch, if (nummer == gang) Farbstil.gut(nacht) else if (nacht) Color.rgb(0x4A, 0x4A, 0x4A) else Color.rgb(0xC6, 0xC6, 0xC6), 2f)
			}
		}
	}

	// Akkusymbol groß, rot oder orange erst, wenn es knapp wird
	private fun akku(k: Kachel, w: SeitenWerte, bereich: Bereich, symbol: Int, titel: String, stufe: Akkustufe?, text: String?): Bitmap {
		val getrennt = bereich in w.getrennt
		val aus = bereich in w.aus
		val farbe = when {
			getrennt || stufe == Akkustufe.LEER -> Farbe(Farbstil.ROT, Color.WHITE)
			stufe == Akkustufe.TIEF -> Farbe(Farbstil.ORANGE, Color.BLACK)
			else -> null
		}
		val bild = if (getrennt || aus) R.drawable.ic_access_point_off else stufe?.symbol ?: R.drawable.ic_akku_0
		val unten = when {
			getrennt -> SeitenAnsicht.GETRENNT
			aus -> "Nicht verbunden"
			else -> text ?: Format.LEER
		}
		return k.zeichnen(symbol, titel, "", unten, farbe) {
			val schrift = farbe?.schrift ?: if (aus) SeitenFarben.grau(k.nacht) else Farbstil.schrift(k.nacht)
			symbol(it, bild, k.b / 2, 84f, 72f, schrift)
		}
	}

	// Radarakku und Licht, Antippen schaltet das Licht weiter
	private fun radar(k: Kachel, w: SeitenWerte, licht: Lichtstufe?): Bitmap {
		val an = w.lichtAn == true && licht != null
		val lichttext = when (licht) {
			null -> "Kein Licht"
			Lichtstufe.AUTO -> if (an) "Licht Auto · an" else "Licht Auto"
			Lichtstufe.AN -> "Licht an"
			Lichtstufe.AUS -> "Licht aus"
		}
		val getrennt = Bereich.RADAR_LICHT in w.getrennt
		val aus = Bereich.RADAR_LICHT in w.aus
		val farbe = when {
			getrennt || w.radarAkku == Akkustufe.LEER -> Farbe(Farbstil.ROT, Color.WHITE)
			w.radarAkku == Akkustufe.TIEF -> Farbe(Farbstil.ORANGE, Color.BLACK)
			an -> Farbe(Farbstil.ORANGE, Color.BLACK)
			else -> null
		}
		val bild = if (getrennt || aus) R.drawable.ic_access_point_off else w.radarAkku?.symbol ?: R.drawable.ic_akku_0
		return k.zeichnen(R.drawable.ic_radar_2, "Radar", "", lichttext, farbe) {
			val schrift = farbe?.schrift ?: if (aus) SeitenFarben.grau(k.nacht) else Farbstil.schrift(k.nacht)
			symbol(it, bild, k.b / 2 - 28f, 84f, 66f, schrift)
			symbol(it, if (an || licht == Lichtstufe.AUTO) R.drawable.ic_bulb else R.drawable.ic_bulb_off, k.b / 2 + 40f, 84f, 44f, schrift)
		}
	}

	// Am Berg was bis oben fehlt, sonst die Höhenmeter bis zum Ziel
	private fun gipfel(k: Kachel, w: SeitenWerte, anstieg: Anstiegslage?): Bitmap {
		if (anstieg == null) {
			return k.zeichnen(R.drawable.ic_mountain, "Hm bis Ziel", Format.ganz(w.restAnstieg), "Kein Anstieg")
		}
		val zeit = AnstiegAnsicht.zeit(anstieg.sekunden)
		val einheit = if ((anstieg.sekunden ?: 0) >= 3600) "Std." else "Min."
		return k.zeichnen(R.drawable.ic_mountain, "Bis zum Gipfel km", Format.kilometer(anstieg.rest.toDouble()), "${anstieg.hoehenmeter} Hm · $zeit $einheit", Farbe(Farbstil.blau(k.nacht), Color.WHITE))
	}

	// Höhenprofil der Route oder der Fahrt, am Berg das Profil des Anstiegs
	private fun profil(maler: Maler, b: Float, stand: EinzelStand, nacht: Boolean): Bitmap = with(maler) {
		bild(b, HOEHE, Farbstil.grund(nacht)) {
			val anstieg = stand.anstieg
			if (anstieg != null) {
				AnstiegAnsicht.form(this, anstieg, SeitenFarben.normal(nacht), b, 24f, HOEHE, HOEHE / 136f)
				return@bild
			}
			val hoehen = stand.hoehenbild?.hoehen.orEmpty()
			symbol(this, R.drawable.ic_chart_area_line, 22f, 22f, 26f, Farbstil.neben(nacht))
			stand.werte.hoehe?.let { wort(this, "${Format.ganz(it)} m", b - 10f, 31f, 24f, Farbstil.neben(nacht), lage = Paint.Align.RIGHT) }
			if (hoehen.size < 2) {
				kasten(this, 0f, HOEHE - 20f, b, 20f, Farbstil.leer(nacht))
				return@bild
			}
			val tief = hoehen.min()
			val spanne = max(hoehen.max() - tief, 30)
			fun y(hoehe: Float) = HOEHE - 8f - (hoehe - tief) / spanne * 100f
			val form = Path().apply {
				moveTo(0f, HOEHE)
				hoehen.forEachIndexed { index, hoehe -> lineTo(b * index / hoehen.lastIndex, y(hoehe.toFloat())) }
				lineTo(b, HOEHE)
				close()
			}
			val anteil = stand.hoehenbild!!.stelle.coerceIn(0f, 1f)
			paint.style = Paint.Style.FILL
			paint.color = Farbstil.leer(nacht)
			drawPath(form, paint)
			save()
			clipRect(0f, 0f, b * anteil, HOEHE)
			paint.color = Farbstil.gut(nacht)
			paint.alpha = 0xA0
			drawPath(form, paint)
			restore()
			val stelle = anteil * hoehen.lastIndex
			val links = stelle.toInt().coerceAtMost(hoehen.lastIndex - 1)
			val hier = hoehen[links] + (hoehen[links + 1] - hoehen[links]) * (stelle - links)
			val x = (b * anteil).coerceIn(10f, b - 10f)
			paint.color = Farbstil.grund(nacht)
			drawCircle(x, y(hier), 12f, paint)
			paint.color = Farbstil.schrift(nacht)
			drawCircle(x, y(hier), 8f, paint)
		}
	}
}
