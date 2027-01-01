/*
 * Datei: FarbAnsicht.kt
 * Version: 1.21.0
 * Geändert: 01.01.2027 17:38
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Farbige Hauptseite: Watt und Puls färben sich ab der Schwelle, bei Verkehr von hinten wird die untere Leiste zur Straße. Gelb ist langsam, rot ist schnell.
// Einfarbige Teile sind Masken, damit die Übertragung zum Karoo klein bleibt.
object FarbAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 726f
	private const val START = 150f
	private const val BOGEN = 240f
	// Ab so viel km/h Unterschied zum letzten Verlaufspunkt erscheint der Trendpfeil
	private const val TREND_AB = 1.5
	// Radius des feinen Innenkreises in Watt und Puls
	private const val INNEN = 66f
	private const val SPUR_MS = 30_000L

	// Die vierte Zone heißt bei Puls und Leistung Schwelle
	const val SCHWELLENZONE = 3
	private val REGEN_FARBE = Color.rgb(0x25, 0x63, 0xEB)
	private val DUNKEL = Color.rgb(0x5A, 0x37, 0xC4)
	private val REGEN = listOf(Color.rgb(0xA9, 0xD1, 0xFF), Color.rgb(0x3D, 0x8B, 0xFF), Color.rgb(0x0F, 0x2F, 0x9E))

	// Deckkraft in den Masken
	private val VOLL = Color.BLACK
	// Symbole und Einheiten in voller Schriftfarbe
	private val NEBEN = Color.BLACK
	private val LINIE = Color.argb(0x50, 0, 0, 0)

	fun bauen(context: Context, breite: Int, hoehe: Int, w: SeitenWerte, instrumente: Instrumente, nacht: Boolean, abbiegen: Abbiegehinweis?, anstieg: Anstiegslage?, pauseKlick: PendingIntent?, anstiegKlick: PendingIntent?, schnellKlick: PendingIntent?, lichtKlicks: Map<Lichtaktion, PendingIntent>?, nebenKlicks: Map<Messfeld, PendingIntent>?): RemoteViews {
		val faktor = min(breite / BASIS_BREITE, hoehe / BASIS_HOEHE)
		val maler = Maler(context, nacht, faktor)
		return RemoteViews(context.packageName, R.layout.field_farbe).apply {
			setInt(R.id.f_seite, "setBackgroundColor", Farbstil.grund(nacht))
			// Unter dem Abbiegehinweis ist der Kopf nicht zu sehen und wird nicht gezeichnet
			if (abbiegen == null) kopf(maler, w, instrumente, faktor)

			// Der Abbiegehinweis liegt groß über Tempo und Wind. Als volles Farbbild wird er zum Sparen etwas kleiner gezeichnet.
			val spalte = (breite * 0.78f).roundToInt()
			val zeile = (hoehe * 172f / BASIS_HOEHE * 0.78f).roundToInt()
			setViewVisibility(R.id.f_abbiegen, if (abbiegen == null) View.GONE else View.VISIBLE)
			setViewVisibility(R.id.f_kopf, if (abbiegen == null) View.VISIBLE else View.GONE)
			if (abbiegen != null) setImageViewBitmap(R.id.f_abbiegen, AbbiegeAnsicht.bild(context, spalte, zeile, abbiegen))
			// Eine angetippte Kachel öffnet ihr Infofeld anstelle der Messwerte
			val profil = instrumente.profil
			val offen = profil?.info?.let { schluessel -> profil.marken.firstOrNull { it.schluessel == schluessel } }
			setViewVisibility(R.id.f_info, if (offen == null) View.GONE else View.VISIBLE)
			setViewVisibility(R.id.f_instrumente, if (offen == null) View.VISIBLE else View.GONE)
			setViewVisibility(R.id.f_strecke, if (offen == null) View.VISIBLE else View.GONE)
			if (offen != null) {
				setViewVisibility(R.id.f_berg, View.GONE)
				setViewVisibility(R.id.f_gelaende, View.GONE)
				removeAllViews(R.id.f_info)
				addView(R.id.f_info, HalteAnsicht.infofeld(context, infodaten(context, offen, nacht), faktor, nacht, MarkenReceiver.info(context, null)))
			} else {
				if (anstieg != null) {
					bisOben(maler, anstieg, w.reserve)
				} else {
					strecke(maler, w)
				}
				val geist = w.geist?.takeIf { anstieg == null }
				setViewVisibility(R.id.f_geist_reihe, if (geist == null) View.GONE else View.VISIBLE)
				if (geist != null) geist(maler, geist)

				val puls = w.puls.takeIf { it != null && it > 0 }
				instrument(maler, w, Bereich.LEISTUNG, R.id.f_watt, R.id.f_watt_bild, R.id.f_watt_text, R.drawable.ic_bolt_filled, "W", w.watt, w.np, w.wattZonen, 0.0, nebentext(instrumente, Messfeld.WATT, "NP", w.np, w.maxWatt))
				instrument(maler, w, Bereich.PULS, R.id.f_puls, R.id.f_puls_bild, R.id.f_puls_text, R.drawable.ic_heart_filled, "BPM", puls, w.schnittPuls, w.pulsZonen, (w.pulsZonen.firstOrNull() ?: 0) * 0.6, nebentext(instrumente, Messfeld.PULS, "Ø", w.schnittPuls, w.maxPuls))
				kadenz(maler, w, instrumente.neben[Messfeld.KADENZ] ?: Nebenwert.SCHNITT)
				setViewVisibility(R.id.f_berg, if (anstieg == null) View.GONE else View.VISIBLE)
				setViewVisibility(R.id.f_gelaende, if (anstieg == null) View.VISIBLE else View.GONE)
				if (anstieg != null) berg(maler, w, anstieg, faktor) else gelaende(maler, w, instrumente.hoehenbild, instrumente.profil, breite, hoehe, faktor, schnellKlick != null)
			}
			status(maler, w, instrumente, faktor)
			menue(context, instrumente, nacht, faktor, lichtKlicks)

			schnellKlick?.let {
				setOnClickPendingIntent(R.id.f_kopf, it)
				setOnClickPendingIntent(R.id.f_abbiegen, it)
			}
			pauseKlick?.let { setOnClickPendingIntent(R.id.f_pause, it) }
			anstiegKlick?.let {
				setOnClickPendingIntent(R.id.f_strecke, it)
			}
			nebenKlicks?.let {
				setOnClickPendingIntent(R.id.f_watt, it.getValue(Messfeld.WATT))
				setOnClickPendingIntent(R.id.f_kadenz, it.getValue(Messfeld.KADENZ))
				setOnClickPendingIntent(R.id.f_puls, it.getValue(Messfeld.PULS))
			}
		}
	}

	private fun RemoteViews.maske(id: Int, bild: Bitmap, farbe: Int) {
		setImageViewBitmap(id, bild)
		setInt(id, "setColorFilter", farbe)
	}

	private fun RemoteViews.symbol(id: Int, symbol: Int, farbe: Int) {
		setImageViewResource(id, symbol)
		setInt(id, "setColorFilter", farbe)
	}

	private fun RemoteViews.kopf(maler: Maler, w: SeitenWerte, instrumente: Instrumente, faktor: Float) {
		setInt(R.id.f_kopf, "setBackgroundColor", Farbstil.wind(w.gegenwind?.roundToInt(), maler.nacht))
		val regen = instrumente.regen
		maske(R.id.f_kopf_bild, with(maler) {
			maske(480f, 172f) {
				// Oben ist Luft, die ganze Zeichnung rückt dafür nach oben
				translate(0f, -12f)
				val boden = if (regen == null) 150f else 121f
				verlauf(instrumente.verlauf, boden, paint, w.schnitt?.times(3.6))
				val tempo = Format.dezimal(w.geschwindigkeit?.times(3.6))
				val groesse = if (regen == null) 138f else 126f
				val grundlinie = if (regen == null) 120f else 107f
				val breite = zahl(this, tempo, 12f, grundlinie, groesse, VOLL, 318f, Paint.Align.LEFT, 0.5f)
				// Die Einheit steht über der Nachkommastelle, rechts daneben der Trendpfeil
				var einheitEnde = 12f + breite
				val einheitY = grundlinie - groesse * 0.5f
				if (w.geschwindigkeit != null) {
					val ganz = zahlBreite(tempo.substringBefore('.'), groesse, 0.5f)
					val einheitX = 16f + ganz * breite / zahlBreite(tempo, groesse, 0.5f)
					wort(this, "km/h", einheitX, einheitY, groesse * 0.205f, VOLL, lage = Paint.Align.LEFT)
					einheitEnde = einheitX + breite("km/h", groesse * 0.205f)
				}
				val trend = w.geschwindigkeit?.let { jetzt -> instrumente.verlauf.lastOrNull()?.let { jetzt * 3.6 - it.kmh } }
				if (trend != null && abs(trend) >= TREND_AB) {
					val x = einheitEnde + 18f
					val oben = einheitY - groesse * 0.16f
					paint.style = Paint.Style.FILL
					paint.color = VOLL
					drawPath(
						Path().apply {
							if (trend > 0) {
								moveTo(x - 14f, oben + 22f)
								lineTo(x, oben)
								lineTo(x + 14f, oben + 22f)
							} else {
								moveTo(x - 14f, oben)
								lineTo(x, oben + 22f)
								lineTo(x + 14f, oben)
							}
							close()
						},
						paint,
					)
				}

				// Windring, oben bedeutet Rückenwind
				val mitte = if (regen == null) 72f else 62f
				val radius = if (regen == null) 55f else 50f
				paint.style = Paint.Style.STROKE
				paint.color = Color.argb(0x8C, 0, 0, 0)
				paint.strokeWidth = 3f
				drawCircle(406f, mitte, radius, paint)
				// Gradskala alle 45 Grad
				paint.color = Color.argb(0x99, 0, 0, 0)
				paint.strokeWidth = 2.5f
				for (schritt in 0 until 8) {
					val winkel = Math.toRadians(schritt * 45.0)
					val x = cos(winkel).toFloat()
					val y = sin(winkel).toFloat()
					drawLine(406f + (radius - 9f) * x, mitte + (radius - 9f) * y, 406f + radius * x, mitte + radius * y, paint)
				}
				// Der Bogen zeigt den Seitenwind auf der Seite, von der er kommt
				w.windrichtung?.let {
					val seite = sin(Math.toRadians(it)).toFloat()
					if (abs(seite) >= 0.2f) {
						val bogen = abs(seite) * 100f
						paint.color = VOLL
						paint.strokeWidth = 7f
						paint.strokeCap = Paint.Cap.ROUND
						drawArc(RectF(406f - radius, mitte - radius, 406f + radius, mitte + radius), (if (seite > 0) 180f else 0f) - bogen / 2, bogen, false, paint)
						paint.strokeCap = Paint.Cap.BUTT
					}
				}
				w.windrichtung?.let { Windkopf.pfeil(this, Farbe(0, VOLL), 406f, mitte, radius * 1.7f, it.toFloat()) }

				// Von rechts: Temperatur, Wind, dann der Gegenwind links mit dem Rest
				var rechts = 466f
				w.temperatur?.let { rechts = wetter(this, R.drawable.ic_temperature, "${Format.ganz(it)}°", rechts) }
				w.wind?.let { rechts = wetter(this, R.drawable.ic_wind, "${it.roundToInt()}" + (w.boeen?.let { boeen -> "/${boeen.roundToInt()}" } ?: ""), rechts) }
				wort(this, Windkopf.windText(w), 16f, 176f, 31f, VOLL, maxBreite = rechts - 22f, lage = Paint.Align.LEFT)
			}
		}, Color.WHITE)
		// Weicher Schatten unter dem Tempo, in geringer Auflösung wirkt er von selbst unscharf
		maske(R.id.f_kopf_schatten, with(Maler(maler.context, maler.nacht, faktor * 0.3f)) {
			maske(480f, 172f) {
				translate(0f, -12f)
				val groesse = if (regen == null) 138f else 126f
				val grundlinie = if (regen == null) 120f else 107f
				zahl(this, Format.dezimal(w.geschwindigkeit?.times(3.6)), 15f, grundlinie + 4f, groesse, Color.argb(0x70, 0, 0, 0), 318f, Paint.Align.LEFT, 0.5f)
			}
		}, Color.BLACK)
		setViewVisibility(R.id.f_regen, if (regen == null) View.GONE else View.VISIBLE)
		if (regen != null) {
			// Die Kästchen brauchen nicht die volle Auflösung, das spart Übertragung
			setImageViewBitmap(R.id.f_regen, with(Maler(maler.context, maler.nacht, faktor * 0.8f)) {
				bild(448f, 22f, Color.TRANSPARENT, Bitmap.Config.ARGB_8888) {
					symbol(this, R.drawable.ic_cloud_rain, 11f, 11f, 21f, Color.WHITE)
					val breite = 418f / regen.size
					regen.forEachIndexed { index, stufe -> kasten(this, 30f + index * breite, 3f, breite - 3f, 16f, if (stufe == 0) Color.argb(0x40, 0xFF, 0xFF, 0xFF) else REGEN[stufe - 1], 3f) }
				}
			})
		}
	}

	// Symbol und Wert rechtsbündig, zurück kommt der linke Rand
	private fun Maler.wetter(canvas: Canvas, symbol: Int, text: String, rechts: Float): Float {
		val breite = zahl(canvas, text, rechts, 176f, 30f, VOLL, 104f, Paint.Align.RIGHT, 1f)
		symbol(canvas, symbol, rechts - breite - 16f, 165f, 28f, VOLL)
		return rechts - breite - 38f
	}

	// Tempo der letzten zehn Minuten, rechts ist jetzt
	private fun Canvas.verlauf(punkte: List<Verlaufspunkt>, boden: Float, paint: Paint, schnitt: Double?) {
		if (punkte.size < 2) return
		val schritt = 480f / (Tempoverlauf.PUNKTE - 1)
		val links = 480f - (punkte.size - 1) * schritt
		val langsam = punkte.minOf { it.kmh }
		val spanne = maxOf(punkte.maxOf { it.kmh } - langsam, 8)
		paint.style = Paint.Style.FILL
		paint.color = Color.argb(0x2C, 0, 0, 0)
		drawPath(
			Path().apply {
				moveTo(links, boden)
				punkte.forEachIndexed { index, punkt -> lineTo(links + index * schritt, boden - 25f - 50f * (punkt.kmh - langsam) / spanne) }
				lineTo(480f, boden)
				close()
			},
			paint,
		)
		// Feine Linie auf Höhe des Schnitts
		if (schnitt == null) return
		val y = (boden - 25f - 50f * ((schnitt - langsam) / spanne).toFloat()).coerceIn(boden - 80f, boden - 20f)
		paint.style = Paint.Style.STROKE
		paint.color = Color.argb(0xA0, 0, 0, 0)
		paint.strokeWidth = 2f
		drawLine(0f, y, 480f, y, paint)
	}

	private fun RemoteViews.strecke(maler: Maler, w: SeitenWerte) {
		val nacht = maler.nacht
		val rest = w.restStrecke
		// Mitte ist der Schnitt, der Ausschlag das aktuelle Tempo bis 10 km/h Unterschied
		val unterschied = w.geschwindigkeit?.let { tempo -> w.schnitt?.let { (tempo - it) * 3.6 } }?.toFloat()
		with(maler) {
			setInt(R.id.f_strecke_text, "setBackgroundColor", Farbstil.grund(nacht))
			maske(R.id.f_strecke_text, maske(480f, 90f) {
				kasten(this, 0f, 0f, 480f, 2f, LINIE)
				kasten(this, 239f, 2f, 2f, 88f, LINIE)
				translate(0f, -4f)
				// Mit drei Stellen vor dem Punkt fällt die Nachkommastelle weg
				fun kurz(text: String): String = if (text.substringBefore('.').length >= 3) text.substringBefore('.') else text
				wertepaar(this, 0f, R.drawable.ic_route, "km", Format.kilometer(w.strecke), R.drawable.ic_flag, rest?.let { kurz(Format.kilometer(it)) })
				val abweichung = unterschied?.let {
					val text = Format.dezimal(abs(it).toDouble())
					(if (text == "0.0") "" else if (it > 0) "+" else "−") + if (text.length > 3) text.substringBefore('.') else text
				}
				wertepaar(this, 240f, R.drawable.ic_gauge, "km/h", Format.dezimal(w.schnitt?.times(3.6)), R.drawable.ic_arrows_diff, abweichung)
			}, Farbstil.schrift(nacht))
			setImageViewBitmap(R.id.f_strecke_balken, bild(480f, 14f, Farbstil.grund(nacht)) {
				val leer = Farbstil.leer(nacht)
				kasten(this, 0f, 4f, 238f, 10f, leer)
				kasten(this, 242f, 4f, 238f, 10f, leer)
				if (rest != null) {
					val gesamt = (w.strecke ?: 0.0) + rest
					if (gesamt > 0) kasten(this, 0f, 4f, 238f * ((w.strecke ?: 0.0) / gesamt).toFloat(), 10f, Farbstil.blau(nacht))
				}
				if (unterschied != null) {
					val weite = (abs(unterschied) / 10f).coerceAtMost(1f) * 119f
					kasten(this, if (unterschied > 0) 361f else 361f - weite, 4f, weite, 10f, if (unterschied > 0) Farbstil.gut(nacht) else Farbstil.ORANGE)
				}
				kasten(this, 359f, 0f, 4f, 14f, Farbstil.schrift(nacht))
			})
		}
	}

	// Große Zahl links, der dazugehörige kleinere Wert rechts daneben
	private fun Maler.wertepaar(canvas: Canvas, x: Float, symbol: Int, einheit: String, wert: String, nebensymbol: Int, nebenwert: String?) {
		symbol(canvas, symbol, x + 20f, 18f, 24f, NEBEN)
		wort(canvas, einheit, x + 124f, 24f, 22f, NEBEN)
		var frei = 224f
		if (nebenwert != null) {
			symbol(canvas, nebensymbol, x + 218f, 18f, 24f, NEBEN)
			frei -= zahl(canvas, nebenwert, x + 234f, 94f, 48f, VOLL, 96f, Paint.Align.RIGHT, 0.6f) + 10f
		}
		zahl(canvas, wert, x + 6f, 94f, 90f, VOLL, frei, Paint.Align.LEFT, 0.6f)
	}

	// Leer, wenn der kleine Wert ausgeschaltet ist
	private fun nebentext(instrumente: Instrumente, feld: Messfeld, name: String, schnitt: Double?, maximum: Double?): String = when (instrumente.neben[feld]) {
		Nebenwert.AUS -> ""
		Nebenwert.MAXIMUM -> "Max ${Format.ganz(maximum)}"
		else -> "$name ${Format.ganz(schnitt)}"
	}

	// Im Anstieg steht hier, was bis zum Gipfel noch fehlt. Antippen holt Strecke und Schnitt zurück.
	private fun RemoteViews.bisOben(maler: Maler, anstieg: Anstiegslage, reserve: Double?) = with(maler) {
		val stunden = (anstieg.sekunden ?: 0) >= 3600
		val felder = listOf(
			Triple(R.drawable.ic_mountain, "km hoch", Format.kilometer(anstieg.rest.toDouble())),
			Triple(R.drawable.ic_trending_up, "Hm", anstieg.hoehenmeter.toString()),
			Triple(R.drawable.ic_clock, if (stunden) "Std." else "Min.", AnstiegAnsicht.zeit(anstieg.sekunden)),
		)
		// Am Berg blau hinterlegt, damit man die Bergwerte sofort erkennt
		setInt(R.id.f_strecke_text, "setBackgroundColor", Farbstil.blau(nacht))
		maske(R.id.f_strecke_text, maske(480f, 90f) {
			translate(0f, -4f)
			felder.forEachIndexed { index, (symbol, einheit, wert) ->
				val x = index * 160f
				if (index > 0) kasten(this, x - 1f, 2f, 2f, 94f, LINIE)
				symbol(this, symbol, x + 23f, 21f, 27f, NEBEN)
				wort(this, einheit, x + 95f, 29f, 24f, NEBEN, maxBreite = 112f)
				zahl(this, wert, x + 80f, 92f, 78f, VOLL, 152f, klein = 0.6f)
			}
		}, Color.WHITE)
		// Der Balken darunter zeigt die Kraftreserve
		setImageViewBitmap(
			R.id.f_strecke_balken,
			if (reserve == null) {
				bild(48f, 2f, Farbstil.grund(nacht)) {}
			} else {
				bild(480f, 14f, Farbstil.leer(nacht)) {
					val farbe = if (reserve < 0.25) Farbstil.ROT else if (reserve < 0.5) Farbstil.ORANGE else Farbstil.gut(nacht)
					kasten(this, 0f, 0f, 480f * reserve.toFloat(), 14f, farbe)
				}
			},
		)
	}

	// Rechte Hälfte der Streckenzeile: Abstand zum Geist
	private fun RemoteViews.geist(maler: Maler, geist: Geiststand) = with(maler) {
		setInt(R.id.f_geist, "setBackgroundColor", GeistAnsicht.farbe(geist.lage, nacht))
		maske(R.id.f_geist, maske(240f, 90f) {
			translate(0f, -4f)
			symbol(this, R.drawable.ic_ghost_2, 21f, 20f, 26f, VOLL)
			wort(this, geist.kurz, 40f, 29f, 23f, VOLL, maxBreite = 120f, lage = Paint.Align.LEFT)
			wort(this, if (geist.lage > 0) "vor" else if (geist.lage < 0) "zurück" else "gleich", 230f, 29f, 21f, VOLL, maxBreite = 70f, lage = Paint.Align.RIGHT)
			zahl(this, geist.zeit, 120f, 90f, 62f, VOLL, 224f, klein = 1f)
		}, Color.WHITE)
	}

	// Große Steigung in ihrer Farbe, daneben der ganze Anstieg
	private fun RemoteViews.berg(maler: Maler, w: SeitenWerte, anstieg: Anstiegslage, faktor: Float) {
		val nacht = maler.nacht
		val reserve = w.reserve?.takeIf { it < 0.25 }
		val farbe = if (reserve != null) Farbe(Farbstil.ROT, Color.WHITE) else SeitenFarben.steigung(w.steigung) ?: Farbe(Farbstil.band(nacht), Farbstil.schrift(nacht))
		setInt(R.id.f_berg_text, "setBackgroundColor", farbe.hintergrund)
		maske(R.id.f_berg_text, with(maler) {
			maske(184f, 180f) {
				translate(0f, 22f)
				if (reserve != null) {
					// Ist die Reserve fast leer, ist sie wichtiger als die Steigung
					symbol(this, R.drawable.ic_battery_charging, 23f, 27f, 30f, VOLL)
					wort(this, "Reserve", 44f, 36f, 23f, VOLL, lage = Paint.Align.LEFT)
					val zahl = (reserve * 100).roundToInt().toString()
					zahl(this, zahl, 82f, 118f, 82f, VOLL, 120f)
					wort(this, "%", 172f, 118f, 30f, VOLL, lage = Paint.Align.RIGHT)
				} else {
					symbol(this, R.drawable.ic_percentage, 25f, 27f, 32f, VOLL)
					zahl(this, Format.dezimal(w.steigung?.takeIf { it.isFinite() }), 92f, 116f, 92f, VOLL, 166f, klein = 0.6f)
				}
			}
		}, farbe.schrift)
		setImageViewBitmap(R.id.f_berg_bild, Maler(maler.context, nacht, faktor * 0.85f).run {
			bild(296f, 180f, Farbstil.grund(nacht)) {
				AnstiegAnsicht.form(this, anstieg, SeitenFarben.normal(nacht), 296f, 24f, 180f, 1f)
				kasten(this, 0f, 0f, 296f, 2f, Farbstil.linie(nacht))
			}
		})
	}

	// Zeigerstellungen der letzten 30 Sekunden je Instrument
	private val spuren = mutableMapOf<Bereich, ArrayDeque<Pair<Long, Float>>>()

	@Synchronized
	private fun zeigerSpur(bereich: Bereich, stelle: Float?): List<Pair<Long, Float>> {
		val liste = spuren.getOrPut(bereich) { ArrayDeque() }
		val jetzt = System.currentTimeMillis()
		while (liste.isNotEmpty() && jetzt - liste.first().first > SPUR_MS) liste.removeFirst()
		val frueher = liste.toList()
		if (stelle != null) liste.addLast(jetzt to stelle)
		return frueher
	}

	private fun RemoteViews.instrument(maler: Maler, w: SeitenWerte, bereich: Bereich, flaeche: Int, bild: Int, text: Int, symbol: Int, einheit: String, wert: Double?, schnitt: Double?, zonen: List<Int>, unten: Double, zusatz: String) {
		val nacht = maler.nacht
		val getrennt = bereich in w.getrennt
		val weg = getrennt || bereich in w.aus
		val lage = if (weg) null else Zonen.lage(wert, zonen, unten)
		val anzahl = zonen.size.takeIf { it > 0 } ?: 5
		fun farbe(zone: Int): Int = Farbstil.gedaempft(Farbstil.zone(zone, anzahl), nacht)
		val stueck = BOGEN / anzahl
		// Wo der Zeiger in den letzten 30 Sekunden stand
		val spur = zeigerSpur(bereich, lage?.let { it.zone + it.stelle })
		// Unterhalb der Schwelle bleibt das Feld ruhig, nur die aktuelle Zone hat Farbe
		val laut = lage != null && lage.zone >= SCHWELLENZONE
		val grund = if (weg) Farbstil.genau(Farbstil.band(nacht)) else if (laut) Farbstil.zart(farbe(lage!!.zone), nacht, 2f) else Farbstil.grund(nacht)
		setInt(flaeche, "setBackgroundColor", grund)
		val ftp = if (bereich == Bereich.LEISTUNG) Einstellungen.ftp(maler.context) else null
		val ueber = !weg && ftp != null && wert != null && wert > ftp
		setImageViewBitmap(bild, with(maler) {
			// Der Bogen rückt etwas nach oben, damit der kleine Wert darunter größer sein kann
			bild(196f, 138f, grund) {
				kasten(this, 0f, 0f, 196f, 2f, Farbstil.linie(nacht))
				symbol(this, symbol, 25f, 25f, 32f, if (laut) farbe(lage!!.zone) else Farbstil.schrift(nacht))
				translate(8f, 3f)
				val mitteY = 92f
				// Ohne Sensor bleibt der Ring grau stehen, in der Mitte das Symbol statt der Zahl
				if (weg) {
					paint.style = Paint.Style.STROKE
					paint.strokeWidth = 12f
					paint.color = Farbstil.leer(nacht)
					for (zone in 0 until anzahl) drawArc(RectF(90f - 76f, mitteY - 76f, 90f + 76f, mitteY + 76f), START + zone * stueck + 1.5f, stueck - 3f, false, paint)
					paint.color = Farbstil.linie(nacht)
					paint.strokeWidth = 2f
					drawArc(RectF(90f - INNEN, mitteY - INNEN, 90f + INNEN, mitteY + INNEN), START, BOGEN, false, paint)
					wort(this, einheit, 90f, 50f, 22f, SeitenFarben.grau(nacht))
					symbol(this, R.drawable.ic_access_point_off, 90f, 98f, 50f, if (getrennt) SeitenFarben.getrennt(nacht) else SeitenFarben.grau(nacht))
					return@bild
				}
				paint.style = Paint.Style.STROKE
				for (zone in 0 until anzahl) {
					val aktiv = zone == lage?.zone
					val radius = if (aktiv) 79f else 76f
					paint.color = if (aktiv || laut) farbe(zone) else Farbstil.leer(nacht)
					paint.alpha = if (aktiv || !laut) 0xFF else if (nacht) 0x80 else 0x70
					paint.strokeWidth = if (aktiv) 20f else 12f
					drawArc(RectF(90f - radius, mitteY - radius, 90f + radius, mitteY + radius), START + zone * stueck + 1.5f, stueck - 3f, false, paint)
				}
				// Schweif: frühere Zeigerstellungen verblassen mit dem Alter
				val jetzt = System.currentTimeMillis()
				paint.strokeWidth = 4f
				for ((zeit, stelle) in spur) {
					val alter = (jetzt - zeit) / SPUR_MS.toFloat()
					val winkel = Math.toRadians((START + stelle * stueck).toDouble())
					paint.color = Farbstil.schrift(nacht)
					paint.alpha = (0x90 * (1f - alter)).roundToInt().coerceIn(0, 0xFF)
					drawLine(90f + 66f * cos(winkel).toFloat(), mitteY + 66f * sin(winkel).toFloat(), 90f + 84f * cos(winkel).toFloat(), mitteY + 84f * sin(winkel).toFloat(), paint)
				}
				paint.alpha = 0xFF
				// Feiner Innenkreis, die Marke zeigt den Schnitt (NP bzw. Ø)
				paint.color = Farbstil.linie(nacht)
				paint.strokeWidth = 2f
				drawArc(RectF(90f - INNEN, mitteY - INNEN, 90f + INNEN, mitteY + INNEN), START, BOGEN, false, paint)
				Zonen.lage(schnitt, zonen, unten)?.let { mittel ->
					val winkel = Math.toRadians((START + (mittel.zone + mittel.stelle) * stueck).toDouble())
					paint.color = Farbstil.schrift(nacht)
					paint.strokeWidth = 5f
					drawLine(90f + (INNEN - 6f) * cos(winkel).toFloat(), mitteY + (INNEN - 6f) * sin(winkel).toFloat(), 90f + (INNEN + 5f) * cos(winkel).toFloat(), mitteY + (INNEN + 5f) * sin(winkel).toFloat(), paint)
				}
				if (lage != null) {
					val winkel = Math.toRadians((START + (lage.zone + lage.stelle) * stueck).toDouble())
					val x = cos(winkel).toFloat()
					val y = sin(winkel).toFloat()
					paint.color = Farbstil.schrift(nacht)
					paint.strokeWidth = 7f
					paint.strokeCap = Paint.Cap.ROUND
					drawLine(90f + 63f * x, mitteY + 63f * y, 90f + 85f * x, mitteY + 85f * y, paint)
					paint.strokeCap = Paint.Cap.BUTT
				}
				wort(this, einheit, 90f, 50f, 22f, Farbstil.schrift(nacht))
				// Die Zahl füllt das Innere des Bogens bis zum Innenkreis
				val allein = zusatz.isEmpty()
				zahl(this, Format.ganz(wert), 90f, if (allein) 124f else 118f, if (allein) 88f else 82f, Farbstil.schrift(nacht), 114f, klein = 1f)
				if (ueber) {
					translate(-8f, -3f)
					rahmen(this, 196f, 138f, false)
				}
			}
		})
		// Der kleine Wert unten. Nur über dem Ziel als Farbbild, damit der orange Rahmen hier weiterläuft, sonst als sparsame Maske.
		if (ueber) {
			setImageViewBitmap(text, maler.bild(196f, 38f, grund) {
				maler.zahl(this, zusatz, 98f, 33f, 42f, Farbstil.schrift(nacht), 180f, klein = 1f)
				maler.rahmen(this, 196f, 38f, true)
			})
		} else {
			maske(text, maler.maske(196f, 38f) { if (!weg) maler.zahl(this, zusatz, 98f, 33f, 42f, VOLL, 180f, klein = 1f) else if (getrennt) maler.wort(this, SeitenAnsicht.GETRENNT, 98f, 28f, 30f, VOLL, maxBreite = 180f) }, if (getrennt) SeitenFarben.getrennt(nacht) else Farbstil.schrift(nacht))
		}
	}

	// Orange Rahmen um die Wattkachel, wenn die Leistung über der FTP liegt. Oben oder unten offen, je nach Teil.
	private fun Maler.rahmen(canvas: Canvas, breite: Float, hoehe: Float, unten: Boolean) {
		val dicke = 6f
		kasten(canvas, 0f, 0f, dicke, hoehe, Farbstil.ORANGE)
		kasten(canvas, breite - dicke, 0f, dicke, hoehe, Farbstil.ORANGE)
		kasten(canvas, 0f, if (unten) hoehe - dicke else 0f, breite, dicke, Farbstil.ORANGE)
	}

	private fun RemoteViews.kadenz(maler: Maler, w: SeitenWerte, neben: Nebenwert) {
		// Die Kadenz kann auch von einem eigenen Sensor kommen
		val weg = w.kadenz == null && (Bereich.LEISTUNG in w.getrennt || Bereich.LEISTUNG in w.aus)
		setViewVisibility(R.id.f_kadenz_ziel, if (weg) View.INVISIBLE else View.VISIBLE)
		setInt(R.id.f_kadenz_ziel, "setColorFilter", Farbstil.gut(maler.nacht))
		maske(R.id.f_kadenz_bild, with(maler) {
			maske(88f, 176f) {
				kasten(this, 0f, 0f, 88f, 2f, LINIE)
				kasten(this, 0f, 2f, 2f, 174f, LINIE)
				kasten(this, 86f, 2f, 2f, 174f, LINIE)
				symbol(this, R.drawable.ic_rotate_clockwise, 44f, 24f, 26f, NEBEN)
				if (weg) {
					symbol(this, R.drawable.ic_access_point_off, 44f, 97f, 46f, Color.argb(0x80, 0, 0, 0))
					return@maske
				}
				val allein = neben == Nebenwert.AUS
				zahl(this, Format.ganz(w.kadenz), 44f, if (allein) 89f else 85f, if (allein) 70f else 62f, VOLL, 84f, klein = 1f)
				kasten(this, 38f, 97f, 12f, 48f, Color.argb(0x24, 0, 0, 0), 6f)
				// Der Balken reicht von 50 bis 120 Umdrehungen, grün ist 80 bis 95
				w.kadenz?.takeIf { it > 0 }?.let {
					val y = 145f - ((it.toFloat() - 50f) / 70f).coerceIn(0f, 1f) * 48f
					paint.style = Paint.Style.FILL
					paint.color = VOLL
					drawPath(
						Path().apply {
							moveTo(18f, y - 8f)
							lineTo(33f, y)
							lineTo(18f, y + 8f)
							close()
						},
						paint,
					)
				}
				when (neben) {
					Nebenwert.SCHNITT -> zahl(this, "Ø ${Format.ganz(w.schnittKadenz)}", 44f, 168f, 34f, VOLL, 84f, klein = 1f)
					Nebenwert.MAXIMUM -> {
						// Für das Wort Max ist das Feld zu schmal
						symbol(this, R.drawable.ic_arrow_up, 15f, 157f, 26f, VOLL)
						zahl(this, Format.ganz(w.maxKadenz), 28f, 168f, 34f, VOLL, 56f, Paint.Align.LEFT, 1f)
					}
					Nebenwert.AUS -> Unit
				}
			}
		}, Farbstil.schrift(maler.nacht))
	}

	private fun RemoteViews.gelaende(maler: Maler, w: SeitenWerte, hoehenbild: Hoehenbild?, profil: Profilstand?, breite: Int, hoehe: Int, faktor: Float, klicks: Boolean) {
		val nacht = maler.nacht
		// Hintergrund mit dem Steigungsbalken in geringer Auflösung, die Flächen brauchen keine Schärfe
		val steigung = w.steigung?.takeIf { it.isFinite() && it >= 2 }
		setImageViewBitmap(R.id.f_gelaende_grund, Maler(maler.context, nacht, faktor * 0.25f).run {
			// Ohne Balken genügt ein winziges Bild in der Grundfarbe
			if (SeitenFarben.steigung(steigung) == null) return@run bild(48f, 10f, Farbstil.grund(nacht)) {}
			bild(480f, 92f, Farbstil.grund(nacht)) {
				// Die Steigung füllt ihre Kachel von unten als schräge Fläche, voll bei 15 Prozent
				SeitenFarben.steigung(steigung)?.let { farbe ->
					val hoch = 90f * (steigung!! / 15.0).coerceIn(0.15, 1.0).toFloat()
					paint.style = Paint.Style.FILL
					paint.color = if (nacht) Farbstil.dunkler(Farbstil.gedaempft(farbe.hintergrund, true), 0.7f) else farbe.hintergrund
					drawPath(
						Path().apply {
							moveTo(120f, 92f)
							lineTo(120f, 92f - hoch * 0.65f)
							lineTo(240f, 92f - hoch)
							lineTo(240f, 92f)
							close()
						},
						paint,
					)
				}
			}
		})
		maske(R.id.f_gelaende_text, with(maler) {
			maske(480f, 92f) {
				val felder = listOf(
					R.drawable.ic_mountain to Format.ganz(w.hoehe),
					R.drawable.ic_percentage to Format.dezimal(w.steigung?.takeIf { it.isFinite() }),
					R.drawable.ic_stairs_up to Format.dezimal(w.climbIndex),
					R.drawable.ic_trending_up to Format.ganz(w.anstieg),
				)
				kasten(this, 0f, 0f, 480f, 2f, LINIE)
				translate(0f, -5f)
				felder.forEachIndexed { index, (symbol, text) ->
					if (index > 0) kasten(this, index * 120f - 1f, 2f, 2f, 98f, LINIE)
					symbol(this, symbol, index * 120f + 20f, 20f, 25f, NEBEN)
					zahl(this, text, index * 120f + 60f, 96f, 78f, VOLL, 114f, klein = 0.6f)
				}
			}
		}, Farbstil.schrift(nacht))
		setImageViewBitmap(R.id.f_gelaende_bild, profilBild(maler, hoehenbild, profil, faktor))
		marken(maler, profil, breite, hoehe, faktor, klicks)
	}

	// Profil unter den Kacheln. Mit Route 10 km um die eigene Stelle, ohne Route links die gefahrenen Höhen und voraus der mögliche Anstieg.
	private fun profilBild(maler: Maler, hoehenbild: Hoehenbild?, profil: Profilstand?, faktor: Float): Bitmap {
		val nacht = maler.nacht
		// Flächen brauchen keine volle Schärfe, das spart Übertragung
		return Maler(maler.context, nacht, faktor * 0.7f).run {
			bild(480f, 88f, Farbstil.grund(nacht)) {
				val hoehen = hoehenbild?.hoehen.orEmpty()
				if (hoehen.size < 2) {
					kasten(this, 0f, 76f, 480f, 12f, Farbstil.leer(nacht))
				} else if (profil?.route != false && hoehenbild!!.stelle < 1f) {
					mitRoute(this, hoehen, hoehenbild, profil?.marken.orEmpty())
				} else {
					ohneRoute(this, hoehen, profil?.marken.orEmpty())
				}
				kasten(this, 0f, 86f, 480f, 2f, Farbstil.linie(nacht))
			}
		}
	}

	private fun Maler.mitRoute(canvas: Canvas, hoehen: List<Int>, hoehenbild: Hoehenbild, marken: List<Profilmarke>) = with(canvas) {
		val tief = hoehen.min()
		// Flaches Land soll nicht wie Gebirge aussehen
		val spanne = maxOf(hoehen.max() - tief, 40)
		fun y(hoehe: Float) = 84f - (hoehe - tief) / spanne * 44f
		fun x(index: Int) = 480f * index / hoehen.lastIndex
		fun hoeheBei(stelle: Float): Float {
			val s = stelle.coerceIn(0f, 1f) * hoehen.lastIndex
			val links = s.toInt().coerceAtMost(hoehen.lastIndex - 1)
			return hoehen[links] + (hoehen[links + 1] - hoehen[links]) * (s - links)
		}
		val anteil = hoehenbild.stelle.coerceIn(0f, 1f)
		val abstand = hoehenbild.abstand ?: 0.0
		val form = Path().apply {
			moveTo(0f, 88f)
			hoehen.forEachIndexed { index, hoehe -> lineTo(x(index), y(hoehe.toFloat())) }
			lineTo(480f, 88f)
			close()
		}
		// Jeder Abschnitt in der Farbe seiner Steigung, voraus blasser
		paint.style = Paint.Style.FILL
		for (index in 0 until hoehen.lastIndex) {
			val prozent = if (abstand > 0) (hoehen[index + 1] - hoehen[index]) / abstand * 100 else 0.0
			val ton = Farbstil.gedaempft(SeitenFarben.steigung(prozent)?.hintergrund?.takeIf { prozent >= 2 } ?: Farbstil.gut(nacht), nacht)
			paint.color = if (x(index) >= 480f * anteil) Farbstil.zart(ton, nacht, 3f) else ton
			drawPath(
				Path().apply {
					moveTo(x(index), 88f)
					lineTo(x(index), y(hoehen[index].toFloat()))
					lineTo(x(index + 1), y(hoehen[index + 1].toFloat()))
					lineTo(x(index + 1), 88f)
					close()
				},
				paint,
			)
		}
		// Regen als feine Schraffur im Gelände ab dort, wo er einen erreicht
		marken.filterIsInstance<Profilmarke.Regen>().firstOrNull()?.takeIf { it.stelle < 1f }?.let { regen ->
			save()
			clipPath(form)
			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 2f
			paint.color = Color.argb(0xB0, 0x3D, 0x8B, 0xFF)
			var x = 480f * regen.stelle
			while (x < 480f) {
				drawLine(x, 88f, x + 24f, 30f, paint)
				x += 10f
			}
			restore()
		}
		marken.filterIsInstance<Profilmarke.Dunkel>().firstOrNull()?.takeIf { it.stelle < 1f }?.let { gestrichelt(this, 480f * it.stelle, 32f, 88f, DUNKEL) }
		marken.filterIsInstance<Profilmarke.Stopp>().forEach { gestrichelt(this, 480f * it.stelle, 32f, y(hoeheBei(it.stelle)), Farbstil.neben(nacht)) }
		// Klammer über jedem Anstieg
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = 2f
		paint.color = Farbstil.schrift(nacht)
		marken.filterIsInstance<Profilmarke.Berg>().forEach { berg ->
			val x0 = (480f * berg.stelle).coerceIn(1f, 479f)
			val x1 = (480f * berg.bis).coerceIn(1f, 479f)
			drawLine(x0, 33f, x1, 33f, paint)
			if (berg.stelle >= 0f) drawLine(x0, 33f, x0, y(hoeheBei(berg.stelle)), paint)
			if (berg.bis <= 1f) drawLine(x1, 33f, x1, y(hoeheBei(berg.bis)), paint)
		}
		punkt(this, (480f * anteil).coerceIn(10f, 470f), y(hoeheBei(anteil)))
	}

	private fun Maler.ohneRoute(canvas: Canvas, hoehen: List<Int>, marken: List<Profilmarke>) = with(canvas) {
		val jetzt = 480f * Profilmarken.JETZT
		val hier = hoehen.last()
		val moeglich = marken.filterIsInstance<Profilmarke.Moeglich>().firstOrNull()
		// Der mögliche Anstieg beginnt auf der eigenen Höhe
		val voraus = moeglich?.anstieg?.verlauf?.takeIf { it.size >= 2 }?.let { verlauf -> verlauf.map { hier + it - verlauf.first() } }.orEmpty()
		val alle = hoehen + voraus
		val tief = alle.min()
		val spanne = maxOf(alle.max() - tief, 40)
		fun y(hoehe: Int) = 84f - (hoehe - tief).toFloat() / spanne * 44f
		paint.style = Paint.Style.FILL
		paint.color = Farbstil.leer(nacht)
		drawPath(
			Path().apply {
				moveTo(0f, 88f)
				hoehen.forEachIndexed { index, hoehe -> lineTo(jetzt * index / hoehen.lastIndex, y(hoehe)) }
				lineTo(jetzt, 88f)
				close()
			},
			paint,
		)
		if (moeglich != null && voraus.size >= 2) {
			val start = 480f * moeglich.stelle
			val laenge = (voraus.size - 1) * Wegschaetzung.SCHRITT
			val ende = start + (laenge / Wegschaetzung.VORAUS).toFloat() * (480f - jetzt)
			val linie = Path().apply {
				moveTo(jetzt, y(hier))
				lineTo(start, y(hier))
				voraus.forEachIndexed { index, hoehe -> lineTo(start + (ende - start) * index / voraus.lastIndex, y(hoehe)) }
				if (ende < 480f) lineTo(480f, y(voraus.last()))
			}
			val flaeche = Path(linie).apply {
				lineTo(480f, 88f)
				lineTo(jetzt, 88f)
				close()
			}
			paint.style = Paint.Style.FILL
			paint.color = if (nacht) Color.rgb(0x4A, 0x3F, 0x10) else Color.rgb(0xFE, 0xF3, 0xC7)
			drawPath(flaeche, paint)
			// Schraffiert, weil es nur eine Schätzung ist
			save()
			clipPath(flaeche)
			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 2f
			paint.color = Color.rgb(0xEA, 0xB3, 0x08)
			var x = jetzt - 60f
			while (x < 480f) {
				drawLine(x, 88f, x + 60f, 28f, paint)
				x += 10f
			}
			restore()
			paint.strokeWidth = 3f
			paint.color = if (nacht) Color.rgb(0xFD, 0xE6, 0x8A) else Color.rgb(0xA1, 0x62, 0x07)
			paint.pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
			drawPath(linie, paint)
			paint.pathEffect = null
		}
		punkt(this, jetzt, y(hier))
	}

	// Die eigene Stelle mit weißem Ring und leichtem Schatten
	private fun Maler.punkt(canvas: Canvas, x: Float, y: Float) {
		paint.style = Paint.Style.FILL
		paint.color = Color.argb(0x50, 0, 0, 0)
		canvas.drawCircle(x + 1f, y + 2f, 12f, paint)
		paint.color = Color.WHITE
		canvas.drawCircle(x, y, 11f, paint)
		paint.color = if (nacht) Color.rgb(0xE6, 0xE6, 0xE6) else Color.BLACK
		canvas.drawCircle(x, y, 7f, paint)
	}

	private fun Maler.gestrichelt(canvas: Canvas, x: Float, oben: Float, unten: Float, farbe: Int) {
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = 2f
		paint.color = farbe
		paint.pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
		canvas.drawLine(x, oben, x, unten, paint)
		paint.pathEffect = null
	}

	private class Markenkachel(val marke: Profilmarke, val symbol: Int, val text: String, val flaeche: Int, val schrift: Int, val breite: Float, var x: Float = 0f)

	// Kleine Kacheln über dem Profil, jede öffnet ihr Infofeld
	private fun RemoteViews.marken(maler: Maler, profil: Profilstand?, breite: Int, hoehe: Int, faktor: Float, klicks: Boolean) {
		removeAllViews(R.id.f_marken)
		val marken = profil?.marken.orEmpty()
		if (marken.isEmpty()) return
		val nacht = maler.nacht
		val stift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			typeface = Zahlenschrift.holen(maler.context)
			textSize = 22f
		}
		val kacheln = marken.map { marke ->
			val (symbol, text, farben) = when (marke) {
				is Profilmarke.Berg -> Triple(R.drawable.ic_mountain, "Ø ${Format.dezimal(marke.steigung)} %", (SeitenFarben.steigung(marke.steigung)?.takeIf { marke.steigung >= 2 } ?: SeitenFarben.GRUEN).let { Farbstil.gedaempft(it.hintergrund, nacht) to it.schrift })
				is Profilmarke.Stopp -> Triple(marke.halt.ort.sorte.symbol, Format.kilometer(marke.halt.meter), Farbstil.gedaempft(HalteAnsicht.farbe(marke.halt.ort.sorte), nacht) to Color.WHITE)
				is Profilmarke.Regen -> Triple(R.drawable.ic_cloud_rain, if (marke.minuten <= 0) "jetzt" else uhrzeit(marke.minuten), REGEN_FARBE to Color.WHITE)
				is Profilmarke.Dunkel -> Triple(R.drawable.ic_moon, uhrzeit(marke.minuten), DUNKEL to Color.WHITE)
				is Profilmarke.Moeglich -> Triple(R.drawable.ic_mountain, "~${marke.anstieg.hoehenmeter} Hm", (if (nacht) Color.rgb(0x4A, 0x3F, 0x10) else Color.rgb(0xFE, 0xF9, 0xC3)) to (if (nacht) Color.rgb(0xFD, 0xE6, 0x8A) else Color.rgb(0x71, 0x3F, 0x12)))
			}
			Markenkachel(marke, symbol, text, farben.first, farben.second, 40f + stift.measureText(text))
		}
		// Wichtiges zuerst: der nächste Anstieg, Regen, Dunkelheit, dann die Halte
		val erster = kacheln.firstOrNull { it.marke is Profilmarke.Berg }
		fun rang(kachel: Markenkachel): Int = when (kachel.marke) {
			is Profilmarke.Berg -> if (kachel === erster) 0 else 4
			is Profilmarke.Moeglich -> 0
			is Profilmarke.Regen -> 1
			is Profilmarke.Dunkel -> 2
			is Profilmarke.Stopp -> 3
		}
		fun wunsch(kachel: Markenkachel): Float = if (kachel.marke is Profilmarke.Berg) 480f * kachel.marke.stelle + 4f else 480f * kachel.marke.stelle - kachel.breite / 2
		// Passen nicht alle nebeneinander, fällt das Unwichtigste weg
		var auswahl = kacheln.sortedBy { rang(it) }.take(4)
		while (auswahl.isNotEmpty()) {
			val reihe = auswahl.sortedBy { wunsch(it) }
			reihe.forEach { it.x = wunsch(it).coerceIn(4f, maxOf(4f, 476f - it.breite)) }
			for (index in 1 until reihe.size) reihe[index].x = maxOf(reihe[index].x, reihe[index - 1].x + reihe[index - 1].breite + 4f)
			var grenze = 476f
			for (kachel in reihe.reversed()) {
				kachel.x = minOf(kachel.x, grenze - kachel.breite)
				grenze = kachel.x - 4f
			}
			if (reihe.first().x >= 4f) break
			auswahl = auswahl.dropLast(1)
		}
		for (kachel in auswahl) {
			val bild = maler.bild(kachel.breite, 28f, kachel.flaeche) {
				if (kachel.marke is Profilmarke.Moeglich) {
					maler.paint.style = Paint.Style.STROKE
					maler.paint.strokeWidth = 2f
					maler.paint.color = kachel.schrift
					maler.paint.pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
					drawRect(1f, 1f, kachel.breite - 1f, 27f, maler.paint)
					maler.paint.pathEffect = null
				}
				maler.symbol(this, kachel.symbol, 17f, 14f, 20f, kachel.schrift)
				stift.color = kachel.schrift
				drawText(kachel.text, 32f, 22f, stift)
			}
			addView(
				R.id.f_marken,
				RemoteViews(maler.context.packageName, R.layout.row_profilmarke).apply {
					setImageViewBitmap(R.id.pm_bild, bild)
					setViewPadding(R.id.pm, (kachel.x * breite / BASIS_BREITE).roundToInt(), (3f * hoehe / BASIS_HOEHE).roundToInt(), 0, 0)
					if (klicks) setOnClickPendingIntent(R.id.pm_bild, MarkenReceiver.info(maler.context, kachel.marke.schluessel))
				},
			)
		}
	}

	private fun uhrzeit(minuten: Int): String {
		val zeit = Calendar.getInstance().apply { add(Calendar.MINUTE, minuten) }
		return "%d:%02d".format(zeit.get(Calendar.HOUR_OF_DAY), zeit.get(Calendar.MINUTE))
	}

	// Großes Infofeld zu einer Kachel, mit denselben Bausteinen wie in der Halteliste
	private fun infodaten(context: Context, marke: Profilmarke, nacht: Boolean): HalteAnsicht.Infodaten = when (marke) {
		is Profilmarke.Berg -> HalteAnsicht.bergDaten("Anstieg ${marke.nummer}/${marke.anzahl}", if (marke.meter <= 0) "läuft gerade" else "beginnt in ${Format.kilometer(marke.meter)} km", marke.steigung, marke.hoehenmeter, marke.verlauf, marke.laenge, nacht)
		is Profilmarke.Stopp -> HalteAnsicht.haltDaten(marke.halt, nacht, HalteReceiver.ort(context, marke.halt.ort))
		is Profilmarke.Moeglich -> HalteAnsicht.bergDaten("Möglicher Anstieg", "geschätzt · beginnt in ${Format.kilometer(marke.anstieg.meter)} km", marke.anstieg.steigung, marke.anstieg.hoehenmeter, marke.anstieg.verlauf, (marke.anstieg.verlauf.size - 1) * Wegschaetzung.SCHRITT, nacht)
		is Profilmarke.Regen -> HalteAnsicht.Infodaten(
			"Regen",
			if (marke.minuten <= 0) "regnet jetzt" else "ab ${uhrzeit(marke.minuten)}",
			REGEN_FARBE,
			Color.WHITE,
			R.drawable.ic_cloud_rain,
			listOf(
				"Beginn" to if (marke.minuten <= 0) "jetzt" else "${uhrzeit(marke.minuten)} (${marke.minuten} min)",
				"Stärke" to when (marke.staerke) {
					3 -> "stark"
					2 -> "mittel"
					else -> "leicht"
				},
			),
			null,
			emptyList(),
			null,
		)
		is Profilmarke.Dunkel -> HalteAnsicht.Infodaten(
			"Dunkel",
			"Sonnenuntergang ${uhrzeit(marke.minuten)}",
			DUNKEL,
			Color.WHITE,
			R.drawable.ic_moon,
			listOf(
				"Untergang" to "${uhrzeit(marke.minuten)} (${marke.minuten} min)",
				"Licht" to "rechtzeitig an",
			),
			null,
			emptyList(),
			null,
		)
	}

	private fun RemoteViews.status(maler: Maler, w: SeitenWerte, instrumente: Instrumente, faktor: Float) {
		val nacht = maler.nacht
		val verkehr = instrumente.verkehr
		val strasse = verkehr.autos.isNotEmpty() || verkehr.vorbei
		setViewVisibility(R.id.f_leiste, if (strasse) View.GONE else View.VISIBLE)
		setViewVisibility(R.id.f_strasse, if (strasse) View.VISIBLE else View.GONE)
		setInt(R.id.f_status, "setBackgroundColor", Farbstil.genau(Farbstil.band(nacht)))
		if (strasse) strasse(maler, verkehr) else leiste(maler, w, instrumente, faktor)
	}

	// Das Fahrrad ist rechts, die Autos kommen von links. Die Länge entspricht 140 Metern.
	private fun RemoteViews.strasse(maler: Maler, verkehr: Verkehr) {
		val auto = verkehr.wichtigstes
		val farbe = Radarbild.farbe(verkehr)
		setInt(R.id.f_strasse_text, "setBackgroundColor", farbe)
		setViewVisibility(R.id.f_strasse_bild, if (auto == null) View.GONE else View.VISIBLE)
		maske(R.id.f_strasse_text, if (auto == null) maler.maske(480f, 94f) { Radarbild.vorbei(maler, this, VOLL) } else maler.maske(480f, 58f) { Radarbild.werte(maler, this, auto, VOLL) }, Farbstil.auf(farbe))
		if (auto != null) setImageViewBitmap(R.id.f_strasse_bild, maler.bild(480f, 36f, Color.BLACK) { Radarbild.strasse(maler, this, verkehr.autos) })
	}

	private fun RemoteViews.leiste(maler: Maler, w: SeitenWerte, instrumente: Instrumente, faktor: Float) {
		val nacht = maler.nacht
		val neben = Farbstil.schrift(nacht)
		val schrift = Farbstil.schrift(nacht)
		val pause = w.pause
		val farbe = when (SeitenFarben.pause(pause)) {
			SeitenFarben.GRUEN -> Farbstil.GRUEN
			SeitenFarben.ROT -> Farbstil.ROT
			SeitenFarben.ORANGE -> Farbstil.ORANGE
			else -> null
		}
		val grund = Farbstil.genau(farbe ?: Farbstil.band(nacht))
		val vorn = farbe?.let(Farbstil::auf) ?: schrift
		setInt(R.id.f_pause, "setBackgroundColor", grund)
		symbol(R.id.f_pause_icon, if (pause?.essen != true) R.drawable.ic_bottle else if (pause.energie) R.drawable.ic_flame else R.drawable.ic_apple, farbe?.let { vorn } ?: neben)
		with(maler) {
			maske(R.id.f_pause_text, maske(146f, 44f) { wort(this, pause?.text ?: Format.LEER, 3f, 38f, 46f, VOLL, maxBreite = 136f, lage = Paint.Align.LEFT) }, vorn)
			setImageViewBitmap(R.id.f_pause_balken, bild(196f, 52f, grund) {
				if (pause != null && (pause.faellig || pause.quittiert)) {
					wort(this, pause.titel, 98f, 36f, 30f, vorn, maxBreite = 184f)
					return@bild
				}
				// Läuft bis zur nächsten Pause leer
				val minuten = if (pause?.trinken == true) Einstellungen.trinkMinuten(context) else Einstellungen.essMinuten(context)
				kasten(this, 14f, 2f, 168f, 9f, if (farbe == null) Farbstil.leer(nacht) else Color.argb(0x40, 0, 0, 0), 4.5f)
				pause?.let { kasten(this, 14f, 2f, (168f * it.sekunden / (minuten.coerceAtLeast(1) * 60f)).coerceIn(9f, 168f), 9f, if (farbe == null) Farbstil.blau(nacht) else vorn, 4.5f) }
				// Verbrauch der ganzen Fahrt
				symbol(this, R.drawable.ic_flame, 28f, 30f, 25f, if (farbe == null) neben else vorn)
				val kcal = w.kalorien?.toString() ?: Format.LEER
				wort(this, kcal, 48f, 40f, 27f, vorn, lage = Paint.Align.LEFT)
				if (w.kalorien != null) wort(this, "kcal", 53f + breite(kcal, 27f), 40f, 20f, vorn, maxBreite = 138f - breite(kcal, 27f), lage = Paint.Align.LEFT)
			})

			setInt(R.id.f_linie_links, "setBackgroundColor", Farbstil.linie(nacht))
			setInt(R.id.f_linie_rechts, "setBackgroundColor", Farbstil.linie(nacht))

			val ohneGang = Bereich.SCHALTUNG in w.getrennt || Bereich.SCHALTUNG in w.aus
			val gang = w.gang?.roundToInt()?.takeIf { it > 0 && !ohneGang }
			symbol(R.id.f_gang_icon, R.drawable.ic_settings, neben)
			maske(R.id.f_gang_text, maske(74f, 46f) { wort(this, gang?.toString() ?: Format.LEER, 4f, 41f, 50f, VOLL, maxBreite = 68f, lage = Paint.Align.LEFT) }, schrift)
			// Einfache Balken kommen mit weniger Auflösung aus
			setImageViewBitmap(R.id.f_gang_bild, Maler(context, nacht, faktor * 0.7f).bild(176f, 44f, Farbstil.genau(Farbstil.band(nacht))) {
				// Die Kassette, links das größte Ritzel
				val anzahl = w.gangMax?.roundToInt()?.takeIf { it in 2..20 && !ohneGang } ?: return@bild
				val abstand = 160f / anzahl
				for (nummer in 1..anzahl) {
					val hoch = 13f + 21f * (anzahl - nummer) / (anzahl - 1)
					kasten(this, 8f + (nummer - 1) * abstand, 38f - hoch, abstand * 0.72f, hoch, if (nummer == gang) Farbstil.gut(nacht) else if (nacht) Color.rgb(0x4A, 0x4A, 0x4A) else Color.rgb(0xC6, 0xC6, 0xC6), 2f)
				}
			})
		}
		// Akkus erscheinen erst, wenn sie schwach sind oder die Verbindung fehlt
		warnung(R.id.f_axs_akku, w, Bereich.SCHALTUNG, w.axsSchwaechstes?.stufe, nacht)
		wechsel(maler.context, instrumente.wechsel, nacht, neben, faktor)
	}

	// Feld unten rechts: das gerade Wichtigste in der Farbe seiner Kachel
	private fun RemoteViews.wechsel(context: Context, wechsel: Wechsel?, nacht: Boolean, neben: Int, f: Float) {
		val (flaeche, vorn) = when (wechsel) {
			is Wechsel.Akku -> Farbstil.ROT to Color.WHITE
			is Wechsel.Dunkel -> Color.rgb(0x3B, 0x2A, 0x5C) to Color.WHITE
			is Wechsel.Berg -> (SeitenFarben.steigung(wechsel.steigung)?.takeIf { wechsel.steigung >= 2 } ?: SeitenFarben.GRUEN).let { Farbstil.gedaempft(it.hintergrund, nacht) to it.schrift }
			is Wechsel.Stopp -> Farbstil.gedaempft(HalteAnsicht.farbe(wechsel.sorte), nacht) to Color.WHITE
			null -> Farbstil.genau(Farbstil.band(nacht)) to neben
		}
		val (symbol, titel, zahl) = when (wechsel) {
			is Wechsel.Akku -> Triple(wechsel.stufe.symbol, "Varia", wechsel.stufe.text)
			is Wechsel.Dunkel -> Triple(R.drawable.ic_sunset_2, "dunkel", "%d:%02d".format(wechsel.minuten / 60, wechsel.minuten % 60))
			is Wechsel.Berg -> Triple(R.drawable.ic_mountain, (if (wechsel.geschaetzt) "~" else "") + Format.dezimal(wechsel.steigung), Format.kilometer(wechsel.meter))
			is Wechsel.Stopp -> Triple(wechsel.sorte.symbol, wechsel.sorte.titel, Format.kilometer(wechsel.meter))
			null -> Triple(R.drawable.ic_route, "", Format.LEER)
		}
		setInt(R.id.f_wechsel, "setBackgroundColor", flaeche)
		setImageViewResource(R.id.f_wechsel_symbol, symbol)
		setInt(R.id.f_wechsel_symbol, "setColorFilter", if (wechsel is Wechsel.Dunkel) Farbstil.ORANGE else vorn)
		// Als Masken, damit die schmale Zahlenschrift auch auf dem Karoo ankommt
		setImageViewBitmap(R.id.f_wechsel_titel, Zahlenbild.bild(context, titel.ifEmpty { " " }, 22f * f, 74f * f))
		setInt(R.id.f_wechsel_titel, "setColorFilter", vorn)
		setImageViewBitmap(R.id.f_wechsel_zahl, Zahlenbild.bild(context, zahl, 46f * f, 92f * f, klein = true))
		setInt(R.id.f_wechsel_zahl, "setColorFilter", vorn)
	}

	private fun name(stufe: Lichtstufe): String = when (stufe) {
		Lichtstufe.AUTO -> "Auto"
		Lichtstufe.AN -> "An"
		Lichtstufe.AUS -> "Aus"
	}

	// Orange oder rote Fläche mit dem Akku, zurück kommt, ob etwas zu sehen ist
	private fun RemoteViews.warnung(id: Int, w: SeitenWerte, bereich: Bereich, stufe: Akkustufe?, nacht: Boolean): Boolean {
		val getrennt = bereich in w.getrennt
		val flaeche = when {
			getrennt -> Farbstil.ROT
			// Nicht verbunden bleibt sichtbar, sonst fährt man ohne Radar und merkt es nicht
			bereich in w.aus -> Color.TRANSPARENT
			stufe == Akkustufe.LEER -> Farbstil.ROT
			stufe == Akkustufe.TIEF -> Farbstil.ORANGE
			else -> null
		}
		setViewVisibility(id, if (flaeche == null) View.GONE else View.VISIBLE)
		if (flaeche == null) return false
		setInt(id, "setBackgroundColor", flaeche)
		symbol(id, if (getrennt || bereich in w.aus) R.drawable.ic_access_point_off else stufe?.symbol ?: R.drawable.ic_akku_0, if (flaeche == Color.TRANSPARENT) SeitenFarben.grau(nacht) else Farbstil.auf(flaeche))
		return true
	}

	private fun RemoteViews.menue(context: Context, instrumente: Instrumente, nacht: Boolean, faktor: Float, klicks: Map<Lichtaktion, PendingIntent>?) {
		setViewVisibility(R.id.f_menue, if (instrumente.menue) View.VISIBLE else View.GONE)
		removeAllViews(R.id.f_menue_tasten)
		if (!instrumente.menue) return
		setInt(R.id.f_menue_tasten, "setBackgroundColor", if (nacht) Color.rgb(0x26, 0x26, 0x26) else Farbstil.dunkel(false))
		klicks?.get(Lichtaktion.SCHLIESSEN)?.let { setOnClickPendingIntent(R.id.f_menue_zu, it) }
		val tasten = Tasten(context, nacht, faktor)
		for ((aktion, stufe) in listOf(Lichtaktion.AUTO to Lichtstufe.AUTO, Lichtaktion.AN to Lichtstufe.AN, Lichtaktion.AUS to Lichtstufe.AUS)) {
			val taste = Taste(if (stufe == Lichtstufe.AUS) R.drawable.ic_bulb_off else R.drawable.ic_bulb, name(stufe), farbe = Farbstil.ORANGE.takeIf { instrumente.licht == stufe }, klick = klicks?.get(aktion))
			addView(R.id.f_menue_tasten, tasten.bauen(taste, Tastenart.NORMAL, 36f))
		}
	}
}
