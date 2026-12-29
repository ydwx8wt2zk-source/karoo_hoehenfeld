/*
 * Datei: Radarleiste.kt
 * Version: 1.4.0
 * Geändert: 29.12.2026 16:10
 */
package de.fulland.hoehenfeld

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import io.hammerhead.karooext.models.RideState
import timber.log.Timber
import kotlin.math.roundToInt

// Die Werte zum nächsten Auto, 480 Punkte breit. Die Leiste unten ist nur noch die Wertezeile (58), die Straße zeigt der Karoo links selbst.
object Radarbild {
	const val BREITE = 480f
	const val HOEHE = 94f
	const val WERTE = 58f

	// Links legt der Karoo seine eigene Radarleiste über den Bildschirm, etwa 5 mm breit. Dort bleibt die Leiste frei.
	const val KAROO_MM = 5f

	// Dieselbe Freifläche in Punkten der 480 breiten Zeichnung, für Felder ohne eigene Bildschirmmaße
	const val KAROO_PUNKTE = 60f

	fun karooBreite(context: Context): Int {
		val m = context.resources.displayMetrics
		val proMm = m.xdpi / 25.4f
		// Manche Geräte melden unsinnige Dichten, dann nach Bildschirmbreite schätzen (Karoo 3: rund 42 mm)
		val px = if (proMm in 4f..30f) KAROO_MM * proMm else m.widthPixels * KAROO_PUNKTE / BREITE
		return px.roundToInt().coerceIn(0, m.widthPixels / 4)
	}

	fun farbe(verkehr: Verkehr): Int = when (verkehr.wichtigstes?.schnell) {
		null -> Farbstil.RADAR_GRUEN
		true -> Farbstil.RADAR_ROT
		false -> Farbstil.RADAR_GELB
	}

	// mitte ist die senkrechte Mitte der Zeile
	fun vorbei(maler: Maler, canvas: Canvas, schrift: Int, mitte: Float = 29f) {
		maler.symbol(canvas, R.drawable.ic_circle_check, 140f, mitte, 40f, schrift)
		maler.wort(canvas, "Auto vorbei", 172f, mitte + 11f, 32f, schrift, lage = Paint.Align.LEFT)
	}

	// Entfernung links, in der Mitte Anzahl und Sekunden bis zum Auto, rechts wie viel schneller es ist
	fun werte(maler: Maler, canvas: Canvas, auto: Auto, anzahl: Int, schrift: Int) {
		val breite = maler.zahl(canvas, auto.meter.toString(), 14f, 46f, 48f, schrift, 120f, Paint.Align.LEFT)
		maler.wort(canvas, "m", 20f + breite, 46f, 26f, schrift, lage = Paint.Align.LEFT)
		val mitte = listOfNotNull(if (anzahl > 1) "$anzahl Autos" else null, auto.sekunden?.let { "$it s" }).joinToString(" · ")
		if (mitte.isNotEmpty()) maler.wort(canvas, mitte, 232f, 43f, 30f, schrift, maxBreite = 170f)
		auto.kmh?.let { maler.wort(canvas, "+$it km/h", 468f, 43f, 30f, schrift, maxBreite = 140f, lage = Paint.Align.RIGHT) }
	}

	// Das Fahrrad ist rechts, die Autos kommen von links. Die Länge entspricht 140 Metern.
	fun strasse(maler: Maler, canvas: Canvas, autos: List<Auto>) {
		for (strich in 0..11) maler.kasten(canvas, 6f + strich * 40f, 17f, 20f, 3f, Color.rgb(0xA0, 0xA0, 0xA0))
		maler.kasten(canvas, 438f, 1f, 42f, 34f, Color.BLACK)
		maler.symbol(canvas, R.drawable.ic_bike, 459f, 18f, 34f, Farbstil.RADAR_GRUEN)
		// Das nächste zuletzt, es liegt obenauf
		autos.reversed().forEach {
			val x = 417f - it.meter.coerceAtMost(140) / 140f * 398f
			maler.kasten(canvas, x - 20f, 2f, 40f, 32f, Color.BLACK)
			maler.symbol(canvas, R.drawable.ic_car_filled, x, 18f, 36f, if (it.schnell) Farbstil.RADAR_ROT else Farbstil.RADAR_GELB)
		}
	}
}

