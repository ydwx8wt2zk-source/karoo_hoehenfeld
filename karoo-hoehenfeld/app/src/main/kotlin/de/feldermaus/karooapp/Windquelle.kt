/*
 * Datei: Windquelle.kt
 * Version: 1.0.0
 * Geändert: 01.01.2027 15:48
 */
package de.feldermaus.karooapp

import android.os.Handler
import android.os.Looper
import io.hammerhead.karooext.KarooSystemService
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

// Wind in einem 15-Minuten-Abschnitt von Open-Meteo; herkunft in Grad, aus der der Wind kommt
data class Windpunkt(val zeit: Long, val staerke: Double, val boeen: Double, val herkunft: Double)

// Wind aus der eigenen Wetterabfrage; Headwind gilt nur noch als Rückfall, solange eigene Werte fehlen
object Windquelle {
	const val RELATIV = "headwind"
	const val STAERKE = "windSpeed"
	const val BOEEN = "windGusts"
	const val HERKUNFT = "windDirection"
	private const val GUELTIG_MS = 30 * 60_000L
	private const val RUECKFALL_MS = 10_000L
	private const val TAKT_MS = 1_000L

	@Volatile
	private var punkte: Pair<Long, List<Windpunkt>>? = null

	private val rueckfall = ConcurrentHashMap<String, Pair<Long, Double?>>()
	private val abnehmer = ConcurrentHashMap<String, Pair<String, (Double?) -> Unit>>()
	private val haupt by lazy { Handler(Looper.getMainLooper()) }
	private var laeuft = false

	private val takt = object : Runnable {
		override fun run() {
			val jetzt = System.currentTimeMillis()
			for ((feld, beiWert) in abnehmer.values) beiWert(wert(feld, jetzt))
			if (abnehmer.isEmpty()) laeuft = false else haupt.postDelayed(this, TAKT_MS)
		}
	}

	fun merken(jetzt: Long, neu: List<Windpunkt>?) {
		if (!neu.isNullOrEmpty()) punkte = jetzt to neu
	}

	// Aus der Antwort von Open-Meteo (minutely_15 mit Windrichtung)
	fun lesen(text: String): List<Windpunkt>? = try {
		val daten = JSONObject(text).getJSONObject("minutely_15")
		val zeiten = daten.getJSONArray("time")
		val staerke = daten.getJSONArray("wind_speed_10m")
		val boeen = daten.getJSONArray("wind_gusts_10m")
		val richtung = daten.getJSONArray("wind_direction_10m")
		(0 until zeiten.length()).mapNotNull { i ->
			if (staerke.isNull(i) || richtung.isNull(i)) null else Windpunkt(zeiten.getLong(i) * 1000, staerke.getDouble(i), if (boeen.isNull(i)) staerke.getDouble(i) else boeen.getDouble(i), richtung.getDouble(i))
		}.takeIf { it.isNotEmpty() }
	} catch (e: Exception) {
		null
	}

	// Eigener Wert, sonst der von Headwind, solange der frisch ist
	fun wert(feld: String, jetzt: Long): Double? = eigen(feld, jetzt) ?: rueckfall[feld]?.takeIf { jetzt - it.first < RUECKFALL_MS }?.second

	private fun eigen(feld: String, jetzt: Long): Double? {
		val (abgerufen, liste) = punkte ?: return null
		if (jetzt - abgerufen > GUELTIG_MS) return null
		val punkt = liste.lastOrNull { it.zeit <= jetzt } ?: liste.first()
		return when (feld) {
			STAERKE -> punkt.staerke
			BOEEN -> punkt.boeen
			HERKUNFT -> punkt.herkunft
			RELATIV -> Standort.kurs?.let { (punkt.herkunft - it + 360) % 360 }
			else -> null
		}
	}

	fun rueckfall(feld: String, wert: Double?) {
		rueckfall[feld] = System.currentTimeMillis() to wert
	}

	fun anmelden(id: String, feld: String, beiWert: (Double?) -> Unit) {
		abnehmer[id] = feld to beiWert
		haupt.post {
			if (!laeuft) {
				laeuft = true
				haupt.post(takt)
			}
		}
	}

	fun abmelden(id: String) {
		abnehmer.remove(id)
	}
}

// Meldet jede Sekunde den Wind; Headwind liefert nur noch den Rückfall
fun KarooSystemService.wind(feld: String, beiWert: (Double?) -> Unit): String {
	val id = headwind(feld) { Windquelle.rueckfall(feld, it) }
	Windquelle.anmelden(id, feld, beiWert)
	return id
}

// Für Abos, die auch Wind enthalten können
fun KarooSystemService.abmelden(id: String) {
	Windquelle.abmelden(id)
	removeConsumer(id)
}
