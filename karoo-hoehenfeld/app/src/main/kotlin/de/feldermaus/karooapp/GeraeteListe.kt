/*
 * Datei: GeraeteListe.kt
 * Version: 1.6.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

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
	val getrennt: Boolean = false,
)

// Zeigt, ob zu einem Bereich gerade Daten ankommen und von welchem Gerät
data class Verbindung(val aktiv: Boolean, val quelle: String?)

object GeraeteListe {
	private const val AKTUELL_MS = 12 * 60 * 60 * 1000L
	private const val SCHALTWERK = "Schaltwerk"

	// Das Rücklicht der Varia ist aus, wenn das Radar aus ist
	private val VARIA = Regex("\\b(varia|rtl ?\\d*)\\b", RegexOption.IGNORE_CASE)

	private val REIFEN = Regex("t[iy]re", RegexOption.IGNORE_CASE)

	// Nur verbundene Geräte. Ohne Angabe zur Verbindung zählt die letzte Akkumeldung.
	fun lesen(geraete: SavedDevices, jetzt: Long, schaltwerk: Akkustufe?, verbindungen: Map<Bereich, Verbindung> = emptyMap(), getrennt: Set<Bereich> = emptySet(), letzteQuellen: Map<Bereich, String> = emptyMap()): List<GeraeteZeile> {
		val verbunden = nurAktuellesRad(geraete.devices.filter { it.enabled }).groupBy { bereich(it) }.flatMap { (bereich, liste) ->
			val verbindung = verbindungen[bereich]?.takeIf { bereich != Bereich.RADAR_LICHT || liste.any(::istRadar) }
			val sender = liste.filter { istQuelle(it, verbindung?.quelle) }
			when {
				verbindung?.aktiv == false -> if (bereich == Bereich.RADAR_LICHT) liste.filterNot { istRadar(it) || VARIA.containsMatchIn(it.name) }.map { it to false } else emptyList()
				sender.isNotEmpty() -> sender.map { it to true }
				else -> liste.map { it to false }
			}
		}
		val zeilen = verbunden.flatMap { (geraet, sicher) ->
			val bereich = bereich(geraet)
			val teile = geraet.components.orEmpty()
			if (teile.isEmpty()) {
				listOf(zeile(bereich, geraet.name, geraet.details, geraet.details.lastBatteryUpdate, jetzt, sicher))
			} else {
				// Teile eines Rads zählen gemeinsam als aktuell
				val zeit = (teile.values.mapNotNull { it.lastBatteryUpdate } + listOfNotNull(geraet.details.lastBatteryUpdate)).maxOrNull()
				teile.map { (name, detail) -> zeile(bereich, name, detail, zeit, jetzt, sicher) }
			}
		}
		// Meldet ein Rad denselben Hebel mehrfach, bleibt eine Zeile
		val einzeln = zeilen.filter { it.aktuell }.distinctBy { if (it.bereich == Bereich.SCHALTUNG) it.name else it }
		val radare = geraete.devices.filter(::istRadar).map { it.name }
		val streng = einzeln.map { zeile ->
			val stufe = zeile.stufe?.takeIf { zeile.bereich == Bereich.RADAR_LICHT && zeile.name in radare }?.let(AkkuTeile::radarStufe)
			if (stufe == null) zeile else zeile.copy(stufe = stufe, text = stufe.text)
		}
		val abgerissen = getrennt.map { abgerissen(geraete, it, letzteQuellen[it]) }
		return sortieren(mitSchaltwerk(streng, schaltwerk).filterNot { zeile -> abgerissen.any { it.bereich == zeile.bereich && it.name == zeile.name } } + abgerissen)
	}

	// Zeile für ein Gerät, das in dieser Fahrt verbunden war und nicht mehr sendet
	private fun abgerissen(geraete: SavedDevices, bereich: Bereich, quelle: String?): GeraeteZeile {
		val geraet = geraete.devices.firstOrNull { bereich(it) == bereich && istQuelle(it, quelle) }
		val name = if (bereich == Bereich.LEISTUNG || bereich == Bereich.RADAR_LICHT) geraet?.name else null
		val symbol = when (bereich) {
			Bereich.SCHALTUNG -> R.drawable.ic_settings_bolt
			Bereich.LEISTUNG -> R.drawable.ic_bolt
			Bereich.PULS -> R.drawable.ic_heart
			Bereich.RADAR_LICHT -> R.drawable.ic_radar
			Bereich.WEITERE -> R.drawable.ic_access_point
		}
		return GeraeteZeile(bereich, name ?: Verbindungen.name(bereich), symbol, null, false, SeitenAnsicht.GETRENNT, getrennt = true)
	}

	// Stehen mehrere Räder mit AXS in der Nähe, zählt nur das zuletzt gemeldete
	private fun nurAktuellesRad(geraete: List<SavedDevices.SavedDevice>): List<SavedDevices.SavedDevice> {
		val raeder = geraete.filter { bereich(it) == Bereich.SCHALTUNG && it.components.orEmpty().size > 1 }
		if (raeder.size < 2) return geraete
		val aktuell = raeder.maxByOrNull { rad -> rad.components.orEmpty().values.mapNotNull { it.lastBatteryUpdate }.maxOrNull() ?: rad.details.lastBatteryUpdate ?: 0L }
		return geraete.filter { it === aktuell || it !in raeder }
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

	private fun zeile(bereich: Bereich, name: String, detail: SavedDevices.SavedDevice.DeviceDetail, zeit: Long?, jetzt: Long, sicher: Boolean): GeraeteZeile {
		val stufe = detail.lastBattery?.takeIf { it != BatteryStatus.INVALID }?.let { Akkustufe.ausStatus(it.ordinal.toDouble()) }
		val alter = zeit?.let { jetzt - it }
		val aktuell = sicher || (stufe != null && alter != null && alter <= AKTUELL_MS)
		val text = stufe?.text ?: "kein Stand"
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
		Bereich.WEITERE -> if (REIFEN.containsMatchIn(name)) R.drawable.ic_gauge else R.drawable.ic_access_point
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

	private fun istRadar(geraet: SavedDevices.SavedDevice): Boolean = geraet.supportedDataTypes.any { "RADAR" in it }

	// Die Kennung der Datenquelle kann die Gerätekennung ganz oder teilweise enthalten
	private fun istQuelle(geraet: SavedDevices.SavedDevice, quelle: String?): Boolean {
		if (quelle.isNullOrBlank() || geraet.id.isBlank()) return false
		return quelle == geraet.id || geraet.id in quelle || quelle in geraet.id
	}

	private fun istLicht(name: String): Boolean = name.uppercase().split(Regex("[^A-Z]+")).any { it == "LIGHT" || it == "LICHT" }
}
