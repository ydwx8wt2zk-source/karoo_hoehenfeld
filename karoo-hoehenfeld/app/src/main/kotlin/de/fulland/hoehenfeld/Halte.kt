/*
 * Datei: Halte.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 19:42
 */
package de.fulland.hoehenfeld

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.LaunchPinDrop
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.Symbol
import timber.log.Timber
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt

enum class Haltesorte(val titel: String, val symbol: Int) {
	CAFE("Café", R.drawable.ic_coffee),
	BAECKER("Bäcker", R.drawable.ic_bread),
	WASSER("Trinkwasser", R.drawable.ic_droplet),
	WC("WC", R.drawable.ic_toilet_paper),
	MARKT("Supermarkt", R.drawable.ic_shopping_cart),
}

data class Haltort(val id: String, val sorte: Haltesorte, val name: String, val lat: Double, val lng: Double, val zeiten: String, val friedhof: Boolean = false) {
	val stelle: Pair<Double, Double>
		get() = lat to lng
}

// meter zählt entlang der Route, ohne Route ist es die Luftlinie und richtung der Pfeil dazu
data class Halt(val ort: Haltort, val meter: Double, val lage: String, val richtung: Int?, val zeit: Zeitangabe)

enum class Haltelage(val text: String) {
	ORTUNG("Warte auf GPS"),
	SUCHE("Suche Halte …"),
	EMPFANG("Gerade keine Daten,\nneuer Versuch läuft"),
	LEER("Nichts gefunden"),
	KEINE_SORTE("Oben eine Sorte\nantippen"),
}

data class Haltestand(val halte: List<Halt>, val lage: Haltelage?)

// Abfrage der OpenStreetMap-Daten und Auswahl der nächsten Halte
object Haltesuche {
	const val GRENZE = 400
	private const val SORTEN = "[amenity~\"^(cafe|ice_cream|drinking_water|toilets|grave_yard)$\"]"
	private const val LAEDEN = "[shop~\"^(bakery|pastry|supermarket|convenience)$\"]"

	// Große Flächen wie Friedhöfe und Märkte zählen ab ihrer Mitte
	private const val ZUSCHLAG = 150.0

	// Für die Frage, ob bei der Ankunft noch offen ist, 20 km/h
	private const val METER_PRO_MINUTE = 333.0

	fun abfrage(punkte: List<Pair<Double, Double>>, radius: Int): String {
		val umkreis = "(around:$radius," + punkte.joinToString(",") { String.format(Locale.ROOT, "%.4f,%.4f", it.first, it.second) } + ")"
		return "[out:csv(::type,::id,::lat,::lon,amenity,shop,landuse,access,name,opening_hours;false;\"|\")][timeout:20];" +
			"(nwr$SORTEN$umkreis;nwr$LAEDEN$umkreis;nwr[landuse=cemetery]$umkreis;);out center $GRENZE;"
	}

	// null bei einer Fehlermeldung statt Daten
	fun lesen(text: String): List<Haltort>? {
		if (text.trimStart().startsWith("<")) return null
		return text.lineSequence().mapNotNull { zeile ->
			val feld = zeile.trim('\r').split("|", limit = 10)
			if (feld.size < 10) return@mapNotNull null
			val lat = feld[2].toDoubleOrNull() ?: return@mapNotNull null
			val lng = feld[3].toDoubleOrNull() ?: return@mapNotNull null
			val friedhof = feld[4] == "grave_yard" || feld[6] == "cemetery"
			val sorte = when {
				feld[4] == "cafe" || feld[4] == "ice_cream" -> Haltesorte.CAFE
				feld[5] == "bakery" || feld[5] == "pastry" -> Haltesorte.BAECKER
				feld[4] == "toilets" -> Haltesorte.WC
				feld[4] == "drinking_water" || friedhof -> Haltesorte.WASSER
				feld[5].isNotEmpty() -> Haltesorte.MARKT
				else -> return@mapNotNull null
			}
			val oeffentlich = sorte == Haltesorte.WC || sorte == Haltesorte.WASSER
			if (oeffentlich && feld[7] in setOf("private", "no", "customers")) return@mapNotNull null
			Haltort(feld[0].take(1) + feld[1], sorte, feld[8].trim().ifEmpty { if (friedhof) "Friedhof" else sorte.titel }, lat, lng, feld[9].trim(), friedhof)
		}.toList()
	}

