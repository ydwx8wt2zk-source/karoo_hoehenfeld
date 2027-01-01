/*
 * Datei: Statusleiste.kt
 * Version: 1.7.0
 * Geändert: 01.01.2027 16:09
 */
package de.feldermaus.karooapp

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.RideState
import java.util.Calendar
import java.util.concurrent.Executors
import kotlin.math.max

// Hält den letzten Fehler der Statusleiste fest, damit er im Menü der App lesbar ist
object Statusfehler {
	private const val SCHLUESSEL = "fehler"

	private fun speicher(context: Context) = context.getSharedPreferences("statusleiste", Context.MODE_PRIVATE)

	fun merken(context: Context, fehler: Throwable) {
		val stelle = fehler.stackTrace.firstOrNull { it.className.startsWith("de.feldermaus") } ?: fehler.stackTrace.firstOrNull()
		val text = "${fehler.javaClass.simpleName}: ${fehler.message.orEmpty().take(160)}${stelle?.let { " (${it.fileName}:${it.lineNumber})" }.orEmpty()}"
		runCatching { speicher(context).edit().putString(SCHLUESSEL, text).apply() }
	}

	fun loeschen(context: Context) {
		runCatching { speicher(context).edit().remove(SCHLUESSEL).apply() }
	}

	fun lesen(context: Context): String? = speicher(context).getString(SCHLUESSEL, null)
}

// Fläche der oberen Zeile der Fahrseite in Bildschirmpixeln
data class Leistenflaeche(val x: Int, val y: Int, val breite: Int, val hoehe: Int)

// Was die eigene Leiste zeigt
data class Leistenstand(
	val fahrt: RideState?,
	val fahrzeitMs: Double?,
	val radar: Boolean?,
	val variaAkku: Akkustufe?,
	val regenIn: Int?,
	val verbindung: Leistenverbindung,
	val akku: Int?,
	val uhr: String,
	val licht: Lichtstufe? = null,
	val lichtAn: Boolean = false,
)

enum class Leistenverbindung(val symbol: Int, val an: Boolean) {
	HANDY(R.drawable.ic_device_mobile, true),
	WLAN(R.drawable.ic_wifi, true),
	KEINE(R.drawable.ic_device_mobile_off, false),
}

// Ersetzt auf der Fahrseite die obere Zeile des Karoo durch eine eigene. Bedienungshilfe, vom Nutzer einzuschalten.
// Liest nur die Lage der Zeile, keine Inhalte; Tippen und Wischen gehen weiter an den Karoo.
class Statusleiste : AccessibilityService() {
	private val haupt = Handler(Looper.getMainLooper())
	private val leser = Executors.newSingleThreadExecutor()
	private val fenster by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
	private val ansicht by lazy { Leiste(this).apply { beiLicht = { rahmen -> haupt.post { sicher { lichtTaste(rahmen) } } } } }

	// Nur das Lichtfeld nimmt Tipps an, dafür liegt dort ein eigenes, durchsichtiges Fenster
	private val taste by lazy {
		View(this).apply {
			contentDescription = "Licht umschalten"
			setOnClickListener {
				sicher {
					Licht.weiter(System.currentTimeMillis())
					ansicht.stand = stand()
					ansicht.invalidate()
				}
			}
		}
	}
	private var tastenRahmen: Rect? = null
	private var karoo: KarooSystemService? = null
	private var abos: List<String> = emptyList()
	private var flaeche: Leistenflaeche? = null
	private var liest = false
	private var fehlschlaege = 0
	private var zuletztGeprueft = 0L

	@Volatile
	private var verdeckt = false
	private var generation = 0L

	@Volatile
	private var fahrt: RideState? = null

	@Volatile
	private var fahrzeit: Double? = null

	private val takt = object : Runnable {
		override fun run() {
			sicher {
				pruefen()
				ansicht.stand = stand()
				ansicht.invalidate()
			}
			haupt.postDelayed(this, 1_000)
		}
	}

	// Ein Fehler darf den Dienst nicht beenden; der letzte Fehler steht im Menü der App
	private fun sicher(schritt: () -> Unit) {
		try {
			schritt()
		} catch (e: Throwable) {
			Statusfehler.merken(this, e)
		}
	}

	override fun onServiceConnected() {
		Statusfehler.loeschen(this)
		haupt.post(takt)
		sicher {
			val system = KarooSystemService(this)
			karoo = system
			system.connect { verbunden ->
				if (!verbunden) return@connect
				sicher {
					abos = listOf(
						system.addConsumer { zustand: RideState -> fahrt = zustand },
						system.wert(DataType.Type.ELAPSED_TIME, DataType.Field.ELAPSED_TIME) { fahrzeit = it },
					)
				}
			}
		}
	}

