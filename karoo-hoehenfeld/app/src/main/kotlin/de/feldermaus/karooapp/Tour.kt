/*
 * Datei: Tour.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class Touranstieg(val meter: Int, val hoehenmeter: Int, val watt: Int?)

// zonen sind die Sekunden je Leistungszone. autos fehlt, wenn kein Radar dabei war.
data class Tour(val meter: Int, val sekunden: Int, val hoehenmeter: Int, val zonen: List<Int> = emptyList(), val anstiege: List<Touranstieg> = emptyList(), val autos: Int? = null, val schnelle: Int = 0) {
	val kmh: Double
		get() = if (sekunden > 0) meter * 3.6 / sekunden else 0.0

	fun text(): String = listOf(meter, sekunden, hoehenmeter, zonen.joinToString(","), anstiege.joinToString(",") { "${it.meter}/${it.hoehenmeter}/${it.watt ?: 0}" }, autos ?: -1, schnelle).joinToString(";")

	companion object {
		fun lesen(text: String?): Tour? {
			val teile = text?.split(';')?.takeIf { it.size == 7 } ?: return null
			val zahlen = listOf(0, 1, 2, 5, 6).map { teile[it].toIntOrNull() ?: return null }
			val anstiege = teile[4].split(',').mapNotNull { eintrag ->
				eintrag.split('/').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 }?.let { Touranstieg(it[0], it[1], it[2].takeIf { watt -> watt > 0 }) }
			}
			return Tour(zahlen[0], zahlen[1], zahlen[2], teile[3].split(',').mapNotNull { it.toIntOrNull() }, anstiege, zahlen[3].takeIf { it >= 0 }, zahlen[4])
		}
	}
}

// Findet Anstiege aus der gefahrenen Höhe, auch ohne Route
class Anstiegssucher {
	private class Punkt(val meter: Double, val hoehe: Double, val arbeit: Double, val sekunden: Int)

	private val fenster = ArrayDeque<Punkt>()
	private var start: Punkt? = null
	private var gipfel: Punkt? = null
	private var arbeit = 0.0
	private var sekunden = 0
	private val gefunden = mutableListOf<Touranstieg>()

	// Einmal je Sekunde Fahrt
	@Synchronized
	fun zaehlen(watt: Double?) {
		if (watt == null) return
		arbeit += watt
		sekunden++
	}

	@Synchronized
	fun strecke(meter: Double, hoehe: Double) {
		if (fenster.isNotEmpty() && meter - fenster.last().meter < SCHRITT) return
		val punkt = Punkt(meter, hoehe, arbeit, sekunden)
		fenster += punkt
		while (meter - fenster.first().meter > if (start == null) ANLAUF else FLACH) fenster.removeFirst()
		val oben = gipfel
		if (start == null || oben == null) {
			// Der tiefste Punkt der letzten 500 Meter ist der Fuß
			val fuss = fenster.reversed().minByOrNull { it.hoehe } ?: return
			if (hoehe - fuss.hoehe < ANFANG) return
			start = fuss
			gipfel = punkt
			return
		}
		if (hoehe >= oben.hoehe) gipfel = punkt
		val flach = meter - fenster.first().meter >= FLACH - 2 * SCHRITT && hoehe - fenster.first().hoehe < FLACH * KNICK
		if (hoehe < (gipfel ?: oben).hoehe - ABSTIEG) abschliessen() else if (flach) abschliessen(fenster.maxByOrNull { it.hoehe - it.meter * KNICK })
	}

	// Nach einem flachen Stück endet der Anstieg dort, wo es flach wurde
	private fun abschliessen(ende: Punkt? = null) {
		val unten = start
		val oben = ende?.takeIf { unten != null && it.meter > unten.meter } ?: gipfel
		start = null
		gipfel = null
		val letzter = fenster.lastOrNull()
		fenster.clear()
		letzter?.let { fenster += it }
		if (unten == null || oben == null) return
		val laenge = oben.meter - unten.meter
		val gewinn = oben.hoehe - unten.hoehe
		if (laenge < 500 || gewinn < 25 || gewinn / laenge < 0.03) return
		val zeit = oben.sekunden - unten.sekunden
		gefunden += Touranstieg(laenge.roundToInt(), gewinn.roundToInt(), if (zeit > 30) ((oben.arbeit - unten.arbeit) / zeit).roundToInt() else null)
	}

	// Endet die Fahrt am Berg, zählt er mit
	@Synchronized
	fun ergebnis(): List<Touranstieg> {
		abschliessen()
		return gefunden.toList()
	}

	@Synchronized
	fun bisher(): List<Touranstieg> = gefunden.toList()

	@Synchronized
	fun setzen(anstiege: List<Touranstieg>) {
		gefunden.clear()
		gefunden += anstiege
		fenster.clear()
		start = null
		gipfel = null
	}

	private companion object {
		const val SCHRITT = 25.0
		const val ANLAUF = 500.0
		const val ANFANG = 15.0
		const val ABSTIEG = 10.0
		const val FLACH = 800.0

		// Unter dieser Steigung gilt die Straße als flach
		const val KNICK = 0.015
	}
}

// Sammelt während der Fahrt, was die Zusammenfassung braucht
class Tourrechner {
	private val sucher = Anstiegssucher()
	private var meter = 0.0
	private var millisekunden = 0.0
	private var hoehenmeter = 0.0
	private var autos: Int? = null
	private var schnelle = 0

	fun zaehlen(watt: Double?) = sucher.zaehlen(watt)

	@Synchronized
	fun strecke(neu: Double, hoehe: Double?) {
		meter = max(meter, neu)
		if (hoehe != null && hoehe.isFinite()) sucher.strecke(neu, hoehe)
	}

	@Synchronized
	fun zeit(neu: Double) {
		millisekunden = max(millisekunden, neu)
	}

	@Synchronized
	fun hoehenmeter(neu: Double) {
		hoehenmeter = max(hoehenmeter, neu)
	}

	@Synchronized
	fun radar(zaehlung: Radarzaehlung) {
		if (!zaehlung.da) return
		autos = (autos ?: 0) + zaehlung.autos
		schnelle += zaehlung.schnelle
	}

	// Sehr kurze Fahrten, zum Beispiel zum Ausprobieren, zählen nicht
	@Synchronized
	fun auswerten(zonen: List<Int>): Tour? {
		if (meter < 2_000 || millisekunden < 5 * 60_000) return null
		return Tour(meter.roundToInt(), (millisekunden / 1000).roundToInt(), hoehenmeter.roundToInt(), zonen, sucher.ergebnis(), autos, schnelle)
	}

	@Synchronized
	fun loeschen() = lesen(null)

	@Synchronized
	fun text(): String = Tour(meter.roundToInt(), (millisekunden / 1000).roundToInt(), hoehenmeter.roundToInt(), emptyList(), sucher.bisher(), autos, schnelle).text()

	@Synchronized
	fun lesen(text: String?) {
		val stand = Tour.lesen(text) ?: Tour(0, 0, 0)
		meter = stand.meter.toDouble()
		millisekunden = stand.sekunden * 1000.0
		hoehenmeter = stand.hoehenmeter.toDouble()
		autos = stand.autos
		schnelle = stand.schnelle
		sucher.setzen(stand.anstiege)
	}
}

// Bewahrt die letzte Tour und den Schnitt der fünf davor auf
object Tourspeicher {
	private const val LETZTE = "letzte"
	private const val VERGLEICH = "vergleich"
	private const val VERLAUF = "verlauf"
	private const val MINDESTENS = 3

	fun merken(context: Context, tour: Tour) {
		val frueher = speicher(context).getString(VERLAUF, null).orEmpty().split('|').mapNotNull { Tour.lesen(it) }
		val schnitt = frueher.takeIf { it.size >= MINDESTENS }?.let { alle -> Tour(alle.map { it.meter }.average().roundToInt(), alle.map { it.sekunden }.average().roundToInt(), alle.map { it.hoehenmeter }.average().roundToInt()) }
		speicher(context).edit()
			.putString(LETZTE, tour.text())
			.putString(VERGLEICH, schnitt?.text())
			.putString(VERLAUF, (frueher + tour.copy(zonen = emptyList(), anstiege = emptyList())).takeLast(5).joinToString("|") { it.text() })
			.apply()
	}

	fun letzte(context: Context): Tour? = Tour.lesen(speicher(context).getString(LETZTE, null))

	fun vergleich(context: Context): Tour? = Tour.lesen(speicher(context).getString(VERGLEICH, null))

	private fun speicher(context: Context) = context.getSharedPreferences("tour", Context.MODE_PRIVATE)
}

object Tourbild {
	private val KACHEL = Color.rgb(0x1F, 0x23, 0x26)
	private val NEBEN = Color.rgb(0xB8, 0xC0, 0xC6)
	private val MEHR = Color.rgb(0x4A, 0xDE, 0x80)
	private const val ANSTIEGE = 3

	fun dauer(sekunden: Int): String = String.format(Locale.ROOT, "%d:%02d", sekunden / 3600, sekunden / 60 % 60)

	private fun mitZeichen(wert: Double, text: String): String = (if (wert > 0) "+" else if (wert < 0) "−" else "±") + text

	fun zeichnen(context: Context, tour: Tour, schnitt: Tour?): Bitmap {
		val maler = Maler(context, true, 1f)
		// Die größten Anstiege in der Reihenfolge der Fahrt
		val groesste = tour.anstiege.sortedByDescending { it.hoehenmeter }.take(ANSTIEGE)
		val anstiege = tour.anstiege.filter { it in groesste }.take(ANSTIEGE)
		val mitWatt = tour.zonen.sum() > 60
		val hoehe = 262f + (if (mitWatt) 106f else 0f) + (if (anstiege.isEmpty()) 0f else 46f + anstiege.size * 62f) + (if (tour.autos == null) 0f else 108f) + (if (schnitt == null) 0f else 40f)
		return maler.bild(440f, hoehe, Color.BLACK) {
			val km = tour.meter / 1000.0
			kachel(maler, 0f, 0f, R.drawable.ic_route, "km", Format.dezimal(km), schnitt?.let { runden(km - it.meter / 1000.0, false) })
			kachel(maler, 224f, 0f, R.drawable.ic_clock, "Std.", dauer(tour.sekunden), schnitt?.let { (tour.sekunden - it.sekunden) / 60 }?.let { it.toDouble() to "${abs(it)} min" })
			kachel(maler, 0f, 130f, R.drawable.ic_gauge, "km/h", Format.dezimal(tour.kmh), schnitt?.let { runden(tour.kmh - it.kmh, true) })
			kachel(maler, 224f, 130f, R.drawable.ic_trending_up, "Hm", tour.hoehenmeter.toString(), schnitt?.let { tour.hoehenmeter - it.hoehenmeter }?.let { it.toDouble() to "${abs(it)}" })
			var y = 252f
			if (mitWatt) {
				titel(maler, "Watt-Zonen in %", y)
				zonen(maler, tour.zonen, y + 48f)
				y += 106f
			}
			if (anstiege.isNotEmpty()) {
				titel(maler, if (tour.anstiege.size > anstiege.size) "Anstiege, die größten von ${tour.anstiege.size}" else "Anstiege", y)
				for ((index, anstieg) in anstiege.withIndex()) {
					val rechts = anstieg.watt?.let { "Ø $it W" } ?: "Ø ${Format.dezimal(anstieg.hoehenmeter * 100.0 / anstieg.meter)} %"
					zeile(maler, y + 48f + index * 62f, R.drawable.ic_mountain, NEBEN, "${Format.kilometer(anstieg.meter.toDouble())} km · ${anstieg.hoehenmeter} Hm", rechts)
				}
				y += 46f + anstiege.size * 62f
			}
			if (tour.autos != null) {
				titel(maler, "Verkehr", y)
				zeile(maler, y + 48f, R.drawable.ic_car_filled, Farbstil.RADAR_GELB, if (tour.autos == 1) "1 Auto" else "${tour.autos} Autos", "${tour.schnelle} schnell")
				maler.symbol(this, R.drawable.ic_car_filled, 424f - maler.breite("${tour.schnelle} schnell", 25f) - 26f, y + 76f, 32f, Farbstil.RADAR_ROT)
				y += 108f
			}
			if (schnitt != null) maler.wort(this, "Im Vergleich zum Schnitt der Touren davor", 0f, y + 32f, 22f, NEBEN, false, 440f, Paint.Align.LEFT)
		}
	}

	private fun runden(wert: Double, genau: Boolean): Pair<Double, String> {
		val neu = if (genau) (wert * 10).roundToInt() / 10.0 else wert.roundToInt().toDouble()
		return neu to if (genau) Format.dezimal(abs(neu)) else abs(neu).roundToInt().toString()
	}

	private fun Canvas.titel(maler: Maler, text: String, y: Float) = maler.wort(this, text, 0f, y + 38f, 26f, Color.WHITE, maxBreite = 440f, lage = Paint.Align.LEFT)

	private fun Canvas.kachel(maler: Maler, x: Float, y: Float, symbol: Int, einheit: String, wert: String, unterschied: Pair<Double, String>?) {
		maler.kasten(this, x, y, 216f, 122f, KACHEL, 12f)
		maler.symbol(this, symbol, x + 30f, y + 28f, 30f, NEBEN)
		maler.wort(this, einheit, x + 54f, y + 37f, 23f, NEBEN, lage = Paint.Align.LEFT)
		maler.zahl(this, wert, x + 18f, y + 104f, 56f, Color.WHITE, 184f, Paint.Align.LEFT)
		unterschied?.let { (zahl, text) ->
			val farbe = if (zahl > 0) MEHR else if (zahl < 0) Farbstil.ORANGE else NEBEN
			maler.wort(this, mitZeichen(zahl, text), x + 204f, y + 37f, 25f, farbe, maxBreite = 98f, lage = Paint.Align.RIGHT)
		}
	}

	private fun Canvas.zeile(maler: Maler, y: Float, symbol: Int, farbe: Int, links: String, rechts: String) {
		maler.kasten(this, 0f, y, 440f, 56f, KACHEL, 10f)
		maler.symbol(this, symbol, 28f, y + 28f, 32f, farbe)
		maler.wort(this, links, 56f, y + 37f, 25f, Color.WHITE, maxBreite = 250f, lage = Paint.Align.LEFT)
		maler.wort(this, rechts, 424f, y + 37f, 25f, Color.WHITE, maxBreite = 120f, lage = Paint.Align.RIGHT)
	}

	private fun Canvas.zonen(maler: Maler, sekunden: List<Int>, y: Float) {
		val summe = sekunden.sum().toFloat()
		var x = 0f
		for ((zone, wert) in sekunden.withIndex()) {
			val breite = 440f * wert / summe
			if (breite < 1f) continue
			val farbe = Farbstil.zone(zone, sekunden.size)
			maler.kasten(this, x, y, max(breite - 3f, 2f), 50f, farbe, 5f)
			if (breite > 36f) maler.wort(this, (wert * 100 / summe).roundToInt().toString(), x + breite / 2 - 1.5f, y + 34f, 23f, if (zone == 0) Color.BLACK else Farbstil.auf(farbe))
			x += breite
		}
	}
}