	fun anRoute(orte: Collection<Haltort>, strecke: Strecke, abstand: Int): List<Pair<Haltort, List<Passage>>> {
		return orte.map { it to strecke.passagen(it.stelle, abstand + ZUSCHLAG) }.filter { it.second.isNotEmpty() }
	}

	fun voraus(orte: List<Pair<Haltort, List<Passage>>>, stelle: Double, jetzt: Calendar): List<Halt> = orte.mapNotNull { (ort, passagen) ->
		val passage = passagen.firstOrNull { it.stelle > stelle - 50 } ?: return@mapNotNull null
		val meter = (passage.stelle - stelle).coerceAtLeast(0.0)
		val abstand = (passage.abstand / 50).roundToInt() * 50
		Halt(ort, meter, if (abstand <= 50) "an der Route" else "$abstand m abseits", null, zeit(ort, jetzt, meter))
	}

	fun umkreis(orte: Collection<Haltort>, hier: Pair<Double, Double>, kurs: Double?, jetzt: Calendar): List<Halt> = orte.map { ort ->
		val meter = Strecke.abstand(hier, ort.stelle)
		val peilung = Math.toDegrees(atan2((ort.lng - hier.second) * cos(Math.toRadians(hier.first)), ort.lat - hier.first))
		// In Achtelschritten, damit der Pfeil nicht zittert
		val richtung = kurs?.let { (((peilung - it + 720) % 360 / 45).roundToInt() * 45) % 360 }
		Halt(ort, meter, "Luftlinie", richtung, zeit(ort, jetzt, meter))
	}

	private fun zeit(ort: Haltort, jetzt: Calendar, meter: Double): Zeitangabe {
		if (ort.sorte == Haltesorte.WASSER) {
			// Außenhähne sind bei Frostgefahr meist abgesperrt
			val winter = jetzt.get(Calendar.MONTH) in listOf(Calendar.NOVEMBER, Calendar.DECEMBER, Calendar.JANUARY, Calendar.FEBRUARY, Calendar.MARCH)
			return if (winter) Zeitangabe("im Winter oft abgestellt", Zeitton.GRAU, null) else Zeitangabe(if (ort.friedhof) "Wasserhahn möglich" else "Trinkwasser", Zeitton.GRAU, null)
		}
		return Oeffnungszeiten.angabe(ort.zeiten, jetzt, (meter / METER_PRO_MINUTE).roundToInt())
	}

	// Von jeder Sorte ist der nächste offene Halt dabei, der Rest wird nach Entfernung aufgefüllt
	fun auswahl(halte: List<Halt>, sorten: Set<Haltesorte>, anzahl: Int): List<Halt> {
		val passend = halte.filter { it.ort.sorte in sorten }.sortedBy { it.meter }
		val (moeglich, zu) = passend.partition { it.zeit.offen != false }
		val erste = moeglich.distinctBy { it.ort.sorte }.take(anzahl)
		return (erste + (moeglich - erste.toSet()) + zu).take(anzahl).sortedBy { it.meter }
	}
}

// Holt die Halte Stück für Stück und merkt sich, welche Gegenden schon geladen sind
class Halteladen(private val netz: Netz) {
	private class Gebiet(val mitte: Pair<Double, Double>, val radius: Double)

	private val orte = LinkedHashMap<String, Haltort>()
	private val gebiete = mutableListOf<Gebiet>()
	private var naechste = 0L
	private var stueck = STUECK
	private var abstand = 600
	private var umkreisZiel = 5_000.0
	private var umkreis = umkreisZiel
	private var server = 0
	private var anfragen = 0
	private var bekannt: Pair<Int, List<Pair<Haltort, List<Passage>>>>? = null

	@Volatile
	var gescheitert = false
		private set

	@Synchronized
	fun orte(): List<Haltort> = orte.values.toList()

