/*
 * Datei: VariaBle.kt
 * Version: 1.2.0
 * Geändert: 22.12.2026 14:34
 */
package de.fulland.hoehenfeld

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.UUID

// Ein Fahrzeug aus dem Bluetooth-Radarstrom des Varia
data class BleZiel(val id: Int, val meter: Int)

// Zerlegt die Meldungen des Radardienstes (Merkmal 6a4e3203). Aufbau nach der Protokollbeschreibung in bike-radar-docs (Feldbelegung, eigene Umsetzung):
// 1 Byte = Lebenszeichen, 1 + 3·n Bytes = Fahrzeuge (Kennung, Meter, Kennzeichen), 6 Bytes mit 0x06 vorn = Rohwerte der Antenne
object BleRadar {
	fun istLebenszeichen(d: ByteArray) = d.size == 1 && (d[0].toInt() and 0x0F) == 0x02

	fun ziele(d: ByteArray): List<BleZiel>? {
		if (d.size < 4 || (d.size - 1) % 3 != 0 || (d[0].toInt() and 0x0F) != 0x02) return null
		val liste = mutableListOf<BleZiel>()
		for (i in 0 until (d.size - 1) / 3) {
			val kennung = d[1 + 3 * i].toInt() and 0xFF
			val meter = d[2 + 3 * i].toInt() and 0xFF
			// Nur Einträge mit gesetztem Anwesenheitsbit, ohne Platzhalter und ohne „weit weg“
			if (kennung < 0x80 || meter == 0xFF) continue
			if (i == 0 && kennung == 0xFD && meter == 0) continue
			liste += BleZiel(kennung and 0x7F, meter)
		}
		return liste.sortedBy { it.meter }
	}

	// Rücklicht setzen: Leuchtart direkt wählen, ohne die Tastenreihenfolge am Gerät zu ändern
	fun lichtBefehl(art: Int) = byteArrayOf(0x06, 0x09, 0x01, art.toByte())

	const val AUS = 0x1F
	const val DAUER = 0x11
}

// Testversion: sucht das Varia per Bluetooth, listet alle Dienste, liest den Radarstrom und probiert die Lichtsteuerung
@SuppressLint("MissingPermission")
object VariaBle {
	private fun garmin(kurz: String) = UUID.fromString("$kurz-667b-11e3-949a-0800200c9a66")
	private val RADARDIENST = garmin("6a4e3200")
	private val RADAR = garmin("6a4e3203")
	private val STEUERUNG = garmin("6a4e2f11")
	private val LICHTSTAND = garmin("6a4e2f14")
	private val AKKU = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
	private val GARMIN_WERBUNG = UUID.fromString("0000fe1f-0000-1000-8000-00805f9b34fb")
	private val MELDEN = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
	private const val SUCHE_MS = 12_000L
	private const val VERBINDEN_MS = 15_000L
	private val haupt = Handler(Looper.getMainLooper())

	@Volatile
	var bericht = ""
		private set

	@Volatile
	var laeuft = false
		private set

	@Volatile
	var verbunden = false
		private set

	// Das ANT+-Labor schreibt mit, was per Bluetooth ankommt
	@Volatile
	var beobachter: ((String) -> Unit)? = null

	private val funde = linkedMapOf<String, ScanResult>()
	private var gatt: BluetoothGatt? = null
	private var lauf = 0
	private var lage = ""
	private var dienste = ""
	private var akku: Int? = null
	private val zaehler = mutableMapOf<String, Int>()
	private val roh = mutableMapOf<String, String>()
	private var ziele = emptyList<BleZiel>()
	private var zieleZeit = 0L
	private var lichtAntwort = ""

	// GATT erlaubt nur einen Vorgang zur Zeit, daher eine Warteschlange
	private val schritte = ArrayDeque<(BluetoothGatt) -> Boolean>()
	private var schrittLaeuft = false

	private val suche = object : ScanCallback() {
		override fun onScanResult(art: Int, ergebnis: ScanResult) {
			synchronized(this@VariaBle) {
				funde[ergebnis.device.address] = ergebnis
			}
			schreiben()
		}

		override fun onScanFailed(fehler: Int) {
			lage = "Suche fehlgeschlagen (Fehler $fehler)"
			laeuft = false
			schreiben()
		}
	}

	private fun istGarmin(e: ScanResult): Boolean {
		val dienste = e.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
		val name = e.scanRecord?.deviceName ?: e.device.name ?: ""
		return RADARDIENST in dienste || GARMIN_WERBUNG in dienste || Regex("varia|rtl|radar|rearvue", RegexOption.IGNORE_CASE).containsMatchIn(name)
	}

