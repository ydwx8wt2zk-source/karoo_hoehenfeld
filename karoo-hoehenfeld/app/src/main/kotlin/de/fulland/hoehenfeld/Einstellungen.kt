/*
 * Datei: Einstellungen.kt
 * Version: 1.23.0
 * Geändert: 27.12.2026 09:19
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.content.SharedPreferences

// Aussehen der Hauptseite
enum class Darstellung(val text: String) {
	FARBIG("Farbig"),
	RUND("Rund"),
	KLASSISCH("Klassisch"),
}

object Einstellungen {
	const val SCHRITT = 1
	const val SCHRITT_LANG = 5
	const val MAXIMUM = 120
	private const val TRINKEN = "trink_minuten"
	private const val ESSEN = "ess_minuten"
	private const val TRINK_START = "trink_start"
	private const val ESS_START = "ess_start"
	private const val ESS_ENERGIE = "ess_energie"
	private const val ESS_ZIEL = "ess_ziel"
	private const val ESS_KALORIEN = "ess_kalorien"
	private const val ABBIEGETON = "abbiegeton"
	private const val ABBIEGEN_AB = "abbiegen_ab"
	private const val ABBIEGEN_UEBERALL = "abbiegen_ueberall"
	val ABBIEGEN_STUFEN = listOf(100, 200, 300, 500, 800, 1000)
	private const val BERGWARNUNG = "bergwarnung"
	private const val TRENNHINWEIS = "trennhinweis"
	private const val RUNDINSTRUMENTE = "rundinstrumente"
	private const val DARSTELLUNG = "darstellung"
	private const val REGENWARNUNG = "regenwarnung"
	private const val WETTERBERICHT = "wetterbericht"
	private const val WETTERDAUER = "wetterdauer"

	// Sekunden, 0 bleibt bis zum Antippen stehen
	val WETTERDAUERN = listOf(5, 10, 15, 20, 30, 45, 60, 0)
	private const val WATT_SEKUNDEN = "watt_sekunden"
	val WATT_STUFEN = listOf(3, 10, 30)
	private const val ZUHAUSE = "zuhause"
	private const val REICHWEITE = "profil_reichweite"
	private const val REIFEN_ZIEL = "reifen_ziel_"
	private const val REIFEN_TOLERANZ = "reifen_toleranz"
	private const val REIFENWARNUNG = "reifenwarnung"

	// Zehntel bar
	private const val ERINNERUNG = "erinnerung"
	private val ERINNERUNGEN = listOf(2, 3, 5, 10, 15, 0)
	private const val ERINNERUNGSTON = "erinnerung_ton"
	private const val RADAR_UEBERALL = "radar_ueberall"
	private const val EIGENES_RADAR = "eigenes_radar"
	private const val MAX_PULS = "max_puls"
	private val PULSBEREICH = 100..230
	private const val FTP = "ftp"
	private val FTPBEREICH = 50..600
	private const val RADARTON = "radarton"
	private const val RADARTON_ROT = "radarton_rot"
	private const val FREITON = "freiton"
	private const val ANSTIEGSHINWEIS = "anstiegshinweis"
	private const val LICHTWARNUNG = "lichtwarnung"
	private const val NEBENWERT = "nebenwert_"
	private const val LICHTSENSOR = "lichtsensor"
	private const val GEIST_ART = "geist_art"
	private const val GEIST_TEMPO = "geist_tempo"
	private const val GEIST_HAUPT = "geist_haupt"
	private const val W_PRIME = "w_prime"
	val GEIST_TEMPI = (10..50).toList()
	val W_PRIME_STUFEN = (5..40).toList()
	private const val LICHT_LUX = "licht_lux"

	// Unter dieser Helligkeit gilt es als dunkel, 50 entspricht etwa einem Tunnel oder später Dämmerung
	val LICHT_STUFEN = listOf(10, 20, 50, 100, 200, 400, 800)
	private const val LICHT_AN = "licht_an"
	private const val LICHT_AUS = "licht_aus"
	val LICHT_AN_STUFEN = listOf(3, 5, 10, 20, 30, 60)
	val LICHT_AUS_STUFEN = listOf(30, 60, 120, 300, 600)
	private const val RADAR_GRENZE = "radar_grenze"
	const val RADAR_MIN = 10
	const val RADAR_MAX = 60
	const val RADAR_SCHRITT = 5
	private const val REIFEN_MIN = 10
	private const val REIFEN_MAX = 100
	private const val HALTE_ABSTAND = "halte_abstand"
	private const val HALTE_UMKREIS = "halte_umkreis"

	// Meter abseits der Route und Kilometer um den eigenen Ort
	val HALTE_ABSTAENDE = listOf(200, 400, 600, 1000, 1500, 2000, 3000)
	val HALTE_UMKREISE = listOf(2, 3, 5, 8, 10, 15, 20)
	private const val HALTE_AUS = "halte_aus"
	private const val HALTE_BENUTZT = "halte_benutzt"

	fun trinkMinuten(context: Context): Int = speicher(context).getInt(TRINKEN, 15)

	fun essMinuten(context: Context): Int = speicher(context).getInt(ESSEN, 45)

	fun trinkenSetzen(context: Context, minuten: Int) = setzen(context, TRINKEN, minuten)

	fun essenSetzen(context: Context, minuten: Int) = setzen(context, ESSEN, minuten)

	fun trinkStart(context: Context): Long = speicher(context).getLong(TRINK_START, 0)

	fun essStart(context: Context): Long = speicher(context).getLong(ESS_START, 0)

	// Kalorien beim letzten Essen
	fun essKalorien(context: Context): Long = speicher(context).getLong(ESS_KALORIEN, 0)

	fun startSetzen(context: Context, trinkStart: Long, essStart: Long, essKalorien: Long) {
		speicher(context).edit().putLong(TRINK_START, trinkStart).putLong(ESS_START, essStart).putLong(ESS_KALORIEN, essKalorien).apply()
	}

	fun nachEnergie(context: Context): Boolean = speicher(context).getBoolean(ESS_ENERGIE, true)

	fun nachEnergieSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(ESS_ENERGIE, an).apply()
	}

	fun essZiel(context: Context): Int = speicher(context).getInt(ESS_ZIEL, 500)

	fun essZielSetzen(context: Context, kalorien: Int) {
		speicher(context).edit().putInt(ESS_ZIEL, kalorien.coerceIn(100, 2000)).apply()
	}

	fun bergwarnung(context: Context): Boolean = speicher(context).getBoolean(BERGWARNUNG, true)

	fun bergwarnungSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(BERGWARNUNG, an).apply()
	}

	// Wer die Rundinstrumente abgeschaltet hatte, behält die klassische Seite
	fun darstellung(context: Context): Darstellung {
		val klassisch = !speicher(context).getBoolean(RUNDINSTRUMENTE, true)
		val stelle = speicher(context).getInt(DARSTELLUNG, if (klassisch) Darstellung.KLASSISCH.ordinal else Darstellung.FARBIG.ordinal)
		return Darstellung.entries.getOrElse(stelle) { Darstellung.FARBIG }
	}

	fun darstellungAendern(context: Context, schritt: Int) {
		val neu = (darstellung(context).ordinal + schritt).coerceIn(0, Darstellung.entries.lastIndex)
		speicher(context).edit().putInt(DARSTELLUNG, neu).apply()
	}

	fun regenwarnung(context: Context): Boolean = speicher(context).getBoolean(REGENWARNUNG, true)

	fun regenwarnungSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(REGENWARNUNG, an).apply()
	}

	fun wetterbericht(context: Context): Boolean = speicher(context).getBoolean(WETTERBERICHT, true)

	fun wetterberichtSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(WETTERBERICHT, an).apply()
	}

	fun wetterdauer(context: Context): Int = speicher(context).getInt(WETTERDAUER, 10).takeIf { it in WETTERDAUERN } ?: 10

	fun wetterdauerAendern(context: Context, schritt: Int) {
		stufe(context, WETTERDAUER, WETTERDAUERN, wetterdauer(context), schritt)
	}

	// Aus, weil der Karoo selbst schon einen Hinweis zeigt
	fun trennhinweis(context: Context): Boolean = speicher(context).getBoolean(TRENNHINWEIS, false)

	fun trennhinweisSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(TRENNHINWEIS, an).apply()
	}

	fun wattSekunden(context: Context): Int = speicher(context).getInt(WATT_SEKUNDEN, 10).takeIf { it in WATT_STUFEN } ?: 10

	fun wattSekundenSetzen(context: Context, sekunden: Int) {
		speicher(context).edit().putInt(WATT_SEKUNDEN, sekunden).apply()
	}

	fun zuhause(context: Context): Pair<Double, Double>? {
		val teile = speicher(context).getString(ZUHAUSE, null)?.split(";")?.mapNotNull { it.toDoubleOrNull() } ?: return null
		return if (teile.size == 2) teile[0] to teile[1] else null
	}

	fun zuhauseSetzen(context: Context, breite: Double, laenge: Double) {
		speicher(context).edit().putString(ZUHAUSE, "$breite;$laenge").apply()
	}

	// Meter vor der Kurve, ab denen der Hinweis erscheint
	fun abbiegenAb(context: Context): Int = speicher(context).getInt(ABBIEGEN_AB, 300).takeIf { it in ABBIEGEN_STUFEN } ?: 300

	fun abbiegenAbAendern(context: Context, schritt: Int) = stufe(context, ABBIEGEN_AB, ABBIEGEN_STUFEN, abbiegenAb(context), schritt)

	fun abbiegenUeberall(context: Context): Boolean = speicher(context).getBoolean(ABBIEGEN_UEBERALL, true)

	fun abbiegenUeberallSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(ABBIEGEN_UEBERALL, an).apply()
	}

	fun abbiegeton(context: Context): Boolean = speicher(context).getBoolean(ABBIEGETON, true)

	fun abbiegetonSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(ABBIEGETON, an).apply()
	}

	fun reichweite(context: Context): Reichweite = Reichweite.entries.getOrElse(speicher(context).getInt(REICHWEITE, 1)) { Reichweite.KM10 }

	fun reichweiteSetzen(context: Context, reichweite: Reichweite) {
		speicher(context).edit().putInt(REICHWEITE, reichweite.ordinal).apply()
	}

	fun halteAbstand(context: Context): Int = speicher(context).getInt(HALTE_ABSTAND, 600).takeIf { it in HALTE_ABSTAENDE } ?: 600

	fun halteAbstandAendern(context: Context, schritt: Int) = stufe(context, HALTE_ABSTAND, HALTE_ABSTAENDE, halteAbstand(context), schritt)

	fun halteUmkreis(context: Context): Int = speicher(context).getInt(HALTE_UMKREIS, 5).takeIf { it in HALTE_UMKREISE } ?: 5

	fun halteUmkreisAendern(context: Context, schritt: Int) = stufe(context, HALTE_UMKREIS, HALTE_UMKREISE, halteUmkreis(context), schritt)

	private fun stufe(context: Context, name: String, stufen: List<Int>, wert: Int, schritt: Int) {
		speicher(context).edit().putInt(name, stufen[(stufen.indexOf(wert) + schritt).coerceIn(0, stufen.lastIndex)]).apply()
	}

	// Zieldruck in Zehntel bar, null übernimmt den Wert aus den Sensordetails des Karoo
	fun reifenZiel(context: Context, reifen: Reifen): Int? = speicher(context).getInt(REIFEN_ZIEL + reifen.name, 0).takeIf { it in REIFEN_MIN..REIFEN_MAX }

	// Unter dem kleinsten Wert geht es zurück zur Einstellung des Karoo
	fun reifenZielAendern(context: Context, reifen: Reifen, schritt: Int, startwert: Int) {
		val alt = reifenZiel(context, reifen)
		val neu = if (alt != null) alt + schritt else if (schritt > 0) startwert else return
		speicher(context).edit().putInt(REIFEN_ZIEL + reifen.name, if (neu < REIFEN_MIN) 0 else neu.coerceAtMost(REIFEN_MAX)).apply()
	}

	fun reifenToleranz(context: Context): Int = speicher(context).getInt(REIFEN_TOLERANZ, 3).coerceIn(1, 10)

	fun reifenToleranzAendern(context: Context, schritt: Int) {
		speicher(context).edit().putInt(REIFEN_TOLERANZ, (reifenToleranz(context) + schritt).coerceIn(1, 10)).apply()
	}

	// Minuten bis zur nächsten Erinnerung, 0 startet den Timer ohne Antippen neu
	fun erinnerung(context: Context): Int = speicher(context).getInt(ERINNERUNG, 5).takeIf { it in ERINNERUNGEN } ?: 5

	fun erinnerungAendern(context: Context, schritt: Int) = stufe(context, ERINNERUNG, ERINNERUNGEN, erinnerung(context), schritt)

	fun erinnerungston(context: Context): Boolean = speicher(context).getBoolean(ERINNERUNGSTON, true)

	fun erinnerungstonSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(ERINNERUNGSTON, an).apply()
	}

	// Radaranzeigen und Radartöne der App. Aus, solange der Karoo das Varia selbst anzeigt, sonst kommt alles doppelt.
	fun eigenesRadar(context: Context): Boolean = speicher(context).getBoolean(EIGENES_RADAR, false)

	fun eigenesRadarSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(EIGENES_RADAR, an).apply()
		Radarverkehr.anzeigen = an
	}

	fun radarUeberall(context: Context): Boolean = speicher(context).getBoolean(RADAR_UEBERALL, true)

	fun radarUeberallSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(RADAR_UEBERALL, an).apply()
	}

	// Null übernimmt den Wert aus dem Karoo-Profil
	fun maxPuls(context: Context): Int? = speicher(context).getInt(MAX_PULS, 0).takeIf { it in PULSBEREICH }

	fun maxPulsAendern(context: Context, schritt: Int, startwert: Int) = eigenerWert(context, MAX_PULS, PULSBEREICH, maxPuls(context), schritt, startwert)

	fun ftp(context: Context): Int? = speicher(context).getInt(FTP, 0).takeIf { it in FTPBEREICH }

	fun ftpSetzen(context: Context, watt: Int) {
		speicher(context).edit().putInt(FTP, watt.coerceIn(FTPBEREICH)).apply()
	}

	fun ftpAendern(context: Context, schritt: Int, startwert: Int) = eigenerWert(context, FTP, FTPBEREICH, ftp(context), schritt, startwert)

	// Das erste Antippen ändert den Wert aus dem Profil, unter dem kleinsten Wert geht es dorthin zurück
	private fun eigenerWert(context: Context, name: String, bereich: IntRange, alt: Int?, schritt: Int, startwert: Int) {
		val neu = (alt ?: startwert.coerceIn(bereich)) + schritt
		speicher(context).edit().putInt(name, if (neu < bereich.first) 0 else neu.coerceAtMost(bereich.last)).apply()
	}

	fun eigeneZonenLoeschen(context: Context) {
		speicher(context).edit().remove(MAX_PULS).remove(FTP).apply()
	}

	fun radarton(context: Context): Boolean = speicher(context).getBoolean(RADARTON, true)

	fun radartonSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(RADARTON, an).apply()
	}

	fun radartonNurRot(context: Context): Boolean = speicher(context).getBoolean(RADARTON_ROT, false)

	fun radartonNurRotSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(RADARTON_ROT, an).apply()
	}

	fun freiton(context: Context): Boolean = speicher(context).getBoolean(FREITON, true)

	fun freitonSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(FREITON, an).apply()
	}

	fun anstiegshinweis(context: Context): Boolean = speicher(context).getBoolean(ANSTIEGSHINWEIS, true)

	fun anstiegshinweisSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(ANSTIEGSHINWEIS, an).apply()
	}

	fun lichtwarnung(context: Context): Boolean = speicher(context).getBoolean(LICHTWARNUNG, true)

	fun lichtwarnungSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(LICHTWARNUNG, an).apply()
	}

	fun geistArt(context: Context): Geistart = Geistart.entries.getOrElse(speicher(context).getInt(GEIST_ART, 0)) { Geistart.BESTZEIT }

	fun geistArtSetzen(context: Context, art: Geistart) {
		speicher(context).edit().putInt(GEIST_ART, art.ordinal).apply()
	}

	fun geistTempo(context: Context): Int = speicher(context).getInt(GEIST_TEMPO, 27).takeIf { it in GEIST_TEMPI } ?: 27

	fun geistTempoAendern(context: Context, schritt: Int) = stufe(context, GEIST_TEMPO, GEIST_TEMPI, geistTempo(context), schritt)

	fun geistHaupt(context: Context): Boolean = speicher(context).getBoolean(GEIST_HAUPT, true)

	fun geistHauptSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(GEIST_HAUPT, an).apply()
	}

	// Kraft über der FTP in Kilojoule
	fun wPrime(context: Context): Int = speicher(context).getInt(W_PRIME, 20).takeIf { it in W_PRIME_STUFEN } ?: 20

	fun wPrimeAendern(context: Context, schritt: Int) = stufe(context, W_PRIME, W_PRIME_STUFEN, wPrime(context), schritt)

	// Nummer des direkt verbundenen Varia, leer ohne
	fun varia(context: Context): Int? = speicher(context).getInt("varia_nummer", 0).takeIf { it > 0 }

	fun variaSetzen(context: Context, nummer: Int?) {
		speicher(context).edit().putInt("varia_nummer", nummer ?: 0).apply()
	}

	fun lichtsensor(context: Context): Boolean = speicher(context).getBoolean(LICHTSENSOR, true)

	fun lichtsensorSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(LICHTSENSOR, an).apply()
	}

	fun lichtLux(context: Context): Int = speicher(context).getInt(LICHT_LUX, 50).takeIf { it in LICHT_STUFEN } ?: 50

	fun lichtLuxAendern(context: Context, schritt: Int) = stufe(context, LICHT_LUX, LICHT_STUFEN, lichtLux(context), schritt)

	// So lange in Sekunden muss es dunkel sein, bis das Licht angeht
	fun lichtAn(context: Context): Int = speicher(context).getInt(LICHT_AN, 10).takeIf { it in LICHT_AN_STUFEN } ?: 10

	fun lichtAnAendern(context: Context, schritt: Int) = stufe(context, LICHT_AN, LICHT_AN_STUFEN, lichtAn(context), schritt)

	// So lange in Sekunden muss es wieder hell sein, bis das Licht ausgeht
	fun lichtAus(context: Context): Int = speicher(context).getInt(LICHT_AUS, 120).takeIf { it in LICHT_AUS_STUFEN } ?: 120

	fun lichtAusAendern(context: Context, schritt: Int) = stufe(context, LICHT_AUS, LICHT_AUS_STUFEN, lichtAus(context), schritt)

	fun nebenwert(context: Context, feld: Messfeld): Nebenwert = Nebenwert.entries.getOrElse(speicher(context).getInt(NEBENWERT + feld.name, 0)) { Nebenwert.SCHNITT }

	fun nebenwertWeiter(context: Context, feld: Messfeld) {
		speicher(context).edit().putInt(NEBENWERT + feld.name, nebenwert(context, feld).naechster().ordinal).apply()
	}

	// Ab diesem Unterschied zum eigenen Tempo gilt ein Auto als schnell
	fun radarGrenze(context: Context): Int = speicher(context).getInt(RADAR_GRENZE, 30).coerceIn(RADAR_MIN, RADAR_MAX)

	fun radarGrenzeSetzen(context: Context, kmh: Int) {
		speicher(context).edit().putInt(RADAR_GRENZE, kmh).apply()
	}

	fun reifenwarnung(context: Context): Boolean = speicher(context).getBoolean(REIFENWARNUNG, true)

	fun reifenwarnungSetzen(context: Context, an: Boolean) {
		speicher(context).edit().putBoolean(REIFENWARNUNG, an).apply()
	}

	// Abgewählte Sorten auf der Seite „Nächster Halt“
	fun haltesorten(context: Context): Set<Haltesorte> {
		val aus = speicher(context).getStringSet(HALTE_AUS, null).orEmpty()
		return Haltesorte.entries.filterTo(mutableSetOf()) { it.name !in aus }
	}

	fun haltesorteUmschalten(context: Context, sorte: Haltesorte) {
		val aus = speicher(context).getStringSet(HALTE_AUS, null).orEmpty()
		speicher(context).edit().putStringSet(HALTE_AUS, if (sorte.name in aus) aus - sorte.name else aus + sorte.name).apply()
	}

	// Wer die Seite nie öffnet, braucht unterwegs auch keine Abfragen
	fun halteBenutzt(context: Context): Boolean = speicher(context).getBoolean(HALTE_BENUTZT, false)

	fun halteBenutztSetzen(context: Context) {
		speicher(context).edit().putBoolean(HALTE_BENUTZT, true).apply()
	}

	private fun setzen(context: Context, name: String, minuten: Int) {
		speicher(context).edit().putInt(name, minuten.coerceIn(0, MAXIMUM)).apply()
	}

	private fun speicher(context: Context): SharedPreferences {
		return context.getSharedPreferences("einstellungen", Context.MODE_PRIVATE)
	}
}
