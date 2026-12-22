/*
 * Datei: Varia.kt
 * Version: 1.9.0
 * Geändert: 22.12.2026 14:34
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
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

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

// Verbindet die App direkt per ANT+ mit dem Varia: Radar lesen und Rücklicht schalten.
// Läuft, solange der Dienst der App läuft und ein Varia gespeichert ist, sonst nur bei offenem Menü.
object VariaDirekt {
	private const val RF = 57
	private const val PERIODE = 4084
	private const val RADAR = 40
	private const val LICHT = 35
	private const val SUCHE_MS = 30_000L
	private const val STILLE_MS = 30_000L
	const val DIENST = "dienst"
	const val MENU = "menu"
	private const val CONTROLLER = 0x4B.toByte()
	private val haupt = Handler(Looper.getMainLooper())
	private var context: Context? = null
	private var gebunden = false
	private var anbieter: AntChannelProvider? = null
	// Je ein Suchkanal für Radar und Licht, wie bei jedem ANT+-Gerät mit Platzhalter-Nummer
	private val suchkanaele = ConcurrentHashMap<Int, AntChannel>()
	private var radarkanal: AntChannel? = null
	private var lichtkanal: AntChannel? = null

	// Wer die Verbindung braucht: der Dienst der App und das Menü
	private val halter = mutableSetOf<String>()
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

	// Rücklicht: Stand aus Seite 1 des Lichtkanals
	@Volatile
	private var lichtZuletzt = 0L

	@Volatile
	private var lichtModus = 0

	@Volatile
	private var lichtIndex = 0

	@Volatile
	private var lichtTyp = 0

	@Volatile
	private var leuchtModus = 1

	@Volatile
	private var folge = 0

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
			lichtkanal = null
			if (gebunden) zustand = Variazustand.VERBINDET
		}
	}

	// Der Dienst hält die Verbindung während der Fahrt, das Menü zum Einrichten
	@Synchronized
	fun starten(context: Context, wer: String) {
		val app = context.applicationContext
		this.context = app
		if (wer == DIENST && Einstellungen.varia(app) == null) return
		halter += wer
		if (!gebunden) {
			gestartet = System.currentTimeMillis()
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

	@Synchronized
	fun anhalten(wer: String) {
		halter -= wer
		// Ohne Suche im Menü läuft die Verbindung für den Dienst weiter
		if (halter.isNotEmpty()) {
			if (zustand == Variazustand.SUCHT) sucheBeenden()
			return
		}
		haupt.removeCallbacks(waechter)
		sucheBeenden()
		radarSchliessen()
		lichtSchliessen()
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
		// Ab jetzt hält auch der Dienst die Verbindung, damit sie nach dem Menü weiterläuft
		synchronized(this) { halter += DIENST }
		sucheBeenden()
		weiter()
	}

	fun vergessen() {
		context?.let { Einstellungen.variaSetzen(it, null) }
		radarSchliessen()
		lichtSchliessen()
		synchronized(this) { halter -= DIENST }
		zustand = Variazustand.AUS
	}

	fun stand(): Variastand {
		val nummer = context?.let { Einstellungen.varia(it) }
		val jetzt = System.currentTimeMillis()
		val aktuell = if (zustand == Variazustand.VERBUNDEN && jetzt - letzte > 3_000) Variazustand.VERBINDET else zustand
		val diagnose = "Suchkanäle ${suchkanaele.keys.sorted()} · Radarkanal ${if (radarkanal != null) "offen" else "zu"} · Licht ${if (lichtBereit()) (if (lichtAn) "an" else "aus") else if (lichtkanal != null) "sucht" else "zu"} · Lichtnummer $lichtIndex · Auto-Anmeldung ${autoAnmeldungen}× ab ${autoErste} s${if (verbundenNach >= 0) " · verbunden nach $verbundenNach s" else ""} · Lichttyp $lichtTyp · Lichtseiten ${lichtSeiten.toSortedMap().values.joinToString(" | ")} · Modus $lichtModus · Befehl $befehl · zuletzt gesteuert von ${if (bestaetigt == 0xFF) "niemand" else "$bestaetigt"} (App ${CONTROLLER.toInt() and 0xFF}) · Verbinden $verbindenGesendet× · Funk zugestellt $zugestellt, nicht $nichtZugestellt · Sendeart $sendeart_ · Nachrichten $nachrichten (" +
			arten.entries.sortedBy { it.key }.joinToString(", ") { "${it.key} ${it.value}" } + ") · mit Kennung $mitZusatz" +
			(if (zuletztId.isNotEmpty()) " · Kennung $zuletztId" else "") + (if (zuletztSeite.isNotEmpty()) " · Seite $zuletztSeite" else "") +
			(if (ereignis.isNotEmpty()) " · $ereignis" else "") + (if (fehler.isNotEmpty()) " · Fehler: $fehler" else "")
		return Variastand(aktuell, nummer, (ziele1 + ziele2).sortedBy { it.meter }, akku, seiten, seit, funde.values.sortedByDescending { it.rssi ?: -128 }, suchtBis, diagnose)
	}

	// Was gerade zu tun ist: suchen oder mit dem gespeicherten Varia verbinden
	// Das ANT+-Labor braucht die Kanäle für sich: solange gesperrt, öffnet die normale Verbindung nichts
	@Volatile
	private var gesperrt = false

	fun sperren() {
		gesperrt = true
		haupt.post {
			sucheBeenden()
			radarSchliessen()
			lichtSchliessen()
		}
	}

	fun freigeben() {
		gesperrt = false
		haupt.postDelayed({ weiter() }, 1_000)
	}

	private fun weiter() {
		if (gesperrt) return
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
		if (radarkanal == null) {
			radarOeffnen(quelle, app, nummer)
			// Der Lichtkanal kommt einen Moment später, der Funkdienst braucht dazwischen Zeit
			haupt.postDelayed({ weiter() }, 1_500)
			return
		}
		if (lichtkanal == null) lichtOeffnen(quelle, app, nummer)
	}

	// Liefert das Varia seit mindestens 30 Sekunden keine Daten, obwohl es verbunden sein sollte
	fun weg(jetzt: Long): Boolean = DIENST in halter && zustand != Variazustand.SUCHT && jetzt - maxOf(letzte, gestartet) > STILLE_MS

	@Volatile
	private var gestartet = 0L

	// Kommen die Radardaten gerade direkt vom Varia?
	fun radarAktiv(jetzt: Long): Boolean = jetzt - letzte < 5_000

	fun lichtBereit(jetzt: Long = System.currentTimeMillis()): Boolean = lichtkanal != null && jetzt - lichtZuletzt < 5_000

	val lichtAn: Boolean
		get() = lichtModus != 0

	// Schaltet das Rücklicht: an mit der zuletzt genutzten Leuchtart, sonst Dauerlicht.
	// Ein Varia nimmt Befehle erst an, wenn ein Steuergerät es verbunden hat (Seite 33). Danach meldet es Lichtnummer 1.
	// Befehle laufen nacheinander, jeder wartet auf die Quittung des Funks, bevor der nächste kommt.
	fun licht(an: Boolean) {
		val kanal = lichtkanal ?: return
		lichtArbeiter.execute {
			try {
				if (lichtIndex == 0) {
					val id = try {
						kanal.requestChannelId().channelId
					} catch (e: Exception) {
						null
					}
					val nummer = id?.deviceNumber ?: (context?.let(Einstellungen::varia) ?: return@execute)
					val sendeart = id?.transmissionType ?: 0
					sendeart_ = sendeart
					for (versuch in 1..3) {
						verbindenGesendet++
						senden(kanal, Lichtbefehle.verbinden(lichtTyp, nummer, sendeart, CONTROLLER))
						// Warten, bis das Licht seine neue Nummer meldet
						repeat(10) { if (lichtIndex == 0) Thread.sleep(200) }
						if (lichtIndex != 0) break
					}
				}
				folge = (folge + 1) and 0xFF
				val ergebnis = senden(kanal, Lichtbefehle.schalten(lichtIndex, lichtTyp, folge, CONTROLLER, an, leuchtModus))
				befehl = "#$folge ${if (an) "an" else "aus"} an Licht $lichtIndex $ergebnis"
			} catch (e: Exception) {
				fehler = "Licht: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
			}
		}
	}

	// Sendet bestätigt und wartet auf das Ergebnis: zugestellt, nicht zugestellt oder keine Antwort
	private fun senden(kanal: AntChannel, daten: ByteArray): String {
		repeat(4) {
			letzterBefehl = System.currentTimeMillis()
			quittungen.clear()
			try {
				kanal.startSendAcknowledgedData(daten)
			} catch (e: Exception) {
				// Läuft noch eine Übertragung, kurz warten und neu versuchen
				Thread.sleep(400)
				return@repeat
			}
			when (quittungen.poll(2, TimeUnit.SECONDS)) {
				true -> {
					zugestellt++
					return "zugestellt"
				}
				false -> nichtZugestellt++
				null -> return "ohne Antwort"
			}
			Thread.sleep(250)
		}
		return "nicht zugestellt"
	}

	private val lichtArbeiter = Executors.newSingleThreadExecutor()
	private val quittungen = LinkedBlockingQueue<Boolean>()

	private val lichtSeiten = ConcurrentHashMap<Int, String>()

	@Volatile
	private var lichtErsterEmpfang = 0L

	@Volatile
	private var lichtLetzterEmpfang = 0L

	@Volatile
	private var autoZuletzt = 0L

	@Volatile
	private var autoAnmeldungen = 0

	@Volatile
	private var autoErste = -1L

	@Volatile
	private var verbundenNach = -1L

	@Volatile
	private var letzterBefehl = 0L

	@Volatile
	private var zugestellt = 0

	@Volatile
	private var nichtZugestellt = 0

	@Volatile
	private var sendeart_ = -1

	// Versuchsreihe: verschiedene Wege, das Licht auszuschalten. Welcher wirkt, zeigt das Licht selbst.
	fun lichtVersuch(nr: Int) {
		val kanal = lichtkanal ?: return
		lichtArbeiter.execute {
			try {
				val nummer = context?.let(Einstellungen::varia) ?: return@execute
				val sendeart = if (sendeart_ > 0) sendeart_ else try {
					kanal.requestChannelId().channelId.transmissionType.also { sendeart_ = it }
				} catch (e: Exception) {
					0
				}
				folge = (folge + 1) and 0xFF
				val daten = when (nr) {
					// Alle Lichter, jeder Lichttyp
					1 -> byteArrayOf(34, 0, 0xF8.toByte(), folge.toByte(), CONTROLLER, 0, 1, 0xFF.toByte())
					// Anmelden und dabei ausschalten, ohne Nebenlichter
					2 -> byteArrayOf(33, 1, 0, CONTROLLER, ((lichtTyp shl 5) or (1 shl 3)).toByte(), (nummer and 0xFF).toByte(), ((nummer shr 8) and 0xFF).toByte(), sendeart.toByte())
					// Anmelden und dabei ausschalten, ein Nebenlicht
					3 -> byteArrayOf(33, 1, 1, CONTROLLER, ((lichtTyp shl 5) or (1 shl 3)).toByte(), (nummer and 0xFF).toByte(), ((nummer shr 8) and 0xFF).toByte(), sendeart.toByte())
					// Als Rundsendung statt mit Quittung
					else -> byteArrayOf(34, 0, 0xF8.toByte(), folge.toByte(), CONTROLLER, 0, 1, 0xFF.toByte())
				}
				val ergebnis = if (nr == 4) {
					kanal.setBroadcastData(daten)
					"rundgesendet"
				} else {
					senden(kanal, daten)
				}
				befehl = "Versuch $nr: ${daten.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }} $ergebnis"
			} catch (e: Exception) {
				fehler = "Licht: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
			}
		}
	}

	@Volatile
	private var befehl = "keiner"

	@Volatile
	private var verbindenGesendet = 0

	@Volatile
	private var bestaetigt = 0xFF

	private fun lichtOeffnen(quelle: AntChannelProvider, app: Context, nummer: Int) {
		try {
			val kanal = quelle.acquireChannel(app, PredefinedNetwork.ANT_PLUS)
			kanal.setChannelEventHandler(object : IAntChannelEventHandler {
				override fun onReceiveMessage(art: MessageFromAntType?, nachricht: AntMessageParcel?) {
					if (nachricht == null) return
					if (art == MessageFromAntType.CHANNEL_EVENT) {
						when (ChannelEventMessage(nachricht).eventCode) {
							EventCode.TRANSFER_TX_COMPLETED -> quittungen.offer(true)
							EventCode.TRANSFER_TX_FAILED -> quittungen.offer(false)
							else -> {}
						}
					}
					if (art == MessageFromAntType.CHANNEL_EVENT && ChannelEventMessage(nachricht).eventCode == EventCode.CHANNEL_CLOSED) {
						lichtkanal?.let { freigeben(it) }
						lichtkanal = null
						haupt.postDelayed({ weiter() }, 2_000)
						return
					}
					if (art != MessageFromAntType.BROADCAST_DATA) return
					val seite = BroadcastDataMessage(nachricht).payload ?: return
					if (seite.size < 8) return
					// Rohdaten aller Seiten des Lichts für die Diagnose
					lichtSeiten[seite[0].toInt() and 0xFF] = seite.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
					if (seite[0].toInt() != 1) return
					lichtZuletzt = System.currentTimeMillis()
					lichtIndex = seite[1].toInt() and 0x3F
					lichtTyp = (seite[2].toInt() shr 2) and 7
					lichtModus = (seite[6].toInt() and 0xFF) shr 2
					bestaetigt = seite[4].toInt() and 0xFF
					// Verbunden: spätestens alle 20 Sekunden etwas senden, sonst trennt das Licht
					val jetzt = lichtZuletzt
					if (lichtIndex != 0 && jetzt - letzterBefehl > 20_000) {
						letzterBefehl = jetzt
						lichtArbeiter.execute { lichtkanal?.let { k -> senden(k, Lichtbefehle.anfrage(lichtIndex, 18)) } }
					}
					if (lichtModus != 0) leuchtModus = lichtModus
					// Wie ein Garmin-Tacho: sofort anmelden, sobald das Licht unverbunden auftaucht.
					// Vermutlich nimmt das Varia die Anmeldung nur kurz nach dem Einschalten an.
					if (jetzt - lichtLetzterEmpfang > 15_000) {
						lichtErsterEmpfang = jetzt
						autoAnmeldungen = 0
						autoErste = -1L
					}
					lichtLetzterEmpfang = jetzt
					if (lichtIndex == 0 && autoAnmeldungen < 8 && jetzt - autoZuletzt > 2_500) {
						autoZuletzt = jetzt
						autoAnmeldungen++
						if (autoErste < 0) autoErste = (jetzt - lichtErsterEmpfang) / 1000
						val sendeart = if (sendeart_ > 0) sendeart_ else 0x85
						val nummer = context?.let(Einstellungen::varia)
						if (nummer != null) lichtArbeiter.execute { lichtkanal?.let { k -> senden(k, Lichtbefehle.verbinden(lichtTyp, nummer, sendeart, CONTROLLER)) } }
					}
					if (lichtIndex != 0 && verbundenNach < 0) verbundenNach = (jetzt - lichtErsterEmpfang) / 1000
				}

				override fun onChannelDeath() {
					lichtkanal = null
					haupt.postDelayed({ weiter() }, 3_000)
				}
			})
			kanal.assign(ChannelType.BIDIRECTIONAL_SLAVE)
			kanal.setRfFrequency(RF)
			kanal.setPeriod(PERIODE)
			// Nur im Hintergrund suchen: eine Suche mit Vorrang stört den Empfang des Radars, solange das Licht nicht sendet
			kanal.setSearchTimeout(LowPrioritySearchTimeout.MAX, HighPrioritySearchTimeout.DISABLED)
			kanal.setChannelId(ChannelId(nummer, LICHT, 0))
			kanal.open()
			lichtkanal = kanal
		} catch (e: Exception) {
			Timber.w(e, "Varia: Lichtkanal nicht möglich")
			fehler = "Licht: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
			nochmal()
		}
	}

	private fun lichtSchliessen() {
		lichtkanal?.let { freigeben(it) }
		lichtkanal = null
		lichtZuletzt = 0L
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
		Radarseiten.ziele(seite)?.let {
			if (seite[0].toInt() == 48) ziele1 = it else ziele2 = it
			// An die Radarfunktionen der App weitergeben, wie sonst die Werte vom Karoo
			if (seite[0].toInt() == 48) {
				val alle = ziele1 + ziele2
				Radarverkehr.direkt(alle.maxOfOrNull { z -> z.stufe } ?: 0, alle.map { z -> z.meter }, jetzt)
			}
		}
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
			if (!gesperrt && app != null && gebunden && zustand != Variazustand.SUCHT && Einstellungen.varia(app) != null && radarkanal != null && System.currentTimeMillis() - letzte > STILLE_MS) {
				radarSchliessen()
				weiter()
			}
			haupt.postDelayed(this, 5_000)
		}
	}
}

// Befehle an ein ANT+-Fahrradlicht (Profil Bike Lights). Feldbelegung wie in Smart Bike Lights von maca88 (MIT), das Varia-Lichter so steuert.
object Lichtbefehle {
	// Seite 33: verbindet das Licht als Hauptlicht 1 mit diesem Steuergerät, Leuchtart bleibt
	fun verbinden(typ: Int, nummer: Int, sendeart: Int, steuergeraet: Byte) = byteArrayOf(
		33,
		1,
		0xFF.toByte(),
		steuergeraet,
		((typ and 7) shl 5).toByte(),
		(nummer and 0xFF).toByte(),
		((nummer shr 8) and 0xFF).toByte(),
		sendeart.toByte(),
	)

	// Seite 70: bittet das Licht um eine Seite, hier Seite 18. Hält die Verbindung, wenn 30 Sekunden kein Befehl kam.
	fun anfrage(index: Int, seite: Int) = byteArrayOf(70, index.toByte(), 0xFF.toByte(), 0, 0, 1, seite.toByte(), 1)

	// Seite 34: Licht aus (Strahl aus) oder an mit der gewünschten Leuchtart
	fun schalten(index: Int, typ: Int, folge: Int, steuergeraet: Byte, an: Boolean, modus: Int) = byteArrayOf(
		34,
		index.toByte(),
		((typ and 0xF) shl 4).toByte(),
		folge.toByte(),
		steuergeraet,
		0x10,
		(if (an) (modus and 0x3F) shl 2 else 1).toByte(),
		0xFF.toByte(),
	)
}