	override fun onAccessibilityEvent(event: AccessibilityEvent?) {
		sicher {
			// Unser eigenes Fenster meldet sich hier auch; darauf nicht reagieren, sonst blendet es sich selbst aus
			val paket = event?.packageName?.toString()
			// Änderungen auf der Fahrseite (Meldungen) sofort prüfen, höchstens alle 300 ms
			if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && paket == RIDEAPP && SystemClock.uptimeMillis() - zuletztGeprueft > 300) {
				zuletztGeprueft = SystemClock.uptimeMillis()
				haupt.post { sicher { pruefen() } }
			}
			if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && paket != packageName && paket != "com.android.systemui") {
				generation++
				if (paket != RIDEAPP) verbergen()
				haupt.post { sicher { pruefen() } }
			}
		}
	}

	override fun onInterrupt() = verbergen()

	override fun onUnbind(intent: Intent?): Boolean {
		beenden()
		return super.onUnbind(intent)
	}

	override fun onDestroy() {
		beenden()
		leser.shutdownNow()
		super.onDestroy()
	}

	private fun beenden() {
		haupt.removeCallbacks(takt)
		generation++
		sicher { verbergen() }
		sicher {
			abos.forEach { karoo?.removeConsumer(it) }
			karoo?.disconnect()
		}
		abos = emptyList()
		karoo = null
	}

	private fun verbergen() {
		if (flaeche != null) runCatching { fenster.removeViewImmediate(ansicht) }
		flaeche = null
		lichtTaste(null)
	}

	private fun lichtTaste(rahmen: RectF?) {
		val leiste = flaeche
		val neu = if (rahmen == null || leiste == null) null else Rect(leiste.x + rahmen.left.toInt(), leiste.y + rahmen.top.toInt(), leiste.x + rahmen.right.toInt(), leiste.y + rahmen.bottom.toInt())
		if (neu == tastenRahmen) return
		if (neu == null) {
			runCatching { fenster.removeViewImmediate(taste) }
			tastenRahmen = null
			return
		}
		val lage = WindowManager.LayoutParams(
			neu.width(), neu.height(),
			WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
			WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
			PixelFormat.TRANSPARENT,
		).apply {
			gravity = Gravity.TOP or Gravity.START
			if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
			x = neu.left
			y = neu.top
		}
		try {
			if (tastenRahmen == null) fenster.addView(taste, lage) else fenster.updateViewLayout(taste, lage)
			tastenRahmen = neu
		} catch (e: RuntimeException) {
			tastenRahmen = null
		}
	}

	// Die Lage der Zeile wird auf einem eigenen Faden gelesen, Fenster ändert nur der Hauptfaden
	private fun pruefen() {
		if (getSystemService(PowerManager::class.java)?.isInteractive != true) return verbergen()
		if (liest) return
		liest = true
		val los = generation
		val start = SystemClock.uptimeMillis()
		leser.execute {
			verdeckt = false
			val ergebnis = try {
				suchen()
			} catch (e: Throwable) {
				Statusfehler.merken(this, e)
				null
			}
			haupt.post {
				liest = false
				if (los != generation || SystemClock.uptimeMillis() - start > 1_500) return@post
				sicher {
					// Erst nach zwei Fehlschlägen ausblenden, sonst blinkt die Leiste bei jedem kurzen Aussetzer
					if (ergebnis != null) {
						fehlschlaege = 0
						zeigen(ergebnis)
					} else if (verdeckt || ++fehlschlaege >= 2) {
						verbergen()
					}
				}
			}
		}
	}

	private fun zeigen(neu: Leistenflaeche) {
		if (neu == flaeche) return
		val lage = WindowManager.LayoutParams(
			neu.breite, neu.hoehe,
			WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
			WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
				WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
			PixelFormat.OPAQUE,
		).apply {
			gravity = Gravity.TOP or Gravity.START
			if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
			x = neu.x
			y = neu.y
		}
		try {
			if (flaeche == null) fenster.addView(ansicht, lage) else fenster.updateViewLayout(ansicht, lage)
			flaeche = neu
			// Nach dem Ausblenden fehlt die Taste fürs Licht; die Leiste meldet ihre Lage neu
			if (tastenRahmen == null) ansicht.neuMelden()
		} catch (e: RuntimeException) {
			verbergen()
		}
	}

	// Findet die obere Zeile der Fahrseite; liegt ein anderes Fenster darüber, bleibt die Karoo-Zeile sichtbar
	@Suppress("DEPRECATION")
	private fun suchen(): Leistenflaeche? {
		val maxHoehe = (60 * resources.displayMetrics.density).toInt()
		val sichtbar = windows
		try {
			val fahrseite = sichtbar.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer } ?: return null
			val wurzel = fahrseite.root ?: return null
			if (wurzel.packageName?.toString() != RIDEAPP) {
				wurzel.recycle()
				return null
			}
			val leisten = wurzel.findAccessibilityNodeInfosByViewId("$RIDEAPP:id/statusBar")
			val rahmen = Rect()
			// Unsere eigene Leiste verdeckt die des Karoo; dann meldet Android sie als unsichtbar, sie ist aber da
			val leiste = leisten.firstOrNull()
			leiste?.getBoundsInScreen(rahmen)
			leisten.forEach(AccessibilityNodeInfo::recycle)
			if (leiste == null || rahmen.height() !in 1..maxHoehe || rahmen.width() < resources.displayMetrics.widthPixels / 2) {
				wurzel.recycle()
				return null
			}
			// Meldungen des Karoo (zum Beispiel „Trinken“) beginnen in der Zeile; dann bleibt unsere Leiste weg
			val meldung = ueberlappt(wurzel, rahmen)
			wurzel.recycle()
			if (meldung) {
				verdeckt = true
				return null
			}
			for (anderes in sichtbar) {
				if (anderes.layer <= fahrseite.layer || anderes.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
				val r = Rect().also(anderes::getBoundsInScreen)
				if (anderes.type == AccessibilityWindowInfo.TYPE_SYSTEM && r.height() <= maxHoehe) continue
				if (Rect.intersects(r, rahmen)) return null
			}
			return Leistenflaeche(rahmen.left, rahmen.top, rahmen.width(), rahmen.height())
		} finally {
			sichtbar.forEach(AccessibilityWindowInfo::recycle)
		}
	}

	// Sucht ein Element, das innerhalb der Zeile beginnt und weit darunter reicht
	private fun ueberlappt(wurzel: AccessibilityNodeInfo, zeile: Rect): Boolean {
		val offen = ArrayDeque<AccessibilityNodeInfo>()
		for (i in 0 until wurzel.childCount) wurzel.getChild(i)?.let(offen::add)
		var gezaehlt = 0
		val r = Rect()
		var treffer = false
		while (offen.isNotEmpty()) {
			val knoten = offen.removeFirst()
			if (!treffer && gezaehlt++ < MAX_KNOTEN) {
				knoten.getBoundsInScreen(r)
				val beginntDarin = r.top > zeile.top || (r.top >= zeile.top && r.left > zeile.left && r.bottom < resources.displayMetrics.heightPixels * 3 / 4)
				if (knoten.isVisibleToUser && beginntDarin && r.top < zeile.bottom && r.bottom > zeile.bottom + zeile.height() && r.width() > zeile.width() / 3) {
					treffer = true
				} else if (r.top < zeile.bottom + zeile.height() * 4) {
					for (i in 0 until knoten.childCount) knoten.getChild(i)?.let(offen::add)
				}
			}
			knoten.recycle()
		}
		return treffer
	}

	private fun stand(): Leistenstand {
		val jetzt = System.currentTimeMillis()
		val uhr = Calendar.getInstance()
		val licht = teil { Licht.anzeige(jetzt).takeIf { it.lage == Lichtlage.DA } }
		// Jeder Teil für sich: fällt einer aus, zeigt die Leiste den Rest trotzdem
		return Leistenstand(
			fahrt = fahrt,
			fahrzeitMs = fahrzeit,
			radar = teil { if (VariaDirekt.eingerichtet()) VariaDirekt.radarFrisch(jetzt) else null },
			variaAkku = teil { VariaDirekt.akkustufe(jetzt) },
			regenIn = teil { Regenstreifen.beginn(jetzt)?.takeIf { it <= 60 } },
			verbindung = teil { verbindung() } ?: Leistenverbindung.KEINE,
			akku = teil { akku() },
			uhr = "%d:%02d".format(uhr.get(Calendar.HOUR_OF_DAY), uhr.get(Calendar.MINUTE)),
			licht = licht?.stufe,
			lichtAn = licht?.an == true,
		)
	}

	// Der Karoo kommt über das Handy (Bluetooth) oder über WLAN ins Netz
	private fun verbindung(): Leistenverbindung {
		val netz = getSystemService(ConnectivityManager::class.java) ?: return Leistenverbindung.KEINE
		val art = netz.getNetworkCapabilities(netz.activeNetwork) ?: return Leistenverbindung.KEINE
		return when {
			art.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Leistenverbindung.WLAN
			art.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> Leistenverbindung.HANDY
			else -> Leistenverbindung.KEINE
		}
	}

	private fun akku(): Int? = getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }

	private fun <T> teil(wert: () -> T?): T? = try {
		wert()
	} catch (e: Throwable) {
		Statusfehler.merken(this, e)
		null
	}

	companion object {
		const val RIDEAPP = "io.hammerhead.rideapp"
		private const val MAX_KNOTEN = 400
	}
}