@SuppressLint("ViewConstructor")
class Radaransicht(context: Context) : View(context) {
	private val maler = Maler(context, false, 1f)

	var verkehr = Verkehr()
		set(neu) {
			if (neu == field) return
			field = neu
			invalidate()
		}

	override fun onDraw(canvas: Canvas) {
		val auto = verkehr.wichtigstes
		val farbe = Radarbild.farbe(verkehr)
		canvas.save()
		canvas.scale(width / Radarbild.BREITE, height / Radarbild.WERTE)
		maler.kasten(canvas, 0f, 0f, Radarbild.BREITE, Radarbild.WERTE, farbe)
		if (auto == null) Radarbild.vorbei(maler, canvas, Farbstil.auf(farbe)) else Radarbild.werte(maler, canvas, auto, verkehr.autos.size, Farbstil.auf(farbe))
		canvas.restore()
	}
}

// Legt den Radarbalken während der Fahrt unten über jede Seite, sobald ein Auto kommt
object Radarleiste {
	// WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, gibt es ab Android 8
	private const val UEBERLAGERUNG = 2038
	private const val TAKT_MS = 500L
	private val uhr = Handler(Looper.getMainLooper())
	private var leiste: Pair<WindowManager, Radaransicht>? = null
	private var takt: Runnable? = null

	// Im Menü der KarooApp stört der Balken
	@Volatile
	var menueOffen = false

	fun fahrt(context: Context, zustand: RideState) {
		// Bei der automatischen Pause an der Ampel bleibt das Radar wichtig
		val faehrt = zustand is RideState.Recording || (zustand as? RideState.Paused)?.auto == true
		val app = context.applicationContext
		uhr.post { if (faehrt) starten(app) else anhalten() }
	}

	fun beenden() {
		uhr.post { anhalten() }
	}

	fun sichtbar(context: Context, verkehr: Verkehr): Boolean =
		(verkehr.autos.isNotEmpty() || verkehr.vorbei) && !menueOffen && Einstellungen.radarUeberall(context) && Regensperre.erlaubt(context)

	private fun starten(context: Context) {
		if (takt != null) return
		takt = object : Runnable {
			override fun run() {
				val jetzt = System.currentTimeMillis()
				Radarton.takt(context, jetzt)
				val verkehr = Radarverkehr.stand(jetzt, Einstellungen.radarGrenze(context))
				if (sichtbar(context, verkehr)) zeigen(context, verkehr) else entfernen()
				uhr.postDelayed(this, TAKT_MS)
			}
		}.also { uhr.post(it) }
	}

	private fun anhalten() {
		takt?.let(uhr::removeCallbacks)
		takt = null
		entfernen()
	}

	private fun zeigen(context: Context, verkehr: Verkehr) {
		leiste?.let { (_, ansicht) ->
			ansicht.verkehr = verkehr
			return
		}
		val fenster = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
		val ansicht = Radaransicht(context).apply { this.verkehr = verkehr }
		// Rechts neben der Karoo-Radarleiste, im selben Seitenverhältnis wie die Zeichnung
		val breite = context.resources.displayMetrics.widthPixels - Radarbild.karooBreite(context)
		val lage = WindowManager.LayoutParams(
			breite,
			(breite * Radarbild.WERTE / Radarbild.BREITE).roundToInt(),
			UEBERLAGERUNG,
			WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
			PixelFormat.OPAQUE,
		)
		lage.gravity = Gravity.BOTTOM or Gravity.END
		try {
			fenster.addView(ansicht, lage)
			leiste = fenster to ansicht
		} catch (e: RuntimeException) {
			Timber.w("Radarleiste: ${e.message}")
		}
	}

	private fun entfernen() {
		val (fenster, ansicht) = leiste ?: return
		leiste = null
		try {
			fenster.removeView(ansicht)
		} catch (e: RuntimeException) {
			Timber.w("Radarleiste: ${e.message}")
		}
	}
}
