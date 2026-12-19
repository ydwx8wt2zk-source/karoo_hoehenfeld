/*
 * Datei: Handy.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 13:25
 */
package de.fulland.hoehenfeld

import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import timber.log.Timber
import java.util.ArrayDeque
import java.util.UUID

// Steuert die Lautstärke des iPhone über den Apple Media Service per Bluetooth
@SuppressLint("MissingPermission")
object Handy {
	const val RECHT = "android.permission.BLUETOOTH_CONNECT"
	private val MEDIEN = UUID.fromString("89d3502b-0f36-433a-8ef4-c502ad55f8dc")
	private val BEFEHL = UUID.fromString("9b3c81d8-57b1-4a8a-b8df-0e56f7ca51c2")
	private val AKKU = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
	private val AKKU_STAND = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
	private const val LAUTER: Byte = 5
	private const val LEISER: Byte = 6
	private const val ADRESSE = "adresse"
	private const val ZEITLIMIT = 15_000L
	private const val RUHE = 60_000L
	private const val GILT_MS = 5_000L
	private const val NEUER_VERSUCH = 30_000L

	private val uhr = Handler(Looper.getMainLooper())
	private val trennenSpaeter = Runnable { trennen() }
	private val wartend = ArrayDeque<Pair<Byte, Long>>()
	private var verbindung: BluetoothGatt? = null
	private var befehl: BluetoothGattCharacteristic? = null
	private var schreibt = false
	private var letzterVersuch = 0L

	fun erlaubt(context: Context): Boolean {
		return Build.VERSION.SDK_INT < 31 || context.checkPermission(RECHT, android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED
	}

	fun eingerichtet(context: Context): Boolean = speicher(context).contains(ADRESSE)

	fun entfernen(context: Context) {
		speicher(context).edit().clear().apply()
		trennen()
	}

	// Hält die Verbindung, solange die Musikseite zu sehen ist, damit die Tasten sofort reagieren
	@Synchronized
	fun bereithalten(context: Context, jetzt: Long) {
		if (verbindung != null) {
			uhr.removeCallbacks(trennenSpaeter)
			uhr.postDelayed(trennenSpaeter, RUHE)
		} else if (jetzt - letzterVersuch > NEUER_VERSUCH) {
			letzterVersuch = jetzt
			verbinden(context)
		}
	}

	@Synchronized
	fun lautstaerke(context: Context, lauter: Boolean) {
		if (wartend.size < 8) wartend += (if (lauter) LAUTER else LEISER) to System.currentTimeMillis()
		if (verbindung == null) verbinden(context) else senden()
	}

	@Synchronized
	fun trennen() {
		uhr.removeCallbacks(trennenSpaeter)
		verbindung?.let {
			it.disconnect()
			it.close()
		}
		verbindung = null
		befehl = null
		schreibt = false
		wartend.clear()
	}

	private fun verbinden(context: Context) {
		val adresse = speicher(context).getString(ADRESSE, null) ?: return
		if (!erlaubt(context)) return
		try {
			val geraet = verwaltung(context)?.adapter?.getRemoteDevice(adresse) ?: return
			verbindung = geraet.connectGatt(context.applicationContext, false, antwort, BluetoothDevice.TRANSPORT_LE)
			uhr.removeCallbacks(trennenSpaeter)
			uhr.postDelayed(trennenSpaeter, RUHE)
		} catch (e: Exception) {
			Timber.w("Handy: ${e.message}")
		}
	}

	@Suppress("DEPRECATION")
	private fun senden() {
		val gatt = verbindung ?: return
		val ziel = befehl ?: return
		if (schreibt) return
		// Alte Eingaben verfallen, sonst würde es nach einem späten Verbindungsaufbau plötzlich laut
		val jetzt = System.currentTimeMillis()
		while (wartend.isNotEmpty() && jetzt - wartend.peek().second !in 0..GILT_MS) wartend.poll()
		val naechster = wartend.poll()?.first ?: return
		ziel.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
		ziel.value = byteArrayOf(naechster)
		schreibt = gatt.writeCharacteristic(ziel)
	}

	private val antwort = object : BluetoothGattCallback() {
		override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, zustand: Int) {
			synchronized(this@Handy) {
				if (gatt !== verbindung) return
				if (zustand == BluetoothProfile.STATE_CONNECTED) gatt.discoverServices() else if (zustand == BluetoothProfile.STATE_DISCONNECTED) trennen()
			}
		}

		override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
			synchronized(this@Handy) {
				if (gatt !== verbindung) return
				befehl = gatt.getService(MEDIEN)?.getCharacteristic(BEFEHL)
				if (befehl == null) trennen() else senden()
			}
		}

