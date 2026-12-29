/*
 * Datei: AntLabor.kt
 * Version: 1.1.0
 * Geändert: 29.12.2026 16:20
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
import com.dsi.ant.message.fromant.AcknowledgedDataMessage
import com.dsi.ant.message.fromant.BroadcastDataMessage
import com.dsi.ant.message.fromant.BurstTransferDataMessage
import com.dsi.ant.message.fromant.ChannelEventMessage
import com.dsi.ant.message.fromant.DataMessage
import com.dsi.ant.message.fromant.MessageFromAntType
import com.dsi.ant.message.ipc.AntMessageParcel
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.ReleaseAnt
import io.hammerhead.karooext.models.RequestAnt
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// Eine Zeile des Diagnoseprotokolls. „neu“ heißt: diese Seite hat sich seit der letzten gleichen Seite geändert.
data class Laborzeile(val zeit: Long, val text: String, val neu: Boolean)

// ANT+-Diagnoselabor: öffnet eigene Kanäle mit frei wählbaren Werten, protokolliert alles und sendet beliebige Seiten.
// Solange es läuft, ist die normale Varia-Verbindung gesperrt, damit sich die Kanäle nicht in die Quere kommen.
object AntLabor {
	private class Kanal(val name: String, val geraetetyp: Int) {
		@Volatile
		var kanal: AntChannel? = null

		@Volatile
		var echteId = "noch keine"

		@Volatile
		var empfangen = 0

		@Volatile
		var gesendet = 0

		@Volatile
		var idGelesen = false

		@Volatile
		var sendeart = -1
		val zuletzt = mutableMapOf<Int, String>()
		val quittungen = LinkedBlockingQueue<Boolean>()
	}

	private val haupt = Handler(Looper.getMainLooper())
	private val arbeiter = Executors.newSingleThreadExecutor()
	private val uhr = SimpleDateFormat("HH:mm:ss.SSS", Locale.GERMANY)
	private val protokoll = ArrayDeque<Laborzeile>()
	private const val PROTOKOLL_MAX = 20_000

	@Volatile
	var laeuft = false
		private set

	@Volatile
	var einstellung = Laboreinstellung()
		private set

	private var context: Context? = null
	private var gebunden = false
	private var anbieter: AntChannelProvider? = null
	private val kanaele = mutableMapOf<String, Kanal>()

	// Lichtstand aus Seite 1 und der Garmin-Seite 7
	@Volatile
	private var lichtIndex = -1

	@Volatile
	private var lichtModus = -1

	@Volatile
	private var lichtTyp = 0

	@Volatile
	private var letzterBefehl = -1

	@Volatile
	private var seite7 = "noch nicht empfangen"

	@Volatile
	private var anmeldungen = 0

	@Volatile
	private var anmeldungZuletzt = 0L

	@Volatile
	private var folgeNummer = 0

	// Weg wie Laser Fields: ANT beim Karoo anfordern, als Hauptlicht 1 im geteilten Kanal anmelden, dann Licht 1 schalten
	@Volatile
	var laser = false
		private set

	@Volatile
	private var laserVersuche = 0

	@Volatile
	private var laserNaechster = 0L

	@Volatile
	private var laserHaltenAb = 0L

	@Volatile
	private var dauerStufe = 4

	@Volatile
	private var letzteAntwort = -1

	private var karoo: KarooSystemService? = null
	private const val ANT_KENNUNG = "karooapp-labor"

	private val verbindung = object : ServiceConnection {
		override fun onServiceConnected(name: ComponentName?, dienst: IBinder?) {
			anbieter = try {
				AntService(dienst).channelProvider
			} catch (e: Exception) {
				schreiben("FEHLER kein ANT-Kanalanbieter: ${e.javaClass.simpleName}")
				null
			}
			if (anbieter == null) return
			schreiben("ANT-Dienst verbunden")
			oeffnenNacheinander()
		}

		override fun onServiceDisconnected(name: ComponentName?) {
			anbieter = null
			kanaele.values.forEach { it.kanal = null }
			schreiben("ANT-Dienst getrennt")
		}
	}

	fun starten(context: Context, e: Laboreinstellung) {
		if (laeuft) anhalten()
		e.fehler()?.let {
			schreiben("FEHLER Einstellung: $it")
			return
		}
		val app = context.applicationContext
		this.context = app
		einstellung = e
		laeuft = true
		lichtIndex = -1
		lichtModus = -1
		letzterBefehl = -1
		seite7 = "noch nicht empfangen"
		anmeldungen = 0
		kanaele.clear()
		schreiben("START ${e.modus.text} · Nummer ${e.nummer} · Sendeart 0x${"%02X".format(e.sendeart)} · Controller 0x${"%02X".format(e.controller)} · ${e.kanaltyp.text} · ${e.frequenz} · Periode ${e.periode} · ${e.reihenfolge.text} · ${e.verzoegerungMs} ms · Auto-Anmeldung ${if (e.autoAnmeldung) "an" else "aus"}")
		// Exklusiv: die normale Varia-Verbindung gibt ihre Kanäle frei und öffnet keine neuen
		VariaDirekt.sperren()
		antAnfordern(app)
		if (e.modus.bleRadar) {
			VariaBle.beobachter = { schreiben("BLE $it") }
			VariaBle.starten(app)
		}
		if (e.modus.antLicht || e.modus.antRadar) {
			gebunden = try {
				AntService.bindService(app, verbindung)
			} catch (ex: Exception) {
				schreiben("FEHLER ANT-Dienst nicht erreichbar: ${ex.javaClass.simpleName}")
				false
			}
		}
	}

	fun anhalten() {
		if (!laeuft) return
		laeuft = false
		haupt.removeCallbacksAndMessages(null)
		kanaele.values.forEach { k -> k.kanal?.let { schliessen(k.name, it) }; k.kanal = null }
		if (gebunden) {
			try {
				context?.unbindService(verbindung)
			} catch (e: Exception) {
			}
		}
		gebunden = false
		anbieter = null
		if (einstellung.modus.bleRadar) {
			VariaBle.beobachter = null
			VariaBle.beenden()
		}
		laser = false
		karoo?.let {
			try {
				it.dispatch(ReleaseAnt(ANT_KENNUNG))
				it.disconnect()
			} catch (e: Exception) {
			}
			schreiben("ANT beim Karoo freigegeben (ReleaseAnt)")
		}
		karoo = null
		schreiben("STOPP, normale Varia-Verbindung wieder frei")
		VariaDirekt.freigeben()
	}

	// Kanäle in der gewählten Reihenfolge und mit Pause dazwischen öffnen
	private fun oeffnenNacheinander() {
		val e = einstellung
		val liste = mutableListOf<Pair<String, Int>>()
		if (e.modus.antLicht) liste += "Licht" to e.lichtTyp
		if (e.modus.antRadar) liste += "Radar" to e.radarTyp
		if (e.reihenfolge == Laborreihenfolge.RADAR_ZUERST) liste.reverse()
		liste.forEachIndexed { i, (name, typ) ->
			haupt.postDelayed({ if (laeuft) oeffnen(name, typ) }, i.toLong() * e.verzoegerungMs)
		}
	}

	private fun oeffnen(name: String, typ: Int) {
		val app = context ?: return
		val quelle = anbieter ?: return
		val e = einstellung
		val k = Kanal(name, typ)
		kanaele[name] = k
		try {
			val kanal = quelle.acquireChannel(app, PredefinedNetwork.ANT_PLUS)
			kanal.setChannelEventHandler(object : IAntChannelEventHandler {
				override fun onReceiveMessage(art: MessageFromAntType?, nachricht: AntMessageParcel?) {
					if (nachricht != null && art != null) empfangen(k, art, nachricht)
				}

				override fun onChannelDeath() {
					k.kanal = null
					schreiben("$name: Kanal beendet")
				}
			})
			kanal.assign(
				when (e.kanaltyp) {
					Laborkanaltyp.SLAVE -> ChannelType.BIDIRECTIONAL_SLAVE
					Laborkanaltyp.SHARED_SLAVE -> ChannelType.SHARED_BIDIRECTIONAL_SLAVE
					Laborkanaltyp.NUR_EMPFANG -> ChannelType.SLAVE_RECEIVE_ONLY
				},
			)
			kanal.setRfFrequency(e.frequenz)
			kanal.setPeriod(e.periode)
			// Nur im Hintergrund suchen, eine Suche mit Vorrang stört den anderen Kanal
			kanal.setSearchTimeout(LowPrioritySearchTimeout.MAX, HighPrioritySearchTimeout.DISABLED)
			try {
				kanal.setAdapterWideLibConfig(LibConfig(true, true, false))
			} catch (ex: Exception) {
			}
			kanal.setChannelId(ChannelId(e.nummer, typ, e.sendeart))
			kanal.open()
			k.kanal = kanal
			schreiben("$name: Kanal offen, gesucht ${e.nummer}/$typ/0x${"%02X".format(e.sendeart)}")
		} catch (ex: Exception) {
			schreiben("FEHLER $name: Kanal nicht möglich: ${ex.javaClass.simpleName} ${ex.message ?: ""}")
		}
	}

	private fun empfangen(k: Kanal, art: MessageFromAntType, nachricht: AntMessageParcel) {
		when (art) {
			MessageFromAntType.CHANNEL_EVENT -> {
				val code = ChannelEventMessage(nachricht).eventCode
				when (code) {
					EventCode.TRANSFER_TX_COMPLETED -> k.quittungen.offer(true)
					EventCode.TRANSFER_TX_FAILED -> k.quittungen.offer(false)
					else -> {}
				}
				// Empfangsfehler kommen oft, nur bei Änderung des Codes festhalten
				val schluessel = -1
				val text = "Ereignis $code"
				if (k.zuletzt[schluessel] != text || code != EventCode.RX_FAIL) {
					k.zuletzt[schluessel] = text
					schreiben("RX ${k.name} $text")
				}
				if (code == EventCode.CHANNEL_CLOSED) {
					k.kanal?.let { schliessen(k.name, it) }
					k.kanal = null
				}
			}
			MessageFromAntType.BROADCAST_DATA, MessageFromAntType.ACKNOWLEDGED_DATA, MessageFromAntType.BURST_TRANSFER_DATA -> {
				val nachrichtDaten: DataMessage = when (art) {
					MessageFromAntType.BROADCAST_DATA -> BroadcastDataMessage(nachricht)
					MessageFromAntType.ACKNOWLEDGED_DATA -> AcknowledgedDataMessage(nachricht)
					else -> BurstTransferDataMessage(nachricht)
				}
				val d = nachrichtDaten.payload ?: return
				if (d.size < 8) return
				k.empfangen++
				val kurz = when (art) {
					MessageFromAntType.BROADCAST_DATA -> "B"
					MessageFromAntType.ACKNOWLEDGED_DATA -> "A"
					else -> "Burst"
				}
				val roh = Laborhex.text(d)
				val seite = d[0].toInt() and 0xFF
				val neu = k.zuletzt[seite] != roh
				k.zuletzt[seite] = roh
				schreiben("RX ${k.name} $kurz $roh | ${Laborseiten.beschreiben(k.geraetetyp, d, einstellung.controller)}", neu)
				if (!k.idGelesen) {
					k.idGelesen = true
					arbeiter.execute { kanalIdLesen(k) }
				}
				if (k.geraetetyp == einstellung.lichtTyp) lichtAuswerten(k, d)
			}
			else -> {}
		}
	}

	private fun kanalIdLesen(k: Kanal) {
		val kanal = k.kanal ?: return
		try {
			val id = kanal.requestChannelId().channelId
			k.echteId = "${id.deviceNumber}/${id.deviceType}/0x${"%02X".format(id.transmissionType)}"
			k.sendeart = id.transmissionType
			schreiben("${k.name}: tatsächliche Kanal-ID ${k.echteId}")
		} catch (e: Exception) {
			k.echteId = "nicht lesbar"
			schreiben("${k.name}: Kanal-ID nicht lesbar (${e.javaClass.simpleName})")
		}
	}

	// Bittet den Karoo, den ANT-Funk für die App einzuschalten (karoo-ext RequestAnt)
	private fun antAnfordern(app: Context) {
		if (karoo != null) return
		val dienst = KarooSystemService(app)
		karoo = dienst
		try {
			dienst.connect { verbunden ->
				if (verbunden && karoo === dienst) {
					dienst.dispatch(RequestAnt(ANT_KENNUNG))
					schreiben("ANT beim Karoo angefordert (RequestAnt)")
				}
			}
		} catch (e: Exception) {
			schreiben("FEHLER RequestAnt: ${e.javaClass.simpleName}")
		}
	}

	// Startet den Laser-Weg; das Labor muss mit Lichtkanal laufen
	fun laserStarten() {
		if (!laeuft || !einstellung.modus.antLicht) {
			schreiben("FEHLER Laser-Weg: erst das Labor mit Lichtkanal starten")
			return
		}
		laser = true
		laserVersuche = 0
		laserNaechster = 0L
		laserHaltenAb = 0L
		schreiben("LASER Weg gestartet: Anmeldung als Hauptlicht 1, Kanalart geteilt (…6)")
	}

	fun laserLicht(an: Boolean) {
		if (lichtIndex != 1) {
			schreiben("FEHLER Laser-Licht: noch keine Lichtnummer 1")
			return
		}
		val folge = (maxOf(letzteAntwort, 0) + 1) and 0xFF
		senden("Licht", Laborvorlagen.laserSchalten(einstellung, folge, an, dauerStufe), true, 1, 0)
	}

	private fun laserTakt(k: Kanal, index: Int) {
		val jetzt = System.currentTimeMillis()
		if (index == 1) {
			if (laserHaltenAb == 0L) {
				laserHaltenAb = jetzt + 45_000
				schreiben("LASER verbunden: Lichtnummer 1")
			} else if (jetzt >= laserHaltenAb) {
				laserHaltenAb = jetzt + 45_000
				senden(k.name, Laborvorlagen.laserHalten, true, 1, 0)
			}
			return
		}
		laserHaltenAb = 0L
		if (index != 0 || jetzt < laserNaechster) return
		laserVersuche++
		laserNaechster = jetzt + if (laserVersuche < 3) 2_000L else 30_000L
		val sendeart = if (k.sendeart >= 0) k.sendeart else einstellung.sendeart
		schreiben("LASER Anmeldung $laserVersuche")
		senden(k.name, Laborvorlagen.laserAnmelden(einstellung, sendeart), true, 1, 0)
	}

	private fun lichtAuswerten(k: Kanal, d: ByteArray) {
		when (d[0].toInt() and 0xFF) {
			1 -> {
				val index = d[1].toInt() and 0x3F
				if (index != lichtIndex && lichtIndex >= 0) schreiben("LICHT Lichtnummer $lichtIndex → $index")
				lichtIndex = index
				lichtTyp = (d[2].toInt() shr 2) and 7
				lichtModus = (d[6].toInt() and 0xFF) shr 2
				letzterBefehl = d[4].toInt() and 0xFF
				letzteAntwort = letzterBefehl
				if (lichtModus in 1..5) dauerStufe = lichtModus
				if (laser) laserTakt(k, index)
				val jetzt = System.currentTimeMillis()
				if (einstellung.autoAnmeldung && index == 0 && anmeldungen < 8 && jetzt - anmeldungZuletzt > 2_500) {
					anmeldungZuletzt = jetzt
					anmeldungen++
					schreiben("AUTO Anmeldung ${anmeldungen}/8")
					senden(k.name, Laborvorlagen.anmelden(einstellung, lichtTyp), true, 1, 0)
				}
			}
			7 -> seite7 = Laborseiten.beschreibeSeite7(d, einstellung.controller)
		}
	}

	// Sendet eine Seite, bestätigt (mit Funkquittung) oder als Rundsendung, mehrfach mit Abstand
	fun senden(kanalName: String, daten: ByteArray, bestaetigt: Boolean, mal: Int, abstandMs: Int) {
		arbeiter.execute { sendenJetzt(kanalName, daten, bestaetigt, mal, abstandMs) }
	}

	private fun sendenJetzt(kanalName: String, daten: ByteArray, bestaetigt: Boolean, mal: Int, abstandMs: Int) {
		val k = kanaele[kanalName]
		val kanal = k?.kanal
		if (k == null || kanal == null) {
			schreiben("FEHLER $kanalName: Kanal nicht offen")
			return
		}
		repeat(mal) { nr ->
			k.gesendet++
			val beschreibung = Laborseiten.beschreiben(k.geraetetyp, daten, einstellung.controller)
			try {
				if (bestaetigt) {
					k.quittungen.clear()
					kanal.startSendAcknowledgedData(daten)
					val ergebnis = when (k.quittungen.poll(2, TimeUnit.SECONDS)) {
						true -> "zugestellt"
						false -> "nicht zugestellt"
						null -> "ohne Antwort"
					}
					schreiben("TX ${k.name} A ${Laborhex.text(daten)} | $beschreibung | ${nr + 1}/$mal $ergebnis")
				} else {
					kanal.setBroadcastData(daten)
					schreiben("TX ${k.name} B ${Laborhex.text(daten)} | $beschreibung | ${nr + 1}/$mal gesetzt")
				}
			} catch (e: Exception) {
				schreiben("FEHLER TX ${k.name} ${Laborhex.text(daten)}: ${e.javaClass.simpleName} ${e.message ?: ""}")
			}
			if (nr < mal - 1 && abstandMs > 0) Thread.sleep(abstandMs.toLong())
		}
	}

	// Befehlsfolge Schritt für Schritt abarbeiten
	fun folge(schritte: List<Laborschritt>) {
		val e = einstellung
		arbeiter.execute {
			schreiben("FOLGE Start, ${schritte.size} Schritte")
			for (s in schritte) {
				if (!laeuft) break
				when (s) {
					is Laborschritt.Warten -> Thread.sleep(s.ms.toLong())
					is Laborschritt.Senden -> sendenJetzt(s.kanal ?: standardkanal(), s.daten, s.bestaetigt ?: e.bestaetigt, e.wiederholungen, e.abstandMs)
				}
			}
			schreiben("FOLGE Ende")
		}
	}

	fun standardkanal() = if (einstellung.modus.antLicht) "Licht" else "Radar"

	fun naechsteFolgenummer(): Int {
		folgeNummer = (folgeNummer + 1) and 0xFF
		return folgeNummer
	}

	val aktuellerLichtIndex: Int
		get() = maxOf(lichtIndex, 0)

	val aktuellerLichtTyp: Int
		get() = lichtTyp

	val aktuellerModus: Int
		get() = maxOf(lichtModus, 4)

	private fun schliessen(name: String, kanal: AntChannel) {
		try {
			kanal.close()
		} catch (e: Exception) {
		}
		try {
			kanal.clearChannelEventHandler()
		} catch (e: Exception) {
		}
		try {
			kanal.release()
		} catch (e: Exception) {
		}
		schreiben("$name: Kanal geschlossen")
	}

	fun schreiben(text: String, neu: Boolean = true) {
		val zeile = Laborzeile(System.currentTimeMillis(), text, neu)
		synchronized(protokoll) {
			protokoll.addLast(zeile)
			while (protokoll.size > PROTOKOLL_MAX) protokoll.removeFirst()
		}
	}

	fun leeren() = synchronized(protokoll) { protokoll.clear() }

	// Für den Bildschirm: die letzten Zeilen, Empfang nur bei Änderung
	fun anzeige(anzahl: Int): String {
		val liste = synchronized(protokoll) { protokoll.filter { it.neu }.takeLast(anzahl) }
		return liste.joinToString("\n") { "${uhr.format(Date(it.zeit))} ${it.text}" }
	}

	fun stand(): String {
		val zeilen = mutableListOf<String>()
		zeilen += if (laeuft) "Läuft · ${einstellung.modus.text} · normale Varia-Verbindung gesperrt" else "Angehalten"
		for (k in kanaele.values) {
			zeilen += "${k.name}: ${if (k.kanal != null) "offen" else "zu"} · Kanal-ID ${k.echteId} · empfangen ${k.empfangen} · gesendet ${k.gesendet}"
		}
		if (einstellung.modus.antLicht) {
			zeilen += "Lichtnummer ${if (lichtIndex < 0) "–" else lichtIndex} · Lichtmodus ${if (lichtModus < 0) "–" else lichtModus} · letzter Befehl/Controller ${if (letzterBefehl < 0) "–" else letzterBefehl} (wir 0x${"%02X".format(einstellung.controller)} = ${einstellung.controller})"
			zeilen += seite7
			if (einstellung.autoAnmeldung) zeilen += "Auto-Anmeldung $anmeldungen/8"
			if (laser) zeilen += "Laser-Weg: ${if (lichtIndex == 1) "verbunden als Licht 1" else "Anmeldung $laserVersuche"} · Dauerlicht-Stufe $dauerStufe"
		}
		if (einstellung.modus.bleRadar) zeilen += VariaBle.bericht.lines().take(3).joinToString(" · ")
		return zeilen.joinToString("\n")
	}

	// Ganzes Protokoll als Textdatei im App-Ordner (über USB unter Android/data/de.fulland.hoehenfeld/files)
	fun exportieren(context: Context): File? {
		val ordner = context.getExternalFilesDir(null) ?: context.filesDir
		val datei = File(ordner, "ant-labor-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.GERMANY).format(Date())}.txt")
		val inhalt = synchronized(protokoll) { protokoll.toList() }
		return try {
			datei.bufferedWriter().use { w ->
				w.write("KarooApp ANT+-Labor ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}\n${stand()}\n\n")
				inhalt.forEach { w.write("${uhr.format(Date(it.zeit))} ${it.text}\n") }
			}
			datei
		} catch (e: Exception) {
			schreiben("FEHLER Export: ${e.javaClass.simpleName}")
			null
		}
	}
}
