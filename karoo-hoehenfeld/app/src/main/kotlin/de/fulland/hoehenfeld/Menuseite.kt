/*
 * Datei: Menuseite.kt
 * Version: 1.4.0
 * Geändert: 20.12.2026 15:58
 */
package de.fulland.hoehenfeld

// Bereiche der Einstellungen in der Reihenfolge des Menüs
enum class Menuseite(val titel: Int, val zeile: Int, val stand: Int, val inhalt: Int) {
	HAUPTSEITE(R.string.menu_hauptseite, R.id.menu_hauptseite, R.id.menu_hauptseite_stand, R.id.seite_hauptseite),
	ZONEN(R.string.menu_zonen, R.id.menu_zonen, R.id.menu_zonen_stand, R.id.seite_zonen),
	VERPFLEGUNG(R.string.menu_verpflegung, R.id.menu_verpflegung, R.id.menu_verpflegung_stand, R.id.seite_verpflegung),
	WETTER(R.string.menu_wetter, R.id.menu_wetter, R.id.menu_wetter_stand, R.id.seite_wetter),
	HALTE(R.string.menu_halte, R.id.menu_halte, R.id.menu_halte_stand, R.id.seite_halte),
	REIFEN(R.string.menu_reifen, R.id.menu_reifen, R.id.menu_reifen_stand, R.id.seite_reifen),
	RADAR(R.string.menu_radar, R.id.menu_radar, R.id.menu_radar_stand, R.id.seite_radar),
	HINWEISE(R.string.menu_hinweise, R.id.menu_hinweise, R.id.menu_hinweise_stand, R.id.seite_hinweise),
	GRUPPE(R.string.menu_gruppe, R.id.menu_gruppe, R.id.menu_gruppe_stand, R.id.seite_gruppe),
	SPOTIFY(R.string.menu_spotify, R.id.menu_spotify, R.id.menu_spotify_stand, R.id.seite_spotify),
	SCHNELL(R.string.menu_schnell, R.id.menu_schnell, R.id.menu_schnell_stand, R.id.seite_schnell),
	SENSOREN(R.string.menu_sensoren, R.id.menu_sensoren, R.id.menu_sensoren_stand, R.id.seite_sensoren),
	INFO(R.string.menu_info, R.id.menu_info, R.id.menu_info_stand, R.id.seite_info),
	;

	companion object {
		const val SCHLUESSEL = "menuseite"
	}
}
