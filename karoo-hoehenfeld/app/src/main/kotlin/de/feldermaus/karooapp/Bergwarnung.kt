/*
 * Datei: Bergwarnung.kt
 * Version: 1.3.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.UserProfile

// Warnt, wenn die Leistung bergauf zu lange über der Schwelle aus dem Karoo-Profil liegt
class Bergwarnung(private val context: Context, private val karooSystem: KarooSystemService) {
	private var consumer: List<String> = emptyList()
	private val belastung = Belastung()

	@Volatile
	private var schwelle = 0

	@Volatile
	private var steigung = 0.0

	@Volatile
	private var faehrt = false

	fun starten() {
		consumer = listOf(
			karooSystem.addConsumer { profil: UserProfile -> schwelle = profil.ftp },
			karooSystem.wert(DataType.Type.ELEVATION_GRADE, DataType.Field.ELEVATION_GRADE) { steigung = it ?: 0.0 },
			karooSystem.wert(DataType.Type.SMOOTHED_10S_AVERAGE_POWER, DataType.Field.SMOOTHED_10S_AVERAGE_POWER) { pruefen(it) },
		)
	}

	fun beenden() {
		consumer.forEach { karooSystem.removeConsumer(it) }
		consumer = emptyList()
	}

	fun fahrt(laeuft: Boolean) {
		faehrt = laeuft
	}

	private fun pruefen(watt: Double?) {
		if (!faehrt || watt == null || !Einstellungen.bergwarnung(context)) return
		// Mit Leistung und FTP warnt die Kraftreserve genauer
		if (Kraftreserve.anteil() != null) return
		val restMeter = Abbiegen.restAnstieg()
		// Kurz vor dem Gipfel lohnt die Warnung nicht mehr
		val amBerg = (steigung >= 3 || restMeter != null) && (restMeter == null || restMeter > 400)
		val schwelle = Einstellungen.ftp(context) ?: schwelle
		if (belastung.melden(watt, schwelle, amBerg, System.currentTimeMillis())) {
			Hinweisfenster.melden(InRideAlert("bergwarnung", R.drawable.ic_activity, "Zu hart am Berg", "3 Minuten über deiner Schwelle von $schwelle Watt", 8_000, R.color.hinweis_rot, R.color.hinweis_schrift))
		}
	}
}

// Zählt die Zeit über der Schwelle, Erholung baut sie doppelt so schnell wieder ab
class Belastung {
	private var sekunden = 0.0
	private var zuletzt: Long? = null
	private var ruheBis = 0L

	@Synchronized
	fun melden(watt: Double, schwelle: Int, amBerg: Boolean, jetzt: Long): Boolean {
		val vergangen = zuletzt?.let { (jetzt - it).coerceIn(0, 5_000) / 1000.0 } ?: 0.0
		zuletzt = jetzt
		if (schwelle <= 0) return false
		val zuHart = amBerg && watt > schwelle * 1.05
		sekunden = if (zuHart) sekunden + vergangen else (sekunden - 2 * vergangen).coerceAtLeast(0.0)
		if (sekunden < GRENZE || jetzt < ruheBis) return false
		sekunden = 0.0
		ruheBis = jetzt + RUHE_MS
		return true
	}

	private companion object {
		const val GRENZE = 180.0
		const val RUHE_MS = 5 * 60_000L
	}
}
