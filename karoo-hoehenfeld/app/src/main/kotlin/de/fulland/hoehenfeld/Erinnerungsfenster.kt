/*
 * Datei: Erinnerungsfenster.kt
 * Version: 1.0.0
 * Geändert: 20.12.2026 15:34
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
import timber.log.Timber
import kotlin.math.roundToInt

// Hinweis zum Essen und Trinken über jeder Seite. Ein Tipp irgendwo darauf bestätigt die Pause.
object Erinnerungsfenster {
	// WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, gibt es ab Android 8
	private const val UEBERLAGERUNG = 2038
	private const val SICHTBAR_MS = 12_000L
	private const val ERLEDIGT_MS = 1_200L
	private val uhr = Handler(Looper.getMainLooper())
	private var offen: Pair<WindowManager, Erinnerungsansicht>? = null
	private val zu = Runnable { entfernen() }

	fun zeigen(context: Context, pause: Verpflegung, text: String) {
		val app = context.applicationContext
		uhr.post {
			entfernen()
			val fenster = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
			val ansicht = Erinnerungsansicht(app, pause, text)
			ansicht.setOnClickListener { antippen(app, ansicht) }
			// Bei gesperrtem Bildschirm sollen Regentropfen nichts bestätigen
			val sperre = if (Regensperre.aktiv) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0
			val lage = WindowManager.LayoutParams(
				WindowManager.LayoutParams.MATCH_PARENT,
				(app.resources.displayMetrics.widthPixels * Erinnerungsansicht.HOEHE / Erinnerungsansicht.BREITE).roundToInt(),
				UEBERLAGERUNG,
				WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or sperre,
				PixelFormat.TRANSLUCENT,
			)
			lage.gravity = Gravity.TOP or Gravity.START
			try {
				fenster.addView(ansicht, lage)
				offen = fenster to ansicht
				uhr.postDelayed(zu, SICHTBAR_MS)
			} catch (e: RuntimeException) {
				Timber.w("Erinnerung: ${e.message}")
			}
		}
	}

	fun schliessen() {
		uhr.post { entfernen() }
	}

	private fun antippen(context: Context, ansicht: Erinnerungsansicht) {
		if (ansicht.erledigt) return
		uhr.removeCallbacks(zu)
		if (Verpflegungsstand.bestaetigen(context, System.currentTimeMillis())) {
			ansicht.erledigt = true
			uhr.postDelayed(zu, ERLEDIGT_MS)
		} else {
			entfernen()
		}
	}

	private fun entfernen() {
		uhr.removeCallbacks(zu)
		val (fenster, ansicht) = offen ?: return
		offen = null
		try {
			fenster.removeView(ansicht)
		} catch (e: RuntimeException) {
			Timber.w("Erinnerung: ${e.message}")
		}
	}
}

@SuppressLint("ViewConstructor")
class Erinnerungsansicht(context: Context, private val pause: Verpflegung, private val text: String) : View(context) {
	private val maler = Maler(context, false, 1f)

	var erledigt = false
		set(neu) {
			field = neu
			invalidate()
		}

	override fun onDraw(canvas: Canvas) {
		val beides = pause.trinken && pause.essen
		val farbe = if (erledigt) Farbstil.RADAR_GRUEN else if (beides) Farbstil.ORANGE else if (pause.trinken) Farbstil.BLAU else Farbstil.GRUEN
		val schrift = Farbstil.auf(farbe)
		canvas.save()
		canvas.scale(width / BREITE, height / HOEHE)
		maler.kasten(canvas, 6f, 6f, BREITE - 12f, HOEHE - 12f, Color.BLACK, 18f)
		maler.kasten(canvas, 9f, 9f, BREITE - 18f, HOEHE - 18f, farbe, 15f)
		if (erledigt) {
			maler.symbol(canvas, R.drawable.ic_circle_check, 66f, HOEHE / 2, 80f, schrift)
			maler.wort(canvas, if (beides) "Erledigt" else if (pause.trinken) "Getrunken" else "Gegessen", 126f, HOEHE / 2 + 16f, 46f, schrift, lage = Paint.Align.LEFT)
		} else {
			maler.symbol(canvas, if (pause.trinken) R.drawable.ic_bottle else R.drawable.ic_apple, 62f, HOEHE / 2, 80f, schrift)
			maler.wort(canvas, if (beides) "Essen und Trinken" else pause.titel, 116f, 58f, 42f, schrift, maxBreite = 344f, lage = Paint.Align.LEFT)
			maler.wort(canvas, text, 116f, 92f, 25f, schrift, maxBreite = 344f, lage = Paint.Align.LEFT)
			maler.wort(canvas, "Antippen zum Bestätigen", 116f, 128f, 25f, schrift, false, 344f, Paint.Align.LEFT)
		}
		canvas.restore()
	}

	companion object {
		const val BREITE = 480f
		const val HOEHE = 150f
	}
}
