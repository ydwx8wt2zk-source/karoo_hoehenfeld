/*
 * Datei: AkkuTeile.kt
 * Version: 1.3.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import io.hammerhead.karooext.models.BatteryStatus
import io.hammerhead.karooext.models.SavedDevices

// kurzname ist leer, wenn das Bauteil nicht erkannt wurde
data class AkkuTeil(val name: String, val kurzname: String?, val rang: Int, val stufe: Akkustufe)

data class AkkuGeraet(val teile: List<AkkuTeil>, val radar: Boolean, val zeit: Long)

object AkkuTeile {
	// Ältere Meldungen stammen vermutlich von einem anderen Rad
	private const val AKTUELL_MS = 12 * 60 * 60 * 1000L
	private const val SCHALTWERK = "Schaltwerk"
	private val AXS_WOERTER = setOf("AXS", "SRAM", "RED", "FORCE", "RIVAL", "APEX", "ETAP", "BLIP", "QUARQ")

	fun lesen(geraete: SavedDevices): List<AkkuGeraet> = geraete.devices.filter { it.enabled }.mapNotNull { geraet ->
		val typen = geraet.supportedDataTypes
		val radar = typen.any { "RADAR" in it }
		val woerter = woerter("${geraet.name} ${geraet.details.manufacturer.orEmpty()}")
		val axs = typen.any { "SHIFTING" in it || "POWER" in it } || woerter.any { it in AXS_WOERTER }
		if (!radar && !axs) return@mapNotNull null

		val einzelteile = geraet.components.orEmpty().mapNotNull { (name, detail) ->
			stufe(detail.lastBattery)?.let { teil(name, it) }
		}
		val teile = einzelteile.ifEmpty {
			listOfNotNull(stufe(geraet.details.lastBattery)?.let { teil(geraet.name, it, "POWER".takeIf { typen.any { typ -> "POWER" in typ } }) })
		}
		val zeiten = geraet.components.orEmpty().values.mapNotNull { it.lastBatteryUpdate } + listOfNotNull(geraet.details.lastBatteryUpdate)
		if (teile.isEmpty()) null else AkkuGeraet(teile, radar, zeiten.maxOrNull() ?: 0L)
	}

	// Alle Teile der Geräte, die sich zuletzt gemeldet haben
	fun axs(geraete: List<AkkuGeraet>, jetzt: Long): List<AkkuTeil> {
		// Stehen mehrere Räder in der Nähe, zählt je Bauteil die neueste Meldung
		val neueste = geraete.filter { !it.radar && aktuell(it, jetzt) }.sortedByDescending { it.zeit }
		val rad = neueste.firstOrNull { it.teile.size > 1 }
		return neueste.filter { it.teile.size < 2 || it === rad }.flatMap { it.teile }.distinctBy { it.name }.sortedWith(compareBy({ it.rang }, { it.name }))
	}

	fun radar(geraete: List<AkkuGeraet>, jetzt: Long): Akkustufe? {
		return geraete.filter { it.radar && aktuell(it, jetzt) }.maxByOrNull { it.zeit }?.teile?.maxByOrNull { it.stufe.ordinal }?.stufe?.let(::radarStufe)
	}

	// Das Radar meldet noch OK, wenn der Karoo schon vor leerem Akku warnt, deshalb eine Stufe strenger
	fun radarStufe(stufe: Akkustufe): Akkustufe = when (stufe) {
		Akkustufe.OK -> Akkustufe.TIEF
		Akkustufe.TIEF -> Akkustufe.LEER
		else -> stufe
	}

	// Der laufend übertragene Stand des Schaltwerks geht vor
	fun mitSchaltwerk(teile: List<AkkuTeil>, live: Akkustufe?): List<AkkuTeil> {
		if (live == null) return teile
		return listOf(AkkuTeil(SCHALTWERK, SCHALTWERK, 0, live)) + teile.filter { it.kurzname != SCHALTWERK }
	}

	fun teil(name: String, stufe: Akkustufe, hinweis: String? = null): AkkuTeil {
		val woerter = woerter(name)
		val nummer = woerter.lastOrNull { wort -> wort.length >= 3 && wort.all { it.isDigit() } }
		val hebel = woerter.any { it in setOf("CONTROLLER", "SHIFTER", "LEVER", "HEBEL") }
		return when {
			"BLIP" in woerter -> AkkuTeil(listOfNotNull("Blip", nummer).joinToString(" "), "Blip", 3, stufe)
			hebel && ("L" in woerter || "LEFT" in woerter) -> AkkuTeil("Hebel links", "Hebel links", 1, stufe)
			hebel && ("R" in woerter || "RIGHT" in woerter) -> AkkuTeil("Hebel rechts", "Hebel rechts", 2, stufe)
			"FD" in woerter || "FRONT" in woerter -> AkkuTeil("Umwerfer", "Umwerfer", 0, stufe)
			"RD" in woerter || "REAR" in woerter || "DERAILLEUR" in woerter -> AkkuTeil(SCHALTWERK, SCHALTWERK, 0, stufe)
			hinweis == "POWER" || "POWER" in woerter || "QUARQ" in woerter -> AkkuTeil("Powermeter", "Watt", 4, stufe)
			else -> AkkuTeil(name, null, 5, stufe)
		}
	}

	// Beispielwerte für die Seitenbearbeitung auf dem Karoo
	fun vorschau(): List<AkkuTeil> = listOf(
		teil("RED RD XPLR MAX 46T", Akkustufe.GUT),
		teil("RED CONTROLLER (L)", Akkustufe.VOLL),
		teil("RED CONTROLLER (R)", Akkustufe.OK),
	)

	private fun aktuell(geraet: AkkuGeraet, jetzt: Long): Boolean = jetzt - geraet.zeit <= AKTUELL_MS

	private fun woerter(text: String): Set<String> = text.uppercase().split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }.toSet()

	private fun stufe(status: BatteryStatus?): Akkustufe? = status?.let { Akkustufe.ausStatus(it.ordinal.toDouble()) }
}
