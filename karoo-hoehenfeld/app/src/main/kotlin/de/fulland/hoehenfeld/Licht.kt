/*
 * Datei: Licht.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 16:04
 */
package de.fulland.hoehenfeld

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
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.SavedDevices
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

enum class Lichtlage {
	FEHLT,
	SUCHT,
	GETRENNT,
	DEFEKT,
	DA,
}

// modi enthält nur die Leuchtarten, ausgeschaltet werden kann jedes Licht
data class Lichtstand(val lage: Lichtlage, val modus: String? = null, val modi: List<String> = emptyList()) {
	val an: Boolean
		get() = lage == Lichtlage.DA && modus != null && modus != AUS

	companion object {
		const val AUS = "OFF"
	}
}

data class Lichtmodus(val name: String, val symbol: Int) {
	companion object {
		fun lesen(modus: String): Lichtmodus = when (modus) {
			Lichtstand.AUS -> Lichtmodus("Aus", R.drawable.ic_bulb_off)
			"STEADY4" -> Lichtmodus("Dauerlicht", R.drawable.ic_bulb)
			"STEADY5" -> Lichtmodus("Gruppe", R.drawable.ic_users_group)
			"SLOW_FLASH" -> Lichtmodus("Nachtblinken", R.drawable.ic_moon)
			"FAST_FLASH" -> Lichtmodus("Tagblinken", R.drawable.ic_sun)
			"AUTO" -> Lichtmodus("Auto", R.drawable.ic_bulb)
			else -> Lichtmodus(modus.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }, R.drawable.ic_bulb)
		}
	}
}

// Schaltet das Rücklicht über den Sensordienst des Karoo.
// Der Zugang ist nicht offiziell und besteht nur, solange eine Seite mit der Lichtanzeige zu sehen ist.
object Licht {
	private const val PAKET = "io.hammerhead.sensorservice"
	private const val HALTEN_S = 20L
	private const val SUCHE_MS = 5_000L
	private const val PRUEFEN_S = 4L
	private const val NEUER_VERSUCH_MS = 60_000L
	private val VARIA = Regex("varia|rtl|rearvue|rct", RegexOption.IGNORE_CASE)

	private var context: Context? = null
	private var karoo: KarooSystemService? = null
	private var abo: String? = null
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

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		arbeiter = Executors.newSingleThreadScheduledExecutor()
		abo = karooSystem.addConsumer { liste: SavedDevices ->
			val neu = lichter(liste)
			// Nach einer neuen Kopplung muss die Verbindung neu aufgebaut werden
			if (neu.map { it.id } != geraete.map { it.id }) freigeben()
			geraete = neu
		}
	}

	@Synchronized
	fun beenden() {
		abo?.let { karoo?.removeConsumer(it) }
		abo = null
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

	fun stand(jetzt: Long): Lichtstand {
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

	@Synchronized
	fun schalten(modus: String) {
		val arbeiter = arbeiter ?: return
		arbeiter.execute {
			val gesendet = dienst?.schalten(modus) == true
			if (!gesendet) {
				melden("Rücklicht reagiert nicht", "Bitte direkt am Licht schalten", R.color.hinweis_rot, R.color.hinweis_schrift)
				return@execute
			}
			arbeiter.schedule({ pruefen(modus) }, PRUEFEN_S, TimeUnit.SECONDS)
		}
	}

	// Meldet nur, was das Licht wirklich zurückgibt
	private fun pruefen(modus: String) {
		val stand = dienst?.staende?.values?.firstOrNull() ?: return
		if (stand.modus != modus) {
			melden("Rücklicht reagiert nicht", "Bitte direkt am Licht schalten", R.color.hinweis_rot, R.color.hinweis_schrift)
		} else if (modus == Lichtstand.AUS && geraete.any { VARIA.containsMatchIn(it.name) }) {
			melden("Rücklicht ist aus", "Radar warnt evtl. nicht vor Autos", R.color.warnung, R.color.warnung_schrift)
		}
	}

	private fun melden(titel: String, text: String, farbe: Int, schrift: Int) {
		karoo?.dispatch(InRideAlert("licht", R.drawable.ic_bulb_off, titel, text, 6_000, farbe, schrift))
	}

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
