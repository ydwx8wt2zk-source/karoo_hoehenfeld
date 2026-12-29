/*
 * Datei: AntLaborKern.kt
 * Version: 1.1.0
 * Geändert: 29.12.2026 16:20
 */
package de.fulland.hoehenfeld

// Grundlagen des ANT+-Diagnoselabors ohne Android-Abhängigkeiten, damit sie sich prüfen lassen

enum class Labormodus(val text: String, val antLicht: Boolean, val antRadar: Boolean, val bleRadar: Boolean) {
	LICHT("Nur ANT+-Licht", true, false, false),
	RADAR_LICHT("ANT+-Radar und ANT+-Licht", true, true, false),
	BLE_RADAR_LICHT("BLE-Radar und ANT+-Licht", true, false, true),
	RADAR("Nur ANT+-Radar", false, true, false),
	BLE_RADAR("Nur BLE-Radar", false, false, true),
}

enum class Laborkanaltyp(val text: String) {
	SLAVE("Bidirektional Slave"),
	SHARED_SLAVE("Geteilt bidirektional Slave"),
	NUR_EMPFANG("Slave nur Empfang"),
}

enum class Laborreihenfolge(val text: String) {
	LICHT_ZUERST("Licht zuerst"),
	RADAR_ZUERST("Radar zuerst"),
}

data class Laboreinstellung(
	val modus: Labormodus = Labormodus.LICHT,
	val nummer: Int = 3253,
	val sendeart: Int = 0x85,
	val lichtTyp: Int = 35,
	val radarTyp: Int = 40,
	val controller: Int = 0x4B,
	val kanaltyp: Laborkanaltyp = Laborkanaltyp.SLAVE,
	val frequenz: Int = 57,
	val periode: Int = 4084,
	val reihenfolge: Laborreihenfolge = Laborreihenfolge.LICHT_ZUERST,
	val verzoegerungMs: Int = 1500,
	val autoAnmeldung: Boolean = false,
	val bestaetigt: Boolean = true,
	val wiederholungen: Int = 1,
	val abstandMs: Int = 250,
) {
	// Prüft die Grenzen der Funkwerte, gibt den ersten Fehler zurück
	fun fehler(): String? = when {
		nummer !in 0..0xFFFF -> "Gerätenummer 0–65535"
		sendeart !in 0..0xFF -> "Transmission Type 0x00–0xFF"
		lichtTyp !in 0..127 || radarTyp !in 0..127 -> "Gerätetyp 0–127"
		controller !in 0..0xFF -> "Controller-ID 0x00–0xFF"
		frequenz !in 0..124 -> "Frequenz 0–124"
		periode !in 1..65535 -> "Kanalperiode 1–65535"
		verzoegerungMs !in 0..60_000 -> "Verzögerung 0–60000 ms"
		wiederholungen !in 1..50 -> "Wiederholungen 1–50"
		abstandMs !in 0..10_000 -> "Abstand 0–10000 ms"
		else -> null
	}
}

// Ein Schritt einer Befehlsfolge: Daten senden oder warten
sealed class Laborschritt {
	data class Senden(val daten: ByteArray, val bestaetigt: Boolean?, val kanal: String?) : Laborschritt()
	data class Warten(val ms: Int) : Laborschritt()
}

object Laborhex {
	// „34 00 20 01 4B 10 01 FF“, auch mit 0x, Kommas oder ohne Abstände
	fun lesen(text: String): ByteArray? {
		val rein = text.replace("0x", " ", ignoreCase = true).replace(Regex("[,;:]"), " ").trim()
		if (rein.isEmpty()) return null
		val teile = if (rein.contains(Regex("\\s"))) rein.split(Regex("\\s+")) else rein.chunked(2)
		if (teile.size != 8) return null
		val daten = ByteArray(8)
		for (i in 0 until 8) {
			val wert = teile[i].toIntOrNull(16) ?: return null
			if (wert !in 0..0xFF) return null
			daten[i] = wert.toByte()
		}
		return daten
	}

	fun zahl(text: String): Int? {
		val t = text.trim()
		return if (t.startsWith("0x", ignoreCase = true)) t.substring(2).toIntOrNull(16) else t.toIntOrNull()
	}

	fun text(d: ByteArray) = d.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

