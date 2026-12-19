/*
 * Datei: GeraeteListe.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 09:38
 */
package de.fulland.hoehenfeld

import io.hammerhead.karooext.models.BatteryStatus
import io.hammerhead.karooext.models.SavedDevices

enum class Bereich(val titel: String) {
	SCHALTUNG("Schaltung"),
	LEISTUNG("Leistung"),
	PULS("Puls"),
	RADAR_LICHT("Radar und Licht"),
	WEITERE("Weitere"),
}

// stufe ist leer, wenn das Gerät noch keinen Akkustand gemeldet hat
data class GeraeteZeile(
	val bereich: Bereich,
	val name: String,
	val symbol: Int,
	val stufe: Akkustufe?,
	val aktuell: Boolean,
	val text: String,
)

object GeraeteListe {
	private const val AKTUELL_MS = 12 * 60 * 60 * 1000L
	private const val STUNDE_MS = 60 * 60 * 1000L
	private const val SCHALTWERK = "Schaltwerk"

	fun lesen(geraete: SavedDevices, jetzt: Long, schaltwerk: Akkustufe?): List<GeraeteZeile> {
		val zeilen = geraete.devices.filter { it.enabled }.flatMap { geraet ->
			val bereich = bereich(geraet)
			val teile = geraet.components.orEmpty()
			if (teile.isEmpty()) {
				listOf(zeile(bereich, geraet.name, geraet.details, geraet.details.lastBatteryUpdate, jetzt))
			} else {
				// Teile eines Rads zählen gemeinsam als aktuell
				val zeit = (teile.values.mapNotNull { it.lastBatteryUpdate } + listOfNotNull(geraet.details.lastBatteryUpdate)).maxOrNull()
				teile.map { (name, detail) -> zeile(bereich, name, detail, zeit, jetzt) }
			}
		}
		return sortieren(mitSchaltwerk(zeilen, schaltwerk))
	}

	// Schwächste Akkus zuerst, länger nicht gemeldete Geräte ans Ende
	fun sortieren(zeilen: List<GeraeteZeile>): List<GeraeteZeile> = zeilen.sortedWith(
		compareBy<GeraeteZeile> { it.bereich }
			.thenBy { !it.aktuell }
			.thenBy { it.stufe == null }
			.thenByDescending { it.stufe?.ordinal ?: 0 }
			.thenBy { it.name },
	)

	// Der laufend übertragene Stand des Schaltwerks geht vor
	private fun mitSchaltwerk(zeilen: List<GeraeteZeile>, stufe: Akkustufe?): List<GeraeteZeile> {
		if (stufe == null) return zeilen
		val live = GeraeteZeile(Bereich.SCHALTUNG, SCHALTWERK, R.drawable.ic_settings_bolt, stufe, true, stufe.text)
		return zeilen.filterNot { it.name == SCHALTWERK && it.aktuell } + live
	}

	private fun zeile(bereich: Bereich, name: String, detail: SavedDevices.SavedDevice.DeviceDetail, zeit: Long?, jetzt: Long): GeraeteZeile {
		val stufe = detail.lastBattery?.takeIf { it != BatteryStatus.INVALID }?.let { Akkustufe.ausStatus(it.ordinal.toDouble()) }
		val alter = zeit?.let { jetzt - it }
		val aktuell = stufe != null && alter != null && alter <= AKTUELL_MS
		val text = when {
			stufe == null -> "kein Stand"
			aktuell -> stufe.text
			alter == null -> "Stand alt"
			alter < 48 * STUNDE_MS -> "vor ${alter / STUNDE_MS} Std."
			else -> "vor ${alter / (24 * STUNDE_MS)} Tagen"
		}
		val teil = AkkuTeile.teil(name, stufe ?: Akkustufe.OK)
		val echterBereich = if (bereich == Bereich.SCHALTUNG && teil.kurzname == "Watt") Bereich.LEISTUNG else bereich
		val anzeige = when (echterBereich) {
			Bereich.SCHALTUNG -> teil.name
			Bereich.PULS -> "Pulsgurt"
			else -> name
		}
		return GeraeteZeile(echterBereich, anzeige, symbol(echterBereich, teil, name), stufe, aktuell, text)
	}

	private fun symbol(bereich: Bereich, teil: AkkuTeil, name: String): Int = when (bereich) {
		Bereich.SCHALTUNG -> when {
			teil.kurzname == "Blip" -> R.drawable.ic_circle_dot
			teil.kurzname?.startsWith("Hebel") == true -> R.drawable.ic_hand_finger
			else -> R.drawable.ic_settings_bolt
		}
		Bereich.LEISTUNG -> R.drawable.ic_bolt
		Bereich.PULS -> R.drawable.ic_heart
		Bereich.RADAR_LICHT -> if (istLicht(name)) R.drawable.ic_bulb else R.drawable.ic_radar
		Bereich.WEITERE -> R.drawable.ic_access_point
	}

	private fun bereich(geraet: SavedDevices.SavedDevice): Bereich {
		val typen = geraet.supportedDataTypes
		val axsTeile = geraet.components.orEmpty().keys.any { AkkuTeile.teil(it, Akkustufe.OK).kurzname != null }
		return when {
			typen.any { "RADAR" in it || "LIGHT" in it } || istLicht(geraet.name) -> Bereich.RADAR_LICHT
			typen.any { "HEART_RATE" in it } -> Bereich.PULS
			typen.any { "SHIFTING" in it } || axsTeile -> Bereich.SCHALTUNG
			typen.any { "POWER" in it } -> Bereich.LEISTUNG
			AkkuTeile.teil(geraet.name, Akkustufe.OK).kurzname != null -> Bereich.SCHALTUNG
			else -> Bereich.WEITERE
		}
	}

	private fun istLicht(name: String): Boolean = name.uppercase().split(Regex("[^A-Z]+")).any { it == "LIGHT" || it == "LICHT" }
}
