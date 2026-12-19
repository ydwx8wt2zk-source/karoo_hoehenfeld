/*
 * Datei: MainActivity.kt
 * Version: 1.1.0
 * Geändert: 19.12.2026 07:43
 */
package de.fulland.hoehenfeld

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.TextView

class MainActivity : Activity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_main)

		knopf(R.id.trinken_minus) { Einstellungen.trinkenSetzen(this, Einstellungen.trinkMinuten(this) - Einstellungen.SCHRITT) }
		knopf(R.id.trinken_plus) { Einstellungen.trinkenSetzen(this, Einstellungen.trinkMinuten(this) + Einstellungen.SCHRITT) }
		knopf(R.id.essen_minus) { Einstellungen.essenSetzen(this, Einstellungen.essMinuten(this) - Einstellungen.SCHRITT) }
		knopf(R.id.essen_plus) { Einstellungen.essenSetzen(this, Einstellungen.essMinuten(this) + Einstellungen.SCHRITT) }
		anzeigen()
	}

	private fun knopf(id: Int, aktion: () -> Unit) {
		findViewById<View>(id).setOnClickListener {
			aktion()
			anzeigen()
		}
	}

	private fun anzeigen() {
		minuten(R.id.trinken_wert, Einstellungen.trinkMinuten(this))
		minuten(R.id.essen_wert, Einstellungen.essMinuten(this))
	}

	private fun minuten(id: Int, wert: Int) {
		findViewById<TextView>(id).text = if (wert == 0) getString(R.string.intervall_aus) else getString(R.string.intervall_minuten, wert)
	}
}