	fun starten(context: Context) {
		if (laeuft) return
		val ctx = context.applicationContext
		beenden()
		val nr = ++lauf
		val manager = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
		val adapter = manager?.adapter
		val scanner = adapter?.bluetoothLeScanner
		if (adapter == null || !adapter.isEnabled || scanner == null) {
			lage = "Bluetooth ist aus"
			schreiben()
			return
		}
		synchronized(this) { funde.clear() }
		zaehler.clear()
		roh.clear()
		ziele = emptyList()
		akku = null
		dienste = ""
		lichtAntwort = ""
		lage = "Suche per Bluetooth (12 s) …"
		laeuft = true
		schreiben()
		try {
			scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), suche)
		} catch (e: Exception) {
			lage = "Suche nicht möglich: ${e.javaClass.simpleName} ${e.message ?: ""}"
			laeuft = false
			schreiben()
			return
		}
		haupt.postDelayed({
			try {
				scanner.stopScan(suche)
			} catch (e: Exception) {
			}
			// Wurde inzwischen neu gestartet oder abgebrochen, nichts mehr tun
			if (nr != lauf) return@postDelayed
			val bester = synchronized(this) { funde.values.filter(::istGarmin).maxByOrNull { it.rssi } }
			if (bester == null) {
				lage = "Kein Garmin-Gerät per Bluetooth gefunden"
				laeuft = false
				schreiben()
			} else {
				verbinden(ctx, bester.device, nr)
			}
		}, SUCHE_MS)
	}

	fun beenden() {
		lauf++
		verbunden = false
		laeuft = false
		synchronized(schritte) {
			schritte.clear()
			schrittLaeuft = false
		}
		gatt?.let {
			try {
				it.disconnect()
				it.close()
			} catch (e: Exception) {
			}
		}
		gatt = null
	}

	// Rücklicht per Bluetooth: Befehl schreiben, Ergebnis zeigt die Antwort auf 6a4e2f11 und das Licht selbst
	fun licht(an: Boolean) {
		val g = gatt ?: return
		val befehl = BleRadar.lichtBefehl(if (an) BleRadar.DAUER else BleRadar.AUS)
		einreihen(g) { gg ->
			val merkmal = gg.getService(garmin("6a4e2f00"))?.getCharacteristic(STEUERUNG)
			if (merkmal == null) {
				lichtAntwort = "kein Steuermerkmal 6a4e2f11"
				false
			} else {
				merkmal.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
				merkmal.value = befehl
				val ok = gg.writeCharacteristic(merkmal)
				lichtAntwort = "${hex(befehl)} ${if (ok) "gesendet" else "abgelehnt"}"
				schreiben()
				ok
			}
		}
	}

	private fun verbinden(context: Context, geraet: BluetoothDevice, nr: Int) {
		lage = "Verbinde mit ${geraet.name ?: geraet.address} …"
		schreiben()
		haupt.postDelayed({
			if (nr == lauf && !verbunden) {
				lage = "Verbinden dauert zu lange, abgebrochen"
				beenden()
				schreiben()
			}
		}, VERBINDEN_MS)
		gatt = try {
			geraet.connectGatt(context, false, rueckruf, BluetoothDevice.TRANSPORT_LE)
		} catch (e: Exception) {
			lage = "Verbinden nicht möglich: ${e.javaClass.simpleName}"
			laeuft = false
			schreiben()
			null
		}
	}

	private val rueckruf = object : BluetoothGattCallback() {
		override fun onConnectionStateChange(g: BluetoothGatt, status: Int, neu: Int) {
			if (neu == BluetoothProfile.STATE_CONNECTED) {
				verbunden = true
				lage = "Verbunden (Kopplung: ${kopplung(g.device)}), lese Dienste …"
				if (!g.requestMtu(247)) g.discoverServices()
			} else if (neu == BluetoothProfile.STATE_DISCONNECTED) {
				verbunden = false
				beobachter?.invoke("getrennt (GATT-Status $status)")
				laeuft = false
				lage = "Getrennt (GATT-Status $status)"
			}
			schreiben()
		}

		override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
			g.discoverServices()
		}

		override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
			if (status != BluetoothGatt.GATT_SUCCESS) {
				lage = "Dienste nicht lesbar (GATT-Status $status)"
				schreiben()
				return
			}
			// Alle Dienste und Merkmale mit ihren Fähigkeiten, Garmin-Kennungen gekürzt
			dienste = g.services.joinToString("\n") { d ->
				"${kurz(d.uuid)}: " + d.characteristics.joinToString(" ") { "${kurz(it.uuid)}(${faehig(it.properties)})" }
			}
			lage = "Verbunden, melde mich an Radar und Licht an …"
			schreiben()
			// Akku lesen, dann Radarstrom, Lichtstand und Steuerantworten abonnieren
			g.getService(UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb"))?.getCharacteristic(AKKU)?.let { m -> einreihen(g) { it.readCharacteristic(m) } }
			for (kennung in listOf(RADAR, LICHTSTAND, STEUERUNG)) {
				val m = g.services.firstNotNullOfOrNull { it.getCharacteristic(kennung) } ?: continue
				einreihen(g) { gg ->
					gg.setCharacteristicNotification(m, true)
					val d = m.getDescriptor(MELDEN) ?: return@einreihen false
					d.value = if (m.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
					gg.writeDescriptor(d)
				}
			}
		}

		@Deprecated("Bis Android 12")
		override fun onCharacteristicRead(g: BluetoothGatt, m: BluetoothGattCharacteristic, status: Int) {
			if (m.uuid == AKKU && status == BluetoothGatt.GATT_SUCCESS) akku = m.value?.firstOrNull()?.toInt()?.and(0xFF)
			weiter(g)
		}

		override fun onCharacteristicWrite(g: BluetoothGatt, m: BluetoothGattCharacteristic, status: Int) {
			if (m.uuid == STEUERUNG) lichtAntwort += " · Schreiben ${if (status == BluetoothGatt.GATT_SUCCESS) "ok" else "Fehler $status"}"
			schreiben()
			weiter(g)
		}

		override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
			if (status != BluetoothGatt.GATT_SUCCESS) roh[kurz(d.characteristic.uuid)] = "Anmelden abgelehnt (GATT-Status $status)"
			lage = "Verbunden"
			schreiben()
			weiter(g)
		}

		@Deprecated("Bis Android 12")
		override fun onCharacteristicChanged(g: BluetoothGatt, m: BluetoothGattCharacteristic) {
			val daten = m.value ?: return
			val name = kurz(m.uuid)
			zaehler[name] = (zaehler[name] ?: 0) + 1
			roh[name] = hex(daten)
			beobachter?.invoke("RX $name ${hex(daten)}${BleRadar.ziele(daten)?.let { z -> " | Ziele " + z.joinToString(", ") { "${it.meter} m" } } ?: ""}")
			if (m.uuid == RADAR) {
				BleRadar.ziele(daten)?.let {
					ziele = it
					zieleZeit = System.currentTimeMillis()
				}
			}
			schreiben()
		}
	}

	private fun einreihen(g: BluetoothGatt, schritt: (BluetoothGatt) -> Boolean) {
		synchronized(schritte) {
			schritte.addLast(schritt)
			if (schrittLaeuft) return
		}
		weiter(g, neu = true)
	}

	private fun weiter(g: BluetoothGatt, neu: Boolean = false) {
		while (true) {
			val schritt = synchronized(schritte) {
				if (!neu && schritte.isEmpty()) {
					schrittLaeuft = false
					return
				}
				schritte.removeFirstOrNull().also { schrittLaeuft = it != null }
			} ?: return
			// Startet der Vorgang nicht, gleich den nächsten nehmen
			if (schritt(g)) return
		}
	}

	private fun kopplung(d: BluetoothDevice) = when (d.bondState) {
		BluetoothDevice.BOND_BONDED -> "gekoppelt"
		BluetoothDevice.BOND_BONDING -> "koppelt"
		else -> "nicht gekoppelt"
	}

	private fun faehig(p: Int) = buildString {
		if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) append("R")
		if (p and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) append("W")
		if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) append("N")
		if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) append("I")
	}

	private fun kurz(u: UUID): String {
		val s = u.toString()
		return if (s.endsWith("-0000-1000-8000-00805f9b34fb")) s.substring(4, 8) else s.substring(0, 8)
	}

	private fun hex(d: ByteArray) = d.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

	private fun schreiben() {
		val jetzt = System.currentTimeMillis()
		val zeilen = mutableListOf(lage)
		val liste = synchronized(this) { funde.values.toList() }
		val garmins = liste.filter(::istGarmin)
		zeilen += "Geräte gefunden: ${liste.size}, davon Garmin: ${garmins.size}"
		for (e in garmins.sortedByDescending { it.rssi }) {
			val uuids = e.scanRecord?.serviceUuids?.joinToString(" ") { kurz(it.uuid) }.orEmpty()
			zeilen += "· ${e.scanRecord?.deviceName ?: e.device.name ?: "ohne Namen"} · ${e.device.address} · ${e.rssi} dBm · $uuids"
		}
		akku?.let { zeilen += "Akku $it %" }
		if (dienste.isNotEmpty()) zeilen += "Dienste:\n$dienste"
		for ((name, anzahl) in zaehler) zeilen += "$name: $anzahl Meldungen, zuletzt ${roh[name]}"
		roh.filterKeys { it !in zaehler }.forEach { (name, text) -> zeilen += "$name: $text" }
		if (zieleZeit > 0) zeilen += "Radar per Bluetooth: ${if (ziele.isEmpty()) "keine Autos" else ziele.joinToString(", ") { "${it.meter} m" }} (vor ${(jetzt - zieleZeit) / 1000} s)"
		if (lichtAntwort.isNotEmpty()) zeilen += "Licht: $lichtAntwort"
		bericht = zeilen.joinToString("\n")
	}
}
