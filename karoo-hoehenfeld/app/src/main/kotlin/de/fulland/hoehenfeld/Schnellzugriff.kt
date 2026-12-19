/*
 * Datei: Schnellzugriff.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 11:47
 */
package de.fulland.hoehenfeld

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.KarooEffect
import io.hammerhead.karooext.models.LaunchPinDrop
import io.hammerhead.karooext.models.MarkLap
import io.hammerhead.karooext.models.PauseRide
import io.hammerhead.karooext.models.PerformHardwareAction
import io.hammerhead.karooext.models.ResumeRide
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.ShowMapPage
import io.hammerhead.karooext.models.Symbol
import io.hammerhead.karooext.models.TurnScreenOff

enum class SchnellAktion {
	OEFFNEN,
	SCHLIESSEN,
	RUNDE,
	PAUSE,
	KARTE,
	HAUSE,
	REGEN,
	LICHT,
	BILDSCHIRM,
	CENTER,
}

data class SchnellStand(val pausiert: Boolean, val zuhause: Boolean, val hilfe: Boolean)

// Tasten für den Karoo, erreichbar durch Antippen von Tempo und Wind
object Schnellzugriff {
	private const val OFFEN_MS = 15_000L

	@Volatile
	private var karoo: KarooSystemService? = null

	@Volatile
	private var fahrt: RideState? = null

	@Volatile
	private var offenBis = 0L

	fun starten(karooSystem: KarooSystemService) {
		karoo = karooSystem
	}

	fun beenden() {
		karoo = null
	}

	fun fahrt(zustand: RideState) {
		fahrt = zustand
	}

	// Schließt sich von selbst, damit die Fahrdaten nicht lange verdeckt bleiben
	fun stand(context: Context, jetzt: Long): SchnellStand? {
		if (jetzt >= offenBis) return null
		return SchnellStand((fahrt as? RideState.Paused)?.auto == false, Einstellungen.zuhause(context) != null, Bedienhilfe.aktiv)
	}

	fun senden(effekt: KarooEffect) {
		karoo?.dispatch(effekt)
	}

	fun aktion(context: Context, aktion: SchnellAktion, jetzt: Long) {
		offenBis = if (aktion == SchnellAktion.OEFFNEN) jetzt + OFFEN_MS else 0
		when (aktion) {
			SchnellAktion.OEFFNEN, SchnellAktion.SCHLIESSEN -> Unit
			SchnellAktion.RUNDE -> senden(MarkLap)
			SchnellAktion.PAUSE -> when ((fahrt as? RideState.Paused)?.auto) {
				false -> senden(ResumeRide)
				true -> Unit
				null -> if (fahrt is RideState.Recording) senden(PauseRide)
			}
			SchnellAktion.KARTE -> senden(ShowMapPage(false))
			SchnellAktion.HAUSE -> {
				val ort = Einstellungen.zuhause(context)
				if (ort != null) senden(LaunchPinDrop(Symbol.POI("zuhause", ort.first, ort.second, name = "Zuhause"))) else app(context)
			}
			SchnellAktion.REGEN -> if (!Bedienhilfe.suchen(Bedienziel.REGEN)) senden(PerformHardwareAction.ControlCenterComboPress)
			SchnellAktion.LICHT -> if (!Bedienhilfe.suchen(Bedienziel.LICHT)) senden(PerformHardwareAction.ControlCenterComboPress)
			SchnellAktion.BILDSCHIRM -> senden(TurnScreenOff)
			SchnellAktion.CENTER -> senden(PerformHardwareAction.ControlCenterComboPress)
		}
	}

	private fun app(context: Context) {
		context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
	}
}

class SchnellReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		val aktion = SchnellAktion.entries.getOrNull(intent.getIntExtra(AKTION, -1)) ?: return
		Schnellzugriff.aktion(context, aktion, System.currentTimeMillis())
	}

	companion object {
		private const val AKTION = "aktion"
		private const val ERSTE_NUMMER = 200

		fun klicks(context: Context): Map<SchnellAktion, PendingIntent> = SchnellAktion.entries.associateWith { aktion ->
			PendingIntent.getBroadcast(
				context,
				ERSTE_NUMMER + aktion.ordinal,
				Intent(context, SchnellReceiver::class.java).putExtra(AKTION, aktion.ordinal),
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
			)
		}
	}
}
