/*
 * Datei: Regensperre.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import timber.log.Timber
import kotlin.math.hypot

// Legt eine durchsichtige Schicht über alles, die Berührungen schluckt. Die Tasten am Gehäuse funktionieren weiter.
object Regensperre {
	// WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, gibt es ab Android 8
	private const val UEBERLAGERUNG = 2038
	private val uhr = Handler(Looper.getMainLooper())
	private var schicht: Pair<WindowManager, View>? = null

	val aktiv: Boolean
		get() = schicht != null

	fun erlaubt(context: Context): Boolean = Build.VERSION.SDK_INT >= 26 && Settings.canDrawOverlays(context)

	fun sperren(context: Context) {
		val app = context.applicationContext
		uhr.post {
			if (schicht != null || !erlaubt(app)) return@post
			val fenster = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
			val ansicht = Sperransicht(app) { entsperren() }
			val lage = WindowManager.LayoutParams(
				WindowManager.LayoutParams.MATCH_PARENT,
				WindowManager.LayoutParams.MATCH_PARENT,
				UEBERLAGERUNG,
				WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
				PixelFormat.TRANSLUCENT,
			)
			lage.gravity = Gravity.TOP or Gravity.START
			try {
				fenster.addView(ansicht, lage)
				schicht = fenster to ansicht
			} catch (e: RuntimeException) {
				Timber.w("Regensperre: ${e.message}")
			}
		}
	}

	fun entsperren() {
		uhr.post {
			val (fenster, ansicht) = schicht ?: return@post
			schicht = null
			try {
				fenster.removeView(ansicht)
			} catch (e: RuntimeException) {
				Timber.w("Regensperre: ${e.message}")
			}
		}
	}
}

// Zeigt das Schloss und nach dessen Antippen den Schieber. Alle anderen Berührungen bleiben ohne Wirkung,
// damit Regentropfen den Schieber nicht ständig über die Fahrdaten legen.
@SuppressLint("ViewConstructor")
class Sperransicht(context: Context, private val beiEntsperren: () -> Unit) : View(context) {
	private val farbe = Paint(Paint.ANTI_ALIAS_FLAG)
	private val schrift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = Color.WHITE
		typeface = Typeface.DEFAULT_BOLD
		textAlign = Paint.Align.CENTER
	}
	private val zu = context.getDrawable(R.drawable.ic_lock)?.mutate()
	private val offen = context.getDrawable(R.drawable.ic_lock_open)?.mutate()
	private val uhr = Handler(Looper.getMainLooper())
	private val verstecken = Runnable {
		schieber = false
		loslassen()
	}
	private var schieber = false
	private var finger = KEINER
	private var griff = 0f
	private var weg = 0f

	private val mass: Float
		get() = width / 480f
	private val links: Float
		get() = 66f * mass
	private val mitte: Float
		get() = height - 66f * mass
	private val strecke: Float
		get() = width - 132f * mass

	init {
		// Beim Sperren einmal zeigen, wie es wieder aufgeht
		uhr.post { zeigen() }
	}

	private fun zeigen() {
		schieber = true
		uhr.removeCallbacks(verstecken)
		uhr.postDelayed(verstecken, SICHTBAR_MS)
		invalidate()
	}

	private fun loslassen() {
		finger = KEINER
		weg = 0f
		invalidate()
	}

	override fun onDraw(canvas: Canvas) {
		farbe.color = SeitenFarben.BLAU.hintergrund
		canvas.drawCircle(width - 34f * mass, 34f * mass, 26f * mass, farbe)
		symbol(canvas, zu, width - 34f * mass, 34f * mass, 34f * mass)
		if (!schieber) return
		farbe.color = Color.BLACK
		canvas.drawRoundRect(14f * mass, mitte - 52f * mass, width - 14f * mass, mitte + 52f * mass, 52f * mass, 52f * mass, farbe)
		if (weg < strecke * 0.2f) {
			schrift.textSize = 27f * mass
			canvas.drawText("Zum Entsperren schieben", width / 2f + 35f * mass, mitte + 9f * mass, schrift)
		}
		farbe.color = SeitenFarben.BLAU.hintergrund
		canvas.drawCircle(links + weg, mitte, 44f * mass, farbe)
		symbol(canvas, if (weg >= strecke * GENUG) offen else zu, links + weg, mitte, 48f * mass)
	}

	private fun symbol(canvas: Canvas, bild: android.graphics.drawable.Drawable?, x: Float, y: Float, groesse: Float) {
		val halb = (groesse / 2).toInt()
		bild?.setBounds(x.toInt() - halb, y.toInt() - halb, x.toInt() + halb, y.toInt() + halb)
		bild?.draw(canvas)
	}

	@SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(event: MotionEvent): Boolean {
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
				val nummer = event.actionIndex
				val x = event.getX(nummer)
				val y = event.getY(nummer)
				if (schieber && finger == KEINER && hypot(x - links, y - mitte) <= 70f * mass) {
					finger = event.getPointerId(nummer)
					griff = x
					uhr.removeCallbacks(verstecken)
				} else if (x >= width - 130f * mass && y <= 130f * mass && finger == KEINER) {
					zeigen()
				}
			}
			MotionEvent.ACTION_MOVE -> {
				val nummer = event.findPointerIndex(finger)
				if (nummer >= 0) {
					weg = (event.getX(nummer) - griff).coerceIn(0f, strecke)
					invalidate()
				}
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (finger != KEINER && event.getPointerId(event.actionIndex) == finger) {
				val genug = weg >= strecke * GENUG
				loslassen()
				if (genug) beiEntsperren() else zeigen()
			}
			MotionEvent.ACTION_CANCEL -> {
				loslassen()
				if (schieber) zeigen()
			}
		}
		return true
	}

	override fun onDetachedFromWindow() {
		uhr.removeCallbacksAndMessages(null)
		super.onDetachedFromWindow()
	}

	private companion object {
		const val KEINER = -1
		const val SICHTBAR_MS = 5_000L
		const val GENUG = 0.85f
	}
}
