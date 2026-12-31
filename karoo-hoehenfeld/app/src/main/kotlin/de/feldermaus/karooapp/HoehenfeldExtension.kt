/*
 * Datei: HoehenfeldExtension.kt
 * Version: 1.78.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.ReleaseAnt
import io.hammerhead.karooext.models.RequestAnt
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.FitEffect
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState

class HoehenfeldExtension : KarooExtension("hoehenfeld", "1.83.0") {
	private val karooSystem by lazy { KarooSystemService(this) }

	private val akkuwarnung by lazy { Akkuwarnung(karooSystem) }
	private val bergwarnung by lazy { Bergwarnung(this, karooSystem) }
	private val vorausschau by lazy { Vorausschau(this, karooSystem) }
	private val wetter by lazy { Wetterwaechter(this, karooSystem) }

	@Volatile
	private var faehrt = false

	override val types: List<DataTypeImpl> by lazy {
		listOf<DataTypeImpl>(
			KomplettseiteDataType(karooSystem, extension),
			KartenDataType(karooSystem, extension),
			GeraeteDataType(karooSystem, extension),
			ProfilDataType(karooSystem, extension),
			HalteDataType(karooSystem, extension),
			ReifenDataType(extension),
			MusikDataType(karooSystem, extension),
			GeistDataType(extension),
		) + Einzelfeld.entries.map { EinzelDataType(karooSystem, extension, it) }
	}

	override fun onCreate() {
		super.onCreate()
		Windgrenzen.laden(this)
		Zahlenschrift.holen(this)
		// Das Varia bleibt im Karoo gekoppelt, das Radar ist dort im Profil aus. Die App liest es direkt und bittet den Karoo dafür um den ANT-Funk.
		karooSystem.connect { verbunden ->
			if (verbunden && Einstellungen.varia(this) != null) karooSystem.dispatch(RequestAnt(ANT_KENNUNG))
		}
		Hinweisfenster.starten(this, karooSystem)
		Gruppe.starten(this, karooSystem)
		Licht.starten(this, karooSystem)
		Geist.starten(this, karooSystem)
		Kraftreserve.starten(this, karooSystem)
		Radarverkehr.starten(karooSystem)
		Radarverkehr.anzeigen = Einstellungen.eigenesRadar(this)
		VariaDirekt.starten(this, VariaDirekt.DIENST)
		Radarton.starten(karooSystem)
		Fahrtverlauf.starten(this, karooSystem)
		Abbiegen.starten(karooSystem) {
			if (faehrt && Einstellungen.abbiegeton(this)) karooSystem.dispatch(ABBIEGETON)
		}
		Schnellzugriff.starten(karooSystem)
		Halte.starten(this, karooSystem)
		Reifendruck.starten(this, karooSystem)
		bergwarnung.starten()
		vorausschau.starten()
		Verbindungen.starten(karooSystem)
		Musik.starten(this, KarooNetz(karooSystem))
		// Ohne laufende Fahrt beginnen die Timer wieder bei null
		karooSystem.addConsumer { zustand: RideState ->
			faehrt = zustand is RideState.Recording
			akkuwarnung.fahrt(zustand)
			bergwarnung.fahrt(faehrt)
			vorausschau.fahrt(faehrt)
			Verbindungen.fahrt(zustand)
			Gruppe.fahrt(zustand)
			Licht.fahrt(zustand)
			Geist.fahrt(zustand)
			Kraftreserve.fahrt(zustand)
			Radarleiste.fahrt(this, zustand)
			Abbiegeleiste.fahrt(this, zustand)
			Fahrtverlauf.fahrt(zustand)
			wetter.fahrt(zustand)
			Halte.fahrt(zustand)
			Reifendruck.fahrt(zustand)
			// Nach der Fahrt soll niemand vor einem gesperrten Bildschirm stehen
			if (zustand is RideState.Idle) Regensperre.entsperren()
			if (zustand is RideState.Idle) Verpflegungsstand.neueFahrt(this)
		}
		karooSystem.wert(DataType.Type.CALORIES, DataType.Field.CALORIES, Verpflegungsstand::verbrauch)
		karooSystem.wert(DataType.Type.ENERGY_OUTPUT, DataType.Field.ENERGY_OUTPUT, Verpflegungsstand::arbeit)
		// Läuft im Hintergrund, damit der Ton auf jeder Seite kommt
		karooSystem.addConsumer(OnStreamState.StartStreaming(DataType.Type.ELAPSED_TIME)) { event: OnStreamState ->
			val fahrzeit = (event.state as? StreamState.Streaming)?.dataPoint?.values?.get(DataType.Field.ELAPSED_TIME)
			val verloren = if (faehrt) Verbindungen.neuGetrennt(System.currentTimeMillis()) else null
			if (verloren != null && Einstellungen.trennhinweis(this)) {
				Hinweisfenster.melden(InRideAlert("getrennt", R.drawable.ic_access_point_off, "Verbindung weg", verloren, 8_000, R.color.hinweis_rot, R.color.hinweis_schrift))
			}
			val erinnerung = if (faehrt) Verpflegungsstand.erinnern(this, fahrzeit) else null
			erinnerung?.let { (pause, text) ->
				if (Einstellungen.erinnerungston(this)) karooSystem.dispatch(TON)
				Hinweisfenster.melden(hinweis(pause, text), "Antippen zum Bestätigen") {
					val fertig = if (pause.trinken && pause.essen) "Erledigt" else if (pause.trinken) "Getrunken" else "Gegessen"
					fertig.takeIf { Verpflegungsstand.bestaetigen(this, System.currentTimeMillis()) }
				}
			}
		}
	}

	override fun onDestroy() {
		VariaDirekt.anhalten(VariaDirekt.DIENST)
		try {
			karooSystem.dispatch(ReleaseAnt(ANT_KENNUNG))
		} catch (e: Exception) {
		}
		akkuwarnung.beenden()
		bergwarnung.beenden()
		vorausschau.beenden()
		Verbindungen.beenden()
		Schnellzugriff.beenden()
		Abbiegen.beenden()
		Gruppe.beenden()
		Licht.beenden()
		Geist.beenden()
		Kraftreserve.beenden()
		Radarleiste.beenden()
		Abbiegeleiste.beenden()
		Radarton.beenden()
		Radarverkehr.beenden()
		Fahrtverlauf.beenden()
		wetter.beenden()
		Halte.beenden()
		Reifendruck.beenden()
		Regensperre.entsperren()
		Hinweisfenster.beenden()
		Musik.beenden()
		karooSystem.disconnect()
		super.onDestroy()
	}

	override fun onBonusAction(actionId: String) {
		val aktion = Tastenaktion.finden(actionId) ?: return
		Tastenaktion.ausfuehren(this, aktion, System.currentTimeMillis())?.let { Hinweisfenster.melden(it) }
	}

	override fun startFit(emitter: Emitter<FitEffect>) = Fahrtdatei(karooSystem).starten(emitter)

	private fun hinweis(pause: Verpflegung, text: String): InRideAlert {
		val (titel, symbol, farbe) = when {
			pause.trinken && pause.essen -> Triple("Essen und Trinken", R.drawable.ic_bottle, R.color.warnung)
			pause.trinken -> Triple("Trinken", R.drawable.ic_bottle, R.color.hinweis_trinken)
			else -> Triple("Essen", R.drawable.ic_apple, R.color.hinweis_essen)
		}
		val schrift = if (farbe == R.color.warnung) R.color.warnung_schrift else R.color.hinweis_schrift
		return InRideAlert("verpflegung", symbol, titel, text, 12_000, farbe, schrift)
	}

	private companion object {
		const val ANT_KENNUNG = "karooapp-varia"

		// Drei kurze, tiefere Töne
		val ABBIEGETON = PlayBeepPattern(
			listOf(
				PlayBeepPattern.Tone(1400, 90),
				PlayBeepPattern.Tone(null, 60),
				PlayBeepPattern.Tone(1400, 90),
				PlayBeepPattern.Tone(null, 60),
				PlayBeepPattern.Tone(1400, 90),
			),
		)

		// Zwei kurze, ansteigende Töne
		val TON = PlayBeepPattern(
			listOf(
				PlayBeepPattern.Tone(2000, 200),
				PlayBeepPattern.Tone(null, 100),
				PlayBeepPattern.Tone(2600, 350),
			),
		)
	}
}
