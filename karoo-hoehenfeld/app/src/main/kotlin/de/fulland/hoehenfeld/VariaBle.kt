/*
 * Datei: VariaBle.kt
 * Version: 1.0.0
 * Geändert: 22.12.2026 07:16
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

// Testversion: sucht das Varia per Bluetooth und zeigt, ob Radardaten über den Radardienst kommen
@SuppressLint("MissingPermission")
object VariaBle {
	private val DIENST = UUID.fromString("6a4e3200-667b-11e3-949a-0800200c9a66")
	private val RADAR = UUID.fromString("6a4e3203-667b-11e3-949a-0800200c9a66")
	private val MELDEN = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
	private const val SUCHE_MS = 15_000L
	private val haupt = Handler(Looper.getMainLooper())

	@Volatile
	var bericht = ""
		private set

	@Volatile
	var laeuft = false
		private set

	private val funde = linkedMapOf<String, Pair<ScanResult, Boolean>>()
	private var gatt: BluetoothGatt? = null
	private var meldungen = 0
	private var letzte = ""
	private var lage = ""
	private var app: Context? = null

	private val suche = object : ScanCallback() {
		override fun onScanResult(art: Int, ergebnis: ScanResult) {
			val name = ergebnis.scanRecord?.deviceName ?: ergebnis.device.name ?: return
			val radar = ergebnis.scanRecord?.serviceUuids?.any { it.uuid == DIENST } == true
			if (!radar && !Regex("varia|rtl|radar|rearvue", RegexOption.IGNORE_CASE).containsMatchIn(name)) return
			funde[ergebnis.device.address] = ergebnis to radar
			schreiben()
		}

		override fun onScanFailed(fehler: Int) {
			lage = "Suche fehlgeschlagen ($fehler)"
			laeuft = false
			schreiben()
		}
	}

	fun starten(context: Context) {
		if (laeuft) return
		val ctx = context.applicationContext
		app = ctx
		beenden()
		val adapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
		val scanner = adapter?.bluetoothLeScanner
		if (adapter == null || !adapter.isEnabled || scanner == null) {
			lage = "Bluetooth ist aus"
			schreiben()
			return
		}
		funde.clear()
		meldungen = 0
		letzte = ""
		lage = "Suche per Bluetooth …"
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
			val bester = funde.values.sortedWith(compareByDescending<Pair<ScanResult, Boolean>> { it.second }.thenByDescending { it.first.rssi }).firstOrNull()
			if (bester == null) {
				lage = "Kein Varia per Bluetooth gefunden"
				laeuft = false
				schreiben()
			} else {
				verbinden(ctx, bester.first.device)
			}
		}, SUCHE_MS)
	}

	fun beenden() {
		gatt?.let {
			try {
				it.disconnect()
				it.close()
			} catch (e: Exception) {
			}
		}
		gatt = null
	}

	private fun verbinden(context: Context, geraet: BluetoothDevice) {
		lage = "Verbinde mit ${geraet.name ?: geraet.address} …"
		schreiben()
		gatt = try {
			geraet.connectGatt(context, false, object : BluetoothGattCallback() {
				override fun onConnectionStateChange(g: BluetoothGatt, status: Int, neu: Int) {
					if (neu == BluetoothProfile.STATE_CONNECTED) {
						lage = "Verbunden, suche Dienste …"
						g.discoverServices()
					} else if (neu == BluetoothProfile.STATE_DISCONNECTED) {
						lage = "Getrennt (Status $status)"
						laeuft = false
					}
					schreiben()
				}

				override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
					val dienste = g.services.joinToString(" ") { it.uuid.toString().substring(0, 8) }
					val merkmal = g.getService(DIENST)?.getCharacteristic(RADAR)
					if (merkmal == null) {
						lage = "Kein Radardienst · Dienste $dienste"
						laeuft = false
						schreiben()
						return
					}
					g.setCharacteristicNotification(merkmal, true)
					val beschreibung = merkmal.getDescriptor(MELDEN)
					if (beschreibung != null) {
						beschreibung.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
						g.writeDescriptor(beschreibung)
					}
					lage = "Radardienst gefunden, warte auf Daten · Dienste $dienste"
					schreiben()
				}

				override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
					if (status != BluetoothGatt.GATT_SUCCESS) lage = "Anmelden für Radardaten abgelehnt (Status $status), evtl. Kopplung nötig"
					schreiben()
				}

				@Deprecated("Bis Android 12")
				override fun onCharacteristicChanged(g: BluetoothGatt, m: BluetoothGattCharacteristic) {
					meldungen++
					letzte = m.value?.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) } ?: ""
					lage = "Radardaten kommen an"
					schreiben()
				}
			}, BluetoothDevice.TRANSPORT_LE)
		} catch (e: Exception) {
			lage = "Verbinden nicht möglich: ${e.javaClass.simpleName}"
			laeuft = false
			schreiben()
			null
		}
	}

	private fun schreiben() {
		val zeilen = mutableListOf(lage)
		funde.values.forEach { (e, radar) -> zeilen += "· ${e.scanRecord?.deviceName ?: e.device.name} · ${e.rssi} dBm${if (radar) " · Radardienst" else ""}" }
		if (meldungen > 0) zeilen += "Meldungen $meldungen · zuletzt $letzte"
		bericht = zeilen.joinToString("\n")
	}
}
