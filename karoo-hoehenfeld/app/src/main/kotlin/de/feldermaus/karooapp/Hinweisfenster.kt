/*
 * Datei: Hinweisfenster.kt
 * Version: 1.1.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.InRideAlert
import timber.log.Timber
import kotlin.math.roundToInt

// Zeigt alle Hinweise in einem eigenen Fenster über jeder Seite. Ohne die Erlaubnis dafür übernimmt der Karoo.
object Hinweisfenster {
	// WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, gibt es ab Android 8
	private const val UEBERLAGERUNG = 2038
	private const val ERLEDIGT_MS = 1_200L

	// tippen liefert den Text zur Bestätigung oder null, wenn das Fenster nur schließen soll
	private class Eintrag(val hinweis: InRideAlert, val ansicht: Hinweisansicht, val ende: Long?)

	private val uhr = Handler(Looper.getMainLooper())
	private val stapel = mutableListOf<Eintrag>()
	private var offen: Pair<WindowManager, Eintrag>? = null
	private val pruefen = Runnable { ordnen() }

	@Volatile
	private var context: Context? = null

	@Volatile
	private var karoo: KarooSystemService? = null

	fun starten(context: Context, karooSystem: KarooSystemService) {
		this.context = context.applicationContext
		karoo = karooSystem
	}

	fun beenden() {
		schliessen()
		karoo = null
	}

	// zeile steht zusätzlich unter dem Text, zum Beispiel was das Antippen bewirkt. bild ersetzt das Symbol.
	fun melden(hinweis: InRideAlert, zeile: String? = null, bild: ((Maler, Canvas) -> Unit)? = null, tippen: (() -> String?)? = null) {
		val app = context
		if (app == null || !Regensperre.erlaubt(app)) {
			karoo?.dispatch(hinweis)
			return
		}
		uhr.post {
			stapel.removeAll { it.hinweis.id == hinweis.id }
			val jetzt = SystemClock.uptimeMillis()
			val ansicht = Hinweisansicht(app, hinweis, zeile, jetzt, bild)
			val eintrag = Eintrag(hinweis, ansicht, hinweis.autoDismissMs?.let { jetzt + it })
			ansicht.setOnClickListener { antippen(eintrag, tippen) }
			stapel += eintrag
			ordnen()
		}
	}

	fun schliessen() {
		uhr.post {
			stapel.clear()
			ordnen()
		}
	}

	private fun antippen(eintrag: Eintrag, tippen: (() -> String?)?) {
		if (eintrag.ansicht.erledigt != null || eintrag !in stapel) return
		val text = tippen?.invoke()
		if (text == null) {
			stapel.remove(eintrag)
			ordnen()
			return
		}
		eintrag.ansicht.erledigt = text
		uhr.postDelayed({
			stapel.remove(eintrag)
			ordnen()
		}, ERLEDIGT_MS)
	}

	// Oben liegt der neueste Hinweis. Ein Notruf ohne Ablauf bleibt davor, bis er weggetippt wird.
	private fun ordnen() {
		uhr.removeCallbacks(pruefen)
		val jetzt = SystemClock.uptimeMillis()
		stapel.removeAll { it.ende != null && it.ende <= jetzt && it.ansicht.erledigt == null }
		val oben = stapel.lastOrNull { it.ende == null && it.hinweis.backgroundColor == R.color.hinweis_rot } ?: stapel.lastOrNull()
		if (oben !== offen?.second) {
			entfernen()
			oben?.let(::anbringen)
		}
		stapel.mapNotNull { it.ende }.filter { it > jetzt }.minOrNull()?.let { uhr.postDelayed(pruefen, it - jetzt) }
	}

	private fun anbringen(eintrag: Eintrag) {
		val app = context ?: return
		val fenster = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
		// Bei gesperrtem Bildschirm sollen Regentropfen nichts bestätigen
		val sperre = if (Regensperre.aktiv) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0
		val lage = WindowManager.LayoutParams(
			WindowManager.LayoutParams.MATCH_PARENT,
			(app.resources.displayMetrics.widthPixels * Hinweisansicht.HOEHE / Hinweisansicht.BREITE).roundToInt(),
			UEBERLAGERUNG,
			WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or sperre,
			PixelFormat.TRANSLUCENT,
		)
		lage.gravity = Gravity.TOP or Gravity.START
		try {
			fenster.addView(eintrag.ansicht, lage)
			offen = fenster to eintrag
		} catch (e: RuntimeException) {
			Timber.w("Hinweis: ${e.message}")
			stapel.remove(eintrag)
			karoo?.dispatch(eintrag.hinweis)
		}
	}

	private fun entfernen() {
		val (fenster, eintrag) = offen ?: return
		offen = null
		try {
			fenster.removeView(eintrag.ansicht)
		} catch (e: RuntimeException) {
			Timber.w("Hinweis: ${e.message}")
		}
	}
}

// Der Hintergrund läuft von links nach rechts dunkler voll, bis das Fenster schließt
@SuppressLint("ViewConstructor")
class Hinweisansicht(context: Context, private val hinweis: InRideAlert, private val zeile: String?, private val start: Long, private val bild: ((Maler, Canvas) -> Unit)? = null) : View(context) {
	private val maler = Maler(context, false, 1f)
	private val farbe = context.getColor(hinweis.backgroundColor)
	private val schrift = context.getColor(hinweis.textColor)
	private val dunkel = Farbstil.dunkler(farbe, if (schrift == Color.WHITE) 0.66f else 0.82f)
	private val form = Path().apply { addRoundRect(9f, 9f, BREITE - 9f, HOEHE - 9f, 15f, 15f, Path.Direction.CW) }

	var erledigt: String? = null
		set(neu) {
			field = neu
			invalidate()
		}

	override fun onDraw(canvas: Canvas) {
		canvas.save()
		canvas.scale(width / BREITE, height / HOEHE)
		maler.kasten(canvas, 6f, 6f, BREITE - 12f, HOEHE - 12f, Color.BLACK, 18f)
		canvas.clipPath(form)
		val fertig = erledigt
		if (fertig != null) {
			maler.kasten(canvas, 0f, 0f, BREITE, HOEHE, Farbstil.RADAR_GRUEN)
			maler.symbol(canvas, R.drawable.ic_circle_check, 66f, HOEHE / 2, 80f, Color.BLACK)
			maler.wort(canvas, fertig, 126f, HOEHE / 2 + 16f, 46f, Color.BLACK, maxBreite = 334f, lage = Paint.Align.LEFT)
		} else {
			maler.kasten(canvas, 0f, 0f, BREITE, HOEHE, farbe)
			hinweis.autoDismissMs?.let {
				val anteil = ((SystemClock.uptimeMillis() - start).toFloat() / it).coerceIn(0f, 1f)
				maler.kasten(canvas, 9f, 0f, (BREITE - 18f) * anteil, HOEHE, dunkel)
				postInvalidateDelayed(TAKT_MS)
			}
			inhalt(canvas)
		}
		canvas.restore()
	}

	private fun inhalt(canvas: Canvas) {
		val links = if (bild == null) 116f else 24f
		val platz = if (bild == null) 344f else 432f
		if (bild == null) maler.symbol(canvas, hinweis.icon, 62f, HOEHE / 2, 80f, schrift) else bild.invoke(maler, canvas)
		val text = zeilen(hinweis.detail.orEmpty(), if (zeile == null) 2 else 1) + listOfNotNull(zeile)
		val oben = when (text.size) {
			0 -> 90f
			1 -> 70f
			else -> 56f
		}
		maler.wort(canvas, hinweis.title, links, oben, 40f, schrift, maxBreite = platz, lage = Paint.Align.LEFT)
		text.forEachIndexed { index, wort -> maler.wort(canvas, wort, links, oben + 37f + index * 34f, 27f, schrift, wort != zeile, platz, Paint.Align.LEFT) }
	}

	// Ein langer Satz wird möglichst in der Mitte geteilt
	private fun zeilen(text: String, hoechstens: Int): List<String> {
		val fest = text.split('\n').filter { it.isNotBlank() }
		if (hoechstens == 1) return listOf(fest.joinToString(", ")).filter { it.isNotEmpty() }
		if (fest.size != 1 || maler.breite(text, 27f) <= 344f) return fest.take(hoechstens)
		val stelle = text.indices.filter { text[it] == ' ' }.minByOrNull { kotlin.math.abs(it - text.length / 2) } ?: return fest
		return listOf(text.take(stelle), text.drop(stelle + 1))
	}

	companion object {
		const val BREITE = 480f
		const val HOEHE = 150f
		private const val TAKT_MS = 120L
	}
}