	// Nach einer Änderung in den Einstellungen wird neu gesucht
	@Synchronized
	fun reichweite(abstandMeter: Int, umkreisMeter: Double) {
		if (abstandMeter == abstand && umkreisMeter == umkreisZiel) return
		abstand = abstandMeter
		umkreisZiel = umkreisMeter
		umkreis = umkreisMeter
		stueck = STUECK
		gebiete.clear()
		bekannt = null
	}

	// Die Rechnung lohnt sich nur bei neuer Route oder neuen Halten
	@Synchronized
	fun anRoute(strecke: Strecke): List<Pair<Haltort, List<Passage>>> {
		bekannt?.takeIf { it.first == strecke.kennung }?.let { return it.second }
		return Haltesuche.anRoute(orte.values, strecke, abstand).also { bekannt = strecke.kennung to it }
	}

	@Synchronized
	fun neueFahrt() {
		anfragen = 0
		naechste = 0
	}

	fun fertig(hier: Pair<Double, Double>?, strecke: Strecke?, stelle: Double): Boolean = offen(hier, strecke, stelle) == null

	// Höchstens eine Abfrage je Aufruf, blockiert bis zur Antwort
	fun laden(jetzt: Long, hier: Pair<Double, Double>?, strecke: Strecke?, stelle: Double) {
		if (jetzt < naechste || anfragen >= HOECHSTENS) return
		val punkte = offen(hier, strecke, stelle) ?: return
		val anfrage = Haltesuche.abfrage(punkte, if (strecke != null) abstand else umkreis.toInt())
		anfragen++
		val antwort = netz.senden("POST", SERVER[server], KOPF, "data=" + URLEncoder.encode(anfrage, "UTF-8"))
		val neue = antwort.takeIf { it.ok }?.let { Haltesuche.lesen(it.text) }
		if (neue == null) {
			gescheitert = true
			// Ohne Empfang liegt es nicht am Server
			if (!antwort.keinEmpfang) server = (server + 1) % SERVER.size
			naechste = jetzt + maxOf(FEHLER_MS, (antwort.warten ?: 0) * 1000)
			return
		}
		gescheitert = false
		naechste = jetzt + PAUSE_MS
		synchronized(this) {
			neue.forEach { orte[it.id] = it }
			bekannt = null
			val voll = neue.size >= Haltesuche.GRENZE
			// In großen Städten kommen nicht alle Treffer an, dann in kleineren Stücken weiter
			if (voll && strecke != null && stueck > STUECK_MIN) stueck /= 2
			else if (voll && strecke == null && umkreis > UMKREIS_MIN) umkreis /= 2
			else if (strecke != null) gebiete += punkte.map { Gebiet(it, ABSTAND) }
			else gebiete += Gebiet(punkte.first(), umkreis / 2)
		}
	}

	// Punkte des nächsten Stücks, das noch fehlt
	@Synchronized
	private fun offen(hier: Pair<Double, Double>?, strecke: Strecke?, stelle: Double): List<Pair<Double, Double>>? {
		if (strecke == null) return hier?.takeIf { !geladen(it) }?.let { listOf(it) }
		val punkte = strecke.stuetzen(stelle, strecke.laenge, ABSTAND)
		val erster = punkte.indexOfFirst { !geladen(it) }
		return if (erster < 0) null else punkte.subList(erster, minOf(erster + (stueck / ABSTAND).toInt() + 1, punkte.size))
	}

	private fun geladen(punkt: Pair<Double, Double>): Boolean = gebiete.any { Strecke.abstand(it.mitte, punkt) <= it.radius }

	companion object {
		private val SERVER = listOf("https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter")
		private val KOPF = mapOf(
			"Content-Type" to "application/x-www-form-urlencoded",
			"Accept-Encoding" to "gzip",
			// Die Betreiber möchten wissen, welche App fragt
			"User-Agent" to "KarooApp (github.com/ydwx8wt2zk-source/karoo_hoehenfeld)",
		)
		private const val ABSTAND = 400.0
		private const val STUECK = 30_000.0
		private const val STUECK_MIN = 4_000.0
		private const val UMKREIS_MIN = 1_300.0
		private const val PAUSE_MS = 20_000L
		private const val FEHLER_MS = 60_000L
		private const val HOECHSTENS = 40
	}
}

