/*
 * Datei: Varia.kt
 * Version: 1.0.0
 * Geändert: NEU
 */
package de.fulland.hoehenfeld

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.dsi.ant.AntService
import com.dsi.ant.channel.AntChannel
import com.dsi.ant.channel.AntChannelProvider
import com.dsi.ant.channel.IAntChannelEventHandler
import com.dsi.ant.channel.PredefinedNetwork
import com.dsi.ant.message.ChannelId
import com.dsi.ant.message.ChannelType
import com.dsi.ant.message.EventCode
import com.dsi.ant.message.HighPrioritySearchTimeout
import com.dsi.ant.message.LibConfig
import com.dsi.ant.message.LowPrioritySearchTimeout
import com.dsi.ant.message.fromant.BroadcastDataMessage
import com.dsi.ant.message.fromant.ChannelEventMessage
import com.dsi.ant.message.fromant.MessageFromAntType
import com.dsi.ant.message.ipc.AntMessageParcel
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

// Ein Auto, wie das Radar es meldet. Stufe 1 = kommt, 2 = kommt schnell. Seite 0 = dahinter, 1 = rechts, 2 = links.
data class Radarziel(val stufe: Int, val seite: Int, val meter: Double, val kmh: Double)

// Liest die ANT+-Seiten des Radars (Profil Bike Radar, Gerätetyp 40)
object Radarseiten {
	private const val METER = 3.125
	private const val METER_PRO_S = 3.04

	// Seite 48 meldet die Autos 1 bis 4, Seite 49 die Autos 5 bis 8. Leere Plätze haben Stufe 0.
	fun ziele(seite: ByteArray): List<Radarziel>? {
		if (seite.size < 8 || (u(seite, 0) != 48 && u(seite, 0) != 49)) return null
		val stufen = u(seite, 1)
		val seiten = u(seite, 2)
		val weiten = u(seite, 3) or (u(seite, 4) shl 8) or (u(seite, 5) shl 16)
		val tempo = u(seite, 6) or (u(seite, 7) shl 8)
		return (0 until 4).mapNotNull { i ->
			val stufe = stufen shr (i * 2) and 3
			if (stufe == 0) return@mapNotNull null
			Radarziel(stufe, seiten shr (i * 2) and 3, (weiten shr (i * 6) and 63) * METER, (tempo shr (i * 4) and 15) * METER_PRO_S * 3.6)
		}
	}

	// Seite 82: Akkuzustand 1 = neu, 2 = gut, 3 = ok, 4 = schwach, 5 = leer
	fun akku(seite: ByteArray): Int? {
		if (seite.size < 8 || u(seite, 0) != 82) return null
		return (u(seite, 7) shr 4 and 7).takeIf { it in 1..5 }
	}

	private fun u(seite: ByteArray, i: Int): Int = seite[i].toInt() and 0xFF
}

data class Variafund(val nummer: Int, val radar: Boolean, val licht: Boolean, val rssi: Int?, val zuletzt: Long)

enum class Variazustand { AUS, KEIN_ANT, SUCHT, VERBINDET, VERBUNDEN }

data class Variastand(
	val zustand: Variazustand,
	val nummer: Int?,
	val ziele: List<Radarziel>,
	val akku: Int?,
	val seiten: Int,
	val seit: Long?,
	val funde: List<Variafund>,
	val suchtBis: Long?,
	val diagnose: String,
)

// Testversion: verbindet sich nur, solange das Menü offen ist, und zeigt, ob Daten vom Varia kommen
object VariaDirekt {
	private const val RF = 57
	private const val PERIODE = 4084
	private const val RADAR = 40
	private const val LICHT = 35
	private const val SUCHE_MS = 30_000L
	private const val STILLE_MS = 30_000L
	private val haupt = Handler(Looper.getMainLooper())
	private var context: Context? = null
	private var gebunden = false
	private var anbieter: AntChannelProvider? = null
	// Je ein Suchkanal für Radar und Licht, wie bei jedem ANT+-Gerät mit Platzhalter-Nummer
	private val suchkanaele = ConcurrentHashMap<Int, AntChannel>()
	private var radarkanal: AntChannel? = null
	private val funde = ConcurrentHashMap<Int, Variafund>()

	@Volatile
	private var zustand = Variazustand.AUS

	@Volatile
	private var suchtBis: Long? = null

	@Volatile
	private var ziele1: List<Radarziel> = emptyList()

