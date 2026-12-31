/*
 * Datei: Abbiegeleiste.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import io.hammerhead.karooext.models.RideState
import timber.log.Timber
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class Abbiegeansicht(context: Context) : View(context) {
	var hinweis: Abbiegehinweis? = null
		set(neu) {
			if (neu == field) return
			field = neu
			invalidate()
		}

	override fun onDraw(canvas: Canvas) {
		val h = hinweis ?: return
		AbbiegeAnsicht.malen(context, canvas, 0f, width.toFloat(), height.toFloat(), h)
	}
}

// Legt den Abbiegehinweis auf allen anderen Seiten oben über das Bild, so groß wie auf der Komplettseite
object Abbiegeleiste {
	// WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, gibt es ab Android 8
	private const val UEBERLAGERUNG = 2038
	private const val TAKT_MS = 500L

	// Höhe wie Tempo und Wind auf der Komplettseite
	private const val ANTEIL = 196f / 480f
	private const val EIGENE_MS = 2_500L
	private val uhr = Handler(Looper.getMainLooper())
	private var leiste: Pair<WindowManager, Abbiegeansicht>? = null
	private var takt: Runnable? = null
	private var ausgeblendet = false

	// Die Komplettseite meldet sich jede Sekunde, solange sie zu sehen ist. Dort steht der Hinweis schon.
	@Volatile
	var eigeneSeite = 0L

	fun fahrt(context: Context, zustand: RideState) {
		val faehrt = zustand !is RideState.Idle
		val app = context.applicationContext
		uhr.post { if (faehrt) starten(app) else anhalten() }
	}

	fun beenden() {
		uhr.post { anhalten() }
	}

	private fun starten(context: Context) {
		if (takt != null) return
		takt = object : Runnable {
			override fun run() {
				val hinweis = try {
					Abbiegen.hinweis(context)
				} catch (e: RuntimeException) {
					null
				}
				// Weggetippt bleibt er bis zur nächsten Kurve weg
				if (hinweis == null) ausgeblendet = false
				val zeigen = hinweis != null && !ausgeblendet && !Radarleiste.menueOffen && System.currentTimeMillis() - eigeneSeite > EIGENE_MS &&
					Einstellungen.abbiegenUeberall(context) && Regensperre.erlaubt(context)
				if (zeigen) zeigen(context, hinweis!!) else entfernen()
				uhr.postDelayed(this, TAKT_MS)
			}
		}.also { uhr.post(it) }
	}

	private fun anhalten() {
		takt?.let(uhr::removeCallbacks)
		takt = null
		ausgeblendet = false
		entfernen()
	}

	private fun zeigen(context: Context, hinweis: Abbiegehinweis) {
		leiste?.let { (_, ansicht) ->
			ansicht.hinweis = hinweis
			return
		}
		val fenster = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
		val ansicht = Abbiegeansicht(context).apply {
			this.hinweis = hinweis
			setOnClickListener {
				ausgeblendet = true
				entfernen()
			}
		}
		val lage = WindowManager.LayoutParams(
			WindowManager.LayoutParams.MATCH_PARENT,
			(context.resources.displayMetrics.widthPixels * ANTEIL).roundToInt(),
			UEBERLAGERUNG,
			WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
			PixelFormat.OPAQUE,
		)
		lage.gravity = Gravity.TOP or Gravity.START
		try {
			fenster.addView(ansicht, lage)
			leiste = fenster to ansicht
		} catch (e: RuntimeException) {
			Timber.w("Abbiegeleiste: ${e.message}")
		}
	}

	private fun entfernen() {
		val (fenster, ansicht) = leiste ?: return
		leiste = null
		try {
			fenster.removeView(ansicht)
		} catch (e: RuntimeException) {
			Timber.w("Abbiegeleiste: ${e.message}")
		}
	}
}