// Läuft bei offener Seite, und während der Fahrt auch dahinter, damit im Funkloch schon alles da ist
object Halte {
	private var karoo: KarooSystemService? = null
	private var context: Context? = null
	private var arbeiter: ScheduledExecutorService? = null
	private var ortung: String? = null
	private var seiten = 0
	private var faehrt = false

	@Volatile
	private var laden: Halteladen? = null

	@Volatile
	private var ort: OnLocationChanged? = null

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		laden = Halteladen(KarooNetz(karooSystem))
	}

	@Synchronized
	fun beenden() {
		seiten = 0
		faehrt = false
		anpassen()
		karoo = null
		laden = null
	}

	@Synchronized
	fun fahrt(zustand: RideState) {
		val neu = zustand !is RideState.Idle
		if (neu && !faehrt) laden?.neueFahrt()
		faehrt = neu
		anpassen()
	}

	@Synchronized
	fun seiteAuf() {
		context?.let(Einstellungen::halteBenutztSetzen)
		seiten++
		anpassen()
	}

	@Synchronized
	fun seiteZu() {
		seiten = (seiten - 1).coerceAtLeast(0)
		anpassen()
	}

	private fun anpassen() {
		val karoo = karoo ?: return
		val aktiv = seiten > 0 || (faehrt && context?.let(Einstellungen::halteBenutzt) == true)
		if (aktiv && arbeiter == null) {
			ortung = karoo.addConsumer { stelle: OnLocationChanged -> ort = stelle }
			arbeiter = Executors.newSingleThreadScheduledExecutor().also { it.scheduleWithFixedDelay({ takt() }, 3, 5, TimeUnit.SECONDS) }
		} else if (!aktiv && arbeiter != null) {
			arbeiter?.shutdownNow()
			arbeiter = null
			ortung?.let { karoo.removeConsumer(it) }
			ortung = null
			ort = null
		}
	}

	private fun takt() {
		try {
			val (strecke, stelle) = route()
			context?.let { laden?.reichweite(Einstellungen.halteAbstand(it), Einstellungen.halteUmkreis(it) * 1_000.0) }
			laden?.laden(System.currentTimeMillis(), hier(), strecke, stelle)
		} catch (e: Exception) {
			Timber.w("Halte: ${e.message}")
		}
	}

	private fun hier(): Pair<Double, Double>? = ort?.let { it.lat to it.lng }

	// Solange der Karoo keine Reststrecke meldet, zählt die nächste Stelle der Route
	private fun route(): Pair<Strecke?, Double> {
		val (strecke, stelle) = Abbiegen.strecke() ?: return null to 0.0
		return strecke to (stelle ?: hier()?.let { strecke.passagen(it, 2_000.0).minByOrNull { passage -> passage.abstand }?.stelle } ?: 0.0)
	}

	fun stand(context: Context, anzahl: Int): Haltestand {
		val laden = laden ?: return Haltestand(emptyList(), Haltelage.SUCHE)
		val sorten = Einstellungen.haltesorten(context)
		if (sorten.isEmpty()) return Haltestand(emptyList(), Haltelage.KEINE_SORTE)
		val (strecke, stelle) = route()
		val hier = hier()
		if (strecke == null && hier == null) return Haltestand(emptyList(), Haltelage.ORTUNG)
		val jetzt = Calendar.getInstance()
		val alle = if (strecke != null) Haltesuche.voraus(laden.anRoute(strecke), stelle, jetzt) else Haltesuche.umkreis(laden.orte(), hier!!, ort?.orientation, jetzt).filter { it.meter <= Einstellungen.halteUmkreis(context) * 1_000 }
		val halte = Haltesuche.auswahl(alle, sorten, anzahl)
		val lage = when {
			halte.isNotEmpty() -> null
			laden.gescheitert -> Haltelage.EMPFANG
			!laden.fertig(hier, strecke, stelle) -> Haltelage.SUCHE
			else -> Haltelage.LEER
		}
		return Haltestand(halte, lage)
	}

	// Der Karoo zeigt den Ort auf der Karte und fragt, ob er dorthin führen soll
	fun oeffnen(lat: Double, lng: Double, name: String) {
		karoo?.dispatch(LaunchPinDrop(Symbol.POI("halt", lat, lng, name = name)))
	}
}
