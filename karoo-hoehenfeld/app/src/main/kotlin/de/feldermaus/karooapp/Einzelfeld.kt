/*
 * Datei: Einzelfeld.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

// Die Bausteine der Komplettseite als einzelne Datenfelder, die Kennung steht auch in extension_info.xml
enum class Einzelfeld(val kennung: String) {
	TEMPO("ka_tempo"),
	WATT("ka_watt"),
	PULS("ka_puls"),
	KADENZ("ka_kadenz"),
	STRECKE("ka_strecke"),
	SCHNITT("ka_schnitt"),
	ANSTIEG("ka_anstieg"),
	HOEHE("ka_hoehe"),
	STEIGUNG("ka_steigung"),
	CLIMB("ka_climb"),
	VERPFLEGUNG("ka_verpflegung"),
	GANG("ka_gang"),
	AXS("ka_axs"),
	RADAR("ka_radar"),
	GIPFEL("ka_gipfel"),
	PROFIL("ka_profil"),
}
