/*
 * Datei: Oeffnungszeiten.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 16:23
 */
package de.feldermaus.karooapp

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

enum class Zeitton {
	GRAU,
	GRUEN,
	ORANGE,
	ROT,
}

// offen ist die Lage bei der voraussichtlichen Ankunft, null heißt unbekannt
data class Zeitangabe(val text: String, val ton: Zeitton, val offen: Boolean?)

// Liest die üblichen Formen der OpenStreetMap-Öffnungszeiten, alles andere gilt als unbekannt
object Oeffnungszeiten {
	private val TAGE = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
	private const val FEIERTAG = 7
	private const val TAG = 24 * 60
	private val UNBEKANNT = Zeitangabe("Zeiten unbekannt", Zeitton.GRAU, null)
	private val REGEL = Regex("^([A-Z][A-Za-z,-]*)?\\s*([0-9:,-]+|off|closed)$")
	private val SPANNE = Regex("^(\\d{1,2}):(\\d{2})-(\\d{1,2}):(\\d{2})$")

	// Minuten je Wochentag ab Montag, der achte Eintrag sind Feiertage, null heißt nicht angegeben
	private fun lesen(text: String): List<List<IntRange>?>? {
		if (text.trim() == "24/7") return List(FEIERTAG + 1) { listOf(0..TAG) }
		val woche = MutableList<List<IntRange>?>(FEIERTAG + 1) { null }
		val sauber = text.trim().trimEnd(';').replace(Regex("\\s*([,-])\\s*"), "$1")
		for (gruppe in sauber.split(';')) {
			// Nach einer Uhrzeit beginnt ein Tag eine weitere Regel, die nur ergänzt
			gruppe.split(Regex("(?<=\\d),(?=[A-Z])")).forEachIndexed { index, teil ->
				val treffer = REGEL.find(teil.trim()) ?: return null
				val tage = tage(treffer.groupValues[1]) ?: return null
				val zeiten = zeiten(treffer.groupValues[2]) ?: return null
				for (tag in tage) woche[tag] = if (index > 0) woche[tag].orEmpty() + zeiten else zeiten
			}
		}
		return woche
	}

	private fun tage(text: String): List<Int>? {
		if (text.isEmpty()) return (0 until FEIERTAG).toList()
		return text.split(',').flatMap { teil ->
			if (teil == "PH") return@flatMap listOf(FEIERTAG)
			val grenzen = teil.split('-').map { TAGE.indexOf(it) }
			if (grenzen.size > 2 || grenzen.any { it < 0 }) return null
			val von = grenzen.first()
			(0..(grenzen.last() - von + 7) % 7).map { (von + it) % 7 }
		}
	}

	private fun zeiten(text: String): List<IntRange>? {
		if (text == "off" || text == "closed") return emptyList()
		return text.split(',').map { teil ->
			val zahlen = SPANNE.find(teil)?.groupValues?.drop(1)?.map { it.toInt() } ?: return null
			val von = zahlen[0] * 60 + zahlen[1]
			val bis = zahlen[2] * 60 + zahlen[3]
			if (von > TAG || bis > 2 * TAG) return null
			// Über Mitternacht hinaus
			von..if (bis <= von) bis + TAG else bis
		}
	}

	// ankunft in Minuten ab jetzt
	fun angabe(text: String, jetzt: Calendar, ankunft: Int): Zeitangabe {
		val woche = lesen(text) ?: return UNBEKANNT
		if (woche.all { it == listOf(0..TAG) }) return Zeitangabe("immer offen", Zeitton.GRUEN, true)
		val spannen = (-1..1).flatMap { versatz ->
			val tag = (jetzt.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, versatz) }
			val zeiten = if (feiertag(tag)) woche[FEIERTAG] else woche[(tag.get(Calendar.DAY_OF_WEEK) + 5) % 7].orEmpty()
			// Ohne Angabe zum Feiertag lässt sich heute nichts sagen
			if (zeiten == null && versatz == 0) return UNBEKANNT
			zeiten.orEmpty().map { it.first + versatz * TAG..it.last + versatz * TAG }
		}.sortedBy { it.first }
		val minute = jetzt.get(Calendar.HOUR_OF_DAY) * 60 + jetzt.get(Calendar.MINUTE)
		val offen = spannen.filter { minute >= it.first && minute < it.last }.maxByOrNull { it.last }
		if (offen == null) {
			val naechste = spannen.firstOrNull { it.first > minute && it.first < TAG } ?: return Zeitangabe("geschlossen", Zeitton.ROT, false)
			val rechtzeitig = naechste.first <= minute + ankunft && minute + ankunft < naechste.last
			return Zeitangabe("öffnet um ${uhr(naechste.first)}", if (rechtzeitig) Zeitton.GRUEN else Zeitton.ROT, rechtzeitig)
		}
		// Direkt anschließende Zeiten über Mitternacht gehören zusammen
		var ende = offen.last
		for (spanne in spannen) if (spanne.first <= ende && spanne.last > ende) ende = spanne.last
		val rest = ende - minute
		return when {
			rest > ankunft + 10 && rest > 30 -> Zeitangabe("offen bis ${uhr(ende)}", Zeitton.GRUEN, true)
			rest <= 60 -> Zeitangabe("noch ${(rest + 4) / 5 * 5} min offen", Zeitton.ORANGE, rest > ankunft)
			else -> Zeitangabe("schließt um ${uhr(ende)}", Zeitton.ORANGE, rest > ankunft)
		}
	}

	// Zeiten von heute, zum Beispiel „6:30–12:00, 14:00–18:00“; null, wenn unbekannt
	fun heute(text: String, jetzt: Calendar): String? {
		val woche = lesen(text) ?: return null
		val zeiten = if (feiertag(jetzt)) woche[FEIERTAG] else woche[(jetzt.get(Calendar.DAY_OF_WEEK) + 5) % 7]
		zeiten ?: return null
		if (zeiten.isEmpty()) return "geschlossen"
		if (zeiten == listOf(0..TAG)) return "ganztägig"
		return zeiten.joinToString(", ") { "${uhr(it.first)}–${uhr(it.last)}" }
	}

	private fun uhr(minute: Int): String = String.format(Locale.ROOT, "%d:%02d", minute / 60 % 24, minute % 60)

	// Feiertage in Nordrhein-Westfalen
	fun feiertag(tag: Calendar): Boolean {
		val datum = (tag.get(Calendar.MONTH) + 1) * 100 + tag.get(Calendar.DAY_OF_MONTH)
		if (datum in FEST) return true
		val jahr = tag.get(Calendar.YEAR)
		val a = jahr % 19
		val b = jahr / 100
		val c = jahr % 100
		val d = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
		val e = (32 + 2 * (b % 4) + 2 * (c / 4) - d - c % 4) % 7
		val f = d + e - 7 * ((a + 11 * d + 22 * e) / 451) + 114
		val ostern = GregorianCalendar(jahr, f / 31 - 1, f % 31 + 1)
		return tag.get(Calendar.DAY_OF_YEAR) - ostern.get(Calendar.DAY_OF_YEAR) in BEWEGLICH
	}

	private val FEST = setOf(101, 501, 1003, 1101, 1225, 1226)

	// Karfreitag, Ostern, Himmelfahrt, Pfingsten und Fronleichnam, gezählt ab Ostersonntag
	private val BEWEGLICH = setOf(-2, 0, 1, 39, 49, 50, 60)
}
