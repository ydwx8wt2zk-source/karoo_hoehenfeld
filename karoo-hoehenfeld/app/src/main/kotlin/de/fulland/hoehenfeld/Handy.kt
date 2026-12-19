/*
 * Datei: Handy.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 14:18
 */
package de.fulland.hoehenfeld

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import timber.log.Timber
import java.util.ArrayDeque
import java.util.UUID

// Steuert die Lautstärke des iPhone über den Apple Media Service.
// Der Karoo meldet sich wie eine Uhr per Bluetooth, das iPhone verbindet sich von sich aus mit ihm.
@SuppressLint("MissingPermission")
object Handy {
	const val KENNUNG = "handy"
	val RECHTE = arrayOf("android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_ADVERTISE")

	private val MEDIEN = UUID.fromString("89d3502b-0f36-433a-8ef4-c502ad55f8dc")
	private val BEFEHL = UUID.fromString("9b3c81d8-57b1-4a8a-b8df-0e56f7ca51c2")

	// Daran ist ein Apple-Gerät auch vor der Kopplung zu erkennen
	private val APPLE = listOf("d0611e78-bbb4-4591-a5f8-487910ae4366", "9fa480e0-4967-4542-9390-d343dc5d04ae", "7905f431-b5ce-4e99-a40f-4b1e122d00d0").map { UUID.fromString(it) }
	private const val LAUTER: Byte = 5
	private const val LEISER: Byte = 6
	private const val GEKOPPELT = "gekoppelt"
	private const val KOPPELZEIT = 180_000L
	private const val RUHE = 300_000L
	private const val GILT_MS = 5_000L
	private const val NEUER_VERSUCH = 30_000L

	private val uhr = Handler(Looper.getMainLooper())
	private val trennenSpaeter = Runnable { trennen() }
	private val zeitUm = Runnable { ende("Zeit abgelaufen, das iPhone hat sich nicht gekoppelt. Schließe das Fenster und versuche es noch einmal.") }
	private val wartend = ArrayDeque<Pair<Byte, Long>>()
	private val fremd = mutableSetOf<String>()
	private var context: Context? = null
	private var server: BluetoothGattServer? = null
	private var werbung: AdvertiseCallback? = null
	private var gatt: BluetoothGatt? = null
	private var befehl: BluetoothGattCharacteristic? = null
	private var schreibt = false
	private var versuche = 0
	private var letzterVersuch = 0L
	private var melden: ((String, Boolean) -> Unit)? = null

	@Volatile
	var bereit = false
		private set