		override fun onCharacteristicWrite(gatt: BluetoothGatt, merkmal: BluetoothGattCharacteristic, status: Int) {
			synchronized(this@Handy) {
				if (gatt !== verbindung) return
				schreibt = false
				senden()
			}
		}
	}

	// Sucht unter den bekannten Geräten das iPhone, melden kommt auf dem Hauptthread an
	fun einrichten(context: Context, melden: (text: String, fertig: Boolean) -> Unit) {
		trennen()
		val adapter = verwaltung(context)?.adapter
		if (adapter == null) {
			melden("Der Karoo gibt Bluetooth nicht für Apps frei.", true)
			return
		}
		melden("Bluetooth ist ${if (adapter.isEnabled) "an" else "aus"}.", false)
		val geraete = try {
			kandidaten(context)
		} catch (e: Exception) {
			melden("Geräteliste nicht lesbar: ${e.message}", true)
			return
		}
		if (geraete.isEmpty()) {
			melden("Kein Bluetooth-Gerät sichtbar. Der Karoo zeigt Apps dein iPhone nicht.", true)
			return
		}
		melden("${geraete.size} Geräte sichtbar, das iPhone wird gesucht.", false)
		Suche(context.applicationContext, ArrayDeque(geraete), melden).weiter()
	}

	private fun kandidaten(context: Context): List<BluetoothDevice> {
		val verwaltung = verwaltung(context) ?: return emptyList()
		val gekoppelt = verwaltung.adapter?.bondedDevices.orEmpty()
		// Das iPhone verbindet sich von sich aus mit dem Karoo und steht deshalb auf der Serverseite
		val verbunden = verwaltung.getConnectedDevices(BluetoothProfile.GATT_SERVER) + verwaltung.getConnectedDevices(BluetoothProfile.GATT)
		return (verbunden + gekoppelt).distinctBy { it.address }.sortedBy { geraet ->
			when {
				geraet.name.orEmpty().contains("iphone", ignoreCase = true) -> 0
				geraet.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE -> 1
				geraet !in gekoppelt -> 2
				else -> 3
			}
		}.take(8)
	}

	private class Suche(
		private val context: Context,
		private val offen: ArrayDeque<BluetoothDevice>,
		private val melden: (String, Boolean) -> Unit,
	) : BluetoothGattCallback() {
		private var gatt: BluetoothGatt? = null
		private var geraet: BluetoothDevice? = null
		private var ungekoppelt: BluetoothDevice? = null
		private val abbruch = Runnable {
			melden("Keine Antwort.", false)
			naechstes()
		}

		fun weiter() {
			val naechster = offen.poll()
			geraet = naechster
			if (naechster == null) {
				ende()
				return
			}
			val art = if (naechster.bondState == BluetoothDevice.BOND_BONDED) "gekoppelt" else "nicht gekoppelt"
			melden("Prüfe ${naechster.name ?: naechster.address} ($art) …", false)
			uhr.postDelayed(abbruch, ZEITLIMIT)
			gatt = try {
				naechster.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE)
			} catch (e: Exception) {
				melden("Fehler: ${e.message}", false)
				null
			}
			if (gatt == null) naechstes()
		}

		private fun naechstes() {
			schliessen()
			weiter()
		}

		private fun schliessen() {
			uhr.removeCallbacks(abbruch)
			gatt?.disconnect()
			gatt?.close()
			gatt = null
		}

		private fun ende() {
			val handy = ungekoppelt
			if (handy != null && handy.createBond()) {
				melden("Bitte die Kopplung am iPhone bestätigen und danach noch einmal auf Verbinden tippen.", true)
			} else {
				melden("Kein Gerät gibt die Mediensteuerung frei. Die Lautstärketasten bleiben ausgeblendet.", true)
			}
		}

		override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, zustand: Int) {
			uhr.post {
				if (gatt !== this.gatt) return@post
				if (zustand == BluetoothProfile.STATE_CONNECTED) gatt.discoverServices() else if (zustand == BluetoothProfile.STATE_DISCONNECTED) {
					melden("Verbindung abgelehnt (Code $status).", false)
					naechstes()
				}
			}
		}

		override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
			uhr.post {
				if (gatt !== this.gatt) return@post
				val medien = gatt.getService(MEDIEN)?.getCharacteristic(BEFEHL)
				if (medien == null) {
					val aktuell = geraet
					// Apple zeigt die Mediensteuerung nur gekoppelten Geräten
					val telefon = aktuell != null && (aktuell.name.orEmpty().contains("iphone", ignoreCase = true) || aktuell.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE)
					if (telefon && aktuell?.bondState == BluetoothDevice.BOND_NONE) ungekoppelt = aktuell
					melden("Verbunden, aber ohne Mediensteuerung (${gatt.services.size} Dienste).", false)
					naechstes()
					return@post
				}
				geraet?.let { speicher(context).edit().putString(ADRESSE, it.address).apply() }
				val akku = gatt.getService(AKKU)?.getCharacteristic(AKKU_STAND)
				if (akku == null || !gatt.readCharacteristic(akku)) gefunden(null)
			}
		}

		@Deprecated("Wird bis Android 12 so aufgerufen")
		@Suppress("DEPRECATION")
		override fun onCharacteristicRead(gatt: BluetoothGatt, merkmal: BluetoothGattCharacteristic, status: Int) {
			val stand = merkmal.value?.firstOrNull()?.toInt()?.takeIf { status == BluetoothGatt.GATT_SUCCESS }
			uhr.post { if (gatt === this.gatt) gefunden(stand) }
		}

		private fun gefunden(akku: Int?) {
			val name = geraet?.name ?: "Handy"
			schliessen()
			melden("Geschafft! Verbunden mit $name, die Tasten stehen jetzt auf der Musikseite. " + if (akku == null) "Den Akkustand gibt es nicht frei." else "Akku $akku %.", true)
		}
	}

	private fun verwaltung(context: Context): BluetoothManager? = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

	private fun speicher(context: Context) = context.getSharedPreferences("handy", Context.MODE_PRIVATE)
}
