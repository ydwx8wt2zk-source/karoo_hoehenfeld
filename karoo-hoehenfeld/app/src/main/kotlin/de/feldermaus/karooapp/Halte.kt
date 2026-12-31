/*
 * Datei: Halte.kt
 * Version: 1.4.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.LaunchPinDrop
import io.hammerhead.karooext.models.OnLocationChanged
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.Symbol
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.Calendar
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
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
	EMPFANG("Keine Verbindung,\nneuer Versuch läuft"),
	SERVER("Kartendaten gerade\nnicht erreichbar"),
	LEER("Nichts gefunden"),
	KEINE_SORTE("Oben eine Sorte\nantippen"),
}

// fehler ist die Antwort des Servers, damit sich die Ursache auf einem Foto erkennen lässt
data class Haltestand(val halte: List<Halt>, val lage: Haltelage?, val fehler: Int? = null, val anstieg: MoeglicherAnstieg? = null)

// Liest die OpenStreetMap-Daten und wählt die nächsten Halte aus
object Haltesuche {
	// Große Flächen wie Friedhöfe und Märkte zählen ab ihrer Mitte
	private const val ZUSCHLAG = 150.0

	// Für die Frage, ob bei der Ankunft noch offen ist, 20 km/h
	private const val METER_PRO_MINUTE = 333.0

	// Eine Zeile je Ort: Art, Breite, Länge, Name und Öffnungszeiten. Aufbereitet von .github/halte/kacheln.py
	fun lesen(text: String): List<Haltort> = text.lineSequence().mapNotNull { zeile ->
		val feld = zeile.trim('\r').split("|", limit = 5)
		if (feld.size < 5) return@mapNotNull null
		val lat = feld[1].toDoubleOrNull() ?: return@mapNotNull null
		val lng = feld[2].toDoubleOrNull() ?: return@mapNotNull null
		val friedhof = feld[0] == "F"
		val sorte = when (feld[0]) {
			"C" -> Haltesorte.CAFE
			"B" -> Haltesorte.BAECKER
			"W", "F" -> Haltesorte.WASSER
			"T" -> Haltesorte.WC
			"M" -> Haltesorte.MARKT
			else -> return@mapNotNull null
		}
		Haltort(zeile.substringBefore("|" + feld[3] + "|"), sorte, feld[3].ifEmpty { if (friedhof) "Friedhof" else sorte.titel }, lat, lng, feld[4], friedhof)
	}.toList()

	fun anRoute(orte: Collection<Haltort>, strecke: Strecke, abstand: Int): List<Pair<Haltort, List<Passage>>> {
		return orte.map { it to strecke.passagen(it.stelle, abstand + ZUSCHLAG) }.filter { it.second.isNotEmpty() }
	}

	fun voraus(orte: List<Pair<Haltort, List<Passage>>>, stelle: Double, jetzt: Calendar): List<Halt> = orte.mapNotNull { (ort, passagen) ->
		val passage = passagen.firstOrNull { it.stelle > stelle - 50 } ?: return@mapNotNull null
		val meter = (passage.stelle - stelle).coerceAtLeast(0.0)
		val abstand = (passage.abstand / 50).roundToInt() * 50
		Halt(ort, meter, if (abstand <= 50) "am Weg" else "+$abstand m", null, zeit(ort, jetzt, meter))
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
			return if (winter) Zeitangabe("im Winter oft aus", Zeitton.GRAU, null) else Zeitangabe(if (ort.friedhof) "Wasser möglich" else "Trinkwasser", Zeitton.GRAU, null)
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

// Ein Stück Karte, 0,1 Grad hoch und 0,2 Grad breit
data class Kachel(val breite: Int, val laenge: Int) {
	val name: String
		get() = "$breite/$laenge.txt"

	companion object {
		fun von(lat: Double, lng: Double) = Kachel(floor(lat * 10).toInt(), floor(lng * 5).toInt())

		// Alle Stücke, die ein Quadrat um den Ort berührt, das eigene zuerst
		fun rund(ort: Pair<Double, Double>, meter: Double): List<Kachel> {
			val hoch = meter / GRAD_METER
			val quer = hoch / cos(Math.toRadians(ort.first))
			val unten = von(ort.first - hoch, ort.second - quer)
			val oben = von(ort.first + hoch, ort.second + quer)
			val mitte = von(ort.first, ort.second)
			return (unten.breite..oben.breite).flatMap { breite -> (unten.laenge..oben.laenge).map { Kachel(breite, it) } }
				.sortedBy { abs(it.breite - mitte.breite) + abs(it.laenge - mitte.laenge) }
		}

		private const val GRAD_METER = 111_195.0
	}
}

// Holt fehlende Kartenstücke und bewahrt sie auf dem Gerät auf
class Halteladen(private val netz: Netz, private val ablage: File?) {
	private val kacheln = HashMap<Kachel, List<Haltort>>()
	private var naechste = 0L
	private var bekannt: Triple<Int, Int, List<Pair<Haltort, List<Passage>>>>? = null

	// Antwort des letzten gescheiterten Versuchs, 0 ohne Verbindung
	@Volatile
	var fehler: Int? = null
		private set

	@Synchronized
	fun orte(): List<Haltort> = kacheln.values.flatten()

	// Die Rechnung lohnt sich nur bei neuer Route, neuen Halten oder anderem Abstand
	@Synchronized
	fun anRoute(strecke: Strecke, abstand: Int): List<Pair<Haltort, List<Passage>>> {
		bekannt?.takeIf { it.first == strecke.kennung && it.second == abstand }?.let { return it.third }
		return Haltesuche.anRoute(kacheln.values.flatten(), strecke, abstand).also { bekannt = Triple(strecke.kennung, abstand, it) }
	}

	@Synchronized
	fun fehlend(gebraucht: List<Kachel>): List<Kachel> = gebraucht.filter { it !in kacheln }

	// Lädt einige Stücke nacheinander und blockiert bis zur Antwort
	fun laden(jetzt: Long, gebraucht: List<Kachel>) {
		if (jetzt < naechste) return
		for (kachel in fehlend(gebraucht).take(JE_RUNDE)) {
			val datei = ablage?.let { File(it, "${kachel.breite}_${kachel.laenge}.txt") }
			val alt = datei?.takeIf { it.exists() }
			var text = alt?.takeIf { jetzt - it.lastModified() < HALTBAR_MS }?.readText()
			if (text == null) {
				val antwort = netz.senden("GET", ADRESSE + kachel.name, KOPF, null)
				text = when {
					antwort.ok -> antwort.text
					// Für dieses Stück gibt es keine Orte
					antwort.status == 404 -> ""
					else -> null
				}
				if (text != null) speichern(datei, text) else {
					fehler = antwort.status.coerceAtLeast(0)
					naechste = jetzt + FEHLER_MS
					// Ältere Daten sind besser als keine
					text = alt?.readText() ?: return
				}
			}
			if (naechste <= jetzt) fehler = null
			synchronized(this) {
				kacheln[kachel] = Haltesuche.lesen(text)
				bekannt = null
			}
		}
	}

	private fun speichern(datei: File?, text: String) {
		try {
			datei?.parentFile?.mkdirs()
			datei?.writeText(text)
		} catch (e: IOException) {
			Timber.w("Halte: ${e.message}")
		}
	}

	companion object {
		const val ADRESSE = "https://raw.githubusercontent.com/ydwx8wt2zk-source/karoo_hoehenfeld/halte/"
		private val KOPF = mapOf("Accept-Encoding" to "gzip")
		private const val JE_RUNDE = 6
		private const val FEHLER_MS = 30_000L
		private const val HALTBAR_MS = 14 * 24 * 3_600_000L
		private const val SCHRITT = 1_000.0

		// In der Reihenfolge, in der die Route sie erreicht
		fun anRoute(strecke: Strecke, stelle: Double, abstand: Int): List<Kachel> = strecke.stuetzen(stelle, strecke.laenge, SCHRITT).flatMap { Kachel.rund(it, abstand + SCHRITT / 2) }.distinct()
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
	private var netz: Netz? = null

	@Volatile
	private var ort: OnLocationChanged? = null

	@Synchronized
	fun starten(context: Context, karooSystem: KarooSystemService) {
		beenden()
		this.context = context.applicationContext
		karoo = karooSystem
		netz = KarooNetz(karooSystem).also { laden = Halteladen(it, File(context.filesDir, "halte")) }
	}

	@Synchronized
	fun beenden() {
		seiten = 0
		faehrt = false
		anpassen()
		karoo = null
		laden = null
		netz = null
		Anstiegsschaetzung.vergessen()
	}

	@Synchronized
	fun fahrt(zustand: RideState) {
		faehrt = zustand !is RideState.Idle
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
			val laden = laden ?: return
			laden.laden(System.currentTimeMillis(), gebraucht(context ?: return, hier()))
			// Ohne Route wird der nächste Anstieg auf der Straße voraus geschätzt
			val hier = hier()
			val netz = netz
			if (route().first == null && hier != null && netz != null) Anstiegsschaetzung.takt(netz, hier, ort?.orientation, System.currentTimeMillis())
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

	private fun gebraucht(context: Context, hier: Pair<Double, Double>?): List<Kachel> {
		val (strecke, stelle) = route()
		if (strecke != null) return Halteladen.anRoute(strecke, stelle, Einstellungen.halteAbstand(context))
		return if (hier == null) emptyList() else Kachel.rund(hier, Einstellungen.halteUmkreis(context) * 1_000.0)
	}

	fun stand(context: Context, anzahl: Int): Haltestand {
		val laden = laden ?: return Haltestand(emptyList(), Haltelage.SUCHE)
		val sorten = Einstellungen.haltesorten(context)
		if (sorten.isEmpty()) return Haltestand(emptyList(), Haltelage.KEINE_SORTE)
		val (strecke, stelle) = route()
		val hier = hier()
		if (strecke == null && hier == null) return Haltestand(emptyList(), Haltelage.ORTUNG)
		val jetzt = Calendar.getInstance()
		val alle = if (strecke != null) Haltesuche.voraus(laden.anRoute(strecke, Einstellungen.halteAbstand(context)), stelle, jetzt) else Haltesuche.umkreis(laden.orte(), hier!!, ort?.orientation, jetzt).filter { it.meter <= Einstellungen.halteUmkreis(context) * 1_000 }
		val halte = Haltesuche.auswahl(alle, sorten, anzahl)
		val lage = when {
			halte.isNotEmpty() -> null
			laden.fehlend(gebraucht(context, hier)).isEmpty() -> Haltelage.LEER
			laden.fehler == null -> Haltelage.SUCHE
			laden.fehler == 0 -> Haltelage.EMPFANG
			else -> Haltelage.SERVER
		}
		return Haltestand(halte, lage, laden.fehler.takeIf { lage == Haltelage.SERVER }, if (strecke == null) Anstiegsschaetzung.aktuell(hier) else null)
	}

	// Mit Route: Halte nahe der Route, Anstiege und Ziel neben dem Höhenprofil
	fun routenbild(context: Context, anzahl: Int): Routenbild? {
		val (strecke, stelle) = route()
		strecke ?: return null
		val hoehen = Abbiegen.hoehen()
		if (hoehen.size < 2) return null
		val sorten = Einstellungen.haltesorten(context)
		val halte = laden?.let { laden -> Haltesuche.voraus(laden.anRoute(strecke, Einstellungen.halteAbstand(context)), stelle, Calendar.getInstance()).filter { it.ort.sorte in sorten } }.orEmpty()
		return HalteRoute.bauen(halte, Abbiegen.anstiege(), stelle, strecke.laenge, anzahl) { Profil.hoehe(hoehen, it) }
	}

	// Der Karoo zeigt den Ort auf der Karte und fragt, ob er dorthin führen soll
	fun oeffnen(lat: Double, lng: Double, name: String) {
		karoo?.dispatch(LaunchPinDrop(Symbol.POI("halt", lat, lng, name = name)))
	}
}