	@Volatile
	private var ziele2: List<Radarziel> = emptyList()

	@Volatile
	private var akku: Int? = null

	@Volatile
	private var seiten = 0

	@Volatile
	private var letzte = 0L

	@Volatile
	private var seit: Long? = null

	// Für die Fehlersuche im Test: was vom Funk kommt
	@Volatile
	private var nachrichten = 0

	@Volatile
	private var ereignis = ""

	@Volatile
	private var fehler = ""

	private val arten = ConcurrentHashMap<String, Int>()

	@Volatile
	private var mitZusatz = 0

	@Volatile
	private var zuletztId = ""

	@Volatile
	private var zuletztSeite = ""

	private val verbindung = object : ServiceConnection {
		override fun onServiceConnected(name: ComponentName?, dienst: IBinder?) {
			anbieter = try {
				AntService(dienst).channelProvider
			} catch (e: Exception) {
				Timber.w(e, "Varia: kein ANT-Kanalanbieter")
				null
			}
			if (anbieter == null) {
				zustand = Variazustand.KEIN_ANT
				return
			}
			weiter()
		}

		override fun onServiceDisconnected(name: ComponentName?) {
			anbieter = null
			suchkanaele.clear()
			radarkanal = null
			if (gebunden) zustand = Variazustand.VERBINDET
		}
	}

	// Beim Öffnen des Menüs: verbinden, wenn ein Varia gespeichert ist
	fun starten(context: Context) {
		val app = context.applicationContext
		this.context = app
		if (!gebunden) {
			gebunden = try {
				AntService.bindService(app, verbindung)
			} catch (e: Exception) {
				Timber.w(e, "Varia: ANT-Dienst nicht erreichbar")
				false
			}
			if (!gebunden) zustand = Variazustand.KEIN_ANT
		} else {
			weiter()
		}
		haupt.removeCallbacks(waechter)
		haupt.postDelayed(waechter, 5_000)
	}

	fun anhalten() {
		haupt.removeCallbacks(waechter)
		sucheBeenden()
		radarSchliessen()
		if (gebunden) {
			try {
				context?.unbindService(verbindung)
			} catch (e: Exception) {
				Timber.w(e, "Varia: Abmelden")
			}
		}
		gebunden = false
		anbieter = null
		zustand = Variazustand.AUS
	}

	fun suchen() {
		funde.clear()
		radarSchliessen()
		nachrichten = 0
		ereignis = ""
		fehler = ""
		arten.clear()
		mitZusatz = 0
		zuletztId = ""
		zuletztSeite = ""
		suchtBis = System.currentTimeMillis() + SUCHE_MS
		zustand = Variazustand.SUCHT
		weiter()
		haupt.postDelayed({ if (zustand == Variazustand.SUCHT) sucheBeenden() }, SUCHE_MS)
	}

	fun verbinden(nummer: Int) {
		context?.let { Einstellungen.variaSetzen(it, nummer) }
		sucheBeenden()
		weiter()
	}

	fun vergessen() {
		context?.let { Einstellungen.variaSetzen(it, null) }
		radarSchliessen()
		zustand = Variazustand.AUS
	}

	fun stand(): Variastand {
		val nummer = context?.let { Einstellungen.varia(it) }
		val jetzt = System.currentTimeMillis()
		val aktuell = if (zustand == Variazustand.VERBUNDEN && jetzt - letzte > 3_000) Variazustand.VERBINDET else zustand
		val diagnose = "Suchkanäle ${suchkanaele.keys.sorted()} · Radarkanal ${if (radarkanal != null) "offen" else "zu"} · Nachrichten $nachrichten (" +
			arten.entries.sortedBy { it.key }.joinToString(", ") { "${it.key} ${it.value}" } + ") · mit Kennung $mitZusatz" +
			(if (zuletztId.isNotEmpty()) " · Kennung $zuletztId" else "") + (if (zuletztSeite.isNotEmpty()) " · Seite $zuletztSeite" else "") +
			(if (ereignis.isNotEmpty()) " · $ereignis" else "") + (if (fehler.isNotEmpty()) " · Fehler: $fehler" else "")
		return Variastand(aktuell, nummer, (ziele1 + ziele2).sortedBy { it.meter }, akku, seiten, seit, funde.values.sortedByDescending { it.rssi ?: -128 }, suchtBis, diagnose)
	}

