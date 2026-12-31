/*
 * Datei: Geist.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.RideState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class Geistart(val titel: String, val kurz: String) {
	BESTZEIT("Bestzeit", "Bestzeit"),
	LETZTE("Letzte Fahrt", "Letzte"),
	TEMPO("Tempo", "Tempo"),
	;

	fun naechste(): Geistart = entries[(ordinal + 1) % entries.size]
}

// Fahrzeit in Sekunden an jeder Stelle der Route im Abstand von 100 Metern, -1 für unbekannt
class Geistfahrt(val datum: Long, val zeiten: IntArray) {
	val bekannt: Int
		get() = zeiten.count { it >= 0 }

	// Von der ersten bis zur letzten erfassten Stelle
	val dauer: Int
		get() = (zeiten.lastOrNull { it >= 0 } ?: 0) - (zeiten.firstOrNull { it >= 0 } ?: 0)

	val vollstaendig: Boolean
		get() = bekannt >= zeiten.size * 0.9

	fun zeit(meter: Double): Double? {
		val stelle = meter / SCHRITT
		val i = floor(stelle).toInt().coerceIn(0, zeiten.lastIndex)
		val j = ceil(stelle).toInt().coerceIn(0, zeiten.lastIndex)
		val a = zeiten[i].takeIf { it >= 0 } ?: return null
		val b = zeiten[j].takeIf { it >= 0 } ?: return null
		return a + (b - a) * (stelle - i).coerceIn(0.0, 1.0)
	}

	// Wo der Geist nach dieser Fahrzeit war. Danach bleibt er an seiner letzten Stelle stehen.
	fun stelle(sekunden: Double): Double? {
		var vorher: Int? = null
		for (i in zeiten.indices) {
			val zeit = zeiten[i].takeIf { it >= 0 } ?: continue
			if (zeit >= sekunden) {
				val v = vorher ?: return i * SCHRITT
				val dauer = (zeit - zeiten[v]).toDouble()
				return v * SCHRITT + if (dauer <= 0) 0.0 else (i - v) * SCHRITT * (sekunden - zeiten[v]) / dauer
			}
			vorher = i
		}
		return vorher?.let { it * SCHRITT }
	}

	fun text(): String = "$datum:" + zeiten.joinToString(",") { if (it < 0) "" else it.toString() }

	companion object {
		const val SCHRITT = 100.0

		fun lesen(text: String): Geistfahrt? {
			val datum = text.substringBefore(':').toLongOrNull() ?: return null
			val zeiten = text.substringAfter(':').split(',').map { it.toIntOrNull() ?: -1 }.toIntArray()
			return Geistfahrt(datum, zeiten).takeIf { zeiten.isNotEmpty() }
		}
	}
}

data class Geiststrecke(val kennung: Int, val laenge: Double, val fahrten: List<Geistfahrt>) {
	fun beste(): Geistfahrt? = fahrten.filter { it.vollstaendig }.minByOrNull { it.dauer }

	fun letzte(): Geistfahrt? = fahrten.maxByOrNull { it.datum }
}

// sekunden und meter sind positiv, wenn du vor dem Geist liegst. Ohne Vergleich bleiben sie leer.
data class Geiststand(
	val art: Geistart,
	val sekunden: Int?,
	val meter: Int?,
	val datum: Long? = null,
	val tempo: Int = 0,
	val eigene: Double? = null,
	val gegner: Double? = null,
	val laenge: Double? = null,
) {
	val titel: String
		get() = if (art == Geistart.TEMPO) "Tempo $tempo km/h" else art.titel

	val kurz: String
		get() = if (art == Geistart.TEMPO) "$tempo km/h" else art.kurz

	val untertitel: String
		get() = when {
			datum != null -> "Fahrt vom " + SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(datum))
			art != Geistart.TEMPO -> "Noch keine Fahrt auf dieser Route"
			laenge != null -> "auf der Route"
			else -> "ohne Route"
		}

	// Unter zehn Sekunden gilt es als gleichauf
	val lage: Int
		get() = when {
			sekunden == null || abs(sekunden) < 10 -> 0
			sekunden > 0 -> 1
			else -> -1
		}

	val zeit: String
		get() = sekunden?.let { zeitText(it) } ?: "–"

	val abstand: String
		get() = meter?.let { (if (it > 0) "+" else if (it < 0) "−" else "±") + "${abs(it)} m" } ?: ""

	companion object {
		fun zeitText(sekunden: Int): String {
			val wert = abs(sekunden)
			val zeichen = if (sekunden > 0) "+" else if (sekunden < 0) "−" else "±"
			return zeichen + if (wert >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", wert / 3600, wert / 60 % 60, wert % 60) else String.format(Locale.ROOT, "%d:%02d", wert / 60, wert % 60)
		}
	}
}

// Merkt sich eine laufende Fahrt und vergleicht sie mit einem Geist
class Geistrechner {
	var kennung: Int? = null
		private set
	var laenge: Double? = null
		private set
	private var zeiten = IntArray(0)
	private var letzter: Int? = null
	private var startStelle: Double? = null
	private var startZeit: Double? = null
	private var startStrecke: Double? = null
	private var stelle: Double? = null
	private var zeit = 0.0
	private var strecke: Double? = null

	@Synchronized
	fun melden(kennung: Int?, laenge: Double?, position: Double?, sekunden: Double, distanz: Double?) {
		if (kennung != this.kennung && kennung != null && laenge != null) {
			this.kennung = kennung
			this.laenge = laenge
			zeiten = IntArray(ceil(laenge / Geistfahrt.SCHRITT).toInt() + 1) { -1 }
			letzter = null
			startStelle = null
		}
		if (startZeit == null) {
			startZeit = sekunden
			startStrecke = distanz
		}
		if (startStrecke == null) startStrecke = distanz
		zeit = sekunden
		strecke = distanz
		if (kennung == null || position == null || kennung != this.kennung) {
			stelle = null
			return
		}
		if (startStelle == null) startStelle = position
		stelle = position
		val index = floor(position / Geistfahrt.SCHRITT).toInt().coerceIn(0, zeiten.lastIndex)
		val vorher = letzter
		// Rückwärts zählt nicht, ein großer Sprung heißt, die Route hat woanders angesetzt
		if (vorher != null && (index <= vorher || index - vorher > SPRUNG)) return
		for (i in (vorher?.plus(1) ?: index)..index) zeiten[i] = sekunden.roundToInt()
		letzter = index
	}

	@Synchronized
	fun fahrt(datum: Long): Geistfahrt? = Geistfahrt(datum, zeiten.copyOf()).takeIf { kennung != null && it.bekannt >= MINDESTENS }

	@Synchronized
	fun stand(art: Geistart, tempoKmh: Int, gegner: Geistfahrt?, datum: Long?): Geiststand {
		val gefahren = zeit - (startZeit ?: zeit)
		val eigene = stelle
		if (art == Geistart.TEMPO) {
			val tempo = tempoKmh / 3.6
			val meine = eigene?.let { it - (startStelle ?: it) } ?: strecke?.let { it - (startStrecke ?: it) }
			val ziel = tempo * gefahren
			return Geiststand(art, meine?.let { (it / tempo - gefahren).roundToInt() }, meine?.let { (it - ziel).roundToInt() }, null, tempoKmh, eigene, eigene?.let { it - (meine ?: 0.0) + ziel }, laenge)
		}
		val start = startStelle
		val vergleich = if (gegner == null || eigene == null || start == null) null else gegner.zeit(start)?.let { null0 -> gegner.zeit(eigene)?.let { jetzt -> null0 to jetzt } }
		if (vergleich == null) return Geiststand(art, null, null, datum, tempoKmh, eigene, null, laenge)
		val (anfang, hier) = vergleich
		val geist = gegner!!.stelle(anfang + gefahren) ?: eigene!!
		return Geiststand(art, (hier - anfang - gefahren).roundToInt(), (eigene!! - geist).roundToInt(), datum, tempoKmh, eigene, geist, laenge)
	}

	@Synchronized
	fun text(): String = listOf(kennung ?: "", laenge ?: "", letzter ?: "", startStelle ?: "", startZeit ?: "", startStrecke ?: "", zeiten.joinToString(",") { if (it < 0) "" else it.toString() }).joinToString(";")

	@Synchronized
	fun lesen(text: String?) {
		loeschen()
		val teile = text?.split(';')?.takeIf { it.size == 7 } ?: return
		kennung = teile[0].toIntOrNull()
		laenge = teile[1].toDoubleOrNull()
		letzter = teile[2].toIntOrNull()
		startStelle = teile[3].toDoubleOrNull()
		startZeit = teile[4].toDoubleOrNull()
		startStrecke = teile[5].toDoubleOrNull()
		zeiten = if (teile[6].isEmpty()) IntArray(0) else teile[6].split(',').map { it.toIntOrNull() ?: -1 }.toIntArray()
	}

	@Synchronized
	fun loeschen() {
		kennung = null
		laenge = null
		zeiten = IntArray(0)
		letzter = null
		startStelle = null
		startZeit = null
		startStrecke = null
		stelle = null
		strecke = null
		zeit = 0.0
	}

	private companion object {
		const val SPRUNG = 10
		const val MINDESTENS = 20
	}
}

// Hebt je Route die letzten fünf Fahrten und die Bestzeit auf
object Geistspeicher {
	private const val STRECKE = "s"
	private const val LAUFEND = "laufend"
	private const val FAHRTEN = 5
	private const val STRECKEN = 20

	fun strecke(context: Context, kennung: Int): Geiststrecke? = lesen(kennung, speicher(context).getString("$STRECKE$kennung", null))

	fun alle(context: Context): List<Geiststrecke> = speicher(context).all.mapNotNull { (name, wert) ->
		if (!name.startsWith(STRECKE)) null else name.removePrefix(STRECKE).toIntOrNull()?.let { lesen(it, wert as? String) }
	}.sortedByDescending { it.letzte()?.datum ?: 0 }

	fun merken(context: Context, kennung: Int, laenge: Double, fahrt: Geistfahrt) {
		val alt = strecke(context, kennung)?.fahrten.orEmpty()
		val neu = Geiststrecke(kennung, laenge, alt + fahrt)
		val behalten = (neu.fahrten.sortedByDescending { it.datum }.take(FAHRTEN) + listOfNotNull(neu.beste())).distinct()
		val editor = speicher(context).edit().putString("$STRECKE$kennung", text(neu.copy(fahrten = behalten.sortedBy { it.datum })))
		// Sehr alte Strecken machen Platz
		alle(context).filter { it.kennung != kennung }.drop(STRECKEN - 1).forEach { editor.remove("$STRECKE${it.kennung}") }
		editor.apply()
	}

	fun loeschen(context: Context, kennung: Int) {
		speicher(context).edit().remove("$STRECKE$kennung").apply()
	}

	fun laufend(context: Context): String? = speicher(context).getString(LAUFEND, null)

	fun laufendSetzen(context: Context, text: String?) {
		speicher(context).edit().putString(LAUFEND, text).apply()
	}

	private fun text(strecke: Geiststrecke): String = (listOf(strecke.laenge.toString()) + strecke.fahrten.map { it.text() }).joinToString("|")

	private fun lesen(kennung: Int, text: String?): Geiststrecke? {
		val teile = text?.split('|') ?: return null
		val laenge = teile.firstOrNull()?.toDoubleOrNull() ?: return null
		return Geiststrecke(kennung, laenge, teile.drop(1).mapNotNull { Geistfahrt.lesen(it) })
	}

	private fun speicher(context: Context) = context.getSharedPreferences("geist", Context.MODE_PRIVATE)
}

// Läuft im Hintergrund mit und liefert allen Feldern denselben Stand
object Geist {
	private val rechner = Geistrechner()
	private var context: Context? = null
	private var karoo: KarooSystemService? = null
	private var abos: List<String> = emptyList()
	private var gesichert = 0.0

	@Volatile
	private var faehrt = false

	@Volatile
	private var distanz: Double? = null

	@Volatile
	private var zuletzt: Geiststand? = null

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		rechner.lesen(Geistspeicher.laufend(context))
		abos = listOf(
			karooSystem.wert(DataType.Type.DISTANCE, DataType.Field.DISTANCE) { distanz = it },
			karooSystem.wert(DataType.Type.ELAPSED_TIME, DataType.Field.ELAPSED_TIME) { takt(it) },
		)
	}

	@Synchronized
	fun beenden() {
		abos.forEach { karoo?.removeConsumer(it) }
		abos = emptyList()
		karoo = null
	}

	@Synchronized
	fun fahrt(zustand: RideState) {
		val neu = zustand !is RideState.Idle
		if (!neu && faehrt) abschliessen()
		faehrt = neu
		if (!neu) zuletzt = null
	}

	// Leer ohne laufende Fahrt
	fun stand(): Geiststand? = zuletzt

	// Die Hauptseite zeigt den Geist nur, wenn es einen Vergleich gibt
	fun hauptseite(context: Context): Geiststand? = zuletzt?.takeIf { it.sekunden != null && Einstellungen.geistHaupt(context) }

	fun weiter(context: Context) {
		Einstellungen.geistArtSetzen(context, Einstellungen.geistArt(context).naechste())
		zuletzt = berechnen(context)
	}

	private fun takt(millisekunden: Double?) {
		val app = context ?: return
		if (!faehrt || millisekunden == null) return
		val (strecke, stelle) = Abbiegen.strecke() ?: (null to null)
		rechner.melden(strecke?.kennung, strecke?.laenge, stelle, millisekunden / 1000, distanz)
		zuletzt = berechnen(app)
		// Falls die App mitten in der Fahrt neu startet
		if (millisekunden / 1000 - gesichert >= SICHERN_S || millisekunden / 1000 < gesichert) {
			gesichert = millisekunden / 1000
			Geistspeicher.laufendSetzen(app, rechner.text())
		}
	}

	fun berechnen(context: Context): Geiststand {
		val art = Einstellungen.geistArt(context)
		val strecke = rechner.kennung?.let { Geistspeicher.strecke(context, it) }
		// Gibt es noch keine vollständige Fahrt, ist die letzte die Bestzeit
		val (wahl, gegner) = when (art) {
			Geistart.BESTZEIT -> strecke?.beste()?.let { art to it } ?: (Geistart.LETZTE to strecke?.letzte())
			Geistart.LETZTE -> art to strecke?.letzte()
			Geistart.TEMPO -> art to null
		}
		return rechner.stand(if (gegner == null && art != Geistart.TEMPO) art else wahl, Einstellungen.geistTempo(context), gegner, gegner?.datum)
	}

	@Synchronized
	private fun abschliessen() {
		val app = context ?: return
		val kennung = rechner.kennung
		val laenge = rechner.laenge
		val fahrt = rechner.fahrt(System.currentTimeMillis())
		if (kennung != null && laenge != null && fahrt != null) Geistspeicher.merken(app, kennung, laenge, fahrt)
		rechner.loeschen()
		gesichert = 0.0
		Geistspeicher.laufendSetzen(app, null)
	}

	private const val SICHERN_S = 60.0
}

class GeistReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) = Geist.weiter(context)

	companion object {
		fun klick(context: Context): PendingIntent = PendingIntent.getBroadcast(
			context,
			350,
			Intent(context, GeistReceiver::class.java),
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
		)
	}
}