	// Befehlsfolge, eine Zeile je Schritt: „warte 500“ oder 8 Bytes, wahlweise mit „A:“/„B:“ (Acknowledged/Broadcast)
	// und „L:“/„R:“ (Licht-/Radarkanal) davor. Leere Zeilen und # Kommentare zählen nicht.
	fun folge(text: String): Pair<List<Laborschritt>, String?> {
		val schritte = mutableListOf<Laborschritt>()
		text.lines().forEachIndexed { nr, roh ->
			var zeile = roh.substringBefore("#").trim()
			if (zeile.isEmpty()) return@forEachIndexed
			Regex("^warte\\s+(\\d+)", RegexOption.IGNORE_CASE).find(zeile)?.let {
				schritte += Laborschritt.Warten(it.groupValues[1].toInt().coerceAtMost(60_000))
				return@forEachIndexed
			}
			var art: Boolean? = null
			var kanal: String? = null
			while (zeile.length > 2 && zeile[1] == ':') {
				when (zeile[0].uppercaseChar()) {
					'A' -> art = true
					'B' -> art = false
					'L' -> kanal = "Licht"
					'R' -> kanal = "Radar"
					else -> return emptyList<Laborschritt>() to "Zeile ${nr + 1}: unbekannte Vorsilbe"
				}
				zeile = zeile.substring(2).trim()
			}
			val daten = lesen(zeile) ?: return emptyList<Laborschritt>() to "Zeile ${nr + 1}: keine 8 Bytes"
			schritte += Laborschritt.Senden(daten, art, kanal)
		}
		return schritte to null
	}
}

// Fertige Befehle zum Einsetzen ins Eingabefeld
object Laborvorlagen {
	fun anmelden(e: Laboreinstellung, lichtArt: Int) = byteArrayOf(
		33, 1, 0xFF.toByte(), e.controller.toByte(), ((lichtArt and 7) shl 5).toByte(),
		(e.nummer and 0xFF).toByte(), ((e.nummer shr 8) and 0xFF).toByte(), e.sendeart.toByte(),
	)

	fun schalten(e: Laboreinstellung, index: Int, lichtArt: Int, folge: Int, an: Boolean, modus: Int) = byteArrayOf(
		34, index.toByte(), ((lichtArt and 0xF) shl 4).toByte(), folge.toByte(), e.controller.toByte(), 0x10,
		(if (an) (modus and 0x3F) shl 2 else 1).toByte(), 0xFF.toByte(),
	)

	// Anmeldung wie Laser Fields (Lars Erich): als Hauptlicht 1 ohne Nebenlichter, Kanalart 6 = geteilter Kanal statt 5 = eigener Kanal
	fun laserAnmelden(e: Laboreinstellung, sendeart: Int) = byteArrayOf(
		33, 1, 0, e.controller.toByte(), 0x40,
		(e.nummer and 0xFF).toByte(), ((e.nummer shr 8) and 0xFF).toByte(), ((sendeart and 0xF0) or 6).toByte(),
	)

	// Licht 1 schalten: an mit der zuletzt gesehenen Dauerlicht-Stufe und normalem Strahl, aus mit Strahl aus
	fun laserSchalten(e: Laboreinstellung, folge: Int, an: Boolean, dauerStufe: Int) = byteArrayOf(
		34, 1, 0x20, folge.toByte(), e.controller.toByte(), 0x10,
		(if (an) ((dauerStufe.coerceIn(1, 5)) shl 2) or 2 else 1).toByte(), 0xFF.toByte(),
	)

	// Seite 1 anfordern, hält die Verbindung zum Hauptlicht
	val laserHalten = byteArrayOf(70, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 1, 1, 1)

	fun abmelden(e: Laboreinstellung, index: Int) = byteArrayOf(32, index.toByte(), e.controller.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())

	// Seite 70: bittet um eine bestimmte Seite, n-mal
	fun anfrage(index: Int, seite: Int, mal: Int = 2) = byteArrayOf(70, index.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), mal.toByte(), seite.toByte(), 1)
}

// Übersetzt empfangene und gesendete Seiten in Klartext
object Laborseiten {
	private fun u(d: ByteArray, i: Int) = d[i].toInt() and 0xFF

