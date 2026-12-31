/*
 * Datei: Tastenaktion.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.content.Context
import io.hammerhead.karooext.models.InRideAlert

// Aktionen, die im Karoo auf AXS- oder Gehäusetasten gelegt werden können
enum class Tastenaktion(val kennung: String) {
	LICHT("licht"),
	VERPFLEGUNG("verpflegung"),
	SPERRE("sperre"),
	RADARTON("radarton"),
	;

	companion object {
		fun finden(kennung: String): Tastenaktion? = entries.firstOrNull { it.kennung == kennung }

		// Liefert die kurze Rückmeldung, weil man beim Drücken nicht auf den Bildschirm schaut
		fun ausfuehren(context: Context, aktion: Tastenaktion, jetzt: Long): InRideAlert? = when (aktion) {
			Tastenaktion.LICHT -> {
				val vorher = Licht.stand(jetzt)
				if (vorher.lage != Lichtlage.DA) {
					meldung("licht", R.drawable.ic_bulb_off, "Rücklicht", SchnellAnsicht.licht(vorher))
				} else {
					val neu = vorher.stufe.naechste()
					Licht.waehlen(neu, jetzt)
					meldung("licht", if (neu == Lichtstufe.AUS) R.drawable.ic_bulb_off else R.drawable.ic_bulb, "Rücklicht ${name(neu)}", null)
				}
			}
			Tastenaktion.VERPFLEGUNG -> {
				val text = Verpflegungsstand.taste(context, jetzt)
				if (text != null) Hinweisfenster.schliessen()
				meldung("verpflegung", R.drawable.ic_bottle, text ?: "Keine Fahrt", if (text == null) null else "Timer neu gestartet")
			}
			Tastenaktion.SPERRE -> when {
				Regensperre.aktiv -> {
					Regensperre.entsperren()
					meldung("sperre", R.drawable.ic_lock_open, "Entsperrt", null)
				}
				Regensperre.erlaubt(context) -> {
					Regensperre.sperren(context)
					meldung("sperre", R.drawable.ic_lock, "Gesperrt", "Noch mal drücken zum Entsperren")
				}
				else -> meldung("sperre", R.drawable.ic_lock, "Sperre geht nicht", "Erlaubnis im Menü fehlt")
			}
			Tastenaktion.RADARTON -> {
				val an = !Einstellungen.radarton(context)
				Einstellungen.radartonSetzen(context, an)
				meldung("radarton", if (an) R.drawable.ic_volume else R.drawable.ic_volume_off, if (an) "Radarton an" else "Radarton aus", null)
			}
		}

		fun name(stufe: Lichtstufe): String = when (stufe) {
			Lichtstufe.AUTO -> "Auto"
			Lichtstufe.AN -> "an"
			Lichtstufe.AUS -> "aus"
		}

		private fun meldung(art: String, symbol: Int, titel: String, text: String?): InRideAlert =
			InRideAlert("taste-$art", symbol, titel, text.orEmpty(), 3_000, R.color.hinweis_hell, R.color.warnung_schrift)
	}
}
