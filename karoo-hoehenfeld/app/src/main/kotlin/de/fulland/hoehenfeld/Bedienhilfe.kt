/*
 * Datei: Bedienhilfe.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 11:49
 */
package de.fulland.hoehenfeld

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.hammerhead.karooext.models.PerformHardwareAction
import timber.log.Timber

// schalten tippt das Gefundene an, sonst bleibt die passende Seite nur offen
enum class Bedienziel(val titel: String, val muster: Regex, val schalten: Boolean) {
	REGEN("Regensperre", Regex("\\brain|\\bregen|touch ?lock|bildschirmsperre", RegexOption.IGNORE_CASE), true),
	LICHT("Varia-Licht", Regex("\\b(lights?|lichter|licht|varia|rtl ?\\d*)\\b", RegexOption.IGNORE_CASE), false),
	;

	fun passt(text: String): Boolean = muster.containsMatchIn(text)
}

// Testweise: öffnet das Control Center und sucht dort den passenden Schalter.
// Liest den Bildschirm nur in den wenigen Sekunden nach dem Antippen einer der beiden Tasten.
class Bedienhilfe : AccessibilityService() {
	private val uhr = Handler(Looper.getMainLooper())
	private var ziel: Bedienziel? = null
	private var versuche = 0
	private var seiten = 0
	private val gesehen = LinkedHashSet<String>()

	override fun onServiceConnected() {
		dienst = this
	}

	override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

	override fun onInterrupt() = abbrechen()

	override fun onDestroy() {
		abbrechen()
		if (dienst === this) dienst = null
		super.onDestroy()
	}

	private fun starten(neu: Bedienziel) {
		abbrechen()
		ziel = neu
		versuche = 0
		seiten = 0
		gesehen.clear()
		Schnellzugriff.senden(PerformHardwareAction.ControlCenterComboPress)
		uhr.postDelayed(::schritt, ERSTER_BLICK_MS)
	}

	private fun abbrechen() {
		uhr.removeCallbacksAndMessages(null)
		ziel = null
	}

	private fun schritt() {
		val gesucht = ziel ?: return
		try {
			val treffer = knoten().firstOrNull { knoten -> beschriftung(knoten).any(gesucht::passt) }
			when {
				treffer != null -> gefunden(gesucht, treffer)
				// Erst etwas warten, dann im Control Center weiterblättern
				++versuche % VERSUCHE_JE_SEITE != 0 -> uhr.postDelayed(::schritt, PAUSE_MS)
				++seiten < SEITEN_MAX -> {
					Schnellzugriff.senden(PerformHardwareAction.TopRightPress)
					uhr.postDelayed(::schritt, SEITE_MS)
				}
				else -> ende("${gesucht.titel} nicht gefunden")
			}
		} catch (e: Exception) {
			Timber.w("Bedienhilfe: ${e.message}")
			ende("${gesucht.titel}: ${e.message}")
		}
	}

	private fun gefunden(gesucht: Bedienziel, treffer: AccessibilityNodeInfo) {
		if (!gesucht.schalten) {
			ende("${gesucht.titel} geöffnet")
			return
		}
		val taste = tippbar(treffer)
		val geklappt = taste?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
		ende(if (geklappt) "${gesucht.titel} angetippt" else "${gesucht.titel} gefunden, aber nicht antippbar")
	}

	// Der Text selbst reagiert oft nicht, dann ein umgebendes Element oder ein Schalter daneben
	private fun tippbar(start: AccessibilityNodeInfo): AccessibilityNodeInfo? {
		var knoten: AccessibilityNodeInfo? = start
		repeat(3) {
			val aktuell = knoten ?: return null
			if (aktuell.isClickable) return aktuell
			val eltern = aktuell.parent ?: return null
			(0 until eltern.childCount).mapNotNull { eltern.getChild(it) }.firstOrNull { it.isCheckable && it.isClickable }?.let { return it }
			knoten = eltern
		}
		return knoten?.takeIf { it.isClickable }
	}

	private fun ende(ergebnis: String) {
		abbrechen()
		val text = ergebnis + ". Gesehen: " + gesehen.take(60).joinToString(" | ")
		getSharedPreferences(SPEICHER, Context.MODE_PRIVATE).edit().putString(BERICHT, text).apply()
		gesehen.clear()
	}

	private fun knoten(): List<AccessibilityNodeInfo> {
		val alle = mutableListOf<AccessibilityNodeInfo>()
		fun sammeln(knoten: AccessibilityNodeInfo?, tiefe: Int) {
			if (knoten == null || tiefe > 30 || alle.size > 600) return
			if (knoten.packageName == packageName) return
			alle += knoten
			beschriftung(knoten).forEach { if (it.length <= 40) gesehen += it }
			for (i in 0 until knoten.childCount) sammeln(knoten.getChild(i), tiefe + 1)
		}
		val fenster = windows.orEmpty().mapNotNull { it.root }.ifEmpty { listOfNotNull(rootInActiveWindow) }
		fenster.forEach { sammeln(it, 0) }
		return alle
	}

	private fun beschriftung(knoten: AccessibilityNodeInfo): List<String> {
		val kennung = knoten.viewIdResourceName?.substringAfterLast('/')?.replace('_', ' ')
		return listOfNotNull(knoten.text?.toString(), knoten.contentDescription?.toString(), kennung).filter { it.isNotBlank() }
	}

	companion object {
		private const val ERSTER_BLICK_MS = 700L
		private const val PAUSE_MS = 300L
		private const val SEITE_MS = 600L
		private const val VERSUCHE_JE_SEITE = 3
		private const val SEITEN_MAX = 6
		private const val SPEICHER = "bedienhilfe"
		private const val BERICHT = "bericht"

		@Volatile
		private var dienst: Bedienhilfe? = null

		val aktiv: Boolean
			get() = dienst != null

		// Falsch, wenn die Bedienungshilfe nicht eingeschaltet ist
		fun suchen(ziel: Bedienziel): Boolean {
			val aktuell = dienst ?: return false
			aktuell.uhr.post { aktuell.starten(ziel) }
			return true
		}

		fun bericht(context: Context): String? = context.getSharedPreferences(SPEICHER, Context.MODE_PRIVATE).getString(BERICHT, null)
	}
}
