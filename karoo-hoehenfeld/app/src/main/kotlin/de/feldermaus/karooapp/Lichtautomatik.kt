/*
 * Datei: Lichtautomatik.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

// Reihenfolge beim Antippen der Taste
enum class Lichtstufe {
	AUTO,
	AN,
	AUS,
	;

	fun naechste(): Lichtstufe = entries[(ordinal + 1) % entries.size]
}

// Entscheidet aus den Radarmeldungen, ob das Rücklicht leuchten soll. Im Zweifel bleibt es an.
class Lichtautomatik {
	private var sendet = false
	private var auto = false
	private var letztesAuto = 0L
	private var stilleSeit = 0L
	private var ausSeit: Long? = null

	// Verstummt das Radar kurz nach dem Ausschalten, braucht es das Licht und die Automatik lässt es an
	private var radarBrauchtLicht = false

	@Synchronized
	fun start(jetzt: Long) {
		letztesAuto = jetzt
		stilleSeit = jetzt
		ausSeit = null
		radarBrauchtLicht = false
	}

	@Synchronized
	fun radar(sendet: Boolean, auto: Boolean, jetzt: Long) {
		if (this.sendet && !sendet) stilleSeit = jetzt
		if (this.auto || auto) letztesAuto = jetzt
		this.sendet = sendet
		this.auto = sendet && auto
	}

	@Synchronized
	fun sollAn(jetzt: Long, dunkel: Boolean = false): Boolean {
		val aus = ausSeit
		if (!sendet && aus != null && jetzt - stilleSeit >= STILLE_MS && stilleSeit - aus in 0..VERSTUMMT_MS) radarBrauchtLicht = true
		if (auto) letztesAuto = jetzt
		val an = dunkel || radarBrauchtLicht || auto || (!sendet && jetzt - stilleSeit >= STILLE_MS) || jetzt - letztesAuto < NACHLAUF_MS
		if (an) ausSeit = null else if (aus == null) ausSeit = jetzt
		return an
	}

	private companion object {
		const val NACHLAUF_MS = 8_000L
		const val STILLE_MS = 5_000L
		const val VERSTUMMT_MS = 20_000L
	}
}
