/*
 * Datei: FarbAnsicht.kt
 * Version: 1.0.0
 * Geändert: 20.12.2026 08:55
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Farbige Hauptseite: Watt und Puls färben sich nach Zone, bei Verkehr von hinten wird die untere Leiste zur Straße.
// Einfarbige Teile sind Masken, damit die Übertragung zum Karoo klein bleibt.
object FarbAnsicht {
	private const val BASIS_BREITE = 480f
	private const val BASIS_HOEHE = 726f
	private const val START = 150f
	private const val BOGEN = 240f
	private val REGEN = listOf(Color.rgb(0xA9, 0xD1, 0xFF), Color.rgb(0x3D, 0x8B, 0xFF), Color.rgb(0x0F, 0x2F, 0x9E))

	// Deckkraft in den Masken
	private val VOLL = Color.BLACK
	private val NEBEN = Color.argb(0xC0, 0, 0, 0)

	fun bauen(context: Context, breite: Int, hoehe: Int, w: SeitenWerte, instrumente: Instrumente, nacht: Boolean, abbiegen: Abbiegehinweis?, anstieg: Anstiegslage?, pauseKlick: PendingIntent?, anstiegKlick: PendingIntent?, schnellKlick: PendingIntent?, lichtKlicks: Map<Lichtaktion, PendingIntent>?): RemoteViews {
		val faktor = min(breite / BASIS_BREITE, hoehe / BASIS_HOEHE)
		val maler = Maler(context, nacht, faktor)
		return RemoteViews(context.packageName, R.layout.field_farbe).apply {
			setInt(R.id.f_seite, "setBackgroundColor", Farbstil.grund(nacht))
			kopf(maler, w, instrumente)

			val zeile = (hoehe * 98f / BASIS_HOEHE).roundToInt()
			val ersatz = when {
				abbiegen != null -> AbbiegeAnsicht.bild(context, breite, zeile, abbiegen)
				anstieg != null -> AnstiegAnsicht.bild(context, breite, zeile, anstieg, nacht)
				else -> null
			}
			setViewVisibility(R.id.f_hinweis, if (ersatz == null) View.GONE else View.VISIBLE)
			setViewVisibility(R.id.f_strecke, if (ersatz == null) View.VISIBLE else View.GONE)
			if (ersatz != null) setImageViewBitmap(R.id.f_hinweis, ersatz) else strecke(maler, w)

			val puls = w.puls.takeIf { it != null && it > 0 }
			instrument(maler, w, Bereich.LEISTUNG, R.id.f_watt, R.id.f_watt_bild, R.id.f_watt_text, R.drawable.ic_bolt, w.watt, w.wattZonen, 0.0, "NP ${Format.ganz(w.np)}")
			instrument(maler, w, Bereich.PULS, R.id.f_puls, R.id.f_puls_bild, R.id.f_puls_text, R.drawable.ic_heart, puls, w.pulsZonen, (w.pulsZonen.firstOrNull() ?: 0) * 0.6, "Ø ${Format.ganz(w.schnittPuls)}")
			kadenz(maler, w)
			setImageViewBitmap(R.id.f_zonen, zonenstreifen(maler, instrumente.zonenzeit))
			gelaende(maler, w, instrumente.hoehenbild)
			status(maler, w, instrumente)
			menue(context, instrumente, nacht, faktor, lichtKlicks)

			schnellKlick?.let { setOnClickPendingIntent(R.id.f_kopf, it) }
			pauseKlick?.let { setOnClickPendingIntent(R.id.f_pause, it) }
			anstiegKlick?.let {
				setOnClickPendingIntent(R.id.f_hinweis, it)
				setOnClickPendingIntent(R.id.f_strecke, it)
			}
			if (instrumente.licht != null) lichtKlicks?.get(Lichtaktion.OEFFNEN)?.let { setOnClickPendingIntent(R.id.f_lichtfeld, it) }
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

	private fun RemoteViews.kopf(maler: Maler, w: SeitenWerte, instrumente: Instrumente) {
		setInt(R.id.f_kopf, "setBackgroundColor", Farbstil.wind(w.gegenwind?.roundToInt(), maler.nacht))
		val regen = instrumente.regen
		maske(R.id.f_kopf_bild, with(maler) {
			maske(480f, 196f) {
				val boden = if (regen == null) 150f else 121f
				verlauf(instrumente.verlauf, boden, paint)
				zahl(this, Format.dezimal(w.geschwindigkeit?.times(3.6)), 16f, if (regen == null) 126f else 107f, if (regen == null) 146f else 126f, VOLL, 318f, Paint.Align.LEFT, 0.5f)

				// Windring, oben bedeutet Rückenwind
				val mitte = if (regen == null) 76f else 62f
				val radius = if (regen == null) 58f else 50f
				paint.style = Paint.Style.STROKE
				paint.color = Color.argb(0x8C, 0, 0, 0)
				paint.strokeWidth = 3f
				drawCircle(406f, mitte, radius, paint)
				w.windrichtung?.let { Windkopf.pfeil(this, Farbe(0, VOLL), 406f, mitte, radius * 1.7f, it.toFloat()) }

				// Von rechts: Temperatur, Wind, dann der Gegenwind links mit dem Rest
				var rechts = 466f
				w.temperatur?.let { rechts = wetter(this, R.drawable.ic_temperature, "${Format.ganz(it)}°", rechts) }
				w.wind?.let { rechts = wetter(this, R.drawable.ic_wind, "${it.roundToInt()}" + (w.boeen?.let { boeen -> "/${boeen.roundToInt()}" } ?: ""), rechts) }
				wort(this, Windkopf.windText(w), 16f, 182f, 30f, VOLL, maxBreite = rechts - 26f, lage = Paint.Align.LEFT)
			}
		}, Color.WHITE)
		setViewVisibility(R.id.f_regen, if (regen == null) View.GONE else View.VISIBLE)
		if (regen != null) {
			setImageViewBitmap(R.id.f_regen, with(maler) {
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
		val breite = zahl(canvas, text, rechts, 182f, 24f, VOLL, 90f, Paint.Align.RIGHT, 1f)
		symbol(canvas, symbol, rechts - breite - 17f, 173f, 26f, VOLL)
		return rechts - breite - 41f
	}

	// Tempo der letzten zehn Minuten, rechts ist jetzt
	private fun Canvas.verlauf(punkte: List<Verlaufspunkt>, boden: Float, paint: Paint) {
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
	}

	private fun RemoteViews.strecke(maler: Maler, w: SeitenWerte) {
		val nacht = maler.nacht
		val rest = w.restStrecke
		// Mitte ist der Schnitt, der Ausschlag das aktuelle Tempo bis 10 km/h Unterschied
		val unterschied = w.geschwindigkeit?.let { tempo -> w.schnitt?.let { (tempo - it) * 3.6 } }?.toFloat()
		with(maler) {
			maske(R.id.f_strecke_text, maske(480f, 84f) {
				symbol(this, R.drawable.ic_route, 29f, 31f, 29f, NEBEN)
				symbol(this, R.drawable.ic_gauge, 269f, 31f, 29f, NEBEN)
				zahl(this, Format.kilometer(w.strecke), 118f, 68f, 62f, VOLL, 142f)
				zahl(this, Format.dezimal(w.schnitt?.times(3.6)), 358f, 68f, 62f, VOLL, 142f)
				rest?.let { wort(this, Format.kilometer(it), 230f, 30f, 22f, NEBEN, false, 56f, Paint.Align.RIGHT) }
				unterschied?.let {
					val text = Format.dezimal(abs(it).toDouble())
					wort(this, (if (text == "0.0") "" else if (it > 0) "+" else "−") + text, 470f, 30f, 22f, NEBEN, false, 56f, Paint.Align.RIGHT)
				}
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

	private fun RemoteViews.instrument(maler: Maler, w: SeitenWerte, bereich: Bereich, flaeche: Int, bild: Int, text: Int, symbol: Int, wert: Double?, zonen: List<Int>, unten: Double, zusatz: String) {
		val nacht = maler.nacht
		val getrennt = bereich in w.getrennt
		val weg = getrennt || bereich in w.aus
		val lage = if (weg) null else Zonen.lage(wert, zonen, unten)
		// Die Pulszonen überspringen das helle Rot, damit die höchste wirklich rot ist
		val anzahl = zonen.size.takeIf { it > 0 } ?: 5
		fun farbe(zone: Int): Int = Farbstil.ZONEN[if (anzahl <= 5 && zone >= 4) 5 else zone.coerceAtMost(Farbstil.ZONEN.lastIndex)]
		val grund = if (lage == null) Farbstil.genau(Farbstil.band(nacht)) else Farbstil.zart(farbe(lage.zone), nacht)
		setInt(flaeche, "setBackgroundColor", grund)
		val neben = Farbstil.neben(nacht)
		setImageViewBitmap(bild, with(maler) {
			bild(180f, 136f, grund) {
				if (weg) {
					symbol(this, symbol, 90f, 30f, 28f, neben)
					symbol(this, R.drawable.ic_access_point_off, 90f, 82f, 62f, if (getrennt) SeitenFarben.getrennt(nacht) else SeitenFarben.grau(nacht))
					return@bild
				}
				val mitteY = 92f
				val stueck = BOGEN / anzahl
				paint.style = Paint.Style.STROKE
				for (zone in 0 until anzahl) {
					val aktiv = zone == lage?.zone
					val radius = if (aktiv) 79f else 76f
					paint.color = farbe(zone)
					paint.alpha = if (aktiv) 0xFF else if (nacht) 0x70 else 0x66
					paint.strokeWidth = if (aktiv) 20f else 12f
					drawArc(RectF(90f - radius, mitteY - radius, 90f + radius, mitteY + radius), START + zone * stueck + 1.5f, stueck - 3f, false, paint)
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
				symbol(this, symbol, 90f, 46f, 26f, neben)
				wort(this, Format.ganz(wert), 90f, 112f, 60f, Farbstil.schrift(nacht), maxBreite = 116f)
			}
		})
		maske(text, maler.maske(180f, 28f) { if (!weg) maler.wort(this, zusatz, 90f, 20f, 23f, NEBEN, false, 170f) else if (getrennt) maler.wort(this, SeitenAnsicht.GETRENNT, 90f, 20f, 22f, VOLL, false, 170f) }, if (getrennt) SeitenFarben.getrennt(nacht) else Farbstil.schrift(nacht))
	}

	private fun RemoteViews.kadenz(maler: Maler, w: SeitenWerte) {
		// Die Kadenz kann auch von einem eigenen Sensor kommen
		val weg = w.kadenz == null && (Bereich.LEISTUNG in w.getrennt || Bereich.LEISTUNG in w.aus)
		setViewVisibility(R.id.f_kadenz_ziel, if (weg) View.INVISIBLE else View.VISIBLE)
		setInt(R.id.f_kadenz_ziel, "setColorFilter", Farbstil.gut(maler.nacht))
		maske(R.id.f_kadenz_bild, with(maler) {
			maske(88f, 190f) {
				symbol(this, R.drawable.ic_rotate_clockwise, 44f, 24f, 26f, NEBEN)
				if (weg) {
					symbol(this, R.drawable.ic_access_point_off, 44f, 100f, 46f, Color.argb(0x80, 0, 0, 0))
					return@maske
				}
				wort(this, Format.ganz(w.kadenz), 44f, 84f, 48f, VOLL, maxBreite = 82f)
				kasten(this, 38f, 100f, 12f, 48f, Color.argb(0x24, 0, 0, 0), 6f)
				// Der Balken reicht von 50 bis 120 Umdrehungen, grün ist 80 bis 95
				w.kadenz?.takeIf { it > 0 }?.let {
					val y = 148f - ((it.toFloat() - 50f) / 70f).coerceIn(0f, 1f) * 48f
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
				wort(this, "Ø ${Format.ganz(w.schnittKadenz)}", 44f, 174f, 23f, NEBEN, false, 84f)
			}
		}, Farbstil.schrift(maler.nacht))
	}

	// Minuten je Leistungszone in dieser Fahrt
	private fun zonenstreifen(maler: Maler, minuten: List<Int>): Bitmap = with(maler) {
		bild(480f, 26f, Farbstil.leer(nacht)) {
			val summe = minuten.sum()
			if (summe == 0) {
				wort(this, "Zeit in Wattzonen", 240f, 20f, 18f, Farbstil.neben(nacht), false)
				return@bild
			}
			val sichtbar = minuten.withIndex().filter { it.value > 0 }
			// Jede Zone bekommt mindestens so viel Platz, dass ihre Zahl lesbar bleibt
			val frei = 480f - sichtbar.size * 30f
			var x = 0f
			for ((zone, wert) in sichtbar) {
				val breite = 30f + frei * wert / summe
				kasten(this, x, 0f, breite, 26f, Farbstil.ZONEN[zone])
				wort(this, wert.toString(), x + breite / 2, 20f, 19f, if (zone == 0 || zone == 3) Color.BLACK else Color.WHITE, maxBreite = breite - 4f)
				x += breite
			}
		}
	}

	private fun RemoteViews.gelaende(maler: Maler, w: SeitenWerte, hoehenbild: Hoehenbild?) {
		val nacht = maler.nacht
		maske(R.id.f_gelaende_text, with(maler) {
			maske(480f, 86f) {
				val felder = listOf(
					R.drawable.ic_trending_up to Format.ganz(w.anstieg),
					R.drawable.ic_mountain to Format.ganz(w.hoehe),
					R.drawable.ic_percentage to Format.dezimal(w.steigung?.takeIf { it.isFinite() }),
					R.drawable.ic_stairs_up to Format.dezimal(w.climbIndex),
				)
				felder.forEachIndexed { index, (symbol, text) ->
					symbol(this, symbol, index * 120f + 22f, 22f, 26f, NEBEN)
					zahl(this, text, index * 120f + 61f, 80f, 52f, VOLL, 112f)
				}
			}
		}, Farbstil.schrift(nacht))
		setImageViewBitmap(R.id.f_gelaende_bild, with(maler) {
			bild(480f, 36f, Farbstil.grund(nacht)) {
				val hoehen = hoehenbild?.hoehen.orEmpty()
				if (hoehen.size < 2) {
					kasten(this, 0f, 24f, 480f, 12f, Farbstil.leer(nacht))
					return@bild
				}
				val tief = hoehen.min()
				// Flaches Land soll nicht wie Gebirge aussehen
				val spanne = maxOf(hoehen.max() - tief, 30)
				fun y(hoehe: Float) = 28f - (hoehe - tief) / spanne * 18f
				val form = Path().apply {
					moveTo(0f, 36f)
					hoehen.forEachIndexed { index, hoehe -> lineTo(480f * index / hoehen.lastIndex, y(hoehe.toFloat())) }
					lineTo(480f, 36f)
					close()
				}
				val anteil = hoehenbild!!.stelle.coerceIn(0f, 1f)
				paint.style = Paint.Style.FILL
				paint.color = Farbstil.leer(nacht)
				drawPath(form, paint)
				save()
				clipRect(0f, 0f, 480f * anteil, 36f)
				paint.color = Farbstil.gut(nacht)
				paint.alpha = 0xA0
				drawPath(form, paint)
				restore()
				val stelle = anteil * hoehen.lastIndex
				val links = stelle.toInt().coerceAtMost(hoehen.lastIndex - 1)
				val hier = hoehen[links] + (hoehen[links + 1] - hoehen[links]) * (stelle - links)
				val x = (480f * anteil).coerceIn(10f, 470f)
				paint.color = Farbstil.grund(nacht)
				drawCircle(x, y(hier), 10f, paint)
				paint.color = Farbstil.schrift(nacht)
				drawCircle(x, y(hier), 7f, paint)
			}
		})
	}

	private fun RemoteViews.status(maler: Maler, w: SeitenWerte, instrumente: Instrumente) {
		val nacht = maler.nacht
		val verkehr = instrumente.verkehr
		val strasse = verkehr.autos.isNotEmpty() || verkehr.vorbei
		setViewVisibility(R.id.f_leiste, if (strasse) View.GONE else View.VISIBLE)
		setViewVisibility(R.id.f_strasse, if (strasse) View.VISIBLE else View.GONE)
		setInt(R.id.f_status, "setBackgroundColor", Farbstil.genau(Farbstil.band(nacht)))
		if (strasse) strasse(maler, verkehr) else leiste(maler, w, instrumente)
	}

	// Das Fahrrad ist rechts, die Autos kommen von links. Die Länge entspricht 140 Metern.
	private fun RemoteViews.strasse(maler: Maler, verkehr: Verkehr) {
		val naechstes = verkehr.autos.firstOrNull()
		val farbe = if (naechstes == null) Farbstil.GRUEN else if (verkehr.nah) Farbstil.ROT else Farbstil.ORANGE
		setInt(R.id.f_strasse_text, "setBackgroundColor", farbe)
		setViewVisibility(R.id.f_strasse_bild, if (naechstes == null) View.GONE else View.VISIBLE)
		with(maler) {
			if (naechstes == null) {
				maske(R.id.f_strasse_text, maske(480f, 94f) {
					symbol(this, R.drawable.ic_circle_check, 120f, 47f, 50f, VOLL)
					wort(this, "Auto vorbei", 160f, 60f, 38f, VOLL, lage = Paint.Align.LEFT)
				}, Color.WHITE)
				return@with
			}
			maske(R.id.f_strasse_text, maske(480f, 58f) {
				val breite = zahl(this, naechstes.toString(), 14f, 46f, 48f, VOLL, 120f, Paint.Align.LEFT)
				wort(this, "m", 20f + breite, 46f, 26f, VOLL, lage = Paint.Align.LEFT)
				verkehr.sekunden?.let { wort(this, "$it s", 226f, 43f, 33f, VOLL) }
				verkehr.kmh?.let { wort(this, "+$it km/h", 468f, 43f, 33f, VOLL, maxBreite = 180f, lage = Paint.Align.RIGHT) }
			}, Farbstil.auf(farbe))
			val asphalt = Farbstil.genau(Color.rgb(0x2A, 0x2A, 0x2A))
			setImageViewBitmap(R.id.f_strasse_bild, bild(480f, 36f, asphalt) {
				for (strich in 0..11) kasten(this, 6f + strich * 40f, 17f, 20f, 3f, Color.rgb(0xA0, 0xA0, 0xA0))
				kasten(this, 438f, 1f, 42f, 34f, asphalt)
				symbol(this, R.drawable.ic_bike, 459f, 18f, 34f, Farbstil.gut(true))
				// Das nächste zuletzt, es liegt obenauf
				verkehr.autos.withIndex().reversed().forEach { (index, meter) ->
					val x = 417f - meter.coerceAtMost(140) / 140f * 398f
					kasten(this, x - 20f, 2f, 40f, 32f, asphalt)
					symbol(this, R.drawable.ic_car, x, 18f, 34f, if (index > 0) Color.WHITE else if (verkehr.nah) Color.rgb(0xFF, 0x6B, 0x6B) else Color.rgb(0xFF, 0xD2, 0x1F))
				}
			})
		}
	}

	private fun RemoteViews.leiste(maler: Maler, w: SeitenWerte, instrumente: Instrumente) {
		val nacht = maler.nacht
		val neben = Farbstil.neben(nacht)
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
			maske(R.id.f_pause_text, maske(128f, 44f) { wort(this, pause?.text ?: Format.LEER, 2f, 35f, 36f, VOLL, maxBreite = 124f, lage = Paint.Align.LEFT) }, vorn)
			setImageViewBitmap(R.id.f_pause_balken, bild(150f, 34f, grund) {
				// Läuft bis zur nächsten Pause leer
				val minuten = if (pause?.trinken == true) Einstellungen.trinkMinuten(context) else Einstellungen.essMinuten(context)
				if (pause == null || pause.faellig || pause.quittiert) {
					wort(this, pause?.titel ?: "Trinken", 75f, 24f, 22f, vorn, false, 146f)
				} else {
					kasten(this, 12f, 10f, 128f, 14f, if (farbe == null) Farbstil.leer(nacht) else Color.argb(0x40, 0, 0, 0), 7f)
					kasten(this, 12f, 10f, (128f * pause.sekunden / (minuten.coerceAtLeast(1) * 60f)).coerceIn(14f, 128f), 14f, if (farbe == null) Farbstil.blau(nacht) else vorn, 7f)
				}
			})

			val ohneGang = Bereich.SCHALTUNG in w.getrennt || Bereich.SCHALTUNG in w.aus
			val gang = w.gang?.roundToInt()?.takeIf { it > 0 && !ohneGang }
			symbol(R.id.f_gang_icon, R.drawable.ic_settings, neben)
			maske(R.id.f_gang_text, maske(60f, 44f) { wort(this, gang?.toString() ?: Format.LEER, 2f, 35f, 36f, VOLL, maxBreite = 56f, lage = Paint.Align.LEFT) }, schrift)
			setImageViewBitmap(R.id.f_gang_bild, bild(142f, 38f, Farbstil.genau(Farbstil.band(nacht))) {
				// Die Kassette, links das größte Ritzel
				val anzahl = w.gangMax?.roundToInt()?.takeIf { it in 2..20 && !ohneGang } ?: return@bild
				val abstand = 142f / anzahl
				for (nummer in 1..anzahl) {
					val hoch = 12f + 22f * (anzahl - nummer) / (anzahl - 1)
					kasten(this, (nummer - 1) * abstand, 36f - hoch, abstand * 0.72f, hoch, if (nummer == gang) Farbstil.gut(nacht) else if (nacht) Color.rgb(0x4A, 0x4A, 0x4A) else Color.rgb(0xC6, 0xC6, 0xC6), 2f)
				}
			})
		}
		akku(R.id.f_axs_akku, w, Bereich.SCHALTUNG, w.axsSchwaechstes?.stufe, nacht)

		val radarWeg = Bereich.RADAR_LICHT in w.getrennt || Bereich.RADAR_LICHT in w.aus
		symbol(R.id.f_radar_icon, R.drawable.ic_radar, if (radarWeg) SeitenFarben.grau(nacht) else Farbstil.gut(nacht))
		akku(R.id.f_radar_akku, w, Bereich.RADAR_LICHT, w.radarAkku, nacht)
		val licht = instrumente.licht
		val an = w.lichtAn == true && licht != null
		setInt(R.id.f_licht_kachel, "setColorFilter", if (an) Farbstil.ORANGE else if (nacht) Color.rgb(0x33, 0x33, 0x33) else Color.rgb(0xDA, 0xDD, 0xE0))
		val lichtfarbe = if (an) Color.BLACK else if (licht == null) SeitenFarben.grau(nacht) else schrift
		symbol(R.id.f_licht_symbol, if (an || licht == Lichtstufe.AUTO) R.drawable.ic_bulb else R.drawable.ic_bulb_off, lichtfarbe)
		maske(R.id.f_licht_text, maler.maske(76f, 24f) { maler.wort(this, licht?.let(::name) ?: Format.LEER, 38f, 18f, 21f, VOLL, false, 74f) }, lichtfarbe)
	}

	private fun name(stufe: Lichtstufe): String = when (stufe) {
		Lichtstufe.AUTO -> "Auto"
		Lichtstufe.AN -> "An"
		Lichtstufe.AUS -> "Aus"
	}

	private fun RemoteViews.akku(id: Int, w: SeitenWerte, bereich: Bereich, stufe: Akkustufe?, nacht: Boolean) {
		val getrennt = bereich in w.getrennt
		if (getrennt || bereich in w.aus) {
			symbol(id, R.drawable.ic_access_point_off, if (getrennt) SeitenFarben.getrennt(nacht) else SeitenFarben.grau(nacht))
		} else {
			symbol(id, stufe?.symbol ?: R.drawable.ic_akku_0, if (stufe == null) SeitenFarben.grau(nacht) else SeitenFarben.akkuSymbol(stufe, nacht))
		}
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
