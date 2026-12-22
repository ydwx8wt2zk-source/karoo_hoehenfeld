/*
 * Datei: Handyakku.kt
 * Version: 1.1.0
 * Geändert: 22.12.2026 06:18
 */
package de.fulland.hoehenfeld

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.UUID

// Testversion: liest den Akkustand des gekoppelten Handys über den Bluetooth-Akkudienst
@SuppressLint("MissingPermission")
object Handyakku {
	private val DIENST = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
	private val STAND = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
	private const val WARTEN_MS = 12_000L
	private val haupt = Handler(Looper.getMainLooper())

	@Volatile
	var bericht = ""
		private set

	@Volatile
	var laeuft = false
		private set

	private var offen: BluetoothGatt? = null

	fun lesen(context: Context) {
		if (laeuft) return
		val app = context.applicationContext
		val manager = app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
		val adapter = manager?.adapter ?: BluetoothAdapter.getDefaultAdapter()
		if (adapter == null || !adapter.isEnabled) {
			bericht = "Bluetooth ist aus"
			return
		}
		val gekoppelt = try {
			adapter.bondedDevices.toList()
		} catch (e: Exception) {
			emptyList()
		}
		// Verbindungen in beide Richtungen: der Karoo fragt an oder das Handy hat sich mit dem Karoo verbunden
		val verbunden = listOf(BluetoothProfile.GATT, BluetoothProfile.GATT_SERVER).flatMap { profil ->
			try {
				manager?.getConnectedDevices(profil).orEmpty()
			} catch (e: Exception) {
				emptyList()
			}
		}.distinctBy { it.address }
		val alle = (verbunden + gekoppelt).distinctBy { it.address }
		val zeilen = mutableListOf("Gekoppelt ${gekoppelt.size}, verbunden ${verbunden.size}")
		alle.forEach { zeilen += "· ${it.name ?: "ohne Namen"} (${art(it)}${if (it in verbunden) ", verbunden" else ""})" }
		bericht = zeilen.joinToString("\n")
		// Geräte ohne klassisches Bluetooth zuerst, verbundene vor gekoppelten
		val reihe = alle.filter { it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC }.sortedByDescending { it in verbunden }
		if (reihe.isEmpty()) {
			bericht += "\nKein Gerät mit Bluetooth LE gefunden"
			return
		}
		laeuft = true
		naechstes(app, reihe, 0, zeilen)
	}

	private fun naechstes(context: Context, reihe: List<BluetoothDevice>, nr: Int, zeilen: MutableList<String>) {
		if (nr >= reihe.size) {
			laeuft = false
			return
		}
		val geraet = reihe[nr]
		zeilen += "${geraet.name ?: geraet.address}: verbinde …"
		bericht = zeilen.joinToString("\n")
		var fertig = false
		fun ende(text: String) {
			if (fertig) return
			fertig = true
			zeilen[zeilen.lastIndex] = "${geraet.name ?: geraet.address}: $text"
			bericht = zeilen.joinToString("\n")
			offen?.let {
				try {
					it.disconnect()
					it.close()
				} catch (e: Exception) {
				}
			}
			offen = null
			haupt.post { naechstes(context, reihe, nr + 1, zeilen) }
		}
		haupt.postDelayed({ ende("keine Antwort") }, WARTEN_MS)
		val rueckruf = object : BluetoothGattCallback() {
			override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, neu: Int) {
				if (neu == BluetoothProfile.STATE_CONNECTED) {
					zeilen[zeilen.lastIndex] = "${geraet.name ?: geraet.address}: verbunden, suche Dienste …"
					bericht = zeilen.joinToString("\n")
					gatt.discoverServices()
				} else if (neu == BluetoothProfile.STATE_DISCONNECTED) {
					ende("getrennt (Status $status)")
				}
			}

			override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
				val dienst = gatt.getService(DIENST)
				val merkmal = dienst?.getCharacteristic(STAND)
				if (merkmal == null) {
					ende("kein Akkudienst · Dienste ${gatt.services.joinToString(" ") { it.uuid.toString().substring(4, 8) }}")
					return
				}
				if (!gatt.readCharacteristic(merkmal)) ende("Akkudienst da, Lesen abgelehnt")
			}

			@Deprecated("Bis Android 12")
			override fun onCharacteristicRead(gatt: BluetoothGatt, merkmal: android.bluetooth.BluetoothGattCharacteristic, status: Int) {
				val wert = merkmal.value?.firstOrNull()?.toInt()?.and(0xFF)
				ende(if (status == BluetoothGatt.GATT_SUCCESS && wert != null) "Akku $wert %" else "Lesen fehlgeschlagen (Status $status)")
			}
		}
		offen = try {
			geraet.connectGatt(context, false, rueckruf, BluetoothDevice.TRANSPORT_LE)
		} catch (e: Exception) {
			ende("Fehler ${e.javaClass.simpleName}")
			null
		}
	}

	private fun art(geraet: BluetoothDevice) = when (geraet.type) {
		BluetoothDevice.DEVICE_TYPE_LE -> "LE"
		BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual"
		BluetoothDevice.DEVICE_TYPE_CLASSIC -> "klassisch"
		else -> "unbekannt"
	}
}