	// Was gerade zu tun ist: suchen oder mit dem gespeicherten Varia verbinden
	private fun weiter() {
		val app = context ?: return
		val quelle = anbieter ?: return
		if (zustand == Variazustand.SUCHT) {
			// Immer nur einen Kanal auf einmal anfordern, der Funkdienst braucht dazwischen Zeit
			val lichtAuch = (suchtBis ?: 0) - System.currentTimeMillis() < SUCHE_MS - 10_000 && funde.isEmpty()
			val typ = listOf(RADAR, LICHT).filter { it == RADAR || lichtAuch }.firstOrNull { suchkanaele[it] == null } ?: run {
				if (!lichtAuch) haupt.postDelayed({ if (zustand == Variazustand.SUCHT) weiter() }, 2_000)
				return
			}
			if (suchkanalOeffnen(quelle, app, typ)) haupt.postDelayed({ if (zustand == Variazustand.SUCHT) weiter() }, 300)
			else nochmal()
			return
		}
		val nummer = Einstellungen.varia(app) ?: run {
			zustand = Variazustand.AUS
			return
		}
		if (radarkanal == null) radarOeffnen(quelle, app, nummer)
	}

	// Ist gerade kein Kanal frei (etwa weil ein alter noch freigegeben wird), gleich noch einmal versuchen
	private fun nochmal() {
		haupt.removeCallbacks(erneut)
		haupt.postDelayed(erneut, (1_000 + Math.random() * 1_500).toLong())
	}

	private val erneut = Runnable { weiter() }

	private fun suchkanalOeffnen(quelle: AntChannelProvider, app: Context, typ: Int): Boolean {
		try {
			val kanal = quelle.acquireChannel(app, PredefinedNetwork.ANT_PLUS)
			kanal.setChannelEventHandler(object : IAntChannelEventHandler {
				override fun onReceiveMessage(art: MessageFromAntType?, nachricht: AntMessageParcel?) {
					nachrichten++
					arten.merge("$typ ${art?.name?.take(9) ?: "?"}", 1, Int::plus)
					if (nachricht == null) return
					if (art == MessageFromAntType.CHANNEL_EVENT) {
						val code = ChannelEventMessage(nachricht).eventCode
						ereignis = "$typ: $code"
						// Die Suche hat aufgegeben: neu anfangen, solange gesucht wird
						if (code == EventCode.CHANNEL_CLOSED || code == EventCode.RX_SEARCH_TIMEOUT) {
							suchkanaele.remove(typ)?.let { freigeben(it) }
							haupt.postDelayed({ if (zustand == Variazustand.SUCHT) weiter() }, 500)
						}
						return
					}
					if (art != MessageFromAntType.BROADCAST_DATA) return
					val daten = BroadcastDataMessage(nachricht)
					// Schon während der Suche zeigen, was das Radar sendet, auch ohne bekannte Nummer
					daten.payload?.let { seite ->
						zuletztSeite = (seite.firstOrNull()?.toInt()?.and(0xFF) ?: -1).toString()
						if (typ == RADAR) empfangen(seite)
						zustand = Variazustand.SUCHT
					}
					val zusatz = if (daten.hasExtendedData()) daten.extendedData else null
					val id = zusatz?.channelId
					if (id != null) mitZusatz++
					if (id != null) {
						zuletztId = "${id.deviceNumber}/${id.deviceType}"
						merken(id.deviceNumber, id.deviceType and 0x7F, if (zusatz.hasRssi()) zusatz.rssi?.rssiValue else null)
					} else {
						// Ohne Zusatzdaten fragen wir den Kanal selbst, mit wem er verbunden ist
						Thread {
							try {
								val gefunden = kanal.requestChannelId().channelId
								zuletztId = "${gefunden.deviceNumber}/${gefunden.deviceType}"
								merken(gefunden.deviceNumber, gefunden.deviceType and 0x7F, null)
							} catch (e: Exception) {
								fehler = e.javaClass.simpleName
							}
						}.start()
					}
				}

				override fun onChannelDeath() {
					suchkanaele.remove(typ)
				}
			})
			kanal.assign(ChannelType.SLAVE_RECEIVE_ONLY)
			kanal.setRfFrequency(RF)
			kanal.setPeriod(PERIODE)
			kanal.setSearchTimeout(LowPrioritySearchTimeout.MAX, HighPrioritySearchTimeout.MAX)
			kanal.setAdapterWideLibConfig(LibConfig(true, true, false))
			kanal.setChannelId(ChannelId(0, typ, 0))
			kanal.open()
			suchkanaele[typ] = kanal
			fehler = ""
			return true
		} catch (e: Exception) {
			Timber.w(e, "Varia: Suche nicht möglich")
			fehler = "${e.javaClass.simpleName} ${e.message ?: ""}".trim()
			return false
		}
	}