// Zeichnet die Leiste: links Aufnahme und Fahrzeit, in der Mitte Radar und Regen, rechts Verbindung, Akku und Uhr
class Leiste(context: Context) : View(context) {
	var stand: Leistenstand? = null

	// Meldet, wo das Lichtfeld liegt, damit dort Tipps ankommen
	var beiLicht: (RectF?) -> Unit = {}
	private var lichtRahmen: RectF? = null
	private val flaeche = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0x2A, 0x2A, 0x2A) }
	private val schrift = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		typeface = Zahlenschrift.holen(context)
		fontFeatureSettings = "tnum"
	}
	private val stift = Paint(Paint.ANTI_ALIAS_FLAG)

	override fun onDraw(canvas: Canvas) {
		try {
			zeichnen(canvas)
		} catch (e: Throwable) {
			Statusfehler.merken(context, e)
		}
	}

	fun neuMelden() {
		lichtRahmen = null
		invalidate()
	}

	private fun zeichnen(canvas: Canvas) {
		canvas.drawColor(Color.BLACK)
		val stand = stand ?: return
		val h = height.toFloat()
		val rand = h * 0.18f
		val luft = h * 0.12f
		val gross = h * 0.77f
		val grundlinie = h / 2 + gross * 0.36f

		// Links: Aufnahme und Fahrzeit
		var x = rand
		when (stand.fahrt) {
			is RideState.Recording -> {
				stift.color = ROT
				canvas.drawCircle(x + h * 0.14f, h / 2, h * 0.14f, stift)
				x += h * 0.28f + luft
			}
			is RideState.Paused -> {
				symbol(canvas, R.drawable.ic_player_pause, x + h * 0.25f, h * 0.5f, ORANGE)
				x += h * 0.5f + luft * 0.5f
			}
			else -> Unit
		}
		val laeuft = stand.fahrt != null && stand.fahrt !is RideState.Idle
		val links = if (laeuft) dauer(stand.fahrzeitMs) else "Bereit"
		x = text(canvas, links, x, grundlinie, gross, if (laeuft) Color.WHITE else GRAU)

		// Rechts von hinten: Uhr etwas kleiner, Karoo-Akku nur als Zahl, unter 15 % rot
		var r = width - rand
		r = textRechts(canvas, stand.uhr, r, grundlinie, h * 0.64f, Color.WHITE) - luft * 1.5f
		stand.akku?.let { prozent ->
			val farbe = if (prozent <= 15) ROT else Color.WHITE
			r = textRechts(canvas, "%", r, grundlinie, h * 0.4f, farbe)
			r = textRechts(canvas, prozent.toString(), r, grundlinie, h * 0.59f, farbe) - luft * 1.5f
		}

		// Lichtfeld: Automatik gelb mit A, an gelb, aus grau
		var rahmen: RectF? = null
		stand.licht?.let { stufe ->
			val seite = h * 0.86f
			rahmen = RectF(r - seite, (h - seite) / 2, r, (h + seite) / 2)
			canvas.drawRoundRect(rahmen!!, h * 0.18f, h * 0.18f, flaeche)
			val farbe = if (stufe == Lichtstufe.AUS) GRAU else GELB
			symbol(canvas, if (stufe == Lichtstufe.AUS) R.drawable.ic_bulb_off else R.drawable.ic_bulb, rahmen!!.centerX(), h * 0.47f, farbe)
			if (stufe == Lichtstufe.AUTO) text(canvas, "A", rahmen!!.right - h * 0.24f, rahmen!!.bottom - h * 0.05f, h * 0.3f, GELB)
			r -= seite + luft
		}
		if (rahmen != lichtRahmen) {
			lichtRahmen = rahmen
			beiLicht(rahmen)
		}

		// Mitte: Radar, Varia-Akku, Regen; was nicht passt, fällt weg
		val teile = mutableListOf<Pair<Float, (Float) -> Unit>>()
		stand.radar?.let { frisch ->
			teile += h * 0.6f to { mx -> radar(canvas, mx, h, frisch) }
			stand.variaAkku?.takeIf { frisch }?.let { stufe -> teile += h * 0.6f to { mx -> symbol(canvas, stufe.symbol, mx + h * 0.3f, h * 0.5f, SeitenFarben.akkuSymbol(stufe, true)) } }
		}
		stand.regenIn?.let { minuten ->
			val wort = if (minuten <= 0) "jetzt" else "$minuten′"
			schrift.textSize = h * 0.45f
			val breite = h * 0.55f + schrift.measureText(wort)
			teile += breite to { mx ->
				symbol(canvas, R.drawable.ic_cloud_rain, mx + h * 0.25f, h * 0.5f, BLAU)
				text(canvas, wort, mx + h * 0.55f, grundlinie, h * 0.45f, BLAU)
			}
		}
		val platz = r - x - 2 * luft
		while (teile.isNotEmpty() && teile.sumOf { it.first.toDouble() } + luft * (teile.size - 1) > platz) teile.removeAt(teile.lastIndex)
		val gesamt = teile.sumOf { it.first.toDouble() }.toFloat() + luft * max(0, teile.size - 1)
		var mx = x + luft + (platz - gesamt) / 2
		for ((breite, zeichnen) in teile) {
			zeichnen(mx)
			mx += breite + luft
		}
	}

	private fun text(canvas: Canvas, wort: String, x: Float, y: Float, groesse: Float, farbe: Int): Float {
		schrift.textSize = groesse
		schrift.color = farbe
		schrift.textAlign = Paint.Align.LEFT
		canvas.drawText(wort, x, y, schrift)
		return x + schrift.measureText(wort)
	}

	private fun textRechts(canvas: Canvas, wort: String, rechts: Float, y: Float, groesse: Float, farbe: Int): Float {
		schrift.textSize = groesse
		schrift.color = farbe
		schrift.textAlign = Paint.Align.RIGHT
		canvas.drawText(wort, rechts, y, schrift)
		return rechts - schrift.measureText(wort)
	}

	private fun symbol(canvas: Canvas, id: Int, x: Float, y: Float, farbe: Int) = Windkopf.symbol(context, canvas, id, Farbe(0, farbe), x, y, height * 0.5f)

	// Ohne frische Daten rot und durchgestrichen
	private fun radar(canvas: Canvas, links: Float, h: Float, frisch: Boolean) {
		val mitte = links + h * 0.3f
		symbol(canvas, R.drawable.ic_radar_2, mitte, h * 0.5f, if (frisch) GRUEN else ROT)
		if (frisch) return
		val a = h * 0.24f
		stift.strokeCap = Paint.Cap.ROUND
		stift.strokeWidth = h * 0.13f
		stift.color = Color.BLACK
		canvas.drawLine(mitte - a, h / 2 - a, mitte + a, h / 2 + a, stift)
		stift.strokeWidth = h * 0.06f
		stift.color = ROT
		canvas.drawLine(mitte - a, h / 2 - a, mitte + a, h / 2 + a, stift)
	}

	private fun akkuSymbol(prozent: Int): Int = when {
		prozent > 80 -> R.drawable.ic_akku_4
		prozent > 55 -> R.drawable.ic_akku_3
		prozent > 30 -> R.drawable.ic_akku_2
		prozent > 15 -> R.drawable.ic_akku_1
		else -> R.drawable.ic_akku_0
	}

	companion object {
		private val ROT = Color.rgb(0xEF, 0x44, 0x44)
		private val ORANGE = Color.rgb(0xF5, 0xA3, 0x07)
		private val GRUEN = Color.rgb(0x4A, 0xDE, 0x80)
		private val BLAU = Color.rgb(0x60, 0xA5, 0xFA)
		private val GRAU = Color.rgb(0x77, 0x77, 0x77)
		private val GELB = Color.rgb(0xFF, 0xD2, 0x1F)

		fun dauer(millis: Double?): String {
			val sekunden = ((millis ?: 0.0) / 1000).toLong().coerceAtLeast(0)
			return "%d:%02d:%02d".format(sekunden / 3600, sekunden / 60 % 60, sekunden % 60)
		}
	}
}
