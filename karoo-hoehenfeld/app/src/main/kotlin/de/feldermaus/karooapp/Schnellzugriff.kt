/*
 * Datei: Schnellzugriff.kt
 * Version: 1.8.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.KarooEffect
import io.hammerhead.karooext.models.LaunchPinDrop
import io.hammerhead.karooext.models.PerformHardwareAction
import io.hammerhead.karooext.models.ShowMapPage
import io.hammerhead.karooext.models.Symbol
import io.hammerhead.karooext.models.TurnScreenOff

enum class SchnellAktion {
	OEFFNEN,
	SCHLIESSEN,
	SPERRE,
	WLAN,
	KARTE,
	HAUSE,
	BILDSCHIRM,
	CENTER,
	NACHRICHT,
	ZIEL,
	VERLOREN,
	STURZ,
	LANGSAMER,
	HUNGER,
	KLO,
	GUT,
	LICHT,
	MUSIK,
	TITEL,
}

// nachrichten zeigt die zweite Seite, bestaetigen wartet auf das zweite Antippen beim Sturz
data class SchnellStand(val zuhause: Boolean, val gruppe: Boolean = false, val nachrichten: Boolean = false, val bestaetigen: Boolean = false, val ziel: String? = null, val licht: Lichtstand = Lichtstand(Lichtlage.FEHLT), val sperrbar: Boolean = false, val wlan: Wlanlage = Wlanlage.AUS, val musikLaeuft: Boolean = false, val musikHinweis: Hinweis? = null, val musikTitel: String? = null)

// Tasten für den Karoo, erreichbar durch Antippen von Tempo und Wind
object Schnellzugriff {
	private const val OFFEN_MS = 15_000L
	private const val STURZ_MS = 8_000L
	private const val KURZ_MS = 5_000L

	@Volatile
	private var karoo: KarooSystemService? = null

	@Volatile
	private var offenBis = 0L

	@Volatile
	private var nachrichten = false

	@Volatile
	private var sturzBis = 0L

	fun starten(karooSystem: KarooSystemService) {
		karoo = karooSystem
	}

	fun beenden() {
		karoo = null
	}

	// Schließt sich von selbst, damit die Fahrdaten nicht lange verdeckt bleiben
	fun stand(context: Context, jetzt: Long): SchnellStand? {
		if (jetzt >= offenBis) return null
		val musik = Musik.takt(sichtbar = true)
		return SchnellStand(Einstellungen.zuhause(context) != null, Gruppeneinstellung.eingerichtet(context), nachrichten, jetzt < sturzBis, Gruppe.treffpunkt(jetzt)?.name, Licht.stand(jetzt), Regensperre.erlaubt(context), Wlan.lage(context), musik.wiedergabe?.laeuft == true, musik.hinweis, musik.wiedergabe?.titel)
	}

	private fun senden(effekt: KarooEffect) {
		karoo?.dispatch(effekt)
	}

	fun aktion(context: Context, aktion: SchnellAktion, jetzt: Long) {
		// Ein Sturz wird erst beim zweiten Antippen gesendet
		val nachfragen = aktion == SchnellAktion.STURZ && jetzt >= sturzBis
		val seiteAuf = aktion == SchnellAktion.NACHRICHT && Gruppeneinstellung.eingerichtet(context)
		val licht = Licht.stand(jetzt)
		offenBis = when {
			aktion == SchnellAktion.OEFFNEN || nachfragen || seiteAuf -> jetzt + OFFEN_MS
			// Kurz offen lassen, damit die Wirkung zu sehen ist
			aktion == SchnellAktion.LICHT && licht.lage in listOf(Lichtlage.DA, Lichtlage.SUCHT) -> jetzt + KURZ_MS
			aktion == SchnellAktion.WLAN || aktion == SchnellAktion.MUSIK || aktion == SchnellAktion.TITEL -> jetzt + KURZ_MS
			else -> 0
		}
		if (offenBis > 0) Licht.bereithalten(jetzt)
		nachrichten = nachfragen || seiteAuf
		sturzBis = if (nachfragen) jetzt + STURZ_MS else 0
		when (aktion) {
			SchnellAktion.OEFFNEN, SchnellAktion.SCHLIESSEN -> Unit
			SchnellAktion.SPERRE -> if (Regensperre.erlaubt(context)) Regensperre.sperren(context) else app(context, Menuseite.SCHNELL)
			SchnellAktion.WLAN -> if (!Wlan.umschalten(context, ::senden)) offenBis = 0
			SchnellAktion.MUSIK -> when {
				!SpotifyZugang.angemeldet(context) -> app(context, Menuseite.SPOTIFY)
				Musik.takt(sichtbar = true).wiedergabe == null -> Musik.aktion(MusikAktion.HINWEIS)
				else -> Musik.aktion(MusikAktion.START)
			}
			SchnellAktion.TITEL -> Musik.aktion(MusikAktion.WEITER)
			SchnellAktion.KARTE -> senden(ShowMapPage(false))
			SchnellAktion.HAUSE -> {
				val ort = Einstellungen.zuhause(context)
				if (ort != null) senden(LaunchPinDrop(Symbol.POI("zuhause", ort.first, ort.second, name = "Zuhause"))) else app(context, Menuseite.SCHNELL)
			}
			SchnellAktion.BILDSCHIRM -> senden(TurnScreenOff)
			SchnellAktion.NACHRICHT -> if (!seiteAuf) app(context, Menuseite.GRUPPE)
			SchnellAktion.ZIEL -> Gruppe.treffpunkt(jetzt)?.let { senden(LaunchPinDrop(Symbol.POI("mitfahrer", it.ort.lat, it.ort.lng, name = it.name))) }
			SchnellAktion.VERLOREN -> Gruppe.senden(Nachricht.VERLOREN)
			SchnellAktion.STURZ -> if (!nachfragen) Gruppe.senden(Nachricht.STURZ)
			SchnellAktion.LANGSAMER -> Gruppe.senden(Nachricht.LANGSAMER)
			SchnellAktion.HUNGER -> Gruppe.senden(Nachricht.HUNGER)
			SchnellAktion.KLO -> Gruppe.senden(Nachricht.KLO)
			SchnellAktion.GUT -> Gruppe.senden(Nachricht.GUT)
			SchnellAktion.LICHT -> Licht.weiter(jetzt)
			SchnellAktion.CENTER -> senden(PerformHardwareAction.ControlCenterComboPress)
		}
	}

	// Führt gleich zu der Einstellung, die noch fehlt
	private fun app(context: Context, seite: Menuseite) {
		context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(Menuseite.SCHLUESSEL, seite.ordinal))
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