	private fun merken(nummer: Int, typ: Int, rssi: Int?) {
		if (nummer == 0 || (typ != RADAR && typ != LICHT)) return
		val alt = funde[nummer]
		funde[nummer] = Variafund(nummer, (alt?.radar ?: false) || typ == RADAR, (alt?.licht ?: false) || typ == LICHT, rssi ?: alt?.rssi, System.currentTimeMillis())
	}

	private fun sucheBeenden() {
		suchtBis = null
		suchkanaele.values.forEach { freigeben(it) }
		suchkanaele.clear()
		if (zustand == Variazustand.SUCHT) zustand = Variazustand.AUS
	}

	private fun radarOeffnen(quelle: AntChannelProvider, app: Context, nummer: Int) {
		zustand = Variazustand.VERBINDET
		try {
			val kanal = quelle.acquireChannel(app, PredefinedNetwork.ANT_PLUS)
			kanal.setChannelEventHandler(object : IAntChannelEventHandler {
				override fun onReceiveMessage(art: MessageFromAntType?, nachricht: AntMessageParcel?) {
					nachrichten++
					if (nachricht == null) return
					if (art == MessageFromAntType.CHANNEL_EVENT) {
						val code = ChannelEventMessage(nachricht).eventCode
						ereignis = "Radar: $code"
						// Aufgegeben: kurz warten, dann neu verbinden
						if (code == EventCode.CHANNEL_CLOSED) {
							radarkanal?.let { freigeben(it) }
							radarkanal = null
							haupt.postDelayed({ weiter() }, 2_000)
						}
						return
					}
					if (art != MessageFromAntType.BROADCAST_DATA) return
					empfangen(BroadcastDataMessage(nachricht).payload)
				}

				override fun onChannelDeath() {
					radarkanal = null
					haupt.postDelayed({ weiter() }, 3_000)
				}
			})
			kanal.assign(ChannelType.BIDIRECTIONAL_SLAVE)
			kanal.setRfFrequency(RF)
			kanal.setPeriod(PERIODE)
			kanal.setSearchTimeout(LowPrioritySearchTimeout.MAX, HighPrioritySearchTimeout.MAX)
			kanal.setChannelId(ChannelId(nummer, RADAR, 0))
			kanal.open()
			radarkanal = kanal
			fehler = ""
		} catch (e: Exception) {
			Timber.w(e, "Varia: Radarkanal nicht möglich")
			fehler = "${e.javaClass.simpleName} ${e.message ?: ""}".trim()
			nochmal()
		}
	}

	private fun empfangen(seite: ByteArray?) {
		seite ?: return
		val jetzt = System.currentTimeMillis()
		seiten++
		if (letzte == 0L || jetzt - letzte > STILLE_MS) seit = jetzt
		letzte = jetzt
		zustand = Variazustand.VERBUNDEN
		Radarseiten.ziele(seite)?.let { if (seite[0].toInt() == 48) ziele1 = it else ziele2 = it }
		Radarseiten.akku(seite)?.let { akku = it }
	}

	private fun radarSchliessen() {
		radarkanal?.let { freigeben(it) }
		radarkanal = null
		ziele1 = emptyList()
		ziele2 = emptyList()
		seiten = 0
		letzte = 0L
		seit = null
	}

	private fun freigeben(kanal: AntChannel) {
		try {
			kanal.close()
		} catch (e: Exception) {
			Timber.w(e, "Varia: Schließen")
		}
		try {
			kanal.clearChannelEventHandler()
		} catch (e: Exception) {
			Timber.w(e, "Varia: Abmelden des Kanals")
		}
		kanal.release()
	}

	// Kommt zu lange nichts, wird der Kanal neu geöffnet
	private val waechter = object : Runnable {
		override fun run() {
			val app = context
			if (app != null && gebunden && zustand != Variazustand.SUCHT && Einstellungen.varia(app) != null && radarkanal != null && System.currentTimeMillis() - letzte > STILLE_MS) {
				radarSchliessen()
				weiter()
			}
			haupt.postDelayed(this, 5_000)
		}
	}
}
