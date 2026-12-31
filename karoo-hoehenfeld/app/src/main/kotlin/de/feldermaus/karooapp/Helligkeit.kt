/*
 * Datei: Helligkeit.kt
 * Version: 1.2.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

// Glättet die Messwerte und wechselt nur, wenn es eine Weile hell oder dunkel bleibt.
// Hell wird es erst nach zwei Minuten wieder, damit Lücken in einer Allee das Licht nicht ausschalten.
class Helligkeitsrechner {
	private val werte = ArrayDeque<Float>()
	private var anders: Long? = null
	private var letzter: Float? = null
	private var gemessen = 0L

	var lux: Float? = null
		private set

	var dunkel = false
		private set

	@Synchronized
	fun messen(wert: Float, jetzt: Long, grenze: Int, zumDunkel: Long = ZUM_DUNKEL_MS, zumHell: Long = ZUM_HELL_MS) {
		letzter = wert
		gemessen = jetzt
		if (werte.size >= FENSTER) werte.removeFirst()
		werte.addLast(wert)
		val mittel = werte.average().toFloat()
		lux = mittel
		val neu = mittel < grenze
		// Gewechselt wird erst, wenn der neue Zustand eine Weile anhält
		if (neu == dunkel) {
			anders = null
			return
		}
		val seit = anders ?: jetzt.also { anders = it }
		if (jetzt - seit < if (neu) zumDunkel else zumHell) return
		dunkel = neu
		anders = null
	}

	// Der Sensor meldet nur Änderungen. Bleibt es gleich dunkel, kommt kein neuer Wert,
	// deshalb zählt der letzte Wert jede Sekunde weiter.
	@Synchronized
	fun halten(jetzt: Long, grenze: Int, zumDunkel: Long = ZUM_DUNKEL_MS, zumHell: Long = ZUM_HELL_MS) {
		val wert = letzter ?: return
		if (jetzt - gemessen >= 900) messen(wert, jetzt, grenze, zumDunkel, zumHell)
	}

	@Synchronized
	fun loeschen() {
		letzter = null
		gemessen = 0L
		werte.clear()
		lux = null
		dunkel = false
		anders = null
	}

	private companion object {
		const val FENSTER = 10
		const val ZUM_DUNKEL_MS = 10_000L
		const val ZUM_HELL_MS = 120_000L
	}
}

// Der Helligkeitssensor des Karoo. Läuft nur, solange ihn die Lichtautomatik oder das Menü braucht.
object Helligkeit : SensorEventListener {
	private val rechner = Helligkeitsrechner()
	private val nutzer = mutableSetOf<String>()
	private var manager: SensorManager? = null
	private var context: Context? = null

	fun vorhanden(context: Context): Boolean = (context.getSystemService(Context.SENSOR_SERVICE) as SensorManager).getDefaultSensor(Sensor.TYPE_LIGHT) != null

	@Synchronized
	fun anfordern(context: Context, wer: String) {
		nutzer += wer
		if (manager != null) return
		val sensoren = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
		val sensor = sensoren.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
		this.context = context.applicationContext
		rechner.loeschen()
		sensoren.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
		manager = sensoren
	}

	@Synchronized
	fun freigeben(wer: String) {
		nutzer -= wer
		if (nutzer.isNotEmpty()) return
		manager?.unregisterListener(this)
		manager = null
		rechner.loeschen()
	}

	val lux: Float?
		get() = rechner.lux

	// Leer, solange der Sensor nicht läuft
	val dunkel: Boolean?
		get() = if (manager == null || rechner.lux == null) null else rechner.dunkel

	// Jede Sekunde aus der Lichtautomatik und dem Menü
	fun takt(jetzt: Long) {
		val app = context ?: return
		if (manager != null) rechner.halten(jetzt, Einstellungen.lichtLux(app), Einstellungen.lichtAn(app) * 1000L, Einstellungen.lichtAus(app) * 1000L)
	}

	override fun onSensorChanged(event: SensorEvent) {
		val app = context ?: return
		rechner.messen(event.values[0], System.currentTimeMillis(), Einstellungen.lichtLux(app), Einstellungen.lichtAn(app) * 1000L, Einstellungen.lichtAus(app) * 1000L)
	}

	override fun onAccuracyChanged(sensor: Sensor?, genauigkeit: Int) = Unit
}
