/*
 * Datei: Tasten.kt
 * Version: 1.0.0
 * Geändert: 31.12.2026 15:55
 */
package de.feldermaus.karooapp

import android.app.PendingIntent
import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

enum class Tastenart(val layout: Int) {
	NORMAL(R.layout.taste),
	GROSS(R.layout.taste_gross),
	QUER(R.layout.taste_quer),
}

// farbe leer heißt ruhige dunkle Taste, blass steht für gerade nicht verfügbar
class Taste(val symbol: Int, val name: String, val zusatz: String = "", val farbe: Int? = null, val blass: Boolean = false, val klick: PendingIntent? = null)

// Baut die abgerundeten Tasten für Schnellzugriff, Nachrichten und Lichtmenü
class Tasten(private val context: Context, private val nacht: Boolean, private val faktor: Float, private val ruhig: Int = Farbstil.taste(nacht)) {
	fun reihe(tasten: List<Taste>, art: Tastenart, groesse: Float): RemoteViews = RemoteViews(context.packageName, R.layout.tastenreihe).apply {
		removeAllViews(R.id.reihe)
		tasten.forEach { addView(R.id.reihe, bauen(it, art, groesse)) }
	}

	fun bauen(taste: Taste, art: Tastenart, groesse: Float): RemoteViews = RemoteViews(context.packageName, art.layout).apply {
		val flaeche = taste.farbe ?: ruhig
		val schrift = if (taste.blass) SeitenFarben.grau(true) else Farbstil.auf(flaeche)
		setInt(R.id.taste_flaeche, "setColorFilter", flaeche)
		setImageViewResource(R.id.taste_symbol, taste.symbol)
		setInt(R.id.taste_symbol, "setColorFilter", schrift)
		setViewVisibility(R.id.taste_name, if (taste.name.isEmpty()) View.GONE else View.VISIBLE)
		text(this, R.id.taste_name, taste.name, groesse, schrift)
		if (art != Tastenart.QUER) {
			setViewVisibility(R.id.taste_zusatz, if (taste.zusatz.isEmpty()) View.GONE else View.VISIBLE)
			text(this, R.id.taste_zusatz, taste.zusatz, 19f, schrift)
		}
		taste.klick?.let { setOnClickPendingIntent(R.id.taste, it) }
	}

	private fun text(views: RemoteViews, id: Int, text: String, groesse: Float, farbe: Int) {
		views.setTextViewText(id, text)
		views.setTextColor(id, farbe)
		views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, groesse * faktor)
	}
}
