/*
 * Datei: Profilmarken.kt
 * Version: 1.0.0
 * Geändert: 01.01.2027 17:38
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlin.math.roundToInt

// Kleine Kacheln über dem Profil der Komplettseite, stelle ist die Lage von 0 bis 1 im gezeigten Profil
sealed class Profilmarke {
	abstract val stelle: Float
	abstract val schluessel: String

	data class Berg(override val stelle: Float, val bis: Float, val nummer: Int, val anzahl: Int, val meter: Double, val laenge: Double, val steigung: Double, val hoehenmeter: Int, val verlauf: List<Int>) : Profilmarke() {
		override val schluessel: String
			get() = "berg:$nummer"
	}

	data class Stopp(override val stelle: Float, val halt: Halt) : Profilmarke() {
		override val schluessel: String
			get() = "halt:${halt.ort.id}"
	}

	data class Regen(override val stelle: Float, val minuten: Int, val staerke: Int) : Profilmarke() {
		override val schluessel: String
			get() = "regen"
	}

	data class Dunkel(override val stelle: Float, val minuten: Int) : Profilmarke() {
		override val schluessel: String
			get() = "dunkel"
	}

	data class Moeglich(override val stelle: Float, val anstieg: MoeglicherAnstieg) : Profilmarke() {
		override val schluessel: String
			get() = "moeglich"
	}
}

// Mit Route steht die eigene Stelle im Profil, ohne Route sind links die gefahrenen Höhen und rechts das Stück voraus
data class Profilstand(val route: Boolean, val marken: List<Profilmarke>, val info: String?)

object Profilmarken {
	// Ohne Route steht die eigene Stelle hier, rechts davon liegen die nächsten drei Kilometer
	const val JETZT = 0.62f
	private const val ZEIT_MIN = 60

	fun stand(context: Context, jetzt: Long, hoehenbild: Hoehenbild?, route: Boolean, tempo: Double?): Profilstand {
		val marken = mutableListOf<Profilmarke>()
		fun stelle(meter: Double): Float? {
			if (!route) return JETZT + (meter / Wegschaetzung.VORAUS).toFloat() * (1f - JETZT)
			val bild = hoehenbild ?: return null
			val laenge = (bild.abstand ?: return null) * (bild.hoehen.size - 1)
			if (laenge <= 0) return null
			return (bild.stelle + meter / laenge).toFloat()
		}
		if (route) {
			Abbiegen.strecke()?.let { (strecke, position) ->
				if (position == null) return@let
				val alle = Abbiegen.anstiege().filter { it.laenge > 0 && it.start < strecke.laenge }.sortedBy { it.start }
				val hoehen = Abbiegen.hoehen()
				alle.forEachIndexed { index, anstieg ->
					if (anstieg.ende <= position) return@forEachIndexed
					val von = stelle(anstieg.start - position) ?: return@forEachIndexed
					if (von >= 1f) return@forEachIndexed
					val bis = stelle(anstieg.ende - position) ?: 1f
					val verlauf = if (hoehen.size >= 2) (0..24).map { Profil.hoehe(hoehen, anstieg.start + anstieg.laenge * it / 24).roundToInt() } else emptyList()
					marken += Profilmarke.Berg(von, bis, index + 1, alle.size, anstieg.start - position, anstieg.laenge, anstieg.hoehenmeter / anstieg.laenge * 100, anstieg.hoehenmeter.roundToInt(), verlauf)
				}
			}
			Halte.stand(context, 3).halte.forEach { halt -> stelle(halt.meter)?.takeIf { it < 1f }?.let { marken += Profilmarke.Stopp(it, halt) } }
		} else {
			Anstiegsschaetzung.aktuell(Standort.ort)?.let { anstieg -> stelle(anstieg.meter)?.let { marken += Profilmarke.Moeglich(it.coerceAtMost(1f), anstieg) } }
		}
		// Regen und Dunkelheit liegen dort, wo man beim jetzigen Tempo ankommt, sonst am rechten Rand
		val schnell = tempo?.takeIf { it > 1.5 }
		fun zeitstelle(minuten: Int): Float = schnell?.let { stelle(minuten * 60 * it) }?.coerceIn(0f, 1f) ?: 1f
		Regenstreifen.beginn(jetzt)?.takeIf { it in 0..ZEIT_MIN }?.let { minuten ->
			marken += Profilmarke.Regen(zeitstelle(minuten), minuten, Regenstreifen.stufen(jetzt)?.maxOrNull() ?: 1)
		}
		Standort.ort?.let { Sonnenuntergang.berechnen(jetzt, it.first, it.second) }?.let { untergang ->
			val minuten = ((untergang - jetzt) / 60_000).toInt()
			if (minuten in 1..ZEIT_MIN) marken += Profilmarke.Dunkel(zeitstelle(minuten), minuten)
		}
		return Profilstand(route, marken, Profilinfo.aktuell(jetzt))
	}
}

// Welche Kachel gerade groß offen ist, nach 45 Sekunden schließt sie von selbst
object Profilinfo {
	private const val OFFEN_MS = 45_000L

	@Volatile
	private var offen: Pair<String, Long>? = null

	fun umschalten(schluessel: String?, jetzt: Long) {
		offen = if (schluessel == null || offen?.first == schluessel) null else schluessel to jetzt
	}

	fun aktuell(jetzt: Long): String? = offen?.takeIf { jetzt - it.second < OFFEN_MS }?.first
}

class MarkenReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		Profilinfo.umschalten(intent.getStringExtra(INFO)?.takeIf { it.isNotEmpty() }, System.currentTimeMillis())
	}

	companion object {
		private const val INFO = "info"
		private const val NUMMER = 330

		// Öffnet das Infofeld zu einer Kachel, ohne Schlüssel schließt es
		fun info(context: Context, schluessel: String?): PendingIntent {
			val intent = Intent(context, MarkenReceiver::class.java).setData(Uri.parse("marke:${schluessel.orEmpty()}")).putExtra(INFO, schluessel.orEmpty())
			return PendingIntent.getBroadcast(context, NUMMER, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
		}
	}
}