	fun beschreiben(geraetetyp: Int, d: ByteArray, controller: Int = 0x4B): String {
		if (d.size < 8) return "zu kurz"
		val seite = u(d, 0)
		return when {
			geraetetyp == 40 && (seite == 48 || seite == 49) -> {
				val ziele = Radarseiten.ziele(d).orEmpty()
				"Radar Ziele ${if (seite == 48) "1–4" else "5–8"}: " + (if (ziele.isEmpty()) "keine" else ziele.joinToString(", ") { "${it.meter.toInt()} m" })
			}
			geraetetyp == 40 && seite == 1 -> "Radar Status, Ziele gelöscht ${if (u(d, 7) and 1 == 0) "ja" else "nein"}"
			seite == 1 -> {
				val index = u(d, 1) and 0x3F
				"Licht Zustand: Lichtnummer $index, Typ ${(u(d, 2) shr 2) and 7}, Radar ${if (u(d, 2) and 2 != 0) "ja" else "nein"}, Akkuwarnung ${(u(d, 2) shr 5) and 7}, " +
					"Teillichter ${u(d, 3) and 7}, letzter Befehl/Controller ${u(d, 4)}${if (u(d, 4) == controller) " = unsere ID" else ""}, Modus ${u(d, 6) shr 2}, Fernlicht ${if (u(d, 6) and 2 != 0) "ja" else "nein"}, Helligkeit ${u(d, 7)} %"
			}
			seite == 2 -> "Licht Fähigkeiten: Modi ${(u(d, 2) shr 2) and 0x3F}, Standardmodi-Bits ${"%04X".format(u(d, 5) or (u(d, 6) shl 8))}, Typen-Bits ${"%02X".format(u(d, 7))}"
			seite == 7 -> beschreibeSeite7(d, controller)
			seite == 16 -> "Hersteller der verbundenen Lichter"
			seite == 17 -> "Produkt der verbundenen Lichter"
			seite == 18 -> "Kanal-ID Hauptlicht: Nummer ${u(d, 2) or (u(d, 3) shl 8)}, Sendeart 0x${"%02X".format(u(d, 4))}"
			seite == 32 -> "Abmelden: Lichtnummer ${u(d, 1)}, Controller ${u(d, 2)}"
			seite == 33 -> "Anmelden: Ziel-Lichtnummer ${u(d, 1)}, Nebenlichter ${u(d, 2)}, Controller ${u(d, 3)}, Lichttyp ${u(d, 4) shr 5}, Zustand ${(u(d, 4) shr 3) and 3}, Hauptlicht ${u(d, 5) or (u(d, 6) shl 8)}/0x${"%02X".format(u(d, 7))}"
			seite == 34 -> "Lichteinstellung: Lichtnummer ${u(d, 1)}, Typ ${u(d, 2) shr 4}, Teillicht ${u(d, 2) and 7}${if (u(d, 2) and 8 != 0) " +alle" else ""}, Folge ${u(d, 3)}, Controller ${u(d, 4)}, Strahl ${u(d, 6) and 3}, Modus ${u(d, 6) shr 2}"
			seite == 35 -> "Kanalperiode-Teilung"
			seite == 70 -> "Seitenanfrage: Seite ${u(d, 6)}, ${u(d, 5) and 0x7F}×"
			seite == 80 -> "Hersteller ${u(d, 4) or (u(d, 5) shl 8)}, Hardware ${u(d, 3)}, Modell ${u(d, 6) or (u(d, 7) shl 8)}"
			seite == 81 -> "Produkt: Software ${u(d, 3)}, Seriennummer ${u(d, 4).toLong() or (u(d, 5).toLong() shl 8) or (u(d, 6).toLong() shl 16) or (u(d, 7).toLong() shl 24)}"
			seite == 82 -> "Akku: Status ${(u(d, 7) shr 4) and 7}"
			else -> "Seite $seite"
		}
	}

	// Seite 7 ist im ANT+-Lichtprofil reserviert, also Garmin-eigen. Beobachtet: 07 4B 00 FF FF FF FF FF nach unseren Anmeldeversuchen.
	// Byte 1 trägt die Controller-ID, Byte 2 ist offen (Status, Lichtnummer oder Rückgabe). Die Übersetzung bleibt bewusst vorsichtig.
	fun beschreibeSeite7(d: ByteArray, controller: Int): String {
		val id = u(d, 1)
		val wert = u(d, 2)
		val rest = (3..7).all { u(d, it) == 0xFF }
		return "Seite 7 (Garmin-eigen, nicht im ANT+-Profil): Controller $id${if (id == controller) " = unsere ID" else if (id == 0xFF) " = keiner" else " = fremd"}, Wert $wert" +
			(if (rest) ", Rest leer" else ", Rest ${Laborhex.text(d.copyOfRange(3, 8))}")
	}
}
