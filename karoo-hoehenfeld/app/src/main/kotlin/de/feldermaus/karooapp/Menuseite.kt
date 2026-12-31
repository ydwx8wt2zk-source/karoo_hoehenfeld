/*
 * Datei: Menuseite.kt
 * Version: 1.7.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

// Bereiche der Einstellungen in der Reihenfolge des Menüs
enum class Menuseite(val titel: Int, val kachel: Int, val inhalt: Int) {
	HAUPTSEITE(R.string.menu_hauptseite, R.id.menu_hauptseite, R.id.seite_hauptseite),
	ZONEN(R.string.menu_zonen, R.id.menu_zonen, R.id.seite_zonen),
	VERPFLEGUNG(R.string.menu_verpflegung, R.id.menu_verpflegung, R.id.seite_verpflegung),
	WETTER(R.string.menu_wetter, R.id.menu_wetter, R.id.seite_wetter),
	HALTE(R.string.menu_halte, R.id.menu_halte, R.id.seite_halte),
	REIFEN(R.string.menu_reifen, R.id.menu_reifen, R.id.seite_reifen),
	RADAR(R.string.menu_radar, R.id.menu_radar, R.id.seite_radar),
	HINWEISE(R.string.menu_hinweise, R.id.menu_hinweise, R.id.seite_hinweise),
	GRUPPE(R.string.menu_gruppe, R.id.menu_gruppe, R.id.seite_gruppe),
	SPOTIFY(R.string.menu_spotify, R.id.menu_spotify, R.id.seite_spotify),
	SCHNELL(R.string.menu_schnell, R.id.menu_schnell, R.id.seite_schnell),
	SENSOREN(R.string.menu_sensoren, R.id.menu_sensoren, R.id.seite_sensoren),
	GEIST(R.string.menu_geist, R.id.menu_geist, R.id.seite_geist),
	TOUR(R.string.menu_tour, R.id.menu_tour, R.id.seite_tour),
	INFO(R.string.menu_info, R.id.menu_info, R.id.seite_info),
	;

	companion object {
		const val SCHLUESSEL = "menuseite"
	}
}
