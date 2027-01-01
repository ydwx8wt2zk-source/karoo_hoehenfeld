/*
 * Datei: Landschaft.kt
 * Version: 1.0.0
 * Geändert: 01.01.2027 16:18
 */
package de.feldermaus.karooapp

import android.content.Context
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Ein Anstieg im gezeigten Stück; von und bis sind Anteile der Breite
data class Landberg(val von: Float, val bis: Float, val titel: String, val zeile: String, val steigung: Double, val geschaetzt: Boolean)

// Ein Halt im gezeigten Stück, stelle als Anteil der Breite; ohne Route die Luftlinie mit Richtung
data class Landhalt(val sorte: Haltesorte, val meter: Double, val stelle: Float?, val richtung: Int?)

// Das Streckenprofil unten auf der neuen Seite: mit Route die nächsten Kilometer, ohne Route die letzten und eine Schätzung voraus
data class Landschaft(
	val route: Boolean,
	val hoehen: List<Int>,
	val voraus: List<Int>,
	val bisMeter: Double,
	val zurueckMeter: Double,
	val berg: Landberg?,
	val halte: List<Landhalt>,
	val dunkel: Float?,
	val dunkelUhr: String?,
	val regenMin: Int?,
) {
	companion object {
		private const val VORAUS = 10_000.0
		private const val PUNKTE = 40

		fun stand(context: Context, jetzt: Long, schnitt: Double?): Landschaft? = mitRoute(context, jetzt, schnitt) ?: ohneRoute(context, jetzt)

		private fun mitRoute(context: Context, jetzt: Long, schnitt: Double?): Landschaft? {
			val (strecke, stelle) = Abbiegen.strecke() ?: return null
			val position = stelle ?: return null
			val punkte = Abbiegen.hoehen().takeIf { it.size >= 2 } ?: return null
			val bis = min(VORAUS, strecke.laenge - position).takeIf { it > 300 } ?: return null
			val hoehen = (0..PUNKTE).map { Profil.hoehe(punkte, position + bis * it / PUNKTE).roundToInt() }
			val alle = Abbiegen.anstiege().filter { it.start < strecke.laenge }.sortedBy { it.start }
			val berg = alle.withIndex().firstOrNull { it.value.start + it.value.laenge > position && it.value.start < position + bis }?.let { (index, anstieg) ->
				val von = ((anstieg.start - position) / bis).toFloat().coerceIn(0f, 1f)
				val ende = ((anstieg.start + anstieg.laenge - position) / bis).toFloat().coerceIn(0f, 1f)
				val steigung = anstieg.hoehenmeter / anstieg.laenge * 100
				val drin = anstieg.start <= position
				val restMeter = if (drin) anstieg.start + anstieg.laenge - position else anstieg.laenge
				val restHm = if (drin) (anstieg.hoehenmeter * restMeter / anstieg.laenge).roundToInt() else anstieg.hoehenmeter.roundToInt()
				val zeile = (if (drin) "noch " else "in ${Format.kilometer(anstieg.start - position)} km · ") + "${Format.kilometer(restMeter)} km · $restHm Hm"
				Landberg(von, ende, "ANSTIEG ${index + 1}/${alle.size} · Ø ${Format.dezimal(steigung)} %", zeile, steigung, false)
			}
			val halt = Halte.stand(context, 1).halte.firstOrNull()?.takeIf { it.meter < bis }?.let { Landhalt(it.ort.sorte, it.meter, (it.meter / bis).toFloat(), null) }
			val (dunkel, uhr) = dunkel(jetzt, bis, schnitt)
			return Landschaft(true, hoehen, emptyList(), bis, 0.0, berg, listOfNotNull(halt), dunkel, uhr, Regenstreifen.beginn(jetzt)?.takeIf { it <= 60 })
		}

		private fun ohneRoute(context: Context, jetzt: Long): Landschaft? {
			val verlauf = Fahrtverlauf.hoehenbild() ?: return null
			val schritt = verlauf.abstand ?: return null
			val anzahl = (VORAUS / schritt).roundToInt().coerceAtMost(verlauf.hoehen.size)
			val hoehen = verlauf.hoehen.takeLast(anzahl)
			val voraus = Anstiegsschaetzung.voraus.orEmpty()
			val berg = Anstiegsschaetzung.aktuell(Standort.ort)?.let { anstieg ->
				val gesamt = max(1, voraus.size - 1) * Wegschaetzung.SCHRITT
				val von = (anstieg.meter / gesamt).toFloat().coerceIn(0f, 1f)
				val bis = ((anstieg.meter + (anstieg.verlauf.size - 1) * Wegschaetzung.SCHRITT) / gesamt).toFloat().coerceIn(0f, 1f)
				Landberg(von, bis, "MÖGLICHER ANSTIEG ?", "in ${Format.kilometer(anstieg.meter)} km · ~${anstieg.hoehenmeter} Hm · Ø ${Format.dezimal(anstieg.steigung)} %", anstieg.steigung, true)
			}
			val halte = Halte.stand(context, 3).halte.map { Landhalt(it.ort.sorte, it.meter, null, it.richtung) }
			val (_, uhr) = dunkel(jetzt, 0.0, null)
			return Landschaft(false, hoehen, voraus, max(1, voraus.size - 1) * Wegschaetzung.SCHRITT, (hoehen.size - 1) * schritt, berg, halte, null, uhr, Regenstreifen.beginn(jetzt)?.takeIf { it <= 60 })
		}

		// Stelle im Stück, an der es dunkel wird (aus dem Schnitt der letzten Minuten), und die Uhrzeit
		private fun dunkel(jetzt: Long, bis: Double, schnitt: Double?): Pair<Float?, String?> {
			val ort = Standort.ort ?: return null to null
			val untergang = Sonnenuntergang.berechnen(jetzt, ort.first, ort.second) ?: return null to null
			if (untergang < jetzt) return null to null
			val uhr = java.util.Calendar.getInstance().apply { timeInMillis = untergang }.let { "%d:%02d".format(it.get(java.util.Calendar.HOUR_OF_DAY), it.get(java.util.Calendar.MINUTE)) }
			val tempo = schnitt?.takeIf { it > 1 } ?: return null to uhr
			val meter = (untergang - jetzt) / 1000.0 * tempo
			return (if (bis > 0 && meter < bis) (meter / bis).toFloat() else null) to uhr
		}

		val VORSCHAU_ROUTE = Landschaft(
			true, listOf(120, 121, 123, 122, 128, 146, 170, 192, 212, 228, 236, 232, 216, 196, 180, 172, 168, 170, 180, 192, 200, 204, 200, 192, 184).let { kurz -> (0..PUNKTE).map { kurz[it * (kurz.size - 1) / PUNKTE] } }, emptyList(), 10_000.0, 0.0,
			Landberg(0.16f, 0.42f, "ANSTIEG 1/2 · Ø 8.4 %", "noch 1.2 km · 86 Hm", 8.4, false),
			listOf(Landhalt(Haltesorte.CAFE, 5_800.0, 0.58f, null)), 0.92f, "16:40", 20,
		)

		val VORSCHAU_OHNE = Landschaft(
			false, listOf(152, 150, 147, 145, 146, 150, 155, 158, 156, 152, 148, 144, 142, 140, 138, 138, 139, 140, 140, 141, 140), listOf(140, 141, 142, 146, 153, 161, 168, 172, 173, 172, 171, 170, 169, 170, 171, 171, 170, 169, 168, 168, 167, 166, 166, 165, 165, 165, 164, 164, 164, 164, 164), 3_000.0, 10_000.0,
			Landberg(0.1f, 0.3f, "MÖGLICHER ANSTIEG ?", "in 0.3 km · ~33 Hm · Ø 5.5 %", 5.5, true),
			listOf(Landhalt(Haltesorte.CAFE, 400.0, null, 35), Landhalt(Haltesorte.WASSER, 900.0, null, 110), Landhalt(Haltesorte.BAECKER, 1_600.0, null, -60)), null, "16:40", null,
		)
	}
}