	fun erlaubt(context: Context): Boolean {
		return Build.VERSION.SDK_INT < 31 || RECHTE.all { context.checkPermission(it, android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED }
	}

	fun eingerichtet(context: Context): Boolean = speicher(context).getBoolean(GEKOPPELT, false)

	fun entfernen(context: Context) {
		speicher(context).edit().clear().apply()
		trennen()
	}

	// Macht den Karoo für das iPhone sichtbar und wartet, bis es sich koppelt
	@Synchronized
	fun koppeln(context: Context, melden: (String, Boolean) -> Unit) {
		trennen()
		this.melden = melden
		val adapter = verwaltung(context)?.adapter
		when {
			Build.VERSION.SDK_INT < 31 -> ende("Dafür ist die Software dieses Karoo zu alt.")
			adapter == null -> ende("Der Karoo gibt Bluetooth nicht für Apps frei.")
			!adapter.isEnabled -> ende("Bluetooth ist am Karoo ausgeschaltet.")
			oeffnen(context, adapter) -> {
				uhr.postDelayed(zeitUm, KOPPELZEIT)
				verbunden(context).forEach { angemeldet(it) }
			}
		}
	}

	@Synchronized
	fun abbrechen() {
		if (melden != null) trennen()
	}

	// Hält die Verbindung, solange die Musikseite zu sehen ist, damit die Tasten sofort reagieren
	@Synchronized
	fun bereithalten(context: Context, jetzt: Long) {
		if (melden != null || !eingerichtet(context) || !erlaubt(context)) return
		if (server == null) {
			if (jetzt - letzterVersuch in 0..NEUER_VERSUCH) return
			letzterVersuch = jetzt
			val adapter = verwaltung(context)?.adapter?.takeIf { it.isEnabled } ?: return
			if (!oeffnen(context, adapter)) return
			verbunden(context).forEach { angemeldet(it) }
		}
		uhr.removeCallbacks(trennenSpaeter)
		uhr.postDelayed(trennenSpaeter, RUHE)
	}

	@Synchronized
	fun lautstaerke(context: Context, lauter: Boolean) {
		if (wartend.size < 8) wartend += (if (lauter) LAUTER else LEISER) to System.currentTimeMillis()
		bereithalten(context, System.currentTimeMillis())
		senden()
	}

	@Synchronized
	fun trennen() {
		uhr.removeCallbacks(trennenSpaeter)
		uhr.removeCallbacks(zeitUm)
		melden = null
		werbungAus()
		schliessen()
		server?.close()
		server = null
		wartend.clear()
		fremd.clear()
	}

	private fun oeffnen(context: Context, adapter: BluetoothAdapter): Boolean {
		this.context = context.applicationContext
		return try {
			server = verwaltung(context)?.openGattServer(context.applicationContext, anmeldung)
			if (server == null) {
				ende("Der Karoo lässt keine eigene Bluetooth-Verbindung zu.")
				false
			} else {
				werbungAn(adapter)
			}
		} catch (e: RuntimeException) {
			ende("Bluetooth meldet: ${e.message}")
			false
		}
	}

	private fun werbungAn(adapter: BluetoothAdapter): Boolean {
		if (werbung != null || Build.VERSION.SDK_INT < 31) return werbung != null
		val sender = adapter.bluetoothLeAdvertiser
		if (sender == null) {
			ende("Der Karoo kann sich per Bluetooth nicht sichtbar machen.")
			return false
		}
		val einstellung = AdvertiseSettings.Builder()
			.setAdvertiseMode(if (melden != null) AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY else AdvertiseSettings.ADVERTISE_MODE_BALANCED)
			.setConnectable(true)
			.build()
		// Mit diesem Wunsch im Signal zeigt das iPhone den Karoo in seinen Bluetooth-Einstellungen
		val wunsch = AdvertiseData.Builder().addServiceSolicitationUuid(ParcelUuid(MEDIEN)).build()
		val name = AdvertiseData.Builder().setIncludeDeviceName(true).build()
		val antwort = object : AdvertiseCallback() {
			override fun onStartSuccess(einstellung: AdvertiseSettings) {
				uhr.post {
					melden?.invoke("Der Karoo ist jetzt sichtbar.\n\nÖffne am iPhone Einstellungen → Bluetooth und tippe unten bei „Andere Geräte“ auf „${adapter.name}“.", false)
				}
			}

			override fun onStartFailure(fehler: Int) {
				uhr.post { ende("Der Karoo kann sich nicht sichtbar machen (Code $fehler).") }
			}
		}
		werbung = antwort
		sender.startAdvertising(einstellung, wunsch, name, antwort)
		return true
	}

	private fun werbungAus() {
		val alt = werbung ?: return
		werbung = null
		try {
			context?.let { verwaltung(it)?.adapter?.bluetoothLeAdvertiser }?.stopAdvertising(alt)
		} catch (e: RuntimeException) {
			Timber.w("Handy: ${e.message}")
		}
	}

	private fun schliessen() {
		gatt?.disconnect()
		gatt?.close()
		gatt = null
		befehl = null
		bereit = false
		schreibt = false
	}

	// Beendet einen Kopplungsversuch mit einer Meldung
	@Synchronized
	private fun ende(text: String) {
		val empfaenger = melden
		trennen()
		if (empfaenger != null) uhr.post { empfaenger(text, true) } else Timber.w("Handy: $text")
	}

	private fun verbunden(context: Context): List<BluetoothDevice> = try {
		verwaltung(context)?.getConnectedDevices(BluetoothProfile.GATT_SERVER).orEmpty()
	} catch (e: RuntimeException) {
		emptyList()
	}

	// Auch Sensoren melden sich hier, sie werden an den fehlenden Apple-Diensten erkannt
	@Synchronized
	private fun angemeldet(geraet: BluetoothDevice) {
		val context = context ?: return
		if (server == null || gatt != null || geraet.address in fremd) return
		if (melden == null && geraet.bondState != BluetoothDevice.BOND_BONDED) return
		versuche = 0
		try {
			gatt = geraet.connectGatt(context, false, antwort, BluetoothDevice.TRANSPORT_LE)
		} catch (e: RuntimeException) {
			Timber.w("Handy: ${e.message}")
		}
	}

	// Sucht die Mediensteuerung, vor der Kopplung hält Apple sie verborgen
	@Synchronized
	private fun dienste(gatt: BluetoothGatt) {
		if (gatt !== this.gatt) return
		val medien = gatt.getService(MEDIEN)?.getCharacteristic(BEFEHL)
		val geraet = gatt.device
		when {
			medien != null && geraet.bondState == BluetoothDevice.BOND_BONDED -> fertig(medien)
			medien == null && gatt.services.none { it.uuid in APPLE } && !geraet.name.orEmpty().contains("iphone", ignoreCase = true) -> {
				fremd += geraet.address
				schliessen()
				context?.let { verbunden(it) }.orEmpty().forEach { angemeldet(it) }
			}
			geraet.bondState == BluetoothDevice.BOND_NONE && melden != null -> {
				melden?.invoke("Das iPhone ist da. Bestätige die Kopplung jetzt auf beiden Geräten.", false)
				geraet.createBond()
				kopplungAbwarten(gatt)
			}
			geraet.bondState == BluetoothDevice.BOND_BONDING -> kopplungAbwarten(gatt)
			versuche < 8 -> {
				// Nach der Kopplung gibt das iPhone seine Dienste mit etwas Verzögerung frei
				versuche++
				uhr.postDelayed({ neuSuchen(gatt) }, 2_000)
			}
			else -> {
				ende("Das iPhone ist gekoppelt, gibt die Mediensteuerung aber nicht frei (${gatt.services.size} Dienste). Läuft dort gerade Musik?")
			}
		}
	}

	private fun kopplungAbwarten(gatt: BluetoothGatt) {
		uhr.postDelayed({
			synchronized(this) {
				if (gatt !== this.gatt) return@synchronized
				when (gatt.device.bondState) {
					BluetoothDevice.BOND_BONDING -> kopplungAbwarten(gatt)
					BluetoothDevice.BOND_BONDED -> {
						melden?.invoke("Gekoppelt. Suche die Mediensteuerung …", false)
						neuSuchen(gatt)
					}
					else -> ende("Die Kopplung wurde nicht bestätigt. Schließe das Fenster und versuche es noch einmal.")
				}
			}
		}, 1_500)
	}

	@Synchronized
	private fun neuSuchen(gatt: BluetoothGatt) {
		if (gatt !== this.gatt) return
		// Android merkt sich sonst die Dienste von vor der Kopplung
		try {
			gatt.javaClass.getMethod("refresh").invoke(gatt)
		} catch (e: ReflectiveOperationException) {
			Timber.w("Handy: ${e.message}")
		}
		gatt.discoverServices()
	}

	private fun fertig(medien: BluetoothGattCharacteristic) {
		befehl = medien
		bereit = true
		werbungAus()
		val empfaenger = melden
		if (empfaenger != null) {
			melden = null
			uhr.removeCallbacks(zeitUm)
			uhr.postDelayed(trennenSpaeter, RUHE)
			context?.let { speicher(it).edit().putBoolean(GEKOPPELT, true).apply() }
			// Zum Ausprobieren gleich einmal lauter
			wartend += LAUTER to System.currentTimeMillis()
			empfaenger("Geschafft! Das iPhone müsste gerade eine Stufe lauter geworden sein. Die Tasten stehen jetzt auf der Musikseite.", true)
		}
		senden()
	}

	@Suppress("DEPRECATION")
	private fun senden() {
		val gatt = gatt ?: return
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

	// Nach einem Abbruch wieder sichtbar werden, das iPhone kommt dann von allein zurück
	@Synchronized
	private fun abgebrochen(gatt: BluetoothGatt) {
		if (gatt !== this.gatt) return
		schliessen()
		val adapter = context?.let { verwaltung(it)?.adapter }
		if (server != null && adapter?.isEnabled == true) werbungAn(adapter) else trennen()
	}

	private val anmeldung = object : BluetoothGattServerCallback() {
		override fun onConnectionStateChange(geraet: BluetoothDevice, status: Int, zustand: Int) {
			if (zustand == BluetoothProfile.STATE_CONNECTED) uhr.post { angemeldet(geraet) }
		}
	}

	private val antwort = object : BluetoothGattCallback() {
		override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, zustand: Int) {
			uhr.post {
				if (zustand == BluetoothProfile.STATE_CONNECTED) {
					synchronized(this@Handy) { if (gatt === this@Handy.gatt) gatt.discoverServices() }
				} else if (zustand == BluetoothProfile.STATE_DISCONNECTED) {
					abgebrochen(gatt)
				}
			}
		}

		override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
			uhr.post { dienste(gatt) }
		}

		override fun onCharacteristicWrite(gatt: BluetoothGatt, merkmal: BluetoothGattCharacteristic, status: Int) {
			uhr.post {
				synchronized(this@Handy) {
					if (gatt !== this@Handy.gatt) return@synchronized
					schreibt = false
					senden()
				}
			}
		}
	}

	private fun verwaltung(context: Context): BluetoothManager? = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

	private fun speicher(context: Context) = context.getSharedPreferences("handy", Context.MODE_PRIVATE)
}
