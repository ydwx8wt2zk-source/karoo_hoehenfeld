/*
 * Datei: Licht.kt
 * Version: 1.10.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import io.hammerhead.datamodels.timeseriesData.models.LightMode
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.SavedDevices
import io.hammerhead.karooext.models.StreamState
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

// Leuchtart, wenn die App das Varia direkt schaltet: die zuletzt am Licht gewählte
const val DIREKT_AN = "DIREKT"

enum class Lichtlage {
	FEHLT,
	SUCHT,
	GETRENNT,
	DEFEKT,
	DA,
}

// modi enthält nur die Leuchtarten, ausgeschaltet werden kann jedes Licht
data class Lichtstand(val lage: Lichtlage, val modus: String? = null, val modi: List<String> = emptyList(), val stufe: Lichtstufe = Lichtstufe.AUTO, val grund: String? = null) {
	// Dauerlicht, sonst die erste Leuchtart des Lichts
	val leuchten: String?
		get() = modi.firstOrNull { it == "STEADY4" } ?: modi.firstOrNull()

	val an: Boolean
		get() = lage == Lichtlage.DA && modus != null && modus != AUS

	companion object {
		const val AUS = "OFF"
	}
}

// Schaltet das Rücklicht über den Sensordienst des Karoo.
// Der Zugang ist nicht offiziell und besteht nur, solange eine Seite das Licht anzeigt oder die Automatik läuft.
object Licht {
	private const val PAKET = "io.hammerhead.sensorservice"
	private const val HALTEN_S = 20L
	private const val SUCHE_MS = 5_000L
	private const val NEUER_VERSUCH_MS = 60_000L
	private const val WIEDERHOLEN_MS = 5_000L
	private const val STUFE = "stufe"
	private val ZIELE = (1..8).map { "FIELD_RADAR_TARGET_${it}_RANGE_ID" }
	private val VARIA = Regex("varia|rtl|rearvue|rct", RegexOption.IGNORE_CASE)

	private var context: Context? = null
	private var karoo: KarooSystemService? = null
	private var abos: List<String> = emptyList()
	private var arbeiter: ScheduledExecutorService? = null
	private var loesen: ScheduledFuture<*>? = null
	private var gebunden = false

	@Volatile
	private var geraete: List<SavedDevices.SavedDevice> = emptyList()

	@Volatile
	private var dienst: Lichtdienst? = null

	@Volatile
	private var seit = 0L

	@Volatile
	private var defekt = false

	private val automatik = Lichtautomatik()
	private var ortung: String? = null

	@Volatile
	private var ort: Pair<Double, Double>? = null

	// Warum das Licht bei Auto gerade dauerhaft an ist
	@Volatile
	private var grund: String? = null
	private var geschaltet = 0L

	@Volatile
	private var stufe = Lichtstufe.AUTO

	@Volatile
	private var faehrt = false

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		arbeiter = Executors.newSingleThreadScheduledExecutor()
		stufe = Lichtstufe.entries.getOrElse(speicher(context).getInt(STUFE, 0)) { Lichtstufe.AUTO }
		val geraeteAbo = karooSystem.addConsumer { liste: SavedDevices ->
			val neu = lichter(liste)
			// Nach einer neuen Kopplung muss die Verbindung neu aufgebaut werden
			if (neu.map { it.id } != geraete.map { it.id }) freigeben()
			geraete = neu
		}
		val radarAbo = karooSystem.addConsumer(OnStreamState.StartStreaming(DataType.Type.RADAR)) { event: OnStreamState ->
			val werte = (event.state as? StreamState.Streaming)?.dataPoint?.values
			val auto = werte != null && ((werte[DataType.Field.RADAR_THREAT_LEVEL] ?: 0.0) > 0 || ZIELE.any { (werte[it] ?: 0.0) > 0 })
			automatik.radar(werte != null, auto, System.currentTimeMillis())
		}
		abos = listOf(geraeteAbo, radarAbo)
		arbeiter?.scheduleWithFixedDelay({ takt(System.currentTimeMillis()) }, 1, 1, TimeUnit.SECONDS)
	}

	// Jede neue Fahrt beginnt mit der Automatik
	@Synchronized
	fun fahrt(zustand: RideState) {
		val neu = zustand !is RideState.Idle
		if (neu && ortung == null) {
			ortung = karoo?.addConsumer { stelle: OnLocationChanged -> ort = stelle.lat to stelle.lng }
		} else if (!neu) {
			ortung?.let { karoo?.removeConsumer(it) }
			ortung = null
		}
		if (neu && !faehrt) automatik.start(System.currentTimeMillis())
		context?.let { if (neu && Einstellungen.lichtsensor(it)) Helligkeit.anfordern(it, "licht") else Helligkeit.freigeben("licht") }
		if (!neu) setzen(Lichtstufe.AUTO)
		faehrt = neu
	}

	// Auto, An, Aus und wieder von vorn
	fun weiter(jetzt: Long) {
		if (stand(jetzt).lage == Lichtlage.DA) waehlen(stufe.naechste(), jetzt)
	}

	fun waehlen(neu: Lichtstufe, jetzt: Long) {
		val stand = stand(jetzt).takeIf { it.lage == Lichtlage.DA } ?: return
		setzen(neu)
		when (neu) {
			Lichtstufe.AUTO -> automatik.start(jetzt)
			Lichtstufe.AN -> stand.leuchten?.let(::schalten)
			Lichtstufe.AUS -> schalten(Lichtstand.AUS)
		}
	}

	private fun setzen(neu: Lichtstufe) {
		stufe = neu
		context?.let { speicher(it).edit().putInt(STUFE, neu.ordinal).apply() }
	}

	private fun takt(jetzt: Long) {
		try {
			if (!faehrt || stufe != Lichtstufe.AUTO) return
			Helligkeit.takt(jetzt)
			bereithalten(jetzt)
			val direkt = VariaDirekt.lichtBereit(jetzt)
			val stand = (if (direkt) lesen(jetzt) else dienst?.staende?.values?.firstOrNull()) ?: return
			// Von Sonnenuntergang bis Sonnenaufgang bleibt das Licht an, ebenso solange der Standort fehlt
			val nacht = ort?.let { Sonnenuntergang.istDunkel(jetzt, it.first, it.second) } ?: true
			// Tagsüber schaltet auch der Helligkeitssensor, zum Beispiel im Tunnel oder Wald
			val trueb = !nacht && context?.let(Einstellungen::lichtsensor) == true && Helligkeit.dunkel == true
			val dunkel = nacht || trueb
			grund = if (!dunkel) null else if (trueb) "trüb" else if (ort == null) "ohne GPS" else "dunkel"
			val an = automatik.sollAn(jetzt, dunkel)
			if (stand.an == an || jetzt - geschaltet in 0..WIEDERHOLEN_MS) return
			geschaltet = jetzt
			val modus = if (an) stand.leuchten ?: return else Lichtstand.AUS
			if (direkt) VariaDirekt.licht(an) else dienst?.schalten(modus)
		} catch (e: RuntimeException) {
			Timber.w("Licht: ${e.message}")
		}
	}

	@Synchronized
	fun beenden() {
		abos.forEach { karoo?.removeConsumer(it) }
		abos = emptyList()
		ortung?.let { karoo?.removeConsumer(it) }
		ortung = null
		faehrt = false
		Helligkeit.freigeben("licht")
		freigeben()
		arbeiter?.shutdownNow()
		arbeiter = null
		karoo = null
	}

	// Rücklichter zuerst, ein Frontlicht kommt nur zum Zug, wenn kein Varia gekoppelt ist
	fun lichter(liste: SavedDevices): List<SavedDevices.SavedDevice> {
		val alle = liste.devices.filter { geraet -> geraet.enabled && geraet.supportedDataTypes.any { "LIGHT" in it } }
		return alle.filter { VARIA.containsMatchIn(it.name) }.ifEmpty { alle }
	}

	// Wird jede Sekunde von den sichtbaren Seiten aufgerufen
	fun anzeige(jetzt: Long): Lichtstand {
		bereithalten(jetzt)
		return stand(jetzt)
	}

	// Hält die Verbindung zur Lichtsteuerung, bis sie eine Weile nicht mehr gebraucht wird
	@Synchronized
	fun bereithalten(jetzt: Long) {
		val context = context ?: return
		if (geraete.isEmpty()) return
		loesen?.cancel(false)
		loesen = arbeiter?.schedule({ freigeben() }, HALTEN_S, TimeUnit.SECONDS)
		if (gebunden || (defekt && jetzt - seit in 0..NEUER_VERSUCH_MS)) return
		seit = jetzt
		defekt = false
		gebunden = try {
			context.bindService(Intent().setClassName(PAKET, "$PAKET.service.SensorService"), verbindung, Context.BIND_AUTO_CREATE)
		} catch (e: SecurityException) {
			Timber.w("Licht: ${e.message}")
			false
		}
		if (!gebunden) defekt = true
	}

	fun stand(jetzt: Long): Lichtstand = lesen(jetzt).copy(stufe = stufe, grund = grund.takeIf { faehrt && stufe == Lichtstufe.AUTO })

	private fun lesen(jetzt: Long): Lichtstand {
		// Ist das Varia direkt verbunden, steuert die App das Licht selbst
		if (VariaDirekt.lichtBereit(jetzt)) return Lichtstand(Lichtlage.DA, if (VariaDirekt.lichtAn) DIREKT_AN else Lichtstand.AUS, listOf(DIREKT_AN))
		val lichter = geraete
		val gemeldet = dienst?.staende?.values?.firstOrNull()
		return when {
			lichter.isEmpty() -> Lichtstand(Lichtlage.FEHLT)
			defekt -> Lichtstand(Lichtlage.DEFEKT)
			// Radar und Rücklicht stecken im selben Gehäuse. Bei ausgeschaltetem Licht darf das Radar schweigen, sonst ließe es sich nicht wieder einschalten.
			gemeldet?.an != false && lichter.all { VARIA.containsMatchIn(it.name) } && (Bereich.RADAR_LICHT in Verbindungen.aus(jetzt) || Bereich.RADAR_LICHT in Verbindungen.getrennt(jetzt)) -> Lichtstand(Lichtlage.GETRENNT)
			gemeldet != null -> gemeldet
			jetzt - seit < SUCHE_MS -> Lichtstand(Lichtlage.SUCHT)
			else -> Lichtstand(Lichtlage.GETRENNT)
		}
	}

	// Ob es geklappt hat, zeigen die Taste und die Glühbirne, sobald das Licht den neuen Stand meldet
	@Synchronized
	private fun schalten(modus: String) {
		if (VariaDirekt.lichtBereit()) {
			VariaDirekt.licht(modus != Lichtstand.AUS)
			return
		}
		arbeiter?.execute { dienst?.schalten(modus) }
	}

	private fun speicher(context: Context) = context.getSharedPreferences("licht", Context.MODE_PRIVATE)

	@Synchronized
	private fun freigeben() {
		loesen?.cancel(false)
		loesen = null
		dienst = null
		if (!gebunden) return
		gebunden = false
		try {
			context?.unbindService(verbindung)
		} catch (e: IllegalArgumentException) {
			Timber.w("Licht: ${e.message}")
		}
	}

	private val verbindung = object : ServiceConnection {
		override fun onServiceConnected(name: ComponentName, binder: IBinder) {
			synchronized(this@Licht) {
				if (!gebunden) return
				arbeiter?.execute {
					val neu = Lichtdienst.oeffnen(binder)
					val erreicht = neu != null && geraete.map { neu.beobachten(it.id) }.any { it }
					if (erreicht) dienst = neu else defekt = true
				}
			}
		}

		override fun onServiceDisconnected(name: ComponentName) {
			dienst = null
		}
	}
}

// Spricht mit der Lichtsteuerung des Karoo. Schlägt etwas fehl, bleibt es bei einer Meldung ohne Wirkung auf den Rest der App.
// Aufbau nach KarooFireFly von derstrassi (MIT), siehe LIZENZ-KarooFireFly.txt
class Lichtdienst private constructor(private val steuerung: IBinder) {
	val staende = ConcurrentHashMap<String, Lichtstand>()
	private val empfaenger = mutableMapOf<String, Binder>()

	fun beobachten(geraet: String): Boolean {
		val binder = Empfaenger { staende[geraet] = it }
		empfaenger[geraet] = binder
		return rufen(BEOBACHTEN) {
			writeString("karooapp-$geraet")
			geraet(geraet)
			writeStrongBinder(binder)
		}
	}

	fun schalten(modus: String): Boolean {
		val geraet = staende.keys.firstOrNull() ?: return false
		return rufen(SCHALTEN) {
			writeString("karooapp-$geraet")
			geraet(geraet)
			writeInt(1)
			Bundle().apply { putParcelable("value", LightMode(modus)) }.writeToParcel(this, 0)
		}
	}

	private fun rufen(nummer: Int, schreiben: Parcel.() -> Unit): Boolean {
		val daten = Parcel.obtain()
		val antwort = Parcel.obtain()
		return try {
			daten.writeInterfaceToken(STEUERUNG)
			daten.schreiben()
			steuerung.transact(nummer, daten, antwort, 0).also { if (it) antwort.readException() }
		} catch (e: Exception) {
			Timber.w("Licht: ${e.message}")
			false
		} finally {
			daten.recycle()
			antwort.recycle()
		}
	}

	// Geräteangaben in der Reihenfolge, die der Karoo erwartet. Für die Zuordnung zählen nur Kennung und Datentyp.
	private fun Parcel.geraet(kennung: String) {
		writeInt(1)
		writeString(kennung)
		writeString("io.hammerhead.datamodels.timeseriesData.models.DeviceInfo")
		writeString("NA")
		writeString(null)
		repeat(5) { writeInt(0) }
		writeList(listOf("TYPE_BIKE_LIGHT_ID"))
		writeList(emptyList<String>())
		// Eingeschaltet, schon einmal verbunden, Verbindung über ANT+
		repeat(3) { writeInt(1) }
		writeString(null)
		writeString(null)
		repeat(5) { writeInt(-1) }
		writeString(null)
		writeInt(0)
		writeIntArray(IntArray(0))
		writeInt(-1)
	}

	// Nimmt die laufenden Meldungen des Lichts entgegen
	private class Empfaenger(private val beiStand: (Lichtstand) -> Unit) : Binder() {
		init {
			attachInterface(null, EMPFANG)
		}

		override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
			if (code !in 1..3) return super.onTransact(code, data, reply, flags)
			data.enforceInterface(EMPFANG)
			if (code == 1) {
				data.readString()
				data.readString()
				data.createByteArray()?.let(::lesen)?.let(beiStand)
			}
			reply?.writeNoException()
			return true
		}
	}

	companion object {
		private const val SENSOREN = "io.hammerhead.sensorservice.SensorServiceAIDL"
		private const val STEUERUNG = "io.hammerhead.sensorservice.LightCommandConnectionAIDL"
		private const val EMPFANG = "io.hammerhead.aidlrx.IParcelableListener"
		private const val BEOBACHTEN = 1
		private const val SCHALTEN = 3

		// Erst die Nummer seit Oktober 2026, dann die davor
		private val NUMMERN = listOf(18, 17)

		fun oeffnen(sensoren: IBinder): Lichtdienst? = NUMMERN.firstNotNullOfOrNull { nummer ->
			val daten = Parcel.obtain()
			val antwort = Parcel.obtain()
			try {
				daten.writeInterfaceToken(SENSOREN)
				if (!sensoren.transact(nummer, daten, antwort, 0)) return@firstNotNullOfOrNull null
				antwort.readException()
				antwort.readStrongBinder()?.takeIf { it.interfaceDescriptor == STEUERUNG }?.let { Lichtdienst(it) }
			} catch (e: Exception) {
				Timber.w("Licht: ${e.message}")
				null
			} finally {
				daten.recycle()
				antwort.recycle()
			}
		}

		fun lesen(inhalt: ByteArray): Lichtstand? {
			val paket = Parcel.obtain()
			return try {
				paket.unmarshall(inhalt, 0, inhalt.size)
				paket.setDataPosition(0)
				val modus = paket.readString()
				paket.readString()
				val modi = (0 until paket.readInt().coerceIn(0, 30)).mapNotNull { paket.readString() }.filter { it != "UNKNOWN" && it != Lichtstand.AUS }.distinct()
				// Ohne Leuchtarten hat das Licht noch nicht geantwortet
				if (modus == null || modi.isEmpty()) null else Lichtstand(Lichtlage.DA, modus, modi)
			} catch (e: RuntimeException) {
				null
			} finally {
				paket.recycle()
			}
		}
	}
}
