/*
 * Datei: Ftpschaetzung.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Eine ruhig gefahrene Strecke: mittlere Leistung und der Puls, der sich dabei eingestellt hat
data class Belastungspunkt(val watt: Int, val puls: Int)

// ausPuls ist die Hochrechnung bis zum Schwellenpuls, aus20 sind 95 % der besten 20 Minuten. puls bei watt beschreibt die Gerade.
data class Ftpschaetzung(val ftp: Int, val sicher: Boolean, val ausPuls: Int?, val aus20: Int?, val schwellenpuls: Int, val punkte: List<Belastungspunkt>, val grundpuls: Double = 0.0, val steigung: Double = 0.0)

// Sammelt während der Fahrt die besten 20 Minuten und Paare aus Leistung und Puls
class Ftprechner {
	private val watt = ArrayDeque<Double>()
	private val puls = ArrayDeque<Double>()
	private var summe20 = 0.0
	private var beste20 = 0.0
	private var sekunden = 0
	private val punkte = mutableListOf<Belastungspunkt>()

	// Einmal je Sekunde Fahrt. Ohne Leistungswert beginnt alles neu, eine Lücke wäre sonst wie eine Pause.
	@Synchronized
	fun zaehlen(neuWatt: Double?, neuPuls: Double?) {
		if (neuWatt == null) {
			watt.clear()
			puls.clear()
			summe20 = 0.0
			return
		}
		sekunden++
		watt += neuWatt
		puls += neuPuls ?: 0.0
		summe20 += neuWatt
		if (watt.size > ZWANZIG) {
			summe20 -= watt.removeFirst()
			puls.removeFirst()
		}
		if (watt.size == ZWANZIG) beste20 = max(beste20, summe20 / ZWANZIG)
		// Kalte Beine und müde Beine verfälschen den Zusammenhang
		if (sekunden % 30 == 0 && sekunden in EINFAHREN..MUEDE) punkt()?.let { punkte += it }
	}

	// Der Puls hinkt der Leistung hinterher, deshalb zählt nur, was lange genug gleichmäßig war
	private fun punkt(): Belastungspunkt? {
		if (watt.size < FENSTER) return null
		val leistung = watt.subList(watt.size - FENSTER, watt.size)
		val mittel = leistung.average()
		if (mittel < 60 || leistung.chunked(30).any { abs(it.average() - mittel) > mittel * 0.15 }) return null
		val schlaege = puls.subList(puls.size - 30, puls.size)
		if (schlaege.any { it < 60 }) return null
		return Belastungspunkt(mittel.roundToInt(), schlaege.average().roundToInt())
	}

	@Synchronized
	fun auswerten(maxPuls: Int): Ftpschaetzung? {
		if (maxPuls < 120) return null
		val schwelle = (maxPuls * SCHWELLE).roundToInt()
		val aus20 = (beste20 * 0.95).roundToInt().takeIf { it >= 60 }
		val gerade = gerade(punkte.filter { it.puls > maxPuls * 0.5 }, maxPuls)
		if (gerade == null) {
			// Nur wer fast an der Schwelle gefahren ist, dessen 20 Minuten sagen etwas aus
			val hart = punkte.count { it.puls >= maxPuls * 0.85 } >= 20
			return if (hart && aus20 != null) Ftpschaetzung(aus20, true, null, aus20, schwelle, punkte.toList()) else null
		}
		val ausPuls = ((schwelle - gerade.grundpuls) / gerade.steigung).roundToInt()
		val nachweis = aus20 ?: 0
		return Ftpschaetzung(max(ausPuls, nachweis), gerade.sicher || nachweis >= ausPuls, ausPuls, aus20, schwelle, gerade.punkte, gerade.grundpuls, gerade.steigung)
	}

	private class Gerade(val grundpuls: Double, val steigung: Double, val sicher: Boolean, val punkte: List<Belastungspunkt>)

	private fun gerade(alle: List<Belastungspunkt>, maxPuls: Int): Gerade? {
		val erste = anpassen(alle) ?: return null
		// Einzelne Ausreißer zum Beispiel nach einem Stopp fallen heraus
		val grenze = 2.5 * sqrt(alle.sumOf { abweichung(it, erste).let { a -> a * a } } / alle.size)
		val gute = alle.filter { abs(abweichung(it, erste)) <= max(grenze, 3.0) }
		val (grund, steigung, guete) = anpassen(gute) ?: return null
		val leistungen = gute.map { it.watt }.sorted()
		val spanne = leistungen[leistungen.size * 9 / 10] - leistungen[leistungen.size / 10]
		val hoechster = gute.maxOf { it.puls }
		// Aus fast gleicher Belastung oder nur lockerem Fahren lässt sich nicht hochrechnen
		if (gute.size < 12 || spanne < 40 || guete < 0.75 || steigung !in 0.1..1.2 || hoechster < maxPuls * 0.75) return null
		val ftp = (maxPuls * SCHWELLE - grund) / steigung
		if (ftp > leistungen.last() * 1.4) return null
		return Gerade(grund, steigung, guete >= 0.9 && spanne >= 70 && hoechster >= maxPuls * 0.84, gute)
	}

	private fun abweichung(punkt: Belastungspunkt, gerade: Triple<Double, Double, Double>): Double = punkt.puls - gerade.first - gerade.second * punkt.watt

	// Grundpuls, Steigung und wie gut die Punkte auf der Geraden liegen
	private fun anpassen(punkte: List<Belastungspunkt>): Triple<Double, Double, Double>? {
		if (punkte.size < 3) return null
		val x = punkte.map { it.watt }.average()
		val y = punkte.map { it.puls }.average()
		val xx = punkte.sumOf { (it.watt - x) * (it.watt - x) }
		val yy = punkte.sumOf { (it.puls - y) * (it.puls - y) }
		val xy = punkte.sumOf { (it.watt - x) * (it.puls - y) }
		if (xx <= 0 || yy <= 0) return null
		val steigung = xy / xx
		return Triple(y - steigung * x, steigung, xy / sqrt(xx * yy))
	}

	@Synchronized
	fun loeschen() {
		lesen(null)
		watt.clear()
		puls.clear()
		summe20 = 0.0
	}

	@Synchronized
	fun text(): String = "$sekunden;$beste20;" + punkte.joinToString(",") { "${it.watt}/${it.puls}" }

	@Synchronized
	fun lesen(text: String?) {
		val teile = text?.split(';').orEmpty()
		sekunden = teile.getOrNull(0)?.toIntOrNull() ?: 0
		beste20 = teile.getOrNull(1)?.toDoubleOrNull() ?: 0.0
		punkte.clear()
		teile.getOrNull(2)?.split(',')?.forEach { paar ->
			val werte = paar.split('/').mapNotNull { it.toIntOrNull() }
			if (werte.size == 2) punkte += Belastungspunkt(werte[0], werte[1])
		}
	}

	private companion object {
		const val ZWANZIG = 1_200
		const val FENSTER = 150
		const val EINFAHREN = 480
		const val MUEDE = 7_200

		// Anteil des Schwellenpulses an der maximalen Herzfrequenz
		const val SCHWELLE = 0.89
	}
}

// Bewahrt die letzte Schätzung auf, bis sie übernommen oder verworfen ist
object Ftpspeicher {
	private const val OFFEN = "offen"
	private const val VERLAUF = "verlauf"
	private const val ALT_MS = 42 * 24 * 3_600_000L

	// Mittelt mit den letzten beiden Fahrten. Was über 20 Minuten nachgewiesen ist, gilt mindestens.
	fun merken(context: Context, neu: Ftpschaetzung, jetzt: Long): Ftpschaetzung {
		val frueher = speicher(context).getString(VERLAUF, null).orEmpty().split(',').mapNotNull { eintrag ->
			val teile = eintrag.split('/')
			val zeit = teile.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
			teile.getOrNull(1)?.toIntOrNull()?.takeIf { jetzt - zeit in 0..ALT_MS }?.let { zeit to it }
		}
		val alle = (frueher + (jetzt to neu.ftp)).takeLast(3)
		val ftp = max(alle.map { it.second }.average().roundToInt(), neu.aus20 ?: 0)
		val ergebnis = neu.copy(ftp = ftp)
		speicher(context).edit()
			.putString(VERLAUF, alle.joinToString(",") { "${it.first}/${it.second}" })
			.putString(OFFEN, listOf(ftp, if (neu.sicher) 1 else 0, neu.ausPuls ?: 0, neu.aus20 ?: 0, neu.schwellenpuls, neu.grundpuls, neu.steigung, neu.punkte.joinToString(",") { "${it.watt}/${it.puls}" }).joinToString(";"))
			.apply()
		return ergebnis
	}

	fun offen(context: Context): Ftpschaetzung? {
		val teile = speicher(context).getString(OFFEN, null)?.split(';') ?: return null
		if (teile.size != 8) return null
		val punkte = teile[7].split(',').mapNotNull { paar -> paar.split('/').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { Belastungspunkt(it[0], it[1]) } }
		val zahlen = teile.take(5).map { it.toIntOrNull() ?: return null }
		return Ftpschaetzung(zahlen[0], zahlen[1] == 1, zahlen[2].takeIf { it > 0 }, zahlen[3].takeIf { it > 0 }, zahlen[4], punkte, teile[5].toDoubleOrNull() ?: 0.0, teile[6].toDoubleOrNull() ?: 0.0)
	}

	fun erledigt(context: Context) {
		speicher(context).edit().remove(OFFEN).apply()
	}

	private fun speicher(context: Context) = context.getSharedPreferences("ftp", Context.MODE_PRIVATE)
}

// Punkte der Fahrt, die Gerade dadurch und wo sie den Schwellenpuls trifft
object Ftpbild {
	fun zeichnen(context: Context, schaetzung: Ftpschaetzung): Bitmap = with(Maler(context, true, 1f)) {
		bild(440f, 230f, Color.BLACK) {
			val punkte = schaetzung.punkte
			if (punkte.isEmpty()) return@bild
			val ziel = schaetzung.ausPuls
			val links = punkte.minOf { it.watt } - 15f
			val rechts = max(punkte.maxOf { it.watt }, ziel ?: 0) + 15f
			val unten = min(punkte.minOf { it.puls }, schaetzung.schwellenpuls) - 8f
			val oben = max(punkte.maxOf { it.puls }, schaetzung.schwellenpuls) + 4f
			fun x(watt: Number): Float = 12f + (watt.toFloat() - links) / (rechts - links) * 416f
			fun y(puls: Number): Float = 194f - (puls.toFloat() - unten) / (oben - unten) * 160f
			val schwelle = y(schaetzung.schwellenpuls)
			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 3f
			paint.color = Farbstil.ORANGE
			paint.pathEffect = DashPathEffect(floatArrayOf(9f, 7f), 0f)
			drawLine(0f, schwelle, 440f, schwelle, paint)
			paint.pathEffect = null
			wort(this, "Schwellenpuls ${schaetzung.schwellenpuls}", 4f, schwelle - 10f, 21f, Farbstil.ORANGE, lage = Paint.Align.LEFT)
			paint.style = Paint.Style.FILL
			paint.color = Color.argb(0xC0, 0x4C, 0x8D, 0xFF)
			for (punkt in punkte) drawCircle(x(punkt.watt), y(punkt.puls), 5f, paint)
			if (ziel != null) {
				paint.color = Color.WHITE
				paint.strokeWidth = 4f
				val start = punkte.minOf { it.watt }
				drawLine(x(start), y(schaetzung.grundpuls + schaetzung.steigung * start), x(ziel), schwelle, paint)
				paint.color = Farbstil.RADAR_GRUEN
				drawCircle(x(ziel), schwelle, 11f, paint)
			}
			kasten(this, 0f, 198f, 440f, 2f, Farbstil.linie(true))
			wort(this, "${punkte.minOf { it.watt }} W", 4f, 223f, 20f, Farbstil.neben(true), false, lage = Paint.Align.LEFT)
			wort(this, "${rechts.roundToInt() - 15} W", 436f, 223f, 20f, Farbstil.neben(true), false, lage = Paint.Align.RIGHT)
		}
	}
}
