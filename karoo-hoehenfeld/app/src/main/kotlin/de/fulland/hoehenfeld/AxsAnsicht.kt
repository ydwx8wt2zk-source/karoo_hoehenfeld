/*
 * Datei: AxsAnsicht.kt
 * Version: 1.0.0
 * Geändert: 19.12.2026 08:46
 */
package de.fulland.hoehenfeld

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.math.ceil
import kotlin.math.min

// Liste aller AXS-Bauteile mit eigenem Akkustand
object AxsAnsicht {
	fun bauen(context: Context, breite: Int, hoehe: Int, teile: List<AkkuTeil>, nacht: Boolean): RemoteViews {
		val farbe = SeitenFarben.normal(nacht)
		val dichte = context.resources.displayMetrics.density
		val views = RemoteViews(context.packageName, R.layout.field_axs)
		views.setInt(R.id.axs, "setBackgroundColor", farbe.hintergrund)
		views.setTextColor(R.id.axs_leer, farbe.schrift)
		views.setViewVisibility(R.id.axs_leer, if (teile.isEmpty()) View.VISIBLE else View.GONE)
		views.removeAllViews(R.id.axs_links)
		views.removeAllViews(R.id.axs_rechts)

		// Bei wenig Höhe zwei Spalten nebeneinander
		val zweiSpalten = teile.size > 1 && hoehe / teile.size < 30 * dichte && breite > 200 * dichte
		val proSpalte = if (zweiSpalten) ceil(teile.size / 2.0).toInt() else teile.size
		views.setViewVisibility(R.id.axs_links, if (teile.isEmpty()) View.GONE else View.VISIBLE)
		views.setViewVisibility(R.id.axs_rechts, if (zweiSpalten) View.VISIBLE else View.GONE)
		if (teile.isEmpty()) return views

		val zeilenHoehe = hoehe.toFloat() / proSpalte
		val spaltenBreite = if (zweiSpalten) breite / 2f else breite.toFloat()
		val schrift = min(min(zeilenHoehe * 0.5f, spaltenBreite / 13f), 20f * dichte)
		teile.forEachIndexed { index, teil ->
			val zeile = RemoteViews(context.packageName, R.layout.row_axs)
			zeile.setImageViewResource(R.id.axs_symbol, teil.stufe.symbol)
			zeile.setInt(R.id.axs_symbol, "setColorFilter", SeitenFarben.akkuSymbol(teil.stufe, nacht))
			zeile.setTextViewText(R.id.axs_name, teil.name)
			zeile.setTextViewText(R.id.axs_stufe, teil.stufe.text)
			for (id in listOf(R.id.axs_name, R.id.axs_stufe)) {
				zeile.setTextColor(id, farbe.schrift)
				zeile.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, schrift)
			}
			views.addView(if (index < proSpalte) R.id.axs_links else R.id.axs_rechts, zeile)
		}
		return views
	}
}
